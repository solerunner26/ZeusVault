package com.zeusvault.core.backup

import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.crypto.Unwrapped
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.session.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Backup and restore wired to the live vault. */
object BackupOps {
    /** Needs a fresh unwrap (the field keys travel inside the encrypted backup). */
    suspend fun create(app: AppContainer, u: Unwrapped, secret: ByteArray, method: BackupFormat.Method): ByteArray = withContext(Dispatchers.IO) {
        val s = app.session.value ?: error("Vault is locked")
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
        // Open it with its key and read one row: if this fails, the old vault is untouched.
        val test = androidx.room.Room.databaseBuilder(ctx, VaultDatabase::class.java, tmpName)
            .openHelperFactory(net.zetetic.database.sqlcipher.SupportOpenHelperFactory(("x'" + c.vaultKey.joinToString("") { "%02x".format(it) } + "'").toByteArray()))
            .build()
        try {
            System.loadLibrary("sqlcipher")
            test.records().count()
        } catch (e: Exception) {
            test.close(); ctx.deleteDatabase(tmpName)
            throw BackupFormat.BadBackup("The backup's database could not be opened")
        }
        test.close()
        app.lock()
        val target = ctx.getDatabasePath(VaultDatabase.fileName(Slot.MAIN.id))
        ctx.deleteDatabase(VaultDatabase.fileName(Slot.MAIN.id))
        tmp.copyTo(target, overwrite = true)
        ctx.deleteDatabase(tmpName)
        val att = File(ctx.filesDir, "att_${Slot.MAIN.id}")
        att.deleteRecursively(); att.mkdirs()
        c.attachments.forEach { (name, bytes) -> if (!name.contains('/')) File(att, name).writeBytes(bytes) }
        val words = app.keys.adopt(c.vaultKey, c.fieldWrapKey, c.fieldPub, c.fieldPrivSealed, newPin, app.phrases)
        c.settings?.let { json -> app.settings.update { SettingsBackup.apply(it, json) } }
        Crypto.wipe(c.vaultKey); Crypto.wipe(c.fieldWrapKey)
        words
    }
}
