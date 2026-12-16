package com.zeusvault

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.backup.BackupFormat
import com.zeusvault.core.backup.BackupOps
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.UnlockResult
import com.zeusvault.ui.theme.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.LocalDate

/**
 * A full backup, a wiped phone and a restore, on real hardware: every record, secret field,
 * expense, photo and file, and the settings, must come back where they were.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {
    private val app: AppContainer get() = ApplicationProvider.getApplicationContext<ZeusApp>().container

    @Before fun reset() = runBlocking { app.wipeEverything() }
    @After fun clean() = runBlocking { app.wipeEverything() }

    @Test fun everythingComesBackAfterAWipe() = runBlocking {
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300) }
        val photo = ByteArray(4096) { (it % 251).toByte() }
        val (words, _) = app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", photo)
        val s = app.session.value!!

        // Records, one with a secret field; an expense; a scanned file.
        val bankId = s.records.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "HDFC Bank", "holders" to "Ravi Shah", "account_no" to "50100012347730", "account_type" to "Savings")))
        val loginId = s.records.save(RecordDraft(typeId = "login", fields = mapOf("name" to "HDFC NetBanking", "username" to "50381172"), secrets = mapOf("password" to "Popcorn#2024")))
        s.records.save(RecordDraft(typeId = "life_insurance", fields = mapOf("company" to "LIC", "plan" to "Jeevan Anand", "premium" to "24580", "next_due" to "2027-01-19")))
        s.expenses.addManual(BigDecimal("1505"), "Blinkit", "Groceries", "UPI", LocalDate.of(2026, 12, 14), "milk")
        val pdf = "%PDF-1.4 policy schedule".toByteArray() + ByteArray(20_000) { 7 }
        val fileName = s.files.newName(); s.files.write(fileName, pdf)
        val recordsBefore = s.records.allOnce().map { it.type.id to it.title }.sortedBy { it.toString() }
        val filesBefore = s.files.all().map { it.name }.toSet()
        assertTrue("the profile photo and the PDF are on disk", filesBefore.size >= 2)

        app.settings.update { it.copy(
            appearance = it.appearance.copy(mode = ThemeMode.DARK, palette = "ocean", lite = true),
            autoLockSeconds = 30, reminderMinuteOfDay = 8 * 60, extraSenders = setOf("AD-MYBANK"), widgetsShowAmounts = true,
        ) }

        // Back up with the recovery words, as the Backup screen does.
        val entropy = app.phrases.toEntropy(words)!!
        val u = app.freshWithPin("2580")!!
        val file = BackupOps.create(app, u, entropy, BackupFormat.Method.PHRASE)
        val header = BackupFormat.header(file)
        assertEquals(filesBefore.size, header.getInt("files"))
        assertTrue(header.getBoolean("settings"))

        // A new phone: nothing left.
        app.wipeEverything()
        assertNull(app.session.value)
        assertEquals("violet", app.settings.current().appearance.palette)

        BackupOps.restore(app, file, entropy, "1470")
        assertEquals(UnlockResult.Ok, app.unlockWithPin("1470"))
        val r = app.session.value!!

        assertEquals(recordsBefore, r.records.allOnce().map { it.type.id to it.title }.sortedBy { it.toString() })
        val bank = r.records.get(bankId)!!
        assertEquals("HDFC Bank", bank["bank"])
        val fresh = app.freshWithPin("1470")!!
        val priv = app.keys.fieldPrivate(fresh.slot, fresh.fieldWrapKey)!!
        assertEquals("50100012347730", bank["account_no"])
        assertEquals("Popcorn#2024", r.records.decryptSecret(loginId, "password", r.records.secretCipher(loginId, "password")!!, priv))
        val spends = r.expenses.all().first()
        assertEquals(1, spends.size); assertEquals("Blinkit", spends[0].payee); assertEquals("milk", spends[0].note)
        assertEquals(filesBefore, r.files.all().map { it.name }.toSet())
        assertArrayEquals(pdf, r.files.read(fileName))

        val st = app.settings.current()
        assertEquals(ThemeMode.DARK, st.appearance.mode)
        assertEquals("ocean", st.appearance.palette)
        assertTrue(st.appearance.lite)
        assertEquals(30, st.autoLockSeconds)
        assertEquals(8 * 60, st.reminderMinuteOfDay)
        assertEquals(setOf("AD-MYBANK"), st.extraSenders)
        assertTrue(st.widgetsShowAmounts)
        assertNotNull(r.records.allOnce().firstOrNull { it.type.id == "my_profile" })
    }
}
