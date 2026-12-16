package com.zeusvault.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.domain.MoneyFlow
import com.zeusvault.core.reports.PdfWriter
import com.zeusvault.core.reports.ReportBlock
import com.zeusvault.core.reports.ReportDoc
import com.zeusvault.core.reports.ReportRow
import com.zeusvault.core.reports.ReportSection
import com.zeusvault.core.smart.DocCatalog
import com.zeusvault.core.sms.Direction
import com.zeusvault.core.sms.ParseResult
import com.zeusvault.core.sms.SmsParser
import com.zeusvault.ui.screens.VaultOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Card bills counted once, spending by account, the tidy-up nudge, scan type picker and report layout (1.5). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class MoneyAndScanTest {
    private val day = 86_400_000L
    private val t0 = 1_797_000_000_000L
    private fun e(id: Long, paise: Long, dir: String, method: String, payee: String, bank: String? = null, last4: String? = null, transfer: Boolean = false, cat: String = "Shopping", at: Long = t0) =
        ExpenseEntity(id = id, amountPaise = paise, direction = dir, payee = payee, payeeKey = payee.lowercase(), category = cat, method = method, bankKey = bank, last4 = last4, source = "SMS", timestamp = at, isTransfer = transfer)

    @Test fun aCardBillPaidFromTheBankIsNotSpending() {
        val list = listOf(
            e(1, 500000, "DEBIT", "CREDIT_CARD", "Amazon", "hdfc", "1184"),
            e(2, 500000, "CREDIT", "CREDIT_CARD", "Payment received", "hdfc", "1184", transfer = true, at = t0 + 10 * day),
            e(3, 500000, "DEBIT", "NETBANKING", "Hdfc Bank", "sbi", at = t0 + 9 * day),   // same amount, a day before: the bill
            e(4, 120000, "DEBIT", "UPI", "Cred", "sbi"),                                     // CRED: a card bill by name
            e(5, 120000, "DEBIT", "UPI", "Swiggy", "sbi", cat = "Food"),                      // real spending
        )
        assertEquals(setOf(3L, 4L), MoneyFlow.billPayments(list))
    }

    @Test fun theBankSmsForACardBillIsReadAsATransfer() {
        val r = SmsParser.parse("AD-SBIINB", "Rs.12,400.00 debited from A/c XX4821 towards HDFC Bank Credit Card payment on 10-12-26. Avl Bal Rs 45,210.00", t0)
        val t = (r as ParseResult.Ok).txn
        assertEquals(Direction.DEBIT, t.direction)
        assertTrue(t.isCardPayment)
        assertEquals("Transfers", t.category)
    }

    @Test fun remindersAndRequestsAreNotExpenses() {
        listOf(
            "Your HDFC Bank Credit Card statement is generated. Total amount due Rs 12,400 due on 22-12-26",
            "Rs 649 will be debited from your A/c XX4821 on 05-01-27 for Netflix mandate",
            "Kiran has requested money Rs 500 on UPI. Pay now",
            "Transaction of Rs 2,000 at Amazon failed on your card XX1184",
        ).forEach { body -> assertTrue(body, SmsParser.parse("AD-HDFCBK", body, t0) is ParseResult.Skipped) }
        assertTrue(SmsParser.parse("AD-HDFCBK", "Rs 2,000 debited from A/c XX7730 to VPA swiggy@icici on 10-12-26. UPI Ref 123456789012", t0) !is ParseResult.Skipped)
    }

    @Test fun spendingIsGroupedByCardAndAccount() {
        val list = listOf(
            e(1, 500000, "DEBIT", "CREDIT_CARD", "Amazon", "hdfc", "1184"),
            e(2, 500000, "CREDIT", "CREDIT_CARD", "Payment", "hdfc", "1184", transfer = true),
            e(3, 30000, "DEBIT", "UPI", "Swiggy", "sbi", cat = "Food"),
            e(4, 20000, "DEBIT", "DEBIT_CARD", "DMart", "sbi", "9911", cat = "Groceries"),
            e(5, 500000, "DEBIT", "NETBANKING", "Card bill", "sbi", transfer = true),
            e(6, 10000, "DEBIT", "CASH", "Vegetables", cat = "Groceries"),
        )
        val acc = MoneyFlow.accounts(list)
        assertEquals(listOf("card:hdfc:1184", "bank:sbi", "cash"), acc.map { it.key })
        val card = acc.first()
        assertEquals(0, card.spent.compareTo(java.math.BigDecimal("5000")))
        assertEquals(0, card.billPaid.compareTo(java.math.BigDecimal("5000")))
        val sbi = acc[1]
        assertEquals(2, sbi.count) // the card bill is not counted as SBI spending
        assertEquals(listOf("UPI", "Debit card"), sbi.byMethod.map { it.first })
    }

    @Test fun unusedSectionsAreSuggestedOnlyWhenItHelps() {
        val today = LocalDate.of(2026, 12, 17)
        val counts = mapOf("LOANS" to 0, "PROPERTY" to 0, "FAMILY" to 4, "MEDICLAIM" to 0)
        assertEquals(listOf("LOANS", "PROPERTY", "MEDICLAIM"), VaultOrder.unused(counts, 25, null, today))
        assertTrue(VaultOrder.unused(counts, 5, null, today).isEmpty())                    // vault barely used yet
        assertTrue(VaultOrder.unused(counts, 25, "2026-12-01", today).isEmpty())           // said "Not now" recently
        assertEquals(3, VaultOrder.unused(counts, 25, "2026-09-01", today).size)            // asked again after 60 days
        assertTrue(VaultOrder.unused(mapOf("LOANS" to 0, "FAMILY" to 2), 25, null, today).isEmpty()) // one empty section isn't worth a nudge
        assertEquals(setOf("LOANS", "MEDICLAIM"), VaultOrder.hidden(VaultOrder.encodeHidden(setOf("MEDICLAIM", "LOANS"))))
    }

    @Test fun theCourseIsReadFromTheCertificate() {
        val btech = "GUJARAT TECHNOLOGICAL UNIVERSITY\nThis is to certify that Aarav Shah has been awarded the degree of\nBachelor of Engineering in Computer Engineering\nheld in June 2024"
        assertEquals("B.E. / B.Tech", DocCatalog.courseIn(btech)?.first)
        assertEquals("Graduation", DocCatalog.courseIn(btech)?.second)
        assertEquals("B.Tech, Computer Engineering", DocCatalog.titleFor(btech, null))
        val ssc = "Gujarat Secondary and Higher Secondary Education Board\nSecondary School Certificate Examination March 2014\nStatement of Marks"
        assertEquals("Class 10 marksheet", DocCatalog.titleFor(ssc, null))
        assertEquals("MBA", DocCatalog.titleFor("Master of Business Administration (Finance)", null))
        assertNull(DocCatalog.courseIn("Certificate of participation in the science fair"))
        assertEquals("Sports", DocCatalog.titleFor("District level 100 m race", DocCatalog.certificates.first { it.label == "Sports" }))
    }

    @Test fun thePickerFindsTypesByEverydayWords() {
        assertEquals("Aadhaar", DocCatalog.search(DocCatalog.documents, "adhar").first().label)
        assertEquals("Driving licence", DocCatalog.search(DocCatalog.documents, "license").first().label)
        assertEquals("Class 10 marksheet", DocCatalog.search(DocCatalog.certificates, "ssc").first().label)
        assertEquals(2, DocCatalog.documents.first { it.label == "Aadhaar" }.sides)
    }

    @Test fun theReportHasNoStampAndIsReadable() {
        val doc = ReportDoc("Family summary", "Ravi Shah, made on this phone", listOf(
            ReportSection("Banking", listOf(ReportBlock("SBI savings", "Account ending 4821", listOf(ReportRow("Account number", "XXXX XXXX 4821"), ReportRow("IFSC", "SBIN0001234"), ReportRow("Branch address", "Navrangpura branch, Ahmedabad 380009, near the old post office"))))),
            ReportSection("Insurance", (1..14).map { i -> ReportBlock("Policy $i", null, listOf(ReportRow("Sum assured", "Rs 25,00,000"), ReportRow("Nominee", "Meera"))) }),
        ))
        val bytes = PdfWriter.write(ApplicationProvider.getApplicationContext(), doc, null)
        java.io.File(System.getProperty("zv.shotDir") ?: "build/screenshots").apply { mkdirs() }.resolve("report_sample.pdf").writeBytes(bytes)
        val text = com.tom_roush.pdfbox.pdmodel.PDDocument.load(bytes).use { d -> assertTrue(d.numberOfPages >= 2); com.tom_roush.pdfbox.text.PDFTextStripper().getText(d) }
        assertFalse(text.contains("PREPARED", ignoreCase = true))
        assertTrue(text.contains("Zeus Vault"))
        assertTrue(text.contains("Page 1 of"))
    }
}
