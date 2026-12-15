package com.zeusvault.core.crypto

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import java.io.InputStream
import java.io.OutputStream

/**
 * Secret fields get a second layer on top of the database: hybrid encryption, so new secrets can be
 * saved in an unlocked session while reading one back needs the private key, which is unwrapped only
 * for a moment after a fresh fingerprint or PIN.
 */
object FieldCrypto {
    init { HybridConfig.register() }

    /** HPKE: X25519 key agreement, HKDF-SHA256, AES-256-GCM. */
    private val HPKE_X25519_AES_256: HpkeParameters = HpkeParameters.builder()
        .setVariant(HpkeParameters.Variant.NO_PREFIX)
        .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
        .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
        .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
        .build()

    data class KeyPair(val privateKeyset: ByteArray, val publicKeyset: ByteArray)

    fun newKeyPair(): KeyPair {
        val handle = KeysetHandle.generateNew(HPKE_X25519_AES_256)
        return KeyPair(
            TinkProtoKeysetFormat.serializeKeyset(handle, InsecureSecretKeyAccess.get()),
            TinkProtoKeysetFormat.serializeKeysetWithoutSecret(handle.getPublicKeysetHandle()),
        )
    }

    fun encrypt(publicKeyset: ByteArray, plaintext: ByteArray, context: ByteArray): ByteArray {
        val h = TinkProtoKeysetFormat.parseKeysetWithoutSecret(publicKeyset)
        return h.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java).encrypt(plaintext, context)
    }

    fun decrypt(privateKeyset: ByteArray, ciphertext: ByteArray, context: ByteArray): ByteArray {
        val h = TinkProtoKeysetFormat.parseKeyset(privateKeyset, InsecureSecretKeyAccess.get())
        return h.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java).decrypt(ciphertext, context)
    }
}

/** Attachments and scans: AES-256-GCM streaming, one derived key per vault, random file names. */
class FileCrypto(vaultKey: ByteArray) {
    private val streaming = AesGcmHkdfStreaming(Crypto.subKey(vaultKey, "files"), "HmacSha256", 32, 1 shl 16, 0)

    fun encrypt(out: OutputStream, associated: ByteArray): OutputStream = streaming.newEncryptingStream(out, associated)
    fun decrypt(input: InputStream, associated: ByteArray): InputStream = streaming.newDecryptingStream(input, associated)
}
