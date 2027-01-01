package com.zeusvault.core.data

import com.zeusvault.core.brand.Brands
import com.zeusvault.core.crypto.FieldCrypto
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.domain.subtitleFor
import com.zeusvault.core.domain.titleFor
import com.zeusvault.core.schema.CardNetworks
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.FieldType
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.Registry
import com.zeusvault.core.schema.Validators
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class RecordDraft(
    val id: Long? = null,
    val typeId: String,
    val fields: Map<String, String>,
    /** New secret values; null removes a secret, an absent key keeps the stored one. */
    val secrets: Map<String, String?> = emptyMap(),
    val belongsTo: String? = null,
    val docLocation: String? = null,
    val lastChecked: String? = null,
    val nextReview: String? = null,
    val notes: String? = null,
    val tags: String = "",
    val refCode: String? = null,
)

data class DeletedRecord(val record: RecordEntity, val secrets: List<SecretEntity>, val attachments: List<AttachmentEntity>)

data class SearchHit(val ref: String, val kind: String, val category: String, val title: String, val snippet: String)

class RecordsRepo(
    private val db: VaultDatabase,
    private val fieldPublic: ByteArray,
    private val clock: () -> Long = System::currentTimeMillis,
    private val storeFullCardNumbers: () -> Boolean = { false },
) {
    private val dao = db.records()

    fun all(): Flow<List<VaultRecord>> = dao.all().map { l -> l.mapNotNull(VaultRecord::from) }
    suspend fun allOnce(): List<VaultRecord> = dao.allOnce().mapNotNull(VaultRecord::from)
    fun byCategory(c: Category): Flow<List<VaultRecord>> = dao.byCategory(c.name).map { l -> l.mapNotNull(VaultRecord::from) }
    fun byType(typeId: String): Flow<List<VaultRecord>> = dao.byType(typeId).map { l -> l.mapNotNull(VaultRecord::from) }
    fun observe(id: Long): Flow<VaultRecord?> = dao.observe(id).map { it?.let(VaultRecord::from) }
    suspend fun get(id: Long): VaultRecord? = dao.get(id)?.let(VaultRecord::from)
    fun counts(): Flow<Map<Category, Int>> = dao.countsByCategory().map { l -> l.mapNotNull { c -> runCatching { Category.valueOf(c.category) to c.n }.getOrNull() }.toMap() }

    /** Every person-like record, for person pickers and for showing linked names. */
    fun people(): Flow<Map<String, String>> = all().map(::peopleOf)
    fun peopleOf(records: List<VaultRecord>): Map<String, String> {
        val order = listOf("my_profile", "family_member", "important_contact", "key_person", "professional_service")
        return records.filter { it.type.id in People.personTypes }
            .sortedWith(compareBy({ order.indexOf(it.type.id) }, { People.nameOf(it).lowercase() }))
            .associate { People.link(it.id) to People.nameOf(it) }
    }

    fun secretKeys(): Flow<Map<Long, Set<String>>> = db.secrets().keys().map { l -> l.groupBy { it.recordId }.mapValues { e -> e.value.map { it.fieldKey }.toSet() } }

    fun withSecrets(): Flow<Pair<List<VaultRecord>, Map<Long, Set<String>>>> = all().combine(secretKeys()) { a, b -> a to b }

    suspend fun nextRefCode(typeId: String): String {
        val type = Registry.type(typeId)
        val prefix = "${type.code} "
        val maxExisting = dao.allOnce()
            .filter { Registry.find(it.typeId)?.code == type.code }
            .mapNotNull { it.refCode?.removePrefix(prefix)?.trim()?.toIntOrNull() }
            .maxOrNull() ?: 0
        return "${type.code} ${"%02d".format(maxExisting + 1)}"
    }

    /** Fills in what the plan derives automatically: card last 4 and network, PPF maturity, ELSS lock-in. */
    fun derive(typeId: String, input: Map<String, String>, secrets: Map<String, String?>, people: Map<String, String>, records: List<VaultRecord>): Pair<Map<String, String>, Map<String, String?>> {
        val type = Registry.type(typeId)
        val f = input.toMutableMap()
        val s = secrets.toMutableMap()
        type.fields.forEach { fd ->
            val v = f[fd.key] ?: return@forEach
            if (fd.check != null && v.isNotBlank() && Validators.validate(fd.check, v) == null) f[fd.key] = Validators.normalise(fd.check, v)
        }
        if (typeId == "credit_card" || typeId == "debit_card") {
            s["number"]?.let { num ->
                val digits = num.filter { it.isDigit() }
                if (digits.length >= 4) f["last4"] = digits.takeLast(4)
                if (f["network"].isNullOrBlank()) CardNetworks.detect(digits)?.let { f["network"] = it.label }
                // Default: only the last 4 digits are kept unless the user chose to store the full number.
                if (!storeFullCardNumbers()) s.remove("number")
            }
        }
        if (typeId == "ppf" && f["maturity"].isNullOrBlank()) Fmt.date(f["start"])?.let { f["maturity"] = it.plusYears(15).toString() }
        if (typeId == "mutual_fund" && f["fund_type"] == "ELSS" && f["lock_in"].isNullOrBlank()) f["lock_in"] = "3 years per SIP"
        if (typeId == "upi_id") {
            val acct = People.id(f["account"] ?: "")?.let { id -> records.firstOrNull { it.id == id } }
            if (acct != null) f["account_label"] = acct.title + (acct["account_no"]?.let { " ${it.takeLast(4)}" } ?: "")
        }
        return f to s
    }

    suspend fun save(d: RecordDraft): Long {
        val type = Registry.type(d.typeId)
        val records = allOnce()
        val people = peopleOf(records)
        val (fields, secrets) = derive(d.typeId, d.fields, d.secrets, people, records)
        val now = clock()
        val title = type.titleFor(fields, people)
        val subtitle = type.subtitleFor(fields, people)
        val old = d.id?.let { dao.get(it) }
        val secretChanged = secrets.isNotEmpty()
        val entity = RecordEntity(
            id = d.id ?: 0, typeId = d.typeId, category = type.category.name,
            refCode = d.refCode?.takeIf { it.isNotBlank() } ?: old?.refCode ?: nextRefCode(d.typeId),
            title = title, subtitle = subtitle, fieldsJson = VaultRecord.encodeFields(fields),
            belongsTo = d.belongsTo, docLocation = d.docLocation, lastChecked = d.lastChecked, nextReview = d.nextReview,
            notes = d.notes, tags = d.tags, pinned = old?.pinned ?: false,
            createdAt = old?.createdAt ?: now, updatedAt = now,
            secretChangedAt = if (secretChanged) now else old?.secretChangedAt,
        )
        val id = if (old == null) dao.insert(entity) else { dao.update(entity); entity.id }
        for ((k, v) in secrets) {
            if (v.isNullOrEmpty()) db.secrets().remove(id, k)
            else db.secrets().put(SecretEntity(id, k, FieldCrypto.encrypt(fieldPublic, v.toByteArray(), "$id:$k".toByteArray()), now))
        }
        index(id, type.category.name, title, fields, d, people)
        val summary = if (old == null) "Added" else {
            val before = VaultRecord.decodeFields(old.fieldsJson)
            val changed = type.fields.filter { !it.secret && (before[it.key] ?: "") != (fields[it.key] ?: "") }.map { it.label }
            val secretLabels = secrets.keys.mapNotNull { type.field(it)?.label }
            (changed + secretLabels.map { "$it changed" }).joinToString(", ").ifEmpty { "Details updated" }
        }
        db.changeLog().insert(ChangeLogEntity(time = now, recordId = id, recordTitle = title, action = if (old == null) "CREATED" else "UPDATED", summary = summary))
        // Linked UPI IDs show their account's name; refresh them when the account changes.
        if (d.typeId == "bank_account" && old != null) refreshDependents()
        return id
    }

    private suspend fun refreshDependents() {
        val records = allOnce()
        val people = peopleOf(records)
        records.filter { it.type.id == "upi_id" }.forEach { r ->
            val (f, _) = derive(r.type.id, r.fields, emptyMap(), people, records)
            dao.get(r.id)?.let { e ->
                val newTitle = r.type.titleFor(f, people)
                dao.update(e.copy(fieldsJson = VaultRecord.encodeFields(f), title = newTitle, subtitle = r.type.subtitleFor(f, people)))
                index(e.id, e.category, newTitle, f, RecordDraft(e.id, e.typeId, f, notes = e.notes, docLocation = e.docLocation, tags = e.tags, refCode = e.refCode), people)
            }
        }
    }

    private suspend fun index(id: Long, category: String, title: String, fields: Map<String, String>, d: RecordDraft, people: Map<String, String>) {
        val type = Registry.type(d.typeId)
        val body = buildList {
            type.fields.filter { !it.secret }.forEach { f ->
                fields[f.key]?.takeIf { it.isNotBlank() }?.let { v ->
                    add(
                        when (f.type) {
                            FieldType.PERSON, FieldType.PEOPLE, FieldType.LINK -> People.display(v, people)
                            else -> v
                        },
                    )
                }
            }
            add(type.title); add(type.section)
            Brands.match(type.brandKey?.let { fields[it] })?.let { add(it.name); addAll(it.aliases) }
            listOfNotNull(d.notes, d.docLocation, d.tags, d.refCode).forEach(::add)
            // Words read from this record's scans (card numbers and short digit groups are already removed).
            if (id > 0) db.attachments().forRecordOnce(id).mapNotNull { it.ocrText }.forEach(::add)
        }.joinToString(" ")
        db.search().remove("r:$id")
        db.search().insert(SearchEntity("r:$id", "record", category, title, body))
    }

    /** Index one record again, after its scans changed. */
    suspend fun reindex(id: Long) {
        val r = get(id) ?: return
        val people = peopleOf(allOnce())
        index(r.id, r.type.category.name, r.title, r.fields, RecordDraft(r.id, r.type.id, r.fields, notes = r.notes, docLocation = r.docLocation, tags = r.tags.joinToString(","), refCode = r.refCode), people)
    }

    suspend fun reindexAll() {
        db.search().clear()
        val records = allOnce()
        val people = peopleOf(records)
        records.forEach { r ->
            index(r.id, r.type.category.name, r.title, r.fields, RecordDraft(r.id, r.type.id, r.fields, notes = r.notes, docLocation = r.docLocation, tags = r.tags.joinToString(","), refCode = r.refCode), people)
        }
        db.expenses().allOnce().forEach { indexExpense(db, it) }
    }

    suspend fun delete(id: Long): DeletedRecord? {
        val r = dao.get(id) ?: return null
        val snap = DeletedRecord(r, db.secrets().forRecord(id), db.attachments().forRecordOnce(id))
        db.secrets().removeAll(id)
        snap.attachments.forEach { db.attachments().delete(it) }
        dao.delete(id)
        db.search().remove("r:$id")
        db.changeLog().insert(ChangeLogEntity(time = clock(), recordId = id, recordTitle = r.title, action = "DELETED", summary = "Deleted"))
        return snap
    }

    /** Delete can be undone for 10 seconds. */
    suspend fun restore(s: DeletedRecord) {
        val id = dao.insert(s.record)
        s.secrets.forEach { db.secrets().put(it.copy(recordId = id)) }
        s.attachments.forEach { db.attachments().insert(it.copy(recordId = id)) }
        val type = Registry.type(s.record.typeId)
        val people = peopleOf(allOnce())
        val decoded = VaultRecord.decodeFields(s.record.fieldsJson)
        index(id, s.record.category, s.record.title, decoded, RecordDraft(id, type.id, decoded, docLocation = s.record.docLocation, notes = s.record.notes, tags = s.record.tags, refCode = s.record.refCode), people)
        db.changeLog().insert(ChangeLogEntity(time = clock(), recordId = id, recordTitle = s.record.title, action = "RESTORED", summary = "Delete undone"))
    }

    suspend fun markChecked(id: Long, date: LocalDate = LocalDate.now()) {
        dao.get(id)?.let {
            dao.update(it.copy(lastChecked = date.toString(), updatedAt = clock()))
            db.changeLog().insert(ChangeLogEntity(time = clock(), recordId = id, recordTitle = it.title, action = "CHECKED", summary = "Marked checked"))
        }
    }

    suspend fun setField(id: Long, key: String, value: String) {
        val e = dao.get(id) ?: return
        val f = VaultRecord.decodeFields(e.fieldsJson).toMutableMap().apply { put(key, value) }
        val type = Registry.type(e.typeId)
        val people = peopleOf(allOnce())
        val newTitle = type.titleFor(f, people)
        val newSubtitle = type.subtitleFor(f, people)
        dao.update(e.copy(fieldsJson = VaultRecord.encodeFields(f), title = newTitle, subtitle = newSubtitle, updatedAt = clock()))
        index(id, e.category, newTitle, f, RecordDraft(id, e.typeId, f, docLocation = e.docLocation, notes = e.notes, tags = e.tags, refCode = e.refCode), people)
        db.changeLog().insert(ChangeLogEntity(time = clock(), recordId = id, recordTitle = newTitle, action = "UPDATED", summary = "${type.field(key)?.label ?: key} updated"))
        if (e.typeId == "bank_account") refreshDependents()
    }

    suspend fun togglePin(id: Long) { dao.get(id)?.let { dao.update(it.copy(pinned = !it.pinned)) } }

    suspend fun secretCipher(id: Long, key: String): ByteArray? = db.secrets().get(id, key)?.cipher

    /** Needs the field private key, which only exists for a moment after a fresh fingerprint or PIN. */
    fun decryptSecret(id: Long, key: String, cipher: ByteArray, fieldPrivate: ByteArray): String =
        String(FieldCrypto.decrypt(fieldPrivate, cipher, "$id:$key".toByteArray()))

    /**
     * Words, prefixes and, when nothing matches exactly, close spellings ("adhar" finds Aadhaar).
     * [picks] (ref → times opened for searches like this) moves the results people open to the top.
     */
    suspend fun search(query: String, picks: Map<String, Int> = emptyMap()): List<SearchHit> {
        val tokens = query.lowercase().split(Regex("[^\\p{L}\\p{N}@.]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        val q = tokens.joinToString(" ") { "\"${it.replace("\"", "")}\"*" }
        var rows = runCatching { db.search().match(q) }.getOrDefault(emptyList())
        if (rows.isEmpty()) rows = db.search().all().filter { com.zeusvault.core.smart.Smart.fuzzyMatch(tokens.joinToString(" "), it.title + " " + it.body) }
        return rows.sortedByDescending { picks[it.ref] ?: 0 }.map { s ->
            val idx = s.body.lowercase().indexOf(tokens.first())
            val snippet = if (idx < 0) "" else s.body.substring(maxOf(0, idx - 20), minOf(s.body.length, idx + 40))
            SearchHit(s.ref, s.kind, s.category, s.title, snippet)
        }
    }

    companion object {
        suspend fun indexExpense(db: VaultDatabase, e: ExpenseEntity) {
            db.search().remove("e:${e.id}")
            val bank = Brands.byKey(e.bankKey)
            db.search().insert(SearchEntity("e:${e.id}", "expense", "EXPENSES", e.payee, listOfNotNull(e.payee, e.category, e.method, bank?.name, bank?.short, e.note, e.last4).joinToString(" ")))
        }
    }
}
