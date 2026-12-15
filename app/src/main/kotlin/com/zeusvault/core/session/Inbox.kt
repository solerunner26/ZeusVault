package com.zeusvault.core.session

import com.zeusvault.core.crypto.FieldCrypto
import com.zeusvault.core.crypto.b64
import com.zeusvault.core.crypto.unb64
import org.json.JSONObject
import java.io.File

/**
 * Things that happen while the vault is locked (a bank SMS arrives, "Mark paid" is tapped on a
 * notice) are sealed with the vault's inbox public key and applied on the next unlock. Only the
 * parsed fields are kept; the raw SMS text never is.
 */
class Inbox(private val dir: File) {
    private fun file(slot: String) = File(dir, "inbox_$slot.bin")

    @Synchronized
    fun append(slot: String, publicKey: ByteArray, event: JSONObject) {
        dir.mkdirs()
        val ct = FieldCrypto.encrypt(publicKey, event.toString().toByteArray(), "inbox".toByteArray())
        file(slot).appendText(ct.b64() + "\n")
    }

    /** Decrypts and removes every pending event. */
    @Synchronized
    fun drain(slot: String, privateKey: ByteArray): List<JSONObject> {
        val f = file(slot)
        if (!f.exists()) return emptyList()
        val out = f.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
            runCatching { JSONObject(String(FieldCrypto.decrypt(privateKey, line.unb64(), "inbox".toByteArray()))) }.getOrNull()
        }
        f.delete()
        return out
    }

    fun pending(slot: String): Int = file(slot).takeIf { it.exists() }?.readLines()?.count { it.isNotBlank() } ?: 0

    fun clear() { dir.listFiles { f -> f.name.startsWith("inbox_") }?.forEach { it.delete() } }
}
