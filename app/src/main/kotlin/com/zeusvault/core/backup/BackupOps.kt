package com.zeusvault.core.backup

import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.crypto.Unwrapped
import com.zeusvault.core.crypto.unb64
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.session.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Backup and restore wired to the live vault. */
object BackupOps {
    // Move each original aside on the same filesystem. Never overwrite a prior recovery copy.
    internal inline fun <T> replacing(live: File, old: File, install: () -> T): T {
        check(!old.exists()) { "A previous restore needs recovery" }
        val existed = live.exists()
        check(!existed || live.renameTo(old)) { "Could not save the original vault files" }
        val result = try {
            install()
        } catch (failure: Throwable) {
            if (!live.deleteRecursively() || (existed && !old.renameTo(live))) {
                throw IllegalStateException("Could not undo the restore", failure)
            }
            throw failure
        }
        if (existed) old.deleteRecursively()
        return result
    }

    /** Needs a fresh unwrap (the field keys travel inside the encrypted backup). */
    suspend fun create(app: AppContainer, u: Unwrapped, secret: ByteArray, method: BackupFormat.Method): ByteArray = withContext(Dispatchers.IO) {
        val s = app.session.value ?: error("Vault is locked")
        require(s.slot == Slot.MAIN && u.slot == Slot.MAIN) { "Backups can only be created for the main vault" }
        s.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val dbFile = app.context.getDatabasePath(VaultDatabase.fileName(s.slot.id))
        val (pub, priv) = app.keys.fieldKeysForBackup(s.slot)
        val contents = BackupFormat.Contents(
            vaultKey = u.vaultKey, fieldWrapKey = u.fieldWrapKey, fieldPub = pub, fieldPrivSealed = priv,
            database = dbFile.readBytes(),
            attachments = BackupFormat.collectFiles(File(app.context.filesDir, "att_${s.slot.id}")),
            createdAt = System.currentTimeMillis(), records = s.db.records().count(),
            settings = SettingsBackup.toJson(app.settings.current()),
        )
        BackupFormat.write(contents, secret, method)
    }

    /**
     * Checks the tag before replacing anything, test-opens the restored database, and only then
     * swaps it in. Returns the new recovery phrase.
     */
    suspend fun restore(app: AppContainer, file: ByteArray, secret: ByteArray, newPin: String): List<String> = withContext(Dispatchers.IO) {
        val c = BackupFormat.read(file, secret)
        val ctx = app.context
        val tmpName = "vault_restore.db"
        val tmp = ctx.getDatabasePath(tmpName)
        tmp.parentFile?.mkdirs()
        tmp.writeBytes(c.database)
        // Verify the field key pair matches before touching anything on disk.
        val fieldPrivBytes = try {
            Crypto.openOrNull(c.fieldWrapKey, c.fieldPrivSealed.unb64())
        } catch (_: Exception) { null }
            ?: run {
                ctx.deleteDatabase(tmpName)
                Crypto.wipe(c.vaultKey); Crypto.wipe(c.fieldWrapKey)
                throw BackupFormat.BadBackup("The backup's encryption keys are damaged")
            }
        Crypto.wipe(fieldPrivBytes)
        // Open it with its key, verify integrity and read one row: if this fails, the old vault is untouched.
        val rawKey = ("x'" + c.vaultKey.joinToString("") { "%02x".format(it) } + "'").toByteArray()
        val test = androidx.room.Room.databaseBuilder(ctx, VaultDatabase::class.java, tmpName)
            .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(rawKey))
            .build()
        try {
            System.loadLibrary("sqlcipher")
            test.openHelper.readableDatabase.query("PRAGMA integrity_check").use { cur ->
                val ok = cur.moveToFirst() && cur.getString(0).equals("ok", ignoreCase = true)
                if (!ok) error("Integrity check failed")
            }
            test.records().count()
        } catch (_: Exception) {
            test.close(); ctx.deleteDatabase(tmpName)
            Crypto.wipe(rawKey)
            Crypto.wipe(c.vaultKey); Crypto.wipe(c.fieldWrapKey)
            throw BackupFormat.BadBackup("The backup's database could not be opened")
        }
        test.close()
        Crypto.wipe(rawKey)
        // Stage new attachments first, then swap atomically with rollback if any step fails.
        val att = File(ctx.filesDir, "att_${Slot.MAIN.id}")
        val attNew = File(ctx.filesDir, "att_${Slot.MAIN.id}.restore_new")
        val attOld = File(ctx.filesDir, "att_${Slot.MAIN.id}.restore_old")
        val target = ctx.getDatabasePath(VaultDatabase.fileName(Slot.MAIN.id))
        val targetBak = File(target.parentFile, target.name + ".restore_bak")
        val mainKeys = File(File(ctx.noBackupFilesDir, "keys"), "main.keys")
        val mainKeysBak = File(mainKeys.parentFile, "main.keys.restore_bak")
        try {
            check(attNew.deleteRecursively() && attNew.mkdirs()) { "Could not stage attachments" }
            c.attachments.forEach { (name, bytes) ->
                if (name.isNotEmpty() && !name.contains('/') && !name.contains("\\") && !name.contains("..")) {
                    File(attNew, name).writeBytes(bytes)
                }
            }
            app.lock()
            replacing(target, targetBak) {
                ctx.deleteDatabase(VaultDatabase.fileName(Slot.MAIN.id))
                check(tmp.renameTo(target)) { "Could not install the restored database" }
                replacing(att, attOld) {
                    check(attNew.renameTo(att)) { "Could not install the restored attachments" }
                    replacing(mainKeys, mainKeysBak) {
                        val words = app.keys.adopt(c.vaultKey, c.fieldWrapKey, c.fieldPub, c.fieldPrivSealed, newPin, app.phrases)
                        c.settings?.let { json -> app.settings.update { SettingsBackup.apply(it, json) } }
                        app.ambient.clear()
                        words
                    }
                }
            }
        } finally {
            attNew.deleteRecursively()
            ctx.deleteDatabase(tmpName)
            Crypto.wipe(c.vaultKey); Crypto.wipe(c.fieldWrapKey)
        }
    }
}
