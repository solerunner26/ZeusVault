package com.zeusvault.core.session

import androidx.core.graphics.scale
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.zeusvault.core.crypto.AndroidHardwareKeys
import com.zeusvault.core.crypto.AttemptLimiter
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.HardwareKeys
import com.zeusvault.core.crypto.KdfParams
import com.zeusvault.core.crypto.RecoveryPhrase
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.crypto.Unwrapped
import com.zeusvault.core.crypto.VaultKeys
import com.zeusvault.core.data.AttachmentEntity
import com.zeusvault.core.data.ExpensesRepo
import com.zeusvault.core.data.FileStore
import com.zeusvault.core.data.ListsRepo
import com.zeusvault.core.data.PlanningRepo
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.data.RecordsRepo
import com.zeusvault.core.data.RemindersRepo
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.data.VaultPrefs
import com.zeusvault.core.data.toPaise
import com.zeusvault.core.domain.Budgets
import com.zeusvault.core.domain.DueStatus
import com.zeusvault.core.sms.Direction
import com.zeusvault.core.sms.Method
import com.zeusvault.core.sms.ParsedTxn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** One unlocked vault. Closing it drops the keys from memory and closes the database. */
class Session(
    val slot: Slot,
    val db: VaultDatabase,
    private val vaultKey: ByteArray,
    val fieldPublic: ByteArray,
    val files: FileStore,
    settings: DeviceSettings,
) {
    val records = RecordsRepo(db, fieldPublic, storeFullCardNumbers = { settings.blocking().storeFullCardNumbers })
    val expenses = ExpensesRepo(db)
    val reminders = RemindersRepo(db, records)
    val planning = PlanningRepo(db, records)
    val lists = ListsRepo(db)
    val prefs = VaultPrefs(db)

    internal fun keyCopy(): ByteArray = vaultKey.copyOf()

    fun close() {
        runCatching { db.close() }
        Crypto.wipe(vaultKey)
    }
}

sealed class UnlockResult {
    data object Ok : UnlockResult()
    data class Wrong(val failures: Int, val waitMillis: Long) : UnlockResult()
    data class Wait(val millis: Long) : UnlockResult()
    data object Wiped : UnlockResult()
}

class AppContainer(
    val context: Context,
    val hw: HardwareKeys = AndroidHardwareKeys(context),
    kdf: KdfParams = KdfParams.PRODUCTION,
) {
    private val base = context.noBackupFilesDir
    val settings = DeviceSettings(context)
    val keys = VaultKeys(File(base, "keys"), hw, kdf)
    val phrases: RecoveryPhrase by lazy { RecoveryPhrase(context.assets.open("bip39_english.txt").bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() }) }
    val ambient = AmbientStore(File(base, "ambient"), hw)
    val inbox = Inbox(File(base, "inbox"))
    val limiter = AttemptLimiter(settings.attempts)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val autoLock = AutoLock(this)

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Where to go after unlocking (a widget, a notice or the share sheet sent us). */
    val pendingRoute = MutableStateFlow<String?>(null)
    /** A file or note shared into Zeus Vault, read after unlock by the import screen. Memory only. */
    val pendingImport = MutableStateFlow<android.net.Uri?>(null)
    val pendingImportText = MutableStateFlow<String?>(null)
    /** One-shot generated password handed to RecordEdit without putting it in a navigation route. */
    val pendingGeneratedPassword = MutableStateFlow<String?>(null)

    /** Hooks for parts that live outside core (alarms, widgets); set by the app. */
    var onVaultChanged: (suspend (AppContainer) -> Unit)? = null

    val isSetUp: Boolean get() = keys.isSetUp()

    private fun open(u: Unwrapped): Session {
        val db = VaultDatabase.open(context, u.slot.id, u.vaultKey)
        val files = FileStore(File(context.filesDir, "att_${u.slot.id}"), u.vaultKey)
        return Session(u.slot, db, u.vaultKey, keys.fieldPublic(u.slot), files, settings)
    }

    /** Onboarding: creates the keys, the database and the profile record. Returns the recovery phrase. */
    suspend fun setUp(profile: Map<String, String>, pin: String, photo: ByteArray?): Pair<List<String>, Unwrapped> = withContext(Dispatchers.Default) {
        val created = keys.create(pin, phrases)
        val u = created.unwrapped
        val s = open(Unwrapped(u.slot, u.vaultKey.copyOf(), u.fieldWrapKey.copyOf()))
        val id = s.records.save(RecordDraft(typeId = "my_profile", fields = profile))
        if (photo != null) saveProfilePhoto(s, id, photo)
        s.prefs.put("onboarded_at", System.currentTimeMillis().toString())
        padDecoyDatabase()
        _session.value = s
        limiter.recordSuccess()
        refreshAll()
        created.phrase to u
    }

    suspend fun saveProfilePhoto(s: Session, profileId: Long, jpeg: ByteArray) {
        s.db.attachments().forRecordOnce(profileId).filter { it.name == PROFILE_PHOTO }.forEach {
            s.files.delete(it.fileName); s.db.attachments().delete(it)
        }
        val name = s.files.newName()
        val size = s.files.write(name, jpeg)
        s.db.attachments().insert(AttachmentEntity(recordId = profileId, name = PROFILE_PHOTO, mime = "image/jpeg", fileName = name, kind = "photo", size = size, createdAt = System.currentTimeMillis()))
    }

    suspend fun unlockWithPin(pin: String): UnlockResult = withContext(Dispatchers.Default) {
        limiter.remainingLockMillis().takeIf { it > 0 }?.let { return@withContext UnlockResult.Wait(it) }
        val u = keys.unlockWithPin(pin)
        if (u == null) {
            val wipe = limiter.recordFailure(settings.current().wipeAfterFailures)
            if (wipe) {
                wipeEverything()
                return@withContext UnlockResult.Wiped
            }
            return@withContext UnlockResult.Wrong(limiter.failures, limiter.remainingLockMillis())
        }
        u.wipeFieldKey()
        limiter.recordSuccess()
        startSession(u)
        UnlockResult.Ok
    }

    suspend fun unlockWithBio(authorised: javax.crypto.Cipher) = withContext(Dispatchers.Default) {
        val u = keys.unlockWithBio(authorised)
        u.wipeFieldKey()
        limiter.recordSuccess()
        startSession(u)
    }

    private suspend fun startSession(u: Unwrapped) {
        _session.value?.close()
        val s = open(u)
        _session.value = s
        autoLock.touch()
        drainInbox(s)
        s.reminders.loadLeadOverrides()
        runCatching { s.planning.snapshotNow() }
        refreshAll()
    }

    fun lock() {
        clearSharedCache()
        val s = _session.value ?: return
        _session.value = null
        s.close()
    }

    fun clearSharedCache() {
        runCatching { File(context.cacheDir, "shared").deleteRecursively() }
    }

    /**
     * Sensitive actions (reveal, copy, export, change PIN, turn off fingerprint) ask again, even inside an
     * unlocked session. A fresh PIN counts as an attempt. The caller wipes the result when done.
     */
    suspend fun freshWithPin(pin: String): Unwrapped? = withContext(Dispatchers.Default) {
        val s = _session.value ?: return@withContext null
        if (limiter.remainingLockMillis() > 0) return@withContext null
        val u = keys.unlockWithPin(pin)
        if (u == null || u.slot != s.slot) {
            u?.let { Crypto.wipe(it.vaultKey); it.wipeFieldKey() }
            limiter.recordFailure(false)
            return@withContext null
        }
        limiter.recordSuccess()
        u
    }

    fun freshWithBio(authorised: javax.crypto.Cipher): Unwrapped? {
        val s = _session.value ?: return null
        if (s.slot != Slot.MAIN) return null
        return keys.unlockWithBio(authorised)
    }

    /** The secret-field private key from a fresh unwrap; wipe it after the reveal. */
    fun fieldPrivate(u: Unwrapped): ByteArray? = keys.fieldPrivate(u.slot, u.fieldWrapKey)

    /** True when fresh fingerprint auth can be offered (real vault, fingerprint on). */
    fun bioAvailable(): Boolean = _session.value?.slot != Slot.DECOY && keys.hasBiometric() && hw.hasStrongBiometric()

    // ------------------------------------------------------------------ inbox: events from a locked phone

    fun queueSms(t: ParsedTxn, source: String) {
        val event = JSONObject().put("type", "txn").put("source", source)
            .put("amount", t.amount.toPlainString()).put("dir", t.direction.name).put("payee", t.payee).put("payeeKey", t.payeeKey)
            .put("payeeRaw", t.payeeRaw ?: "").put("category", t.category).put("bank", t.bankKey ?: "").put("last4", t.last4 ?: "")
            .put("method", t.method.name).put("ts", t.timestamp).put("ref", t.reference ?: "").put("avl", t.availableLimit?.toPlainString() ?: "")
            .put("cardPay", t.isCardPayment).put("review", t.needsReview).put("template", t.template)
        // Bank SMS always belong to the real vault; the decoy never sees them.
        keys.inboxPublic(Slot.MAIN)?.let { inbox.append(Slot.MAIN.id, it, event) }
        // Keep the widget's month total current without opening the vault.
        if (t.direction == Direction.DEBIT && !t.isCardPayment && ambient.read().slot == Slot.MAIN.id) {
            ambient.update { a ->
                val month = YearMonth.now().toString()
                if (a.month != month) a else a.copy(spentPaise = a.spentPaise + t.amount.toPaise())
            }
        }
    }

    fun queueAction(slot: String, type: String, key: String, extra: Long? = null) {
        val s = Slot.entries.firstOrNull { it.id == slot } ?: Slot.MAIN
        val event = JSONObject().put("type", type).put("key", key).put("at", System.currentTimeMillis())
        extra?.let { event.put("extra", it) }
        keys.inboxPublic(s)?.let { inbox.append(s.id, it, event) }
    }

    private suspend fun drainInbox(s: Session) {
        val keyCopy = s.keyCopy()
        val priv = try {
            keys.inboxPrivate(s.slot, keyCopy)
        } finally {
            Crypto.wipe(keyCopy)
        } ?: return
        val entries = try {
            inbox.peek(s.slot.id, priv)
        } finally {
            Crypto.wipe(priv)
        }
        if (entries.isEmpty()) return
        val records = s.records.allOnce()
        val consumed = mutableSetOf<String>()
        for ((rawLine, e) in entries) {
            runCatching {
                when (e.getString("type")) {
                    "txn" -> {
                        val t = ParsedTxn(
                            BigDecimal(e.getString("amount")), Direction.valueOf(e.getString("dir")), e.optString("payeeRaw").ifEmpty { null },
                            e.getString("payee"), e.getString("payeeKey"), e.getString("category"), e.optString("bank").ifEmpty { null },
                            e.optString("last4").ifEmpty { null }, Method.valueOf(e.getString("method")), null, e.getLong("ts"),
                            e.optString("ref").ifEmpty { null }, null, e.optString("avl").ifEmpty { null }?.toBigDecimalOrNull(),
                            e.optBoolean("cardPay"), e.optBoolean("review"), e.optString("template"),
                        )
                        ingest(s, t, e.optString("source", "SMS"), records)
                    }
                    "login" -> {
                        val pkg = e.optString("package")
                        val domain = e.optString("domain").ifEmpty { null }
                        val browser = com.zeusvault.autofill.LoginMatcher.isBrowser(pkg)
                        val brand = domain?.let { com.zeusvault.core.brand.Brands.byDomain(it) } ?: com.zeusvault.core.brand.Brands.all.firstOrNull { it.packageName == pkg }
                        s.records.save(
                            RecordDraft(
                                typeId = "login",
                                fields = buildMap {
                                    put("name", brand?.name ?: domain ?: pkg)
                                    e.optString("username").takeIf { it.isNotEmpty() }?.let { put("username", it) }
                                    domain?.let { put("website", it) }
                                    if (!browser && domain == null) put("package", pkg)
                                    put("group", "Other")
                                },
                                secrets = mapOf("password" to e.getString("password")),
                                notes = "Saved from autofill",
                            ),
                        )
                    }
                    "paid" -> s.reminders.markPaid(e.getString("key"))
                    "snooze" -> s.reminders.snooze(e.getString("key"), e.optLong("extra", System.currentTimeMillis() + 86_400_000L))
                }
                consumed += rawLine
            }
        }
        inbox.consume(s.slot.id, consumed)
    }

    /** Saves a parsed transaction, then closes the loop with reminders and budgets. */
    suspend fun ingest(s: Session, t: ParsedTxn, source: String, records: List<com.zeusvault.core.domain.VaultRecord>? = null): com.zeusvault.core.data.ExpensesRepo.IngestResult {
        val r = s.expenses.ingest(t, source, records ?: s.records.allOnce())
        if (r is ExpensesRepo.IngestResult.Saved) {
            s.reminders.matchPayment(r.expense, LocalDate.now())?.let { hit ->
                Notifier.markedPaidFromSms(context, hit.title)
            }
            checkBudgets(s)
        }
        return r
    }

    /** A quiet notice at 80% and 100% of a category's budget, once each per month. */
    suspend fun checkBudgets(s: Session) {
        val ym = YearMonth.now()
        val budgets = s.db.budgets().allOnce()
        if (budgets.isEmpty()) return
        val view = Budgets.view(ym, budgets, s.expenses.monthOnce(ym), s.expenses.monthOnce(ym.minusMonths(1)), LocalDate.now())
        for (line in view.lines) {
            val b = budgets.firstOrNull { it.category == line.category } ?: continue
            val level = Budgets.alertLevel(line, b)
            if (level == 0) continue
            val key = "budgetalert:$ym:${line.category}"
            val sent = s.prefs.get(key)?.toIntOrNull() ?: 0
            if (level > sent) {
                s.prefs.put(key, level.toString())
                Notifier.budget(context, line.category, line.percent, view.daysLeft)
            }
        }
    }

    // ------------------------------------------------------------------ ambient cache, alarms, widgets

    suspend fun refreshAmbient() {
        val s = _session.value ?: return
        val records = s.records.allOnce()
        val profile = records.firstOrNull { it.type.id == "my_profile" }
        val photo = profile?.let { p ->
            s.db.attachments().forRecordOnce(p.id).firstOrNull { it.name == PROFILE_PHOTO }?.let { runCatching { thumbnail(s.files.read(it.fileName)) }.getOrNull() }
        }
        val today = LocalDate.now()
        val dues = s.reminders.duesOnce(today).filter { it.status == DueStatus.OPEN || it.status == DueStatus.OVERDUE }
        val ym = YearMonth.now()
        val month = s.expenses.monthOnce(ym)
        val (spent, _) = s.expenses.totals(month)
        val six = (5 downTo 0).map { k -> s.expenses.totals(s.expenses.monthOnce(ym.minusMonths(k.toLong()))).first.toPaise() }
        val dueMonth = com.zeusvault.core.domain.DueEngine.month(records, s.db.reminders().customOnce(), ym, s.db.reminders().statesOnce())
            .filter { it.status != DueStatus.PAID }.mapNotNull { it.amount }.fold(BigDecimal.ZERO, BigDecimal::add)
        ambient.write(
            AmbientData(
                firstName = profile?.get("first_name") ?: "",
                photo = photo,
                slot = s.slot.id,
                dues = dues.take(12).map {
                    AmbientDue(it.key, it.title, it.brandKey, it.date.toString(), it.amount?.toPaise(), it.leadDays, it.status.name, it.payKind.name, it.cardLast4, it.upiId, it.sourceId, it.source)
                },
                month = ym.toString(),
                spentPaise = spent.toPaise(),
                dueThisMonthPaise = dueMonth.toPaise(),
                sources = s.expenses.bySource(month).map { AmbientSource(it.label, it.brandKey, it.total.toPaise()) },
                lastSixMonths = six,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun thumbnail(jpeg: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return jpeg
        val size = 160
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return jpeg
        val targetH = maxOf(1, size * bmp.height / maxOf(1, bmp.width))
        val scaled = bmp.scale(size, targetH, true)
        if (scaled !== bmp) bmp.recycle()
        return try {
            ByteArrayOutputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it); it.toByteArray() }
        } finally {
            scaled.recycle()
        }
    }

    /** After any change: rebuild the cache, reschedule alarms, update widgets. */
    suspend fun refreshAll() {
        runCatching { refreshAmbient() }
        runCatching { onVaultChanged?.invoke(this) }
    }

    fun refreshAllAsync() { scope.launch { refreshAll() } }

    /** The decoy database file exists from the first run, padded to a size like the real one. */
    fun padDecoyDatabase() {
        val main = context.getDatabasePath(VaultDatabase.fileName(Slot.MAIN.id))
        val decoy = context.getDatabasePath(VaultDatabase.fileName(Slot.DECOY.id))
        if (keys.hasDecoy()) return
        val target = maxOf(main.length(), 64 * 1024L)
        if (decoy.exists() && kotlin.math.abs(decoy.length() - target) < 16 * 1024) return
        decoy.parentFile?.mkdirs()
        decoy.outputStream().use { out ->
            var left = target
            val buf = ByteArray(8192)
            while (left > 0) {
                Crypto.random.nextBytes(buf)
                val n = minOf(left, buf.size.toLong()).toInt()
                out.write(buf, 0, n)
                left -= n
            }
        }
    }

    suspend fun setUpDecoy(decoyPin: String, mainPin: String): Boolean = withContext(Dispatchers.Default) {
        val ok = keys.createDecoy(decoyPin, mainPin)
        if (ok) {
            context.getDatabasePath(VaultDatabase.fileName(Slot.DECOY.id)).delete()
            File(context.filesDir, "att_decoy").deleteRecursively()
        }
        ok
    }

    fun removeDecoy() {
        keys.removeDecoy()
        context.getDatabasePath(VaultDatabase.fileName(Slot.DECOY.id)).delete()
        File(context.filesDir, "att_decoy").deleteRecursively()
        padDecoyDatabase()
    }

    /** Erase the vault: keys, databases, attachments, caches. Cannot be undone. */
    suspend fun wipeEverything() {
        lock()
        keys.wipe()
        Slot.entries.forEach { context.deleteDatabase(VaultDatabase.fileName(it.id)) }
        Slot.entries.forEach { File(context.filesDir, "att_${it.id}").deleteRecursively() }
        clearSharedCache()
        ambient.clear()
        inbox.clear()
        settings.clearAll()
        limiter.recordSuccess()
        runCatching { onVaultChanged?.invoke(this) }
    }

    suspend fun currentSettings() = settings.flow.first()

    companion object {
        const val PROFILE_PHOTO = "profile_photo"
    }
}
