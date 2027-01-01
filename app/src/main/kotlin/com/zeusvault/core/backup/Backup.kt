package com.zeusvault.core.backup

import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.KdfParams
import com.zeusvault.core.crypto.b64
import com.zeusvault.core.crypto.unb64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup file (.uvault): the whole vault encrypted with a key from the recovery phrase or a separate
 * backup password (Argon2id), with an integrity tag (AES-256-GCM). Restoring needs that secret.
 *
 * Layout: "UVAULT1\n" | u32 header length | header JSON | sealed payload (nonce, ciphertext, tag).
 * The header is authenticated as associated data, so it cannot be swapped either.
 */
object BackupFormat {
    private const val MAGIC = "UVAULT1\n"
    private const val MAX_HEADER_BYTES = 10_000
    private const val MAX_ENTRY_BYTES = 64 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024

    private fun readZipEntryBounded(zip: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw BadBackup("Backup file is unexpectedly large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    class Contents(
        val vaultKey: ByteArray,
        val fieldWrapKey: ByteArray,
        val fieldPub: String,
        val fieldPrivSealed: String,
        val database: ByteArray,
        val attachments: Map<String, ByteArray>,
        val createdAt: Long,
        val records: Int,
        /** Device settings as JSON (see SettingsBackup); null in backups made before 1.2. */
        val settings: String? = null,
    )

    enum class Method { PHRASE, PASSWORD }

    class BadBackup(msg: String) : Exception(msg)

    fun write(c: Contents, secret: ByteArray, method: Method, kdf: KdfParams = KdfParams.PRODUCTION): ByteArray {
        val salt = Crypto.randomBytes(16)
        val header = JSONObject()
            .put("v", 1).put("method", method.name).put("salt", salt.b64())
            .put("m", kdf.memoryKiB).put("t", kdf.iterations).put("p", kdf.parallelism)
            .put("created", c.createdAt).put("records", c.records)
            .put("files", c.attachments.size).put("settings", c.settings != null)
            .toString().toByteArray()
        val payload = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zip ->
                zip.putNextEntry(ZipEntry("keys.json"))
                zip.write(JSONObject().put("vaultKey", c.vaultKey.b64()).put("fieldWrap", c.fieldWrapKey.b64()).put("fieldPub", c.fieldPub).put("fieldPriv", c.fieldPrivSealed).toString().toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("vault.db"))
                zip.write(c.database)
                zip.closeEntry()
                c.settings?.let { zip.putNextEntry(ZipEntry("settings.json")); zip.write(it.toByteArray()); zip.closeEntry() }
                c.attachments.forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry("files/$name"))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
            bos.toByteArray()
        }
        val key = Crypto.argon2id(secret, salt, kdf)
        val sealed = Crypto.seal(key, payload, header)
        Crypto.wipe(key)
        return ByteArrayOutputStream().use { out ->
            DataOutputStream(out).use { d ->
                d.write(MAGIC.toByteArray())
                d.writeInt(header.size)
                d.write(header)
                d.write(sealed)
            }
            out.toByteArray()
        }
    }

    fun header(file: ByteArray): JSONObject {
        val d = DataInputStream(ByteArrayInputStream(file))
        val magic = ByteArray(MAGIC.length).also { d.readFully(it) }
        if (String(magic) != MAGIC) throw BadBackup("This is not a Zeus Vault backup")
        val len = d.readInt()
        if (len !in 1..10_000) throw BadBackup("Backup header is damaged")
        return JSONObject(String(ByteArray(len).also { d.readFully(it) }))
    }

    /** Checks the integrity tag before anything is replaced; throws [BadBackup] on a wrong secret or damage. */
    fun read(file: ByteArray, secret: ByteArray): Contents {
        val d = DataInputStream(ByteArrayInputStream(file))
        val magic = ByteArray(MAGIC.length)
        try {
            d.readFully(magic)
        } catch (_: Exception) {
            throw BadBackup("This is not a Zeus Vault backup")
        }
        if (String(magic) != MAGIC) throw BadBackup("This is not a Zeus Vault backup")
        val len = try { d.readInt() } catch (_: Exception) { throw BadBackup("Backup header is damaged") }
        if (len !in 1..MAX_HEADER_BYTES || len > file.size - MAGIC.length - 4) throw BadBackup("Backup header is damaged")
        val headerBytes = ByteArray(len).also { d.readFully(it) }
        val h = runCatching { JSONObject(String(headerBytes)) }.getOrElse { throw BadBackup("Backup header is damaged") }
        if (h.optInt("v", -1) != 1) throw BadBackup("Unsupported backup version")
        val mem = h.optInt("m", -1)
        val iter = h.optInt("t", -1)
        val par = h.optInt("p", -1)
        if (mem !in 1024..262_144 || iter !in 1..20 || par !in 1..8) throw BadBackup("Backup encryption settings are invalid")
        val salt = runCatching { h.getString("salt").unb64() }.getOrNull()?.takeIf { it.size in 8..64 }
            ?: throw BadBackup("Backup salt is damaged")
        val sealed = d.readBytes()
        val kdf = KdfParams(mem, iter, par)
        val key = Crypto.argon2id(secret, salt, kdf)
        val payload = try {
            Crypto.openOrNull(key, sealed, headerBytes) ?: throw BadBackup("Wrong phrase or password, or the file was changed")
        } finally {
            Crypto.wipe(key)
        }
        var keys: JSONObject? = null
        var db: ByteArray? = null
        var settings: String? = null
        val files = mutableMapOf<String, ByteArray>()
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(payload)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                val bytes = readZipEntryBounded(zip, MAX_ENTRY_BYTES)
                totalBytes += bytes.size
                if (totalBytes > MAX_TOTAL_BYTES) throw BadBackup("Backup file is unexpectedly large")
                when {
                    name == "keys.json" -> keys = runCatching { JSONObject(String(bytes)) }.getOrElse { throw BadBackup("Backup keys are damaged") }
                    name == "vault.db" -> db = bytes
                    name == "settings.json" -> settings = String(bytes)
                    name.startsWith("files/") -> {
                        val rel = name.removePrefix("files/")
                        if (rel.isNotEmpty() && !rel.contains('/') && !rel.contains("\\") && !rel.contains("..")) {
                            files[rel] = bytes
                        }
                    }
                }
            }
        }
        val k = keys ?: throw BadBackup("Backup has no keys")
        return Contents(
            k.getString("vaultKey").unb64(), k.getString("fieldWrap").unb64(), k.getString("fieldPub"), k.getString("fieldPriv"),
            db ?: throw BadBackup("Backup has no database"), files, h.optLong("created"), h.optInt("records"), settings,
        )
    }

    fun collectFiles(dir: File): Map<String, ByteArray> = dir.listFiles()?.filter { it.isFile }?.associate { it.name to it.readBytes() } ?: emptyMap()
}
