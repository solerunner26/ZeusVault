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

    /** Decrypts every pending event. Keep the file until [consume] succeeds so crashes do not lose events. */
    @Synchronized
    fun peek(slot: String, privateKey: ByteArray): List<Pair<String, JSONObject>> {
        val f = file(slot)
        if (!f.exists()) return emptyList()
        return f.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
            runCatching { line to JSONObject(String(FieldCrypto.decrypt(privateKey, line.unb64(), "inbox".toByteArray()))) }.getOrNull()
        }
    }

    /** Removes only the raw lines that were successfully committed. */
    @Synchronized
    fun consume(slot: String, lines: Set<String>) {
        if (lines.isEmpty()) return
        val f = file(slot)
        if (!f.exists()) return
        val remaining = f.readLines().filter { it.isNotBlank() && it !in lines }
        if (remaining.isEmpty()) {
            f.delete()
        } else {
            val tmp = File(dir, "inbox_$slot.tmp")
            tmp.writeText(remaining.joinToString("\n", postfix = "\n"))
            if (!tmp.renameTo(f)) {
                f.writeText(remaining.joinToString("\n", postfix = "\n"))
                tmp.delete()
            }
        }
    }

    /** Decrypts and removes every pending event. */
    @Synchronized
    fun drain(slot: String, privateKey: ByteArray): List<JSONObject> {
        val entries = peek(slot, privateKey)
        file(slot).delete()
        return entries.map { it.second }
    }

    fun pending(slot: String): Int = file(slot).takeIf { it.exists() }?.readLines()?.count { it.isNotBlank() } ?: 0

    fun clear() { dir.listFiles { f -> f.name.startsWith("inbox_") }?.forEach { it.delete() } }
}
