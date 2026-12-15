package com.zeusvault.sms

import com.zeusvault.core.sms.Dedupe
import com.zeusvault.core.sms.Direction
import com.zeusvault.core.sms.Merchants
import com.zeusvault.core.sms.Method
import com.zeusvault.core.sms.ParseResult
import com.zeusvault.core.sms.ParsedTxn
import com.zeusvault.core.sms.SmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class SmsParserTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val received = ZonedDateTime.of(2026, 12, 15, 18, 5, 0, 0, zone).toInstant().toEpochMilli()

    private fun ok(sender: String, body: String): ParsedTxn {
        val r = SmsParser.parse(sender, body, received, zone)
        assertTrue("Expected Ok but got $r", r is ParseResult.Ok)
        return (r as ParseResult.Ok).txn
    }

    private fun any(sender: String, body: String): ParsedTxn {
        return when (val r = SmsParser.parse(sender, body, received, zone)) {
            is ParseResult.Ok -> r.txn
            is ParseResult.Partial -> r.txn
            is ParseResult.Skipped -> throw AssertionError("Skipped: ${r.reason}")
        }
    }

    @Test
    fun `RBL worked example from the plan`() {
        val t = ok(
            "JD-RBLBNK",
            "INR 1,505.00 spent at BLINKIT on RBL Bank credit card (4295) on 15-12-2026. AVL limit- INR 63,182.39 Not you? Call 18004190610",
        )
        assertEquals(Direction.DEBIT, t.direction)
        assertEquals(BigDecimal("1505.00"), t.amount)
        assertEquals("Blinkit", t.payee)
        assertEquals("Groceries", t.category)
        assertEquals("rbl", t.bankKey)
        assertEquals("4295", t.last4)
        assertEquals(Method.CREDIT_CARD, t.method)
        assertEquals(LocalDate.of(2026, 12, 15), t.date)
        assertEquals(BigDecimal("63182.39"), t.availableLimit)
        assertEquals("rbl_card", t.template)
        assertFalse(t.needsReview)
    }

    @Test
    fun `generic patterns alone give the same answer for the RBL alert`() {
        val body = "INR 1,505.00 spent at BLINKIT on RBL Bank credit card (4295) on 15-12-2026. AVL limit- INR 63,182.39 Not you? Call 18004190610"
        // Remove templates' advantage by changing the bank words so no template matches.
        val t = any("JD-RBLBNK", body.replace("RBL Bank credit card", "your credit card"))
        assertEquals(BigDecimal("1505.00"), t.amount)
        assertEquals("4295", t.last4)
        assertEquals("Blinkit", t.payee)
        assertEquals(Direction.DEBIT, t.direction)
    }

    @Test
    fun `HDFC UPI debit`() {
        val t = ok("VM-HDFCBK", "Sent Rs.250.00 From HDFC Bank A/C *7730 To SWIGGY On 14/12/26 Ref 434512345678 Not You? Call 18002586161/SMS BLOCK UPI to 7308080808")
        assertEquals(BigDecimal("250.00"), t.amount)
        assertEquals("Food", t.category)
        assertEquals(Method.UPI, t.method)
        assertEquals("7730", t.last4)
        assertEquals("434512345678", t.reference)
        assertEquals(LocalDate.of(2026, 12, 14), t.date)
    }

    @Test
    fun `HDFC card spend`() {
        val t = ok("AD-HDFCBK", "Spent Rs.2149 On HDFC Bank Card 1184 At AMAZON On 2026-12-12:14:22:10.Not You? To Block+Reissue Call 18002323232/SMS BLOCK CC 1184 to 7308080808")
        assertEquals(BigDecimal("2149.00"), t.amount)
        assertEquals("Amazon", t.payee)
        assertEquals("Shopping", t.category)
        assertEquals("1184", t.last4)
    }

    @Test
    fun `SBI UPI debit uses bare amount`() {
        val t = ok("AD-SBIINB", "Dear UPI user A/C X4821 debited by 450.0 on date 14Dec26 trf to ZOMATO Refno 434598765432. If not u? call 1800111109. -SBI")
        assertEquals(BigDecimal("450.00"), t.amount)
        assertEquals("Zomato", t.payee)
        assertEquals("Food", t.category)
        assertEquals("4821", t.last4)
        assertEquals("434598765432", t.reference)
        assertEquals("sbi", t.bankKey)
    }

    @Test
    fun `salary credit is income and balance is not the amount`() {
        val t = any("BX-SBIINB", "Dear Customer, Your A/C XXXXX4821 has been credited with Rs.86,500.00 on 01-12-2026 by NEFT. Avl Bal Rs 1,02,345.20 -SBI")
        assertEquals(Direction.CREDIT, t.direction)
        assertEquals(BigDecimal("86500.00"), t.amount)
        assertEquals(BigDecimal("102345.20"), t.balance)
        assertEquals("Income", t.category)
        assertEquals(Method.NETBANKING, t.method)
    }

    @Test
    fun `ICICI card spend`() {
        val t = ok("VK-ICICIB", "INR 9,870.00 spent using ICICI Bank Card XX3005 on 13-Dec-26 on ICICI LOMBARD. Avl Limit: INR 1,20,000.00. If not you, call 1800 2662/SMS BLOCK 3005 to 9215676766.")
        assertEquals(BigDecimal("9870.00"), t.amount)
        assertEquals("Insurance", t.category)
        assertEquals(LocalDate.of(2026, 12, 13), t.date)
        assertEquals(BigDecimal("120000.00"), t.availableLimit)
    }

    @Test
    fun `Axis card spend`() {
        val t = ok("AX-AXISBK", "Spent INR 499 Axis Bank Card no. XX7712 14-12-26 20:11:05 IST NETFLIX Avl Limit: INR 45000 Not you? SMS BLOCK 7712 to 919951860002 - Axis Bank")
        assertEquals(BigDecimal("499.00"), t.amount)
        assertEquals("Entertainment", t.category)
        assertEquals("7712", t.last4)
    }

    @Test
    fun `Kotak UPI keeps the payee handle`() {
        val t = ok("JM-KOTAKB", "Sent Rs.120.00 from Kotak Bank AC X9922 to uber@axis on 14-12-26.UPI Ref 434512398765. Not you, https://kotak.com/KBANKT/Fraud")
        assertEquals(BigDecimal("120.00"), t.amount)
        assertEquals("Travel", t.category)
        assertEquals("434512398765", t.reference)
    }

    @Test
    fun `refund is a credit`() {
        val t = any("AD-HDFCBK", "Rs.2,149.00 refunded to your HDFC Bank Credit Card 1184 by AMAZON on 15-12-26")
        assertEquals(Direction.CREDIT, t.direction)
        assertEquals("1184", t.last4)
    }

    @Test
    fun `card bill payment is a transfer, not income`() {
        val t = any("JD-RBLBNK", "Payment of Rs 12,340.00 received towards your RBL Bank credit card ending 4295 on 21-12-2026")
        assertTrue(t.isCardPayment)
        assertEquals(Direction.CREDIT, t.direction)
        assertEquals("Transfers", t.category)
        assertEquals("4295", t.last4)
    }

    @Test
    fun `ATM withdrawal is cash`() {
        val t = any("AD-SBIINB", "Rs.5000 withdrawn at ATM S1AN000123 from A/c XX4821 on 10-12-2026. Avl Bal Rs 45,210.00")
        assertEquals(Method.CASH, t.method)
        assertEquals("Cash", t.category)
        assertEquals(BigDecimal("5000.00"), t.amount)
    }

    @Test
    fun `OTP messages are dropped before parsing`() {
        val r = SmsParser.parse("AD-HDFCBK", "123456 is your OTP for txn of Rs 500 at AMAZON on HDFC Bank card 1184. Do not share it with anyone.", received, zone)
        assertTrue(r is ParseResult.Skipped)
        assertEquals("otp", (r as ParseResult.Skipped).reason)
    }

    @Test
    fun `promotions without a debit or credit word are dropped`() {
        val r = SmsParser.parse("AD-HDFCBK", "Get cashback upto Rs 500 on your HDFC card! Apply now for a pre-approved loan.", received, zone)
        assertTrue(r is ParseResult.Skipped)
    }

    @Test
    fun `unknown senders are ignored`() {
        val r = SmsParser.parse("AD-RANDOM", "Rs 500 debited from A/c 1234", received, zone)
        assertTrue(r is ParseResult.Skipped)
    }

    @Test
    fun `unknown payee goes to needs review`() {
        val r = SmsParser.parse("VM-HDFCBK", "Rs.640.00 debited from a/c **7730 on 12-12-26 to VPA mehta.s99@okaxis. UPI Ref 434500001111", received, zone)
        assertTrue(r is ParseResult.Partial)
        val t = (r as ParseResult.Partial).txn
        assertTrue(t.needsReview)
        assertEquals("mehta.s99@okaxis", t.payee)
    }

    @Test
    fun `known merchant inside a UPI handle is categorised`() {
        val t = any("VM-HDFCBK", "Rs.640.00 debited from a/c **7730 on 12-12-26 to VPA rajukirana99@okaxis. UPI Ref 434500001112")
        assertEquals("Groceries", t.category)
    }

    @Test
    fun `payee cleanup strips noise and title-cases`() {
        assertEquals("Raju Kirana", SmsParser.cleanPayee("UPI-RAJU KIRANA PVT LTD AHMEDABAD 99812"))
        assertEquals("Swiggy", SmsParser.cleanPayee("POS SWIGGY BANGALORE IN"))
    }

    @Test
    fun `date formats`() {
        assertEquals(LocalDate.of(2026, 12, 14), SmsParser.parseDate("14Dec26"))
        assertEquals(LocalDate.of(2026, 12, 14), SmsParser.parseDate("14-12-2026"))
        assertEquals(LocalDate.of(2026, 12, 14), SmsParser.parseDate("14/12/26"))
        assertEquals(LocalDate.of(2026, 12, 13), SmsParser.parseDate("13-Dec-26"))
        assertNull(SmsParser.parseDate("99-99-99"))
    }

    @Test
    fun `card digits are never read as a date`() {
        val t = any("JD-RBLBNK", "Payment of Rs 12,340.00 received towards your RBL Bank credit card ending 4295 on 21-12-2026")
        assertEquals(LocalDate.of(2026, 12, 21), t.date)
        val u = any("JD-RBLBNK", "Payment of Rs 500.00 received towards your RBL Bank credit card ending 4295")
        assertNull(u.date)
    }

    @Test
    fun `merchant table covers the plan's examples`() {
        assertEquals("Food", Merchants.categorise("Swiggy"))
        assertEquals("Food", Merchants.categorise("Zomato"))
        assertEquals("Travel", Merchants.categorise("Uber"))
        assertEquals("Travel", Merchants.categorise("Ola"))
        assertEquals("Travel", Merchants.categorise("IRCTC"))
        assertEquals("Bills", Merchants.categorise("Jio"))
        assertEquals("Bills", Merchants.categorise("Airtel"))
        assertEquals("Shopping", Merchants.categorise("Flipkart"))
        assertEquals("Groceries", Merchants.categorise("Zepto"))
        assertEquals("Groceries", Merchants.categorise("Amazon Fresh"))
        assertNull(Merchants.categorise("Some Unknown Shop"))
        assertTrue(Merchants.size > 300)
    }

    @Test
    fun `duplicates by reference or amount within ten minutes`() {
        val a = Dedupe.Key(150_500, "4295", received, null)
        assertTrue(Dedupe.isDuplicate(Dedupe.Key(150_500, "4295", received + 5 * 60_000, null), listOf(a)))
        assertFalse(Dedupe.isDuplicate(Dedupe.Key(150_500, "4295", received + 11 * 60_000, null), listOf(a)))
        assertFalse(Dedupe.isDuplicate(Dedupe.Key(150_500, "1111", received + 60_000, null), listOf(a)))
        assertTrue(Dedupe.isDuplicate(Dedupe.Key(1, null, 0, "REF123456"), listOf(Dedupe.Key(2, null, 999_999_999, "REF123456"))))
    }

    @Test
    fun `sender header prefix is stripped`() {
        assertNotNull(com.zeusvault.core.brand.Brands.bySender("AD-SBIINB"))
        assertEquals("hdfc", com.zeusvault.core.brand.Brands.bySender("VM-HDFCBK")?.key)
        assertEquals("rbl", com.zeusvault.core.brand.Brands.bySender("JD-RBLBNK-S")?.key)
        assertEquals("sbi", com.zeusvault.core.brand.Brands.bySender("ATMSBI")?.key)
    }
}
