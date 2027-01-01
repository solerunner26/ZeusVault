package com.zeusvault.core.crypto

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import androidx.biometric.BiometricManager
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Everything that must live in Android's hardware keystore. Kept behind an interface so the
 * key logic is unit-tested on the JVM with [SoftwareHardwareKeys].
 */
sealed class BioCipherResult {
    data class Ready(val cipher: Cipher) : BioCipherResult()
    data object Invalidated : BioCipherResult()
    data object Unavailable : BioCipherResult()
}

interface HardwareKeys {
    /** Mixes a non-exportable Keystore secret into a PIN-derived key, so guessing must go through the app. */
    fun pepper(slot: String, input: ByteArray): ByteArray

    fun hasStrongBiometric(): Boolean

    /** Cipher to wrap with a biometric-bound key; must be authorised by BiometricPrompt before use. */
    fun bioEncryptCipher(alias: String): Cipher

    /** Cipher to unwrap; null when the key was invalidated (new fingerprint enrolled). */
    fun bioDecryptCipher(alias: String, iv: ByteArray): Cipher?

    /** Distinguishes permanent invalidation from transient keystore failures. */
    fun bioDecryptResult(alias: String, iv: ByteArray): BioCipherResult =
        bioDecryptCipher(alias, iv)?.let { BioCipherResult.Ready(it) } ?: BioCipherResult.Invalidated

    fun deleteKey(alias: String)

    /** AES-GCM key that needs no unlock: for the small widget and reminder cache only. */
    fun ambientSeal(plain: ByteArray): ByteArray
    fun ambientOpen(sealed: ByteArray): ByteArray?
}

class AndroidHardwareKeys(private val context: Context) : HardwareKeys {
    private val ks: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    private fun strongBoxAvailable() =
        context.packageManager.hasSystemFeature("android.hardware.strongbox_keystore")

    private fun generate(alias: String, spec: (Boolean) -> KeyGenParameterSpec, algorithm: String): SecretKey {
        val gen = KeyGenerator.getInstance(algorithm, "AndroidKeyStore")
        if (strongBoxAvailable()) {
            try {
                gen.init(spec(true))
                return gen.generateKey()
            } catch (_: StrongBoxUnavailableException) {
                // fall through to TEE
            } catch (_: java.security.ProviderException) {
            }
        }
        gen.init(spec(false))
        return gen.generateKey()
    }

    private fun hmacKey(slot: String): SecretKey {
        val alias = "zv_pepper_$slot"
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return generate(alias, { sb ->
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .apply { if (sb) setIsStrongBoxBacked(true) }
                .build()
        }, KeyProperties.KEY_ALGORITHM_HMAC_SHA256)
    }

    override fun pepper(slot: String, input: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(hmacKey(slot))
        return mac.doFinal(input)
    }

    override fun hasStrongBiometric(): Boolean =
        BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private fun bioKey(alias: String, create: Boolean): SecretKey? {
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return generate(alias, { sb ->
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .apply {
                    if (Build.VERSION.SDK_INT >= 30) setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    if (sb) setIsStrongBoxBacked(true)
                }
                .build()
        }, KeyProperties.KEY_ALGORITHM_AES)
    }

    override fun bioEncryptCipher(alias: String): Cipher {
        deleteKey(alias)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, bioKey(alias, create = true))
        return c
    }

    override fun bioDecryptCipher(alias: String, iv: ByteArray): Cipher? =
        (bioDecryptResult(alias, iv) as? BioCipherResult.Ready)?.cipher

    override fun bioDecryptResult(alias: String, iv: ByteArray): BioCipherResult = try {
        val key = bioKey(alias, create = false) ?: return BioCipherResult.Invalidated
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        BioCipherResult.Ready(c)
    } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
        deleteKey(alias)
        BioCipherResult.Invalidated
    } catch (_: Exception) {
        BioCipherResult.Unavailable
    }

    override fun deleteKey(alias: String) {
        if (ks.containsAlias(alias)) ks.deleteEntry(alias)
    }

    private fun ambientKey(): SecretKey {
        val alias = "zv_ambient"
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return generate(alias, { _ ->
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        }, KeyProperties.KEY_ALGORITHM_AES)
    }

    override fun ambientSeal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, ambientKey())
        return c.iv + c.doFinal(plain)
    }

    override fun ambientOpen(sealed: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, ambientKey(), GCMParameterSpec(128, sealed, 0, 12))
        c.doFinal(sealed, 12, sealed.size - 12)
    } catch (_: Exception) {
        null
    }
}

/** JVM stand-in used by unit tests (and only by them): same contract, keys held in memory. */
class SoftwareHardwareKeys(private val bio: Boolean = true) : HardwareKeys {
    private val pepperKeys = HashMap<String, ByteArray>()
    private val bioKeys = HashMap<String, ByteArray>()
    private val ambient = Crypto.randomBytes(32)

    override fun pepper(slot: String, input: ByteArray) = Crypto.hmacSha256(pepperKeys.getOrPut(slot) { Crypto.randomBytes(32) }, input)
    override fun hasStrongBiometric() = bio
    override fun bioEncryptCipher(alias: String): Cipher {
        val k = Crypto.randomBytes(32).also { bioKeys[alias] = it }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(k, "AES")) }
    }
    override fun bioDecryptCipher(alias: String, iv: ByteArray): Cipher? {
        val k = bioKeys[alias] ?: return null
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv)) }
    }
    override fun deleteKey(alias: String) {
        bioKeys.remove(alias)
        if (alias.startsWith("zv_pepper_")) pepperKeys.remove(alias.removePrefix("zv_pepper_"))
    }
    /** Simulates a new fingerprint being enrolled. */
    fun invalidateBiometrics() = bioKeys.clear()
    override fun ambientSeal(plain: ByteArray) = Crypto.seal(ambient, plain)
    override fun ambientOpen(sealed: ByteArray) = Crypto.openOrNull(ambient, sealed)
}
