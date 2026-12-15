package com.zeusvault.core.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Argon2id settings: 64 MB memory, 3 passes in production. Tests pass lighter values. */
data class KdfParams(val memoryKiB: Int = 65_536, val iterations: Int = 3, val parallelism: Int = 1) {
    companion object {
        val PRODUCTION = KdfParams()
        val TEST = KdfParams(memoryKiB = 1024, iterations = 1, parallelism = 1)
    }
}

object Crypto {
    val random = SecureRandom()

    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    fun argon2id(secret: ByteArray, salt: ByteArray, params: KdfParams, outLen: Int = 32): ByteArray {
        val p = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withMemoryAsKB(params.memoryKiB)
            .withIterations(params.iterations)
            .withParallelism(params.parallelism)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(p)
        val out = ByteArray(outLen)
        gen.generateBytes(secret, out)
        return out
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** HKDF-expand style sub-key for a named purpose ("db", "files", "inbox"…). */
    fun subKey(master: ByteArray, purpose: String): ByteArray = hmacSha256(master, "zeusvault:$purpose".toByteArray())

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    /** AES-256-GCM; output is nonce(12) || ciphertext || tag(16). */
    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        val nonce = randomBytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad)
        return nonce + c.doFinal(plaintext)
    }

    /** Throws if the key is wrong or the data was changed. */
    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        require(sealed.size > 28) { "Sealed data too short" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        c.updateAAD(aad)
        return c.doFinal(sealed, 12, sealed.size - 12)
    }

    fun openOrNull(key: ByteArray, sealed: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray? =
        try { open(key, sealed, aad) } catch (_: Exception) { null }

    fun wipe(b: ByteArray?) { b?.fill(0) }

    fun constantTimeEquals(a: ByteArray, b: ByteArray) = MessageDigest.isEqual(a, b)
}

fun ByteArray.b64(): String = java.util.Base64.getEncoder().encodeToString(this)
fun String.unb64(): ByteArray = java.util.Base64.getDecoder().decode(this)
