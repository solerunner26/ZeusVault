package com.zeusvault.core.crypto

import org.json.JSONObject
import java.io.File
import javax.crypto.Cipher

enum class Slot(val id: String) { MAIN("main"), DECOY("decoy") }

/** The vault key plus, briefly, the key that unwraps secret-field private keys. Wipe after use. */
class Unwrapped(val slot: Slot, val vaultKey: ByteArray, val fieldWrapKey: ByteArray) {
    fun wipeFieldKey() = Crypto.wipe(fieldWrapKey)
}

/**
 * Key slots on disk. One random 256-bit vault key per slot, stored only wrapped: by a PIN-derived key
 * (Argon2id, peppered with a Keystore secret), by a biometric-bound Keystore key (main vault only) and
 * by a key from the 24-word recovery phrase (main vault only).
 *
 * The decoy slot has its own vault key, its own PIN and its own database, so opening it never touches
 * the real vault's key. Both slot files exist from the first run and are padded to similar sizes.
 */
class VaultKeys(private val dir: File, private val hw: HardwareKeys, private val kdf: KdfParams = KdfParams.PRODUCTION) {
    private val saltFile = File(dir, "kdf.salt")
    private fun file(slot: Slot) = File(dir, "${slot.id}.keys")
    private val bioAlias = "zv_bio_main"
    private val bioAliasAlt = "zv_bio_main_2"
    @Volatile private var pendingBioAlias: String? = null

    init { dir.mkdirs() }

    private fun activeBioAlias(json: JSONObject?): String =
        json?.optString("bioAlias")?.takeIf { it.isNotEmpty() } ?: bioAlias

    private fun withPinKey(pin: String, slot: Slot, block: (ByteArray) -> Unit) {
        val base = pinBase(pin)
        val pk = pinKey(base, slot)
        try {
            block(pk)
        } finally {
            Crypto.wipe(pk)
            Crypto.wipe(base)
        }
    }

    private fun read(slot: Slot): JSONObject? = file(slot).takeIf { it.exists() }?.readText()?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun write(slot: Slot, json: JSONObject) {
        // Pad every slot file to the same size so the presence of a real decoy reveals nothing.
        json.remove("pad")
        val body = json.toString()
        val padLen = (4096 - body.length).coerceAtLeast(0)
        json.put("pad", Crypto.randomBytes(padLen * 3 / 4).b64().take(padLen))
        val tmp = File(dir, "${slot.id}.keys.tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file(slot))) {
            file(slot).delete()
            tmp.renameTo(file(slot))
        }
    }

    private fun salt(): ByteArray {
        if (!saltFile.exists()) saltFile.writeBytes(Crypto.randomBytes(16))
        return saltFile.readBytes()
    }

    fun isSetUp(): Boolean = read(Slot.MAIN)?.has("pinWrap") == true
    fun hasDecoy(): Boolean = read(Slot.DECOY)?.has("pinWrap") == true
    fun hasBiometric(): Boolean = read(Slot.MAIN)?.has("bioWrap") == true

    /** Argon2id runs once per attempt; each slot then mixes in its own Keystore pepper. */
    private fun pinBase(pin: String) = Crypto.argon2id(pin.toByteArray(), salt(), kdf)
    private fun pinKey(base: ByteArray, slot: Slot) = Crypto.subKey(hw.pepper(slot.id, base), "pin")

    private fun phraseKey(entropy: ByteArray, salt: ByteArray) = Crypto.argon2id(entropy, salt, kdf)

    class Created(val unwrapped: Unwrapped, val phrase: List<String>)

    fun create(pin: String, phrases: RecoveryPhrase): Created {
        val vaultKey = Crypto.randomBytes(32)
        val fieldWrap = Crypto.randomBytes(32)
        val words = phrases.generate()
        val entropy = phrases.toEntropy(words)!!
        val phraseSalt = Crypto.randomBytes(16)
        val base = pinBase(pin)
        val pk = pinKey(base, Slot.MAIN)
        val rk = phraseKey(entropy, phraseSalt)
        val both = vaultKey + fieldWrap
        try {
            val json = JSONObject()
            json.put("v", 1)
            json.put("pinWrap", Crypto.seal(pk, both).b64())
            json.put("phraseSalt", phraseSalt.b64())
            json.put("phraseWrap", Crypto.seal(rk, both).b64())
            putFieldAndInbox(json, vaultKey, fieldWrap)
            write(Slot.MAIN, json)
            ensureDecoyPlaceholder()
        } finally {
            listOf(base, pk, rk, entropy, both).forEach(Crypto::wipe)
        }
        return Created(Unwrapped(Slot.MAIN, vaultKey, fieldWrap), words)
    }

    private fun putFieldAndInbox(json: JSONObject, vaultKey: ByteArray, fieldWrap: ByteArray) {
        val field = FieldCrypto.newKeyPair()
        val inbox = FieldCrypto.newKeyPair()
        val inboxKey = Crypto.subKey(vaultKey, "inbox")
        try {
            json.put("fieldPub", field.publicKeyset.b64())
            json.put("fieldPriv", Crypto.seal(fieldWrap, field.privateKeyset).b64())
            json.put("inboxPub", inbox.publicKeyset.b64())
            json.put("inboxPriv", Crypto.seal(inboxKey, inbox.privateKeyset).b64())
        } finally {
            Crypto.wipe(inboxKey)
            Crypto.wipe(field.privateKeyset)
            Crypto.wipe(inbox.privateKeyset)
        }
    }

    /** A believable empty decoy needs a file from day one; random content until the user sets it up. */
    fun ensureDecoyPlaceholder() {
        if (file(Slot.DECOY).exists()) return
        val json = JSONObject()
        json.put("v", 1)
        json.put("blob", Crypto.randomBytes(900).b64())
        write(Slot.DECOY, json)
    }

    fun createDecoy(decoyPin: String, mainPin: String): Boolean {
        if (decoyPin == mainPin) return false
        val base = pinBase(decoyPin)
        val mainKey = pinKey(base, Slot.MAIN)
        val decoyKey = pinKey(base, Slot.DECOY)
        val vaultKey = Crypto.randomBytes(32)
        val fieldWrap = Crypto.randomBytes(32)
        val both = vaultKey + fieldWrap
        try {
            // The decoy PIN must not also open the real vault.
            if (read(Slot.MAIN)?.optString("pinWrap")?.takeIf { it.isNotEmpty() }?.let { Crypto.openOrNull(mainKey, it.unb64())?.also(Crypto::wipe) } != null) return false
            val json = JSONObject()
            json.put("v", 1)
            json.put("pinWrap", Crypto.seal(decoyKey, both).b64())
            putFieldAndInbox(json, vaultKey, fieldWrap)
            write(Slot.DECOY, json)
            return true
        } finally {
            listOf(base, mainKey, decoyKey, vaultKey, fieldWrap, both).forEach(Crypto::wipe)
        }
    }

    fun removeDecoy() {
        file(Slot.DECOY).delete()
        ensureDecoyPlaceholder()
    }

    private fun split(slot: Slot, both: ByteArray) = Unwrapped(slot, both.copyOfRange(0, 32), both.copyOfRange(32, 64)).also { Crypto.wipe(both) }

    /** Tries the real vault, then the decoy, with one Argon2 run. Null means wrong PIN. */
    fun unlockWithPin(pin: String): Unwrapped? {
        val base = pinBase(pin)
        try {
            for (slot in Slot.entries) {
                val wrap = read(slot)?.optString("pinWrap")?.takeIf { it.isNotEmpty() } ?: continue
                val k = pinKey(base, slot)
                val opened = try {
                    Crypto.openOrNull(k, wrap.unb64())
                } finally {
                    Crypto.wipe(k)
                }
                if (opened != null) return split(slot, opened)
            }
            return null
        } finally {
            Crypto.wipe(base)
        }
    }

    /** Cipher to authorise with BiometricPrompt when turning fingerprint unlock on. */
    fun bioEnrollCipher(): Cipher {
        val current = activeBioAlias(read(Slot.MAIN))
        // Stage on an alternate alias so cancelling BiometricPrompt keeps an existing working key intact.
        val next = if (current == bioAlias) bioAliasAlt else bioAlias
        pendingBioAlias = next
        return hw.bioEncryptCipher(next)
    }

    fun completeBioEnroll(cipher: Cipher, u: Unwrapped) {
        require(u.slot == Slot.MAIN) { "Fingerprint always opens the real vault" }
        val json = read(Slot.MAIN) ?: error("Vault not set up")
        val oldAlias = activeBioAlias(json)
        val newAlias = pendingBioAlias ?: oldAlias
        val both = u.vaultKey + u.fieldWrapKey
        try {
            val ct = cipher.doFinal(both)
            json.put("bioIv", cipher.iv.b64())
            json.put("bioWrap", ct.b64())
            json.put("bioAlias", newAlias)
            json.remove("pad")
            write(Slot.MAIN, json)
            if (oldAlias != newAlias) hw.deleteKey(oldAlias)
        } finally {
            pendingBioAlias = null
            Crypto.wipe(both)
        }
    }

    fun disableBiometric() {
        val json = read(Slot.MAIN) ?: return
        val active = activeBioAlias(json)
        json.remove("bioIv"); json.remove("bioWrap"); json.remove("bioAlias"); json.remove("pad")
        write(Slot.MAIN, json)
        pendingBioAlias = null
        hw.deleteKey(active)
        hw.deleteKey(bioAlias)
        hw.deleteKey(bioAliasAlt)
    }

    /** Null when fingerprints changed or biometrics are temporarily unavailable. */
    fun bioUnlockCipher(): Cipher? {
        val json = read(Slot.MAIN) ?: return null
        val iv = json.optString("bioIv").takeIf { it.isNotEmpty() }?.unb64() ?: return null
        return when (val r = hw.bioDecryptResult(activeBioAlias(json), iv)) {
            is BioCipherResult.Ready -> r.cipher
            BioCipherResult.Invalidated -> { disableBiometric(); null }
            BioCipherResult.Unavailable -> null
        }
    }

    fun unlockWithBio(authorised: Cipher): Unwrapped {
        val json = read(Slot.MAIN) ?: error("Vault not set up")
        return split(Slot.MAIN, authorised.doFinal(json.getString("bioWrap").unb64()))
    }

    fun fieldPublic(slot: Slot): ByteArray = read(slot)!!.getString("fieldPub").unb64()

    /** Unwrap the secret-field private keyset; call wipe on the result as soon as the reveal is done. */
    fun fieldPrivate(slot: Slot, fieldWrapKey: ByteArray): ByteArray? =
        read(slot)?.optString("fieldPriv")?.let { Crypto.openOrNull(fieldWrapKey, it.unb64()) }

    fun inboxPublic(slot: Slot): ByteArray? = read(slot)?.optString("inboxPub")?.takeIf { it.isNotEmpty() }?.unb64()
    fun inboxPrivate(slot: Slot, vaultKey: ByteArray): ByteArray? {
        val sealed = read(slot)?.optString("inboxPriv")?.takeIf { it.isNotEmpty() } ?: return null
        val k = Crypto.subKey(vaultKey, "inbox")
        return try {
            Crypto.openOrNull(k, sealed.unb64())
        } finally {
            Crypto.wipe(k)
        }
    }

    /** Forgot PIN: the recovery phrase unwraps the vault key and a new PIN wraps it again. */
    fun recover(words: List<String>, phrases: RecoveryPhrase, newPin: String): Unwrapped? {
        val json = read(Slot.MAIN) ?: return null
        val entropy = phrases.toEntropy(words) ?: return null
        val rk = phraseKey(entropy, json.getString("phraseSalt").unb64())
        val both = try {
            Crypto.openOrNull(rk, json.getString("phraseWrap").unb64())
        } finally {
            Crypto.wipe(rk)
            Crypto.wipe(entropy)
        } ?: return null
        val u = split(Slot.MAIN, both)
        rewrapPin(u, newPin)
        return u
    }

    /** Check a phrase without changing anything (used when confirming 3 words and for backups). */
    fun phraseMatches(words: List<String>, phrases: RecoveryPhrase): Boolean {
        val json = read(Slot.MAIN) ?: return false
        val entropy = phrases.toEntropy(words) ?: return false
        val rk = phraseKey(entropy, json.getString("phraseSalt").unb64())
        return try {
            Crypto.openOrNull(rk, json.getString("phraseWrap").unb64())?.also(Crypto::wipe) != null
        } finally {
            Crypto.wipe(rk)
            Crypto.wipe(entropy)
        }
    }

    fun rewrapPin(u: Unwrapped, newPin: String) {
        val json = read(u.slot) ?: error("Slot missing")
        val both = u.vaultKey + u.fieldWrapKey
        try {
            withPinKey(newPin, u.slot) { pk ->
                json.put("pinWrap", Crypto.seal(pk, both).b64())
            }
            json.remove("pad")
            write(u.slot, json)
        } finally {
            Crypto.wipe(both)
        }
    }

    /** Field keys for a backup: the public keyset and the private keyset (still sealed by the field wrap key). */
    fun fieldKeysForBackup(slot: Slot): Pair<String, String> {
        val json = read(slot) ?: error("Slot missing")
        return json.getString("fieldPub") to json.getString("fieldPriv")
    }

    /**
     * Restore: adopt a vault key and field keys from a backup, wrapped by a new PIN and a new recovery
     * phrase. Fingerprint unlock must be turned on again afterwards.
     */
    fun adopt(vaultKey: ByteArray, fieldWrapKey: ByteArray, fieldPub: String, fieldPrivSealed: String, pin: String, phrases: RecoveryPhrase): List<String> {
        val words = phrases.generate()
        val entropy = phrases.toEntropy(words)!!
        val phraseSalt = Crypto.randomBytes(16)
        val rk = phraseKey(entropy, phraseSalt)
        val both = vaultKey + fieldWrapKey
        val inbox = FieldCrypto.newKeyPair()
        val inboxKey = Crypto.subKey(vaultKey, "inbox")
        try {
            val json = JSONObject()
            json.put("v", 1)
            withPinKey(pin, Slot.MAIN) { pk ->
                json.put("pinWrap", Crypto.seal(pk, both).b64())
            }
            json.put("phraseSalt", phraseSalt.b64())
            json.put("phraseWrap", Crypto.seal(rk, both).b64())
            json.put("fieldPub", fieldPub)
            json.put("fieldPriv", fieldPrivSealed)
            json.put("inboxPub", inbox.publicKeyset.b64())
            json.put("inboxPriv", Crypto.seal(inboxKey, inbox.privateKeyset).b64())
            write(Slot.MAIN, json)
            pendingBioAlias = null
            hw.deleteKey(bioAlias)
            hw.deleteKey(bioAliasAlt)
            ensureDecoyPlaceholder()
        } finally {
            listOf(rk, entropy, both, inboxKey, inbox.privateKeyset).forEach(Crypto::wipe)
        }
        return words
    }

    /** Erase everything: both slots, the salt and the Keystore keys. */
    fun wipe() {
        Slot.entries.forEach { file(it).delete() }
        saltFile.delete()
        pendingBioAlias = null
        hw.deleteKey(bioAlias)
        hw.deleteKey(bioAliasAlt)
        hw.deleteKey("zv_pepper_main")
        hw.deleteKey("zv_pepper_decoy")
        hw.deleteKey("zv_ambient")
    }
}
