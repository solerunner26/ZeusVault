package com.zeusvault.data

import android.content.Context
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.crypto.FieldCrypto
import com.zeusvault.core.data.ExpensesRepo
import com.zeusvault.core.data.ListsRepo
import com.zeusvault.core.data.PlanningRepo
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.data.RecordsRepo
import com.zeusvault.core.data.RemindersRepo
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.domain.DueStatus
import com.zeusvault.core.domain.PayKind
import com.zeusvault.core.reports.PdfWriter
import com.zeusvault.core.reports.ReportBuilder
import com.zeusvault.core.reports.ReportOptions
import com.zeusvault.core.schema.Category
import com.zeusvault.core.sms.ParseResult
import com.zeusvault.core.sms.SmsParser
import com.zeusvault.scan.EdgeDetector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class RepositoryTest {
    private lateinit var db: VaultDatabase
    private lateinit var records: RecordsRepo
    private lateinit var expenses: ExpensesRepo
    private lateinit var reminders: RemindersRepo
    private val keys = FieldCrypto.newKeyPair()
    private var storeFull = false

    @Before fun setUp() {
        db = VaultDatabase.inMemory(ApplicationProvider.getApplicationContext())
        records = RecordsRepo(db, keys.publicKeyset, storeFullCardNumbers = { storeFull })
        expenses = ExpensesRepo(db)
        reminders = RemindersRepo(db, records)
    }

    @After fun tearDown() = db.close()

    @Test fun savesRecordWithDerivedFieldsAndRefCode() = runBlocking {
        val id = records.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "RBL Bank"), secrets = mapOf("number" to "4704 1234 5678 4295")))
        val r = records.get(id)!!
        assertEquals("4295", r["last4"])
        assertEquals("Visa", r["network"])
        assertEquals("BANK 01", r.refCode)
        assertEquals("Visa · ending 4295", r.subtitle)
        // Default: only the last 4 digits are kept.
        assertNull(db.secrets().get(id, "number"))
        storeFull = true
        val id2 = records.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "HDFC"), secrets = mapOf("number" to "5412751234561184")))
        val cipher = db.secrets().get(id2, "number")!!.cipher
        assertFalse(String(cipher).contains("1184"))
        assertEquals("5412751234561184", records.decryptSecret(id2, "number", cipher, keys.privateKeyset))
        assertEquals("BANK 02", records.get(id2)!!.refCode)
    }

    @Test fun searchUsesNonSecretFieldsOnly() = runBlocking {
        val id = records.save(RecordDraft(typeId = "online_account", fields = mapOf("service" to "Google", "username" to "yourname@gmail.com"), secrets = mapOf("password" to "zebracorn42")))
        records.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "HDFC Bank", "holders" to "You", "account_no" to "50100007730", "ifsc" to "HDFC0000123")))
        assertEquals("r:$id", records.search("yourname").single().ref)
        assertTrue(records.search("zebracorn").isEmpty())
        assertEquals(1, records.search("hdfc0000123").size)
        assertEquals(1, records.search("HDFC").size)
        assertTrue(records.search("").isEmpty())
    }

    @Test fun changeLogDeleteAndUndo() = runBlocking {
        val id = records.save(RecordDraft(typeId = "family_member", fields = mapOf("relation" to "Spouse", "name" to "Meera")))
        records.save(RecordDraft(id = id, typeId = "family_member", fields = mapOf("relation" to "Spouse", "name" to "Meera", "blood_group" to "O+")))
        val log = db.changeLog().recent().first()
        assertEquals("Blood group", log.first().summary)
        assertEquals("CREATED", log.last().action)
        val snap = records.delete(id)!!
        assertNull(records.get(id))
        assertTrue(records.search("Meera").isEmpty())
        records.restore(snap)
        assertEquals(1, records.allOnce().count { it.title == "Meera" })
        assertEquals(1, records.search("Meera").size)
    }

    @Test fun upiShowsItsLinkedAccount() = runBlocking {
        val acct = records.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "SBI", "holders" to "You", "account_no" to "33004821")))
        val upi = records.save(RecordDraft(typeId = "upi_id", fields = mapOf("upi" to "Name@OKSBI", "account" to "rec:$acct", "app" to "Google Pay")))
        val r = records.get(upi)!!
        assertEquals("name@oksbi", r["upi"])
        assertEquals("Linked to SBI 4821", r.subtitle)
    }

    @Test fun smsIngestMatchesAccountDedupesLearnsAndPays() = runBlocking {
        val card = records.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "RBL Bank", "last4" to "4295", "due_day" to "22")))
        val at = LocalDate.now().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val body = "INR 1,505.00 spent at BLINKIT on RBL Bank credit card (4295) on ${LocalDate.now().let { "%02d-%02d-%d".format(it.dayOfMonth, it.monthValue, it.year) }}. AVL limit- INR 63,182.39"
        val t = (SmsParser.parse("JD-RBLBNK", body, at) as ParseResult.Ok).txn
        val saved = expenses.ingest(t, "SMS", records.allOnce())
        assertTrue(saved is ExpensesRepo.IngestResult.Saved)
        val e = (saved as ExpensesRepo.IngestResult.Saved).expense
        assertEquals(card, e.accountRecordId)
        assertEquals("CREDIT_CARD", e.method)
        assertEquals("63182.39", records.get(card)!!["available_limit"])
        // The UPI-app alert for the same payment is a duplicate.
        assertEquals(ExpensesRepo.IngestResult.Duplicate, expenses.ingest(t.copy(timestamp = t.timestamp + 120_000, template = "generic"), "SMS", records.allOnce()))
        // Recategorising teaches a rule applied to past and future entries.
        expenses.update(e.copy(category = "Food"))
        assertEquals("Food", db.payeeRules().get(e.payeeKey)?.category)
        val later = expenses.ingest(t.copy(timestamp = t.timestamp + 86_400_000, reference = "X1"), "SMS", records.allOnce()) as ExpensesRepo.IngestResult.Saved
        assertEquals("Food", later.expense.category)
        assertEquals(2, records.search("Blinkit").count { it.kind == "expense" })

        // A bill payment SMS closes the card bill reminder.
        val bill = reminders.duesOnce(LocalDate.now()).first { it.payKind == PayKind.CARD_BILL }
        val payBody = "Payment of Rs 12,340.00 received towards your RBL Bank credit card ending 4295 on ${bill.date.let { "%02d-%02d-%d".format(it.dayOfMonth, it.monthValue, it.year) }}"
        val payTxn = (SmsParser.parse("JD-RBLBNK", payBody, bill.date.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).let { (it as? ParseResult.Ok)?.txn ?: (it as ParseResult.Partial).txn })
        val paid = expenses.ingest(payTxn, "SMS", records.allOnce()) as ExpensesRepo.IngestResult.Saved
        assertTrue(paid.expense.isTransfer)
        val hit = reminders.matchPayment(paid.expense, LocalDate.now())
        assertEquals(bill.key, hit?.key)
        assertTrue(reminders.duesOnce(LocalDate.now()).none { it.key == bill.key })
        // Transfers do not count as spending.
        val (spent, _) = expenses.totals(db.expenses().allOnce())
        assertEquals(BigDecimal("3010.00"), spent)
    }

    @Test fun cashWalletFromAtmAndCashSpends() = runBlocking {
        val at = LocalDate.now().atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val atm = (SmsParser.parse("AD-SBIINB", "Rs.5000 withdrawn at ATM S1AN000123 from A/c XX4821. Avl Bal Rs 45,210.00", at).let { (it as? ParseResult.Ok)?.txn ?: (it as ParseResult.Partial).txn })
        val saved = expenses.ingest(atm, "SMS", emptyList()) as ExpensesRepo.IngestResult.Saved
        assertTrue("an ATM withdrawal moves money into cash", saved.expense.isTransfer)
        expenses.addManual(BigDecimal("300"), "Vegetable vendor", "Groceries", "CASH", LocalDate.now(), null)
        expenses.addManual(BigDecimal("1000"), "Gift from Kiran", "Income", "CASH", LocalDate.now(), null, direction = "CREDIT")
        val all = db.expenses().allOnce()
        val w = expenses.cashWallet(all)
        assertEquals(BigDecimal("5000.00"), w.withdrawn)
        assertEquals(BigDecimal("300.00"), w.spent)
        assertEquals(BigDecimal("1000.00"), w.received)
        assertEquals(BigDecimal("5700.00"), w.inHand)
        // Spending counts the cash spend, not the withdrawal.
        assertEquals(BigDecimal("300.00"), expenses.totals(all).first)
    }

    @Test fun manualExpenseSplitAndCsvImport() = runBlocking {
        val id = expenses.addManual(BigDecimal("1000"), "Big Bazaar", "Groceries", "CASH", LocalDate.now(), null)
        val e = expenses.get(id)!!
        expenses.split(e, listOf(BigDecimal("600") to "Groceries", BigDecimal("400") to "Shopping"))
        val all = db.expenses().allOnce()
        assertEquals(2, all.size)
        assertEquals(id, all.first().splitParentId)
        val csv = "Date,Narration,Debit,Credit\n01/12/2026,UPI-SWIGGY-BANGALORE,250.00,\n02/12/2026,SALARY ACME,,86500.00\n"
        assertEquals(2, expenses.importCsv(csv, emptyList()))
        assertEquals("Food", db.expenses().allOnce().first { it.payee.contains("Swiggy") }.category)
    }

    @Test fun wishlistKeepsPriceHistoryAndNetWorthSnapshots() = runBlocking {
        val lists = ListsRepo(db)
        val id = lists.putWish(WishItemEntity(name = "Soundbar", priceSeenPaise = 18490_00, createdAt = 0))
        lists.putWish(lists.wish(id)!!.copy(priceSeenPaise = 16990_00))
        val w = lists.wish(id)!!
        assertEquals(2, JSONArray(w.priceHistoryJson).length())
        assertEquals(18490_00L, w.firstPricePaise)
        lists.addShop("Milk"); lists.addShop("Bulbs")
        val shop = lists.shop().first()
        lists.putShop(shop.first().copy(done = true)); lists.clearTicked()
        assertEquals(1, lists.shop().first().size)

        val planning = PlanningRepo(db, records)
        records.save(RecordDraft(typeId = "property", fields = mapOf("address" to "Flat", "current_value" to "11800000")))
        planning.snapshotNow()
        assertEquals(1180000000L, planning.snapshots().first().single().assetsPaise)
    }

    @Test fun categoryCountsAndPeople() = runBlocking {
        records.save(RecordDraft(typeId = "my_profile", fields = mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345")))
        records.save(RecordDraft(typeId = "family_member", fields = mapOf("relation" to "Spouse", "name" to "Meera")))
        val counts = records.counts().first()
        assertEquals(2, counts[Category.FAMILY])
        assertEquals(setOf("Ravi Shah", "Meera"), records.people().first().values.toSet())
    }

    @Test fun edgeDetectorFindsABrightPage() {
        val w = 320; val h = 240
        val y = ByteArray(w * h) { 20 }
        for (j in 60 until 180) for (i in 80 until 260) y[j * w + i] = 220.toByte()
        val r = EdgeDetector.detect(y, w, h)!!
        assertEquals(0.25f, r.left, 0.05f); assertEquals(0.81f, r.right, 0.05f)
        assertEquals(0.25f, r.top, 0.05f); assertEquals(0.75f, r.bottom, 0.05f)
        assertNull(EdgeDetector.detect(ByteArray(w * h) { 90 }, w, h))
        assertTrue(EdgeDetector.similar(r, RectF(r.left + 0.01f, r.top, r.right, r.bottom)))
    }

    @Test fun pdfIsPasswordProtected() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val acct = com.zeusvault.core.domain.VaultRecord(1, com.zeusvault.core.schema.Registry.type("bank_account"), mapOf("bank" to "SBI", "account_no" to "12345674821"), "SBI", "", "BANK 01")
        val doc = ReportBuilder.vault(listOf(acct), Category.booklet, emptyMap(), ReportOptions())
        val bytes = PdfWriter.write(ctx, doc, "secret-pass")
        assertTrue(String(bytes.copyOfRange(0, 5)) == "%PDF-")
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("/Encrypt"))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("12345674821"))
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(bytes, "secret-pass").use { assertEquals(1, it.numberOfPages); assertTrue(it.isEncrypted) }
        try { com.tom_roush.pdfbox.pdmodel.PDDocument.load(bytes, "wrong"); org.junit.Assert.fail() } catch (_: Exception) {}
        assertNotNull(doc)
    }
}
