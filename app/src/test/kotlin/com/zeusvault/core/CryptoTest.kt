package com.zeusvault.core

import com.zeusvault.core.backup.BackupFormat
import com.zeusvault.core.crypto.AttemptLimiter
import com.zeusvault.core.crypto.AttemptPolicy
import com.zeusvault.core.crypto.AttemptStore
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.FieldCrypto
import com.zeusvault.core.crypto.KdfParams
import com.zeusvault.core.crypto.PinPolicy
import com.zeusvault.core.crypto.RecoveryPhrase
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.crypto.SoftwareHardwareKeys
import com.zeusvault.core.crypto.VaultKeys
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CryptoTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun failedRestoreKeepsOriginalAttachmentsAndRemovesNewKeys() {
        val live = tmp.newFolder("attachments")
        val old = File(tmp.root, "old")
        val keys = File(tmp.root, "keys")
        File(live, "record").writeText("original")
        val failure = runCatching {
            com.zeusvault.core.backup.BackupOps.replacing(live, old) {
                live.mkdir()
                File(live, "record").writeText("replacement")
                com.zeusvault.core.backup.BackupOps.replacing(keys, File(tmp.root, "oldKeys")) {
                    keys.writeText("new")
                    error("settings failed")
                }
            }
        }.exceptionOrNull()
        assertEquals("settings failed", failure?.message)
        assertEquals("original", File(live, "record").readText())
        assertFalse(old.exists())
        assertFalse(keys.exists())
    }

    private val words: List<String> by lazy {
        val f = listOf(File("src/main/assets/bip39_english.txt"), File("app/src/main/assets/bip39_english.txt")).first { it.exists() }
        f.readLines().map { it.trim() }.filter { it.isNotEmpty() }
    }
    private val phrases by lazy { RecoveryPhrase(words) }

    @Test fun argon2IsDeterministicAndSaltSensitive() {
        val a = Crypto.argon2id("1357".toByteArray(), ByteArray(16) { 1 }, KdfParams.TEST)
        val b = Crypto.argon2id("1357".toByteArray(), ByteArray(16) { 1 }, KdfParams.TEST)
        val c = Crypto.argon2id("1357".toByteArray(), ByteArray(16) { 2 }, KdfParams.TEST)
        assertArrayEquals(a, b)
        assertFalse(a.contentEquals(c))
        assertEquals(32, a.size)
    }

    @Test fun sealDetectsTampering() {
        val key = Crypto.randomBytes(32)
        val sealed = Crypto.seal(key, "secret".toByteArray(), "aad".toByteArray())
        assertEquals("secret", String(Crypto.open(key, sealed, "aad".toByteArray())))
        assertNull(Crypto.openOrNull(key, sealed, "other".toByteArray()))
        sealed[sealed.size - 1] = (sealed.last() + 1).toByte()
        assertNull(Crypto.openOrNull(key, sealed, "aad".toByteArray()))
        assertNull(Crypto.openOrNull(Crypto.randomBytes(32), Crypto.seal(key, byteArrayOf(1))))
    }

    @Test fun bip39OfficialVector() {
        // Trezor test vector: 32 zero bytes.
        val w = phrases.fromEntropy(ByteArray(32))
        assertEquals(List(23) { "abandon" } + "art", w)
        // 32 bytes of 0x7f.
        val v = phrases.fromEntropy(ByteArray(32) { 0x7f })
        assertEquals("legal winner thank year wave sausage worth useful legal winner thank year wave sausage worth useful legal winner thank year wave sausage worth title", v.joinToString(" "))
    }

    @Test fun recoveryPhraseRoundTripAndChecksum() {
        val w = phrases.generate()
        assertEquals(24, w.size)
        assertNotNull(phrases.toEntropy(w))
        val typo = w.toMutableList().also { it[5] = if (it[5] == "abandon") "ability" else "abandon" }
        assertNull(phrases.toEntropy(typo))
        assertNull(phrases.toEntropy(w.take(23)))
        assertTrue(phrases.suggestions("aba").contains("abandon"))
    }

    @Test fun fieldCryptoNeedsThePrivateKey() {
        val kp = FieldCrypto.newKeyPair()
        val ct = FieldCrypto.encrypt(kp.publicKeyset, "t7#Kq2v!".toByteArray(), "1:password".toByteArray())
        assertEquals("t7#Kq2v!", String(FieldCrypto.decrypt(kp.privateKeyset, ct, "1:password".toByteArray())))
        try {
            FieldCrypto.decrypt(kp.privateKeyset, ct, "2:password".toByteArray()); fail("context must bind")
        } catch (_: Exception) {}
        val other = FieldCrypto.newKeyPair()
        try { FieldCrypto.decrypt(other.privateKeyset, ct, "1:password".toByteArray()); fail("wrong key") } catch (_: Exception) {}
    }

    @Test fun pinPolicy() {
        assertNotNull(PinPolicy.problem("0000"))
        assertNotNull(PinPolicy.problem("1234"))
        assertNotNull(PinPolicy.problem("4321"))
        assertNotNull(PinPolicy.problem("1212"))
        assertNotNull(PinPolicy.problem("1990", 1990))
        assertNotNull(PinPolicy.problem("123"))
        assertNotNull(PinPolicy.problem("123456"))
        assertNull(PinPolicy.problem("2580"))
        assertNull(PinPolicy.problem("739156"))
    }

    @Test fun attemptBackoffDoublesUpToAnHour() {
        assertEquals(0, AttemptPolicy.lockoutMillis(4))
        assertEquals(30_000, AttemptPolicy.lockoutMillis(5))
        assertEquals(60_000, AttemptPolicy.lockoutMillis(6))
        assertEquals(120_000, AttemptPolicy.lockoutMillis(7))
        assertEquals(240_000, AttemptPolicy.lockoutMillis(8))
        assertEquals(3_600_000, AttemptPolicy.lockoutMillis(14))
        var now = 0L
        val store = object : AttemptStore { override var failures = 0; override var lockedUntil = 0L }
        val l = AttemptLimiter(store) { now }
        repeat(4) { assertFalse(l.recordFailure(true)) }
        assertEquals(0, l.remainingLockMillis())
        l.recordFailure(true)
        assertEquals(30_000, l.remainingLockMillis())
        now = 31_000
        assertEquals(0, l.remainingLockMillis())
        repeat(9) { l.recordFailure(false) }
        assertTrue(l.recordFailure(true)) // 15th failure with wipe on
        l.recordSuccess()
        assertEquals(0, l.failures)
    }

    private fun keys(hw: SoftwareHardwareKeys = SoftwareHardwareKeys()) = VaultKeys(tmp.newFolder(), hw, KdfParams.TEST)

    @Test fun createAndUnlockWithPin() {
        val k = keys()
        assertFalse(k.isSetUp())
        val created = k.create("2580", phrases)
        assertTrue(k.isSetUp())
        assertEquals(24, created.phrase.size)
        val u = k.unlockWithPin("2580")!!
        assertEquals(Slot.MAIN, u.slot)
        assertArrayEquals(created.unwrapped.vaultKey, u.vaultKey)
        assertNull(k.unlockWithPin("2581"))
        assertTrue(k.phraseMatches(created.phrase, phrases))
        // The secret-field private key opens only with the unwrapped field key.
        val priv = k.fieldPrivate(Slot.MAIN, u.fieldWrapKey)!!
        val ct = FieldCrypto.encrypt(k.fieldPublic(Slot.MAIN), "x".toByteArray(), "c".toByteArray())
        assertEquals("x", String(FieldCrypto.decrypt(priv, ct, "c".toByteArray())))
        assertNull(k.fieldPrivate(Slot.MAIN, Crypto.randomBytes(32)))
    }

    @Test fun pepperedPinCannotBeCheckedWithoutTheKeystore() {
        val dir = tmp.newFolder()
        VaultKeys(dir, SoftwareHardwareKeys(), KdfParams.TEST).create("2580", phrases)
        // A copied key file on another "device" (different Keystore secret) does not open with the right PIN.
        assertNull(VaultKeys(dir, SoftwareHardwareKeys(), KdfParams.TEST).unlockWithPin("2580"))
    }

    @Test fun decoyVaultIsSeparate() {
        val k = keys()
        val main = k.create("2580", phrases)
        assertFalse(k.hasDecoy())
        assertFalse(k.createDecoy("2580", "2580"))
        assertTrue(k.createDecoy("9137", "2580"))
        assertTrue(k.hasDecoy())
        val d = k.unlockWithPin("9137")!!
        assertEquals(Slot.DECOY, d.slot)
        assertFalse(d.vaultKey.contentEquals(main.unwrapped.vaultKey))
        assertEquals(Slot.MAIN, k.unlockWithPin("2580")!!.slot)
        k.removeDecoy()
        assertFalse(k.hasDecoy())
        assertNull(k.unlockWithPin("9137"))
    }

    @Test fun slotFilesArePaddedToTheSameSize() {
        val dir = tmp.newFolder()
        val k = VaultKeys(dir, SoftwareHardwareKeys(), KdfParams.TEST)
        k.create("2580", phrases)
        val main = File(dir, "main.keys").length()
        val decoy = File(dir, "decoy.keys").length()
        assertTrue("main=$main decoy=$decoy", kotlin.math.abs(main - decoy) < 600)
    }

    @Test fun biometricWrapAndInvalidation() {
        val hw = SoftwareHardwareKeys()
        val k = keys(hw)
        val created = k.create("2580", phrases)
        k.completeBioEnroll(k.bioEnrollCipher(), created.unwrapped)
        assertTrue(k.hasBiometric())
        val u = k.unlockWithBio(k.bioUnlockCipher()!!)
        assertArrayEquals(created.unwrapped.vaultKey, u.vaultKey)
        hw.invalidateBiometrics()
        assertNull(k.bioUnlockCipher())
        assertFalse(k.hasBiometric())
        assertNotNull(k.unlockWithPin("2580"))
    }

    @Test fun forgotPinWithRecoveryPhrase() {
        val k = keys()
        val created = k.create("2580", phrases)
        assertNull(k.recover(phrases.generate(), phrases, "7391"))
        val u = k.recover(created.phrase, phrases, "7391")!!
        assertArrayEquals(created.unwrapped.vaultKey, u.vaultKey)
        assertNull(k.unlockWithPin("2580"))
        assertNotNull(k.unlockWithPin("7391"))
    }

    @Test fun changePinAndWipe() {
        val k = keys()
        k.create("2580", phrases)
        val u = k.unlockWithPin("2580")!!
        k.rewrapPin(u, "8642")
        assertNull(k.unlockWithPin("2580"))
        assertNotNull(k.unlockWithPin("8642"))
        k.wipe()
        assertFalse(k.isSetUp())
    }

    @Test fun backupRoundTripAndAdopt() {
        val k = keys()
        val created = k.create("2580", phrases)
        val (pub, priv) = k.fieldKeysForBackup(Slot.MAIN)
        val entropy = phrases.toEntropy(created.phrase)!!
        val contents = BackupFormat.Contents(created.unwrapped.vaultKey, created.unwrapped.fieldWrapKey, pub, priv, "DB".toByteArray(), mapOf("a.bin" to byteArrayOf(1, 2, 3)), 5, 12)
        val file = BackupFormat.write(contents, entropy, BackupFormat.Method.PHRASE, KdfParams.TEST)
        assertEquals("PHRASE", BackupFormat.header(file).getString("method"))
        val back = BackupFormat.read(file, entropy)
        assertArrayEquals("DB".toByteArray(), back.database)
        assertArrayEquals(byteArrayOf(1, 2, 3), back.attachments["a.bin"])
        assertEquals(12, back.records)
        try { BackupFormat.read(file, "wrong".toByteArray()); fail() } catch (_: BackupFormat.BadBackup) {}
        val tampered = file.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        try { BackupFormat.read(tampered, entropy); fail() } catch (_: BackupFormat.BadBackup) {}
        try { BackupFormat.header("nope".toByteArray() + ByteArray(20)); fail() } catch (_: Exception) {}

        // Restore on a "new phone": adopt the keys under a new PIN and phrase.
        val fresh = keys()
        val newWords = fresh.adopt(back.vaultKey, back.fieldWrapKey, back.fieldPub, back.fieldPrivSealed, "1470", phrases)
        val u = fresh.unlockWithPin("1470")!!
        assertArrayEquals(created.unwrapped.vaultKey, u.vaultKey)
        assertNotNull(fresh.fieldPrivate(Slot.MAIN, u.fieldWrapKey))
        assertTrue(fresh.phraseMatches(newWords, phrases))
    }

    @Test fun backupCarriesSettingsAndSaysWhatIsInside() {
        val k = keys()
        val created = k.create("2580", phrases)
        val (pub, priv) = k.fieldKeysForBackup(Slot.MAIN)
        val entropy = phrases.toEntropy(created.phrase)!!
        val mine = com.zeusvault.core.session.Settings(
            appearance = com.zeusvault.ui.theme.AppearanceSettings(mode = com.zeusvault.ui.theme.ThemeMode.DARK, palette = "forest", lite = true, lightFrom = java.time.LocalTime.of(7, 15)),
            autoLockSeconds = 30, reminderMinuteOfDay = 8 * 60 + 30, smsEnabled = true, extraSenders = setOf("AD-MYBANK"),
            widgetsShowAmounts = true, notifShowAmounts = true, updateChecks = false,
            // Phone-only values that must not travel:
            lastBackupAt = 99, hintsShown = setOf("x"), showcaseSeen = true, pinLength = 6,
        )
        val json = com.zeusvault.core.backup.SettingsBackup.toJson(mine)
        val contents = BackupFormat.Contents(created.unwrapped.vaultKey, created.unwrapped.fieldWrapKey, pub, priv, "DB".toByteArray(),
            mapOf("a.bin" to byteArrayOf(1), "b.bin" to byteArrayOf(2)), 5, 12, json)
        val file = BackupFormat.write(contents, entropy, BackupFormat.Method.PHRASE, KdfParams.TEST)
        val h = BackupFormat.header(file)
        assertEquals(2, h.getInt("files"))
        assertTrue(h.getBoolean("settings"))
        val summary = com.zeusvault.core.backup.BackupSummary.describe(h)
        assertTrue(summary, summary.contains("12 records") && summary.contains("2 photos and files") && summary.contains("your settings"))
        // The settings themselves are inside the encrypted part, never in the readable header.
        assertFalse(String(file, Charsets.ISO_8859_1).contains("AD-MYBANK"))

        val back = BackupFormat.read(file, entropy)
        val restored = com.zeusvault.core.backup.SettingsBackup.apply(com.zeusvault.core.session.Settings(), back.settings!!)
        assertEquals(com.zeusvault.ui.theme.ThemeMode.DARK, restored.appearance.mode)
        assertEquals("forest", restored.appearance.palette)
        assertTrue(restored.appearance.lite)
        assertEquals(java.time.LocalTime.of(7, 15), restored.appearance.lightFrom)
        assertEquals(30, restored.autoLockSeconds)
        assertEquals(8 * 60 + 30, restored.reminderMinuteOfDay)
        assertTrue(restored.smsEnabled && restored.widgetsShowAmounts && restored.notifShowAmounts)
        assertEquals(setOf("AD-MYBANK"), restored.extraSenders)
        assertFalse(restored.updateChecks)
        assertEquals(0L, restored.lastBackupAt)
        assertEquals(emptySet<String>(), restored.hintsShown)
        assertFalse(restored.showcaseSeen)
        assertEquals(4, restored.pinLength)
    }

    @Test fun oldBackupsWithoutSettingsStillRestore() {
        val k = keys()
        val created = k.create("2580", phrases)
        val (pub, priv) = k.fieldKeysForBackup(Slot.MAIN)
        val entropy = phrases.toEntropy(created.phrase)!!
        val file = BackupFormat.write(BackupFormat.Contents(created.unwrapped.vaultKey, created.unwrapped.fieldWrapKey, pub, priv, "DB".toByteArray(), emptyMap(), 5, 3), entropy, BackupFormat.Method.PHRASE, KdfParams.TEST)
        assertNull(BackupFormat.read(file, entropy).settings)
        assertTrue(com.zeusvault.core.backup.BackupSummary.describe(BackupFormat.header(file)).contains("no settings"))
        // A damaged settings entry changes nothing rather than breaking the restore.
        val now = com.zeusvault.core.session.Settings(autoLockSeconds = 300)
        assertEquals(now, com.zeusvault.core.backup.SettingsBackup.apply(now, "{not json"))
        assertEquals(300, com.zeusvault.core.backup.SettingsBackup.apply(now, "{\"autoLockSeconds\": -5, \"reminderMinuteOfDay\": 99999}").autoLockSeconds)
    }
}
