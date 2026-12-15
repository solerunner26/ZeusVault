package com.zeusvault.core.data

import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.FileCrypto
import java.io.File
import java.io.InputStream

/**
 * Attachments and photos: each file AES-256-GCM streaming-encrypted with a random name in
 * app-private storage, never in the gallery.
 */
class FileStore(private val dir: File, vaultKey: ByteArray) {
    private val crypto = FileCrypto(vaultKey)

    init { dir.mkdirs() }

    fun newName(): String = Crypto.randomBytes(16).joinToString("") { "%02x".format(it) } + ".bin"

    fun write(name: String, input: InputStream): Long {
        val f = File(dir, name)
        f.outputStream().use { raw -> crypto.encrypt(raw, name.toByteArray()).use { enc -> input.copyTo(enc) } }
        return f.length()
    }

    fun write(name: String, bytes: ByteArray): Long = write(name, bytes.inputStream())

    fun open(name: String): InputStream = crypto.decrypt(File(dir, name).inputStream(), name.toByteArray())

    fun read(name: String): ByteArray = open(name).use { it.readBytes() }

    fun delete(name: String) { File(dir, name).delete() }

    fun all(): List<File> = dir.listFiles()?.toList() ?: emptyList()

    fun wipe() { dir.deleteRecursively() }
}
