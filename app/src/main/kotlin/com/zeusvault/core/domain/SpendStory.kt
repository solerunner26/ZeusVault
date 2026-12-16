package com.zeusvault.core.domain

import com.zeusvault.core.data.ExpenseEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Everything the Expenses page shows about a month, worked out in one pure function so it can be
 * tested: day by day, the month so far against the same point last month, where it's heading,
 * categories, payment methods, top payees and a few plain-language insights. Transfers between
 * your own accounts never count as spending; refunds are netted within their category.
 */
object SpendStory {
    data class Category(val name: String, val amount: BigDecimal, val share: Float, val count: Int, val before: BigDecimal)
    data class Method(val label: String, val amount: BigDecimal, val share: Float)
    data class Payee(val name: String, val amount: BigDecimal, val count: Int)
    data class Insight(val kind: Kind, val text: String) { enum class Kind { UP, DOWN, BIG, WEEKEND, QUIET, PACE } }

    data class Story(
        val month: YearMonth,
        val spent: BigDecimal,
        val received: BigDecimal,
        /** Spending on each day of the month, index 0 = the 1st. */
        val daily: List<BigDecimal>,
        /** Running total by day, this month (up to today for the current month) and all of last month. */
        val cumulative: List<BigDecimal>,
        val lastCumulative: List<BigDecimal>,
        /** Spent by this day last month, to compare like with like. */
        val lastSamePoint: BigDecimal,
        /** Percent change against the same point last month; null when last month had nothing. */
        val changePct: Int?,
        /** Where the month is heading at today's pace; only for the current month after 5 days. */
        val projected: BigDecimal?,
        val daysCounted: Int,
        val categories: List<Category>,
        val methods: List<Method>,
        val payees: List<Payee>,
        val insights: List<Insight>,
        val biggest: ExpenseEntity?,
    )

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private fun ExpenseEntity.day(): LocalDate = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
    private fun ExpenseEntity.rupees(): BigDecimal = BigDecimal.valueOf(amountPaise, 2)
    private fun spends(l: List<ExpenseEntity>) = l.filter { it.direction == "DEBIT" && !it.isTransfer }

    fun methodLabel(method: String): String = when (method) {
        "UPI" -> "UPI"
        "CREDIT_CARD", "DEBIT_CARD" -> "Cards"
        "CASH" -> "Cash"
        "NETBANKING" -> "Net banking"
        else -> "Other"
    }

    fun build(month: YearMonth, thisMonth: List<ExpenseEntity>, lastMonth: List<ExpenseEntity>, today: LocalDate): Story {
        val days = month.lengthOfMonth()
        val current = YearMonth.from(today) == month
        val counted = when {
            current -> today.dayOfMonth
            month.isAfter(YearMonth.from(today)) -> 0
            else -> days
        }
        val out = spends(thisMonth)
        val outBefore = spends(lastMonth)
        val daily = MutableList(days) { BigDecimal.ZERO }
        out.forEach { e -> val d = e.day(); if (YearMonth.from(d) == month) daily[d.dayOfMonth - 1] = daily[d.dayOfMonth - 1] + e.rupees() }
        val last = month.minusMonths(1)
        val lastDaily = MutableList(last.lengthOfMonth()) { BigDecimal.ZERO }
        outBefore.forEach { e -> val d = e.day(); if (YearMonth.from(d) == last) lastDaily[d.dayOfMonth - 1] = lastDaily[d.dayOfMonth - 1] + e.rupees() }
        fun running(l: List<BigDecimal>) = l.runningFold(BigDecimal.ZERO, BigDecimal::add).drop(1)
        val cumulative = running(daily).take(counted.coerceAtLeast(0))
        val lastCumulative = running(lastDaily)

        val byCategory = Budgets.spendByCategory(thisMonth)
        val byCategoryBefore = Budgets.spendByCategory(lastMonth.let { l -> if (current) l.filter { it.day().dayOfMonth <= today.dayOfMonth } else l })
        val spent = byCategory.values.fold(BigDecimal.ZERO, BigDecimal::add)
        val received = thisMonth.filter { it.direction == "CREDIT" && !it.isTransfer }.fold(BigDecimal.ZERO) { a, e -> a + e.rupees() }
        val samePoint = if (current) lastCumulative.getOrElse((today.dayOfMonth - 1).coerceAtMost(lastCumulative.lastIndex)) { BigDecimal.ZERO }
            else lastCumulative.lastOrNull() ?: BigDecimal.ZERO
        val change = if (samePoint.signum() > 0) spent.subtract(samePoint).multiply(BigDecimal(100)).divide(samePoint, 0, RoundingMode.HALF_UP).toInt() else null
        val projected = if (current && today.dayOfMonth >= 5 && spent.signum() > 0)
            spent.multiply(BigDecimal(days)).divide(BigDecimal(today.dayOfMonth), 0, RoundingMode.HALF_UP) else null

        val counts = out.groupingBy { it.category }.eachCount()
        val categories = byCategory.entries.sortedByDescending { it.value }.map { (k, v) ->
            Category(k, v, if (spent.signum() > 0) v.toFloat() / spent.toFloat() else 0f, counts[k] ?: 0, byCategoryBefore[k] ?: BigDecimal.ZERO)
        }
        val methods = out.groupBy { methodLabel(it.method) }.map { (k, l) -> k to l.fold(BigDecimal.ZERO) { a, e -> a + e.rupees() } }
            .sortedByDescending { it.second }.let { l ->
                val total = l.fold(BigDecimal.ZERO) { a, p -> a + p.second }
                l.map { (k, v) -> Method(k, v, if (total.signum() > 0) v.toFloat() / total.toFloat() else 0f) }
            }
        val payees = out.groupBy { it.payee.trim() }.map { (k, l) -> Payee(k, l.fold(BigDecimal.ZERO) { a, e -> a + e.rupees() }, l.size) }
            .sortedByDescending { it.amount }.take(8)
        val biggest = out.maxByOrNull { it.amountPaise }

        val insights = mutableListOf<Insight>()
        // The category that moved most against last month (at least ₹500 and 20%).
        categories.filter { it.before.signum() > 0 }.map { c ->
            c to c.amount.subtract(c.before).multiply(BigDecimal(100)).divide(c.before, 0, RoundingMode.HALF_UP).toInt()
        }.filter { (c, pct) -> kotlin.math.abs(pct) >= 20 && c.amount.subtract(c.before).abs() >= BigDecimal(500) }
            .maxByOrNull { kotlin.math.abs(it.second) }?.let { (c, pct) ->
                insights += if (pct > 0) Insight(Insight.Kind.UP, "${c.name} is up $pct% on ${if (current) "this time last month" else last.month.title()}")
                else Insight(Insight.Kind.DOWN, "${c.name} is down ${-pct}% on ${if (current) "this time last month" else last.month.title()}")
            }
        biggest?.takeIf { it.amountPaise >= 100_000 }?.let { e ->
            insights += Insight(Insight.Kind.BIG, "Biggest spend: ${e.payee}, ${money(e.rupees())} on ${e.day().dayOfMonth} ${e.day().month.title().take(3)}")
        }
        // Weekends against weekdays, per day, over the days counted.
        if (counted >= 10) {
            val (we, wd) = (1..counted).map { month.atDay(it) }.partition { it.dayOfWeek == DayOfWeek.SATURDAY || it.dayOfWeek == DayOfWeek.SUNDAY }
            val weAvg = we.takeIf { it.isNotEmpty() }?.let { l -> l.fold(BigDecimal.ZERO) { a, d -> a + daily[d.dayOfMonth - 1] }.divide(BigDecimal(l.size), 0, RoundingMode.HALF_UP) }
            val wdAvg = wd.takeIf { it.isNotEmpty() }?.let { l -> l.fold(BigDecimal.ZERO) { a, d -> a + daily[d.dayOfMonth - 1] }.divide(BigDecimal(l.size), 0, RoundingMode.HALF_UP) }
            if (weAvg != null && wdAvg != null && wdAvg.signum() > 0 && weAvg >= wdAvg.multiply(BigDecimal("1.5")))
                insights += Insight(Insight.Kind.WEEKEND, "Weekends cost ${weAvg.divide(wdAvg, 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}× a weekday (${money(weAvg)} a day)")
            val quiet = (0 until counted).count { daily[it].signum() == 0 }
            if (quiet >= 3 && spent.signum() > 0) insights += Insight(Insight.Kind.QUIET, "$quiet no-spend days so far")
        }
        if (projected != null && samePoint.signum() > 0) {
            val lastTotal = lastCumulative.lastOrNull() ?: BigDecimal.ZERO
            if (lastTotal.signum() > 0) insights += Insight(Insight.Kind.PACE, "At this pace the month ends near ${money(projected)} (${last.month.title()}: ${money(lastTotal)})")
        }

        return Story(month, spent, received, daily, cumulative, lastCumulative, samePoint, change, projected, counted, categories, methods, payees, insights, biggest)
    }

    private fun java.time.Month.title() = name.lowercase().replaceFirstChar { it.uppercase() }
    private fun money(v: BigDecimal) = com.zeusvault.core.schema.Fmt.money(v.setScale(0, RoundingMode.HALF_UP)).substringBefore(".00")
}
