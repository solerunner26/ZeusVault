package com.zeusvault.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.crypto.FieldCrypto
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.data.RecordsRepo
import com.zeusvault.core.data.RemindersRepo
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.domain.DueEngine
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.domain.titleFor
import com.zeusvault.core.reports.PdfWriter
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.Registry
import com.zeusvault.reminders.BackupNag
import com.zeusvault.ui.NavArgs
import com.zeusvault.ui.components.plural
import com.zeusvault.ui.screens.CustomField
import com.zeusvault.ui.screens.CustomFields
import com.zeusvault.ui.screens.RecoveryKitDoc
import com.zeusvault.ui.screens.ReliableReminders
import com.zeusvault.ui.screens.VaultOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class NewFeaturesTest {
    private lateinit var db: VaultDatabase
    private lateinit var records: RecordsRepo
    private val keys = FieldCrypto.newKeyPair()

    @Before fun setUp() {
        db = VaultDatabase.inMemory(ApplicationProvider.getApplicationContext())
        records = RecordsRepo(db, keys.publicKeyset)
    }

    @After fun tearDown() = db.close()

    @Test fun vaultOrderMovesAndKeepsUnknownSections() {
        val def = listOf(Category.INSURANCE, Category.INVESTMENTS, Category.FAMILY, Category.PASSWORDS)
        assertEquals(def, VaultOrder.apply(null, def))
        val moved = VaultOrder.move(def, 3, 0)
        assertEquals(Category.PASSWORDS, moved.first())
        val enc = VaultOrder.encode(moved)
        assertEquals(moved, VaultOrder.apply(enc, def))
        // A saved order missing a section (new in an update) still shows it, at the end.
        assertEquals(listOf(Category.FAMILY, Category.INSURANCE, Category.INVESTMENTS, Category.PASSWORDS), VaultOrder.apply("FAMILY,BOGUS", def))
    }

    @Test fun customFieldsRoundTripWithSecretsStoredSeparately() = runBlocking {
        val defs = listOf(CustomField("cf_security_answer", "Security answer", true), CustomField("cf_profile", "Profile", false))
        assertEquals(defs, CustomFields.parse(CustomFields.encode(defs)))
        assertEquals("cf_security_answer_2", CustomFields.keyFor("Security answer", defs))
        assertTrue(CustomFields.parse("not json").isEmpty())

        val id = records.save(RecordDraft(typeId = "login", fields = mapOf("name" to "HDFC", "custom" to CustomFields.encode(defs), "cf_profile" to "Personal"),
            secrets = mapOf("password" to "pw", "cf_security_answer" to "Navrangpura")))
        val r = records.get(id)!!
        assertEquals("Personal", r["cf_profile"])
        assertNull(r["cf_security_answer"])
        val cipher = records.secretCipher(id, "cf_security_answer")!!
        assertEquals("Navrangpura", records.decryptSecret(id, "cf_security_answer", cipher, keys.privateKeyset))
        // Secret custom values are never indexed for search.
        assertTrue(records.search("Navrangpura").isEmpty())
        // Removing a secret custom field deletes its value.
        records.save(RecordDraft(id = id, typeId = "login", fields = mapOf("name" to "HDFC", "custom" to CustomFields.encode(defs.drop(1))), secrets = mapOf("cf_security_answer" to null)))
        assertNull(records.secretCipher(id, "cf_security_answer"))
    }

    @Test fun passwordRotationReminder() {
        val type = Registry.type("login")
        val changed = LocalDate.of(2026, 7, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val r = VaultRecord(1, type, mapOf("name" to "HDFC", "rotate" to "Every 6 months"), "HDFC", "", "PASS 01", secretChangedAt = changed)
        val today = LocalDate.of(2026, 12, 15)
        val d = DueEngine.compute(listOf(r), emptyList(), emptyList(), emptyList(), emptyList(), today, 0).single()
        assertEquals(LocalDate.of(2027, 1, 1), d.date)
        assertEquals("Change HDFC password", d.title)
        val never = r.copy(fields = r.fields + ("rotate" to "Never"))
        assertTrue(DueEngine.compute(listOf(never), emptyList(), emptyList(), emptyList(), emptyList(), today, 0).isEmpty())
    }

    @Test fun paidRecentlyCanBeUndone() = runBlocking {
        val reminders = RemindersRepo(db, records)
        records.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "RBL Bank", "last4" to "4295", "due_day" to "28")))
        val today = LocalDate.now()
        val due = reminders.duesOnce(today).first()
        reminders.markPaid(due.key, auto = true)
        val recent = reminders.recentlyPaid(today).first()
        assertEquals(due.key, recent.single().first.key)
        assertTrue(recent.single().second.auto)
        assertTrue(reminders.duesOnce(today).none { it.key == due.key })
        reminders.undo(due.key)
        assertTrue(reminders.recentlyPaid(today).first().isEmpty())
        assertTrue(reminders.duesOnce(today).any { it.key == due.key })
    }

    @Test fun backupReminderEvery30Days() {
        val day = 86_400_000L
        val now = 100 * day
        assertFalse(BackupNag.due(lastBackupAt = now - 10 * day, setUpAt = 0, lastNagAt = 0, now = now))
        assertTrue(BackupNag.due(lastBackupAt = now - 31 * day, setUpAt = 0, lastNagAt = 0, now = now))
        assertFalse(BackupNag.due(lastBackupAt = now - 31 * day, setUpAt = 0, lastNagAt = now - 2 * day, now = now))
        assertTrue(BackupNag.due(lastBackupAt = 0, setUpAt = now - 40 * day, lastNagAt = 0, now = now))
        assertFalse(BackupNag.due(lastBackupAt = 0, setUpAt = now - 5 * day, lastNagAt = 0, now = now))
    }

    @Test fun reliableRemindersAdviceNamesStrictBrands() {
        assertTrue(ReliableReminders.advice("Xiaomi").contains("Autostart"))
        assertTrue(ReliableReminders.advice("OnePlus").contains("Autostart"))
        assertFalse(ReliableReminders.advice("Google").contains("Autostart"))
    }

    @Test fun navArgsEncodeSpacesAndAmpersands() {
        val p = NavArgs.prefill(mapOf("name" to "Philips Air Fryer & more", "amount" to "7,990"))
        assertFalse(p.contains(' ') || p.contains('+'))
        // Navigation decodes the outer layer once.
        val outerDecoded = android.net.Uri.decode(p)
        assertEquals(mapOf("name" to "Philips Air Fryer & more", "amount" to "7,990"), NavArgs.parsePrefill(outerDecoded))
        assertEquals("Philips%20Air%20Fryer", NavArgs.arg("Philips Air Fryer"))
    }

    @Test fun printableRecoveryKitIsAPlainPdfWithAllWords() {
        val words = (1..24).map { "word$it" }
        val doc = RecoveryKitDoc.doc(words)
        assertEquals(24, doc.sections.first().blocks.first().rows.size)
        val bytes = PdfWriter.write(ApplicationProvider.getApplicationContext(), doc, null)
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("/Encrypt"))
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(bytes).use { assertFalse(it.isEncrypted) }
    }

    @Test fun titlesAndPlurals() {
        assertEquals("Locker 112", Registry.type("locker").titleFor(mapOf("locker_no" to "112")))
        assertEquals("Ravi Shah", Registry.type("my_profile").titleFor(mapOf("first_name" to "Ravi", "last_name" to "Shah")))
        assertEquals("Flat, Ahmedabad", Registry.type("property").titleFor(mapOf("property_type" to "Flat", "city" to "Ahmedabad 380009")))
        assertEquals("1 record", plural(1, "record"))
        assertEquals("0 records", plural(0, "record"))
        assertEquals("3 UPI IDs", plural(3, "UPI ID"))
    }
}
