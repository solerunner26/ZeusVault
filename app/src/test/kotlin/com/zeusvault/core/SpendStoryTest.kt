package com.zeusvault.core

import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.domain.SpendStory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** The Expenses page's numbers: day by day, against last month, projection, categories, insights. */
class SpendStoryTest {
    private var id = 1L
    private fun spend(day: LocalDate, rupees: Int, category: String = "Food", method: String = "UPI", payee: String = "Swiggy", credit: Boolean = false, transfer: Boolean = false) =
        ExpenseEntity(
            id = id++, amountPaise = rupees * 100L, direction = if (credit) "CREDIT" else "DEBIT", payee = payee, payeeKey = payee.lowercase(),
            category = category, method = method, source = "SMS", timestamp = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), isTransfer = transfer,
        )

    private val dec = YearMonth.of(2026, 12)
    private val today = LocalDate.of(2026, 12, 16)   // a Wednesday

    private fun d(m: Int, day: Int) = LocalDate.of(2026, m, day)

    @Test fun totalsLeaveOutTransfersAndCompareLikeWithLike() {
        val thisMonth = listOf(
            spend(d(12, 1), 1000, "Groceries", payee = "DMart"),
            spend(d(12, 2), 500),
            spend(d(12, 10), 2000, "Shopping", "CREDIT_CARD", "Croma"),
            spend(d(12, 12), 50_000, "Transfers", transfer = true, payee = "Own SBI"),
            spend(d(12, 14), 86_500, "Income", credit = true, payee = "Salary"),
        )
        val lastMonth = listOf(
            spend(d(11, 3), 1000, "Groceries", payee = "DMart"),
            spend(d(11, 15), 1000),
            spend(d(11, 25), 9000, "Shopping", "CREDIT_CARD", "Amazon"),   // after the 16th: not "the same point"
        )
        val s = SpendStory.build(dec, thisMonth, lastMonth, today)
        assertEquals(BigDecimal("3500.00"), s.spent)
        assertEquals(BigDecimal("86500.00"), s.received)
        assertEquals(16, s.daysCounted)
        assertEquals(16, s.cumulative.size)
        assertEquals(BigDecimal("3500.00"), s.cumulative.last())
        assertEquals(BigDecimal("2000.00"), s.lastSamePoint)
        assertEquals(75, s.changePct)                            // 3500 against 2000 by the 16th
        assertEquals(BigDecimal("6781"), s.projected)            // 3500 × 31 / 16
        assertEquals(listOf("Shopping", "Groceries", "Food"), s.categories.map { it.name })
        assertEquals(0.5714f, s.categories.first().share, 0.001f)
        assertEquals(listOf("Cards", "UPI"), s.methods.map { it.label })
        assertEquals("Croma", s.payees.first().name)
        assertEquals(BigDecimal("1000.00"), s.daily[0])
        assertEquals(BigDecimal.ZERO, s.daily[2])
    }

    @Test fun aPastMonthComparesWholeMonthsAndHasNoProjection() {
        val nov = YearMonth.of(2026, 11)
        val s = SpendStory.build(nov, listOf(spend(d(11, 3), 3000, "Food")), listOf(spend(d(10, 30), 1000, "Food")), today)
        assertEquals(30, s.daysCounted)
        assertNull(s.projected)
        assertEquals(200, s.changePct)
        assertTrue(s.insights.any { it.kind == SpendStory.Insight.Kind.UP && it.text == "Food is up 200% on October" })
    }

    @Test fun insightsNameTheBigSpendWeekendsAndQuietDays() {
        // Weekends in Dec 2026 up to the 16th: 5-6 and 12-13.
        val spends = listOf(
            spend(d(12, 5), 3000, "Entertainment", payee = "PVR"), spend(d(12, 6), 2500, "Food"),
            spend(d(12, 12), 2000, "Food"), spend(d(12, 13), 2500, "Shopping"),
            spend(d(12, 1), 300), spend(d(12, 2), 200), spend(d(12, 8), 400), spend(d(12, 9), 300), spend(d(12, 15), 200),
        )
        val s = SpendStory.build(dec, spends, emptyList(), today)
        assertTrue(s.insights.toString(), s.insights.any { it.kind == SpendStory.Insight.Kind.BIG && it.text.startsWith("Biggest spend: PVR") })
        assertTrue(s.insights.toString(), s.insights.any { it.kind == SpendStory.Insight.Kind.WEEKEND })
        assertTrue(s.insights.toString(), s.insights.any { it.kind == SpendStory.Insight.Kind.QUIET && it.text == "7 no-spend days so far" })
        assertNull("no comparison without last month", s.changePct)
    }

    @Test fun anEmptyMonthIsCalm() {
        val s = SpendStory.build(dec, emptyList(), emptyList(), today)
        assertEquals(BigDecimal.ZERO, s.spent)
        assertTrue(s.categories.isEmpty() && s.methods.isEmpty() && s.payees.isEmpty() && s.insights.isEmpty())
        assertNull(s.projected)
    }
}
