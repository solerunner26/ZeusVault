package com.zeusvault.core

import com.zeusvault.core.brand.Brands
import com.zeusvault.core.schema.CardNetwork
import com.zeusvault.core.schema.CardNetworks
import com.zeusvault.core.schema.Check
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.Validators
import com.zeusvault.ui.theme.AppearanceSettings
import com.zeusvault.ui.theme.ThemeMode
import com.zeusvault.ui.theme.isDarkAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class ValidatorsAndFormatTest {
    @Test fun pan() {
        assertNull(Validators.validate(Check.PAN, "abcde1234f"))
        assertNotNull(Validators.validate(Check.PAN, "ABCD1234F"))
        assertEquals("ABCDE1234F", Validators.normalise(Check.PAN, "abcde 1234f"))
    }

    @Test fun aadhaarUsesVerhoeff() {
        val base = "23456789012"
        val valid = base + Validators.verhoeffDigit(base)
        assertNull(Validators.validate(Check.AADHAAR, valid))
        val wrong = base + ((Validators.verhoeffDigit(base) + 1) % 10)
        assertNotNull(Validators.validate(Check.AADHAAR, wrong))
        assertNotNull(Validators.validate(Check.AADHAAR, "123456789012"))
        assertEquals("XXXX XXXX ${valid.takeLast(4)}", Validators.maskAadhaar(valid))
    }

    @Test fun indianIds() {
        assertNull(Validators.validate(Check.VOTER_ID, "ABC1234567"))
        assertNull(Validators.validate(Check.PASSPORT, "K1234567"))
        assertNull(Validators.validate(Check.IFSC, "SBIN0001234"))
        assertEquals("IFSC has 11 characters, like SBIN0001234", Validators.validate(Check.IFSC, "SBIN00123"))
        assertNull(Validators.validate(Check.MICR, "380002011"))
        assertNull(Validators.validate(Check.PRAN, "110012345678"))
        assertNull(Validators.validate(Check.PIN_CODE, "380009"))
        assertNotNull(Validators.validate(Check.PIN_CODE, "080009"))
        assertNull(Validators.validate(Check.PHONE, "+91 98250 12345"))
        assertNotNull(Validators.validate(Check.PHONE, "5825012345"))
        assertNull(Validators.validate(Check.UPI, "name@oksbi"))
        assertNotNull(Validators.validate(Check.UPI, "name.oksbi"))
        assertNull(Validators.validate(Check.VEHICLE_REG, "GJ01AB1234"))
        assertNull(Validators.validate(Check.VEHICLE_REG, "22BH1234AA"))
        assertNull(Validators.validate(Check.MONTH_YEAR, "08/29"))
        assertNotNull(Validators.validate(Check.MONTH_YEAR, "13/29"))
        assertNull(Validators.validate(Check.EMAIL, "meera@example.com"))
        assertNull(Validators.validate(Check.PAN, ""))
    }

    @Test fun luhnAndNetworks() {
        assertTrue(Validators.luhnValid("4111111111111111"))
        assertFalse(Validators.luhnValid("4111111111111112"))
        assertNull(Validators.validate(Check.CARD, "4111 1111 1111 1111"))
        assertEquals(CardNetwork.VISA, CardNetworks.detect("4704"))
        assertEquals(CardNetwork.MASTERCARD, CardNetworks.detect("5412"))
        assertEquals(CardNetwork.MASTERCARD, CardNetworks.detect("2221 00"))
        assertEquals(CardNetwork.RUPAY, CardNetworks.detect("6521"))
        assertEquals(CardNetwork.RUPAY, CardNetworks.detect("508500"))
        assertEquals(CardNetwork.AMEX, CardNetworks.detect("3714"))
        assertEquals(CardNetwork.DINERS, CardNetworks.detect("3056"))
        assertEquals(CardNetwork.JCB, CardNetworks.detect("3540"))
        assertEquals(CardNetwork.RUPAY, CardNetworks.detect("3530")) // shared range defaults to RuPay
        assertEquals(CardNetwork.DISCOVER, CardNetworks.detect("6445"))
        assertNull(CardNetworks.detect("9"))
    }

    @Test fun money() {
        assertEquals("₹1,23,45,678", Fmt.money("12345678"))
        assertEquals("₹24,580", Fmt.money(BigDecimal("24580")))
        assertEquals("₹63,182.39", Fmt.money("63182.39"))
        assertEquals("₹1.42 Cr", Fmt.compact(BigDecimal("14200000")))
        assertEquals("₹44.2 L", Fmt.compact(BigDecimal("4420000")))
        assertEquals("₹46,790", Fmt.compact(BigDecimal("46790")))
        assertEquals("-₹5,000", Fmt.compact(BigDecimal("-5000")))
        assertEquals("-₹1,505", Fmt.money(BigDecimal("-1505")))
    }

    @Test fun dates() {
        val today = LocalDate.of(2026, 12, 15)
        assertEquals("In 3 days", Fmt.relative(today.plusDays(3), today))
        assertEquals("2 days late", Fmt.relative(today.minusDays(2), today))
        assertEquals("Today", Fmt.relative(today, today))
        assertEquals("20 Dec", Fmt.dayMonth("2026-12-20"))
        assertEquals("22nd", Fmt.ordinal(22))
        assertEquals("11th", Fmt.ordinal(11))
        assertEquals(YearMonth.of(2029, 8), Fmt.parseMonthYear("08/29"))
    }

    @Test fun brandsMatchAliases() {
        assertEquals("sbi", Brands.match("State Bank of India")?.key)
        assertEquals("sbi", Brands.match("SBI Savings")?.key)
        assertEquals("hdfc", Brands.match("HDFC NetBanking")?.key)
        assertEquals("lic", Brands.match("LIC")?.key)
        assertEquals("sbi", Brands.bankForUpiHandle("me@sbi")?.key)
        assertNull(Brands.bankForUpiHandle("me@okhdfcbank"))
        assertEquals("gpay", Brands.appForUpiHandle("me@okhdfcbank")?.key)
        assertEquals("google", Brands.byDomain("accounts.google.com")?.key)
        assertEquals("RK", Brands.monogram("Raju Kirana").text)
        assertTrue(Brands.all.size > 120)
        assertEquals(Brands.all.size, Brands.all.map { it.key }.toSet().size)
    }

    @Test fun themeFollowsTheClock() {
        val auto = AppearanceSettings()
        assertFalse(isDarkAt(LocalTime.of(12, 0), auto, false))
        assertTrue(isDarkAt(LocalTime.of(19, 0), auto, false))
        assertTrue(isDarkAt(LocalTime.of(5, 0), auto, false))
        assertFalse(isDarkAt(LocalTime.of(6, 30), auto, false))
        assertTrue(isDarkAt(LocalTime.of(18, 30), auto, false))
        assertTrue(isDarkAt(LocalTime.NOON, auto.copy(followSystem = true), true))
        assertTrue(isDarkAt(LocalTime.NOON, auto.copy(mode = ThemeMode.DARK), false))
        assertFalse(isDarkAt(LocalTime.MIDNIGHT, auto.copy(mode = ThemeMode.LIGHT), true))
    }

    @Test fun expiryAddsTheSlashAsYouType() {
        var v = ""
        for (ch in "1131") v = Fmt.expiryInput(v, v + ch)
        assertEquals("11/31", v)
        assertEquals("08/", Fmt.expiryInput("", "8"))
        assertEquals("1", Fmt.expiryInput("", "1"))
        assertEquals("11/", Fmt.expiryInput("1", "11"))
        assertEquals("11", Fmt.expiryInput("11/", "11"))            // backspace over the slash
        assertEquals("11/3", Fmt.expiryInput("11/31", "11/3"))
        assertEquals("11/31", Fmt.expiryInput("", "11/2031"))       // pasted with a 4-digit year
        assertEquals("08/29", Fmt.expiryInput("", "8/29"))
        assertEquals("11/31", Fmt.expiryInput("11/31", "11/319"))   // no fifth digit
        assertNull(Validators.validate(Check.MONTH_YEAR, Fmt.expiryInput("", "1131")))
    }

    @Test fun amountsGoBackIntoFieldsWithoutTrailingZeros() {
        assertEquals("1505", Fmt.editable(BigDecimal("1505.00")))
        assertEquals("18490.5", Fmt.editable(BigDecimal("18490.50")))
        assertEquals("100000", Fmt.editable(BigDecimal("1E+5")))
        assertEquals("0", Fmt.editable(BigDecimal("0.00")))
    }

    @Test fun amountTypingKeepsOneDotAndTwoDecimals() {
        assertEquals("12.", Fmt.amountInput("12."))
        assertEquals("12.05", Fmt.amountInput("12.05"))
        assertEquals("12.05", Fmt.amountInput("12.059"))
        assertEquals("1.23", Fmt.amountInput("1.2.3"))
        assertEquals("150000", Fmt.amountInput("1,50,000"))
        assertEquals("", Fmt.amountInput("abc"))
    }

    @Test fun datesAreTypedDayMonthYearWithDashesAddedForYou() {
        assertEquals("07091985", Fmt.dateInput("07091985"))
        assertEquals("07-09-1985", Fmt.dateShown(Fmt.dateInput("07091985")))
        assertEquals(LocalDate.of(1985, 9, 7), Fmt.dateFromDigits(Fmt.dateInput("07091985")))
        // Separators the person types are ignored, whatever they are.
        assertEquals("07091985", Fmt.dateInput("07/09/1985"))
        assertEquals("07091985", Fmt.dateInput("07-09-1985"))
        assertEquals("07091985", Fmt.dateInput("07.09.1985"))
        // A day starting above 3 or a month starting above 1 gets its 0.
        assertEquals("04", Fmt.dateInput("4"))
        assertEquals("0405", Fmt.dateInput("045"))
        assertEquals("07091985", Fmt.dateInput("7-9-1985"))
        assertEquals("3112", Fmt.dateInput("3112"))
        // Never more than 8 digits.
        assertEquals("07091985", Fmt.dateInput("070919851"))
        // Shown as typed so far.
        assertEquals("", Fmt.dateShown(""))
        assertEquals("0", Fmt.dateShown("0"))
        assertEquals("07-", Fmt.dateShown("07"))
        assertEquals("07-0", Fmt.dateShown("070"))
        assertEquals("07-09-", Fmt.dateShown("0709"))
        assertEquals("07-09-19", Fmt.dateShown("070919"))
    }

    @Test fun storedDatesRoundTripThroughTheTypedForm() {
        assertEquals("07091985", Fmt.dateDigits("1985-09-07"))
        assertEquals("07-09-1985", Fmt.dateTyped("1985-09-07"))
        assertEquals("", Fmt.dateDigits(""))
        assertEquals("", Fmt.dateDigits(null))
        assertEquals("1985-09-07", Fmt.dateFromDigits(Fmt.dateDigits("1985-09-07")).toString())
    }

    @Test fun typedDateProblemsSayWhatIsWrong() {
        assertNull(Fmt.dateProblem(""))
        assertNull(Fmt.dateProblem("07091985"))
        assertNull(Fmt.dateProblem("29022024"))                           // leap year
        assertEquals("Day must be 01 to 31", Fmt.dateProblem("00"))
        assertEquals("Month must be 01 to 12", Fmt.dateProblem("0713"))
        assertEquals("Month must be 01 to 12", Fmt.dateProblem("0700"))
        assertEquals("Enter the full date, like 07-09-1985", Fmt.dateProblem("070919"))
        assertEquals("That month doesn't have day 31", Fmt.dateProblem("31042026"))
        assertEquals("That month doesn't have day 29", Fmt.dateProblem("29022026"))
        assertEquals("Year must be 1900 or later", Fmt.dateProblem("07090985"))
        assertNull(Fmt.dateFromDigits("31042026"))
        assertNull(Fmt.dateFromDigits("0709"))
    }
}
