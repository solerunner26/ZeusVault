package com.zeusvault.core.domain

import com.zeusvault.core.data.BudgetEntity
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.NetWorthEntity
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.schema.AssetClass
import com.zeusvault.core.schema.LiabilityClass
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import java.time.temporal.ChronoUnit

// ---------------------------------------------------------------- Net worth and its trend

data class NetWorth(
    val assets: Map<AssetClass, BigDecimal>,
    val liabilities: Map<LiabilityClass, BigDecimal>,
) {
    val totalAssets: BigDecimal get() = assets.values.fold(BigDecimal.ZERO, BigDecimal::add)
    val totalLiabilities: BigDecimal get() = liabilities.values.fold(BigDecimal.ZERO, BigDecimal::add)
    val net: BigDecimal get() = totalAssets - totalLiabilities
}

object NetWorthCalc {
    /** Totals per asset and loan type from the records; the first filled value key of each record counts. */
    fun compute(records: List<VaultRecord>, today: LocalDate = LocalDate.now()): NetWorth {
        val assets = AssetClass.entries.associateWith { BigDecimal.ZERO }.toMutableMap()
        val liabilities = LiabilityClass.entries.associateWith { BigDecimal.ZERO }.toMutableMap()
        for (r in records) {
            if (r.type.id == "money_lent") {
                val s = MoneyLent.status(r, today)
                if (s.borrowed) liabilities.merge(LiabilityClass.OWED, s.outstanding, BigDecimal::add)
                else assets.merge(AssetClass.RECEIVABLE, s.outstanding, BigDecimal::add)
                continue
            }
            val v = r.type.valueKeys.firstNotNullOfOrNull { r.money(it) } ?: continue
            r.type.asset?.let { assets.merge(it, v, BigDecimal::add) }
            r.type.liability?.let { liabilities.merge(it, v, BigDecimal::add) }
        }
        return NetWorth(assets, liabilities)
    }

    data class Trend(val points: List<NetWorthEntity>, val changeFromFirst: BigDecimal?, val changeFromLast: BigDecimal?, val bestMonth: String?)

    /** Monthly snapshots oldest first; change over the window and since last month. */
    fun trend(snapshots: List<NetWorthEntity>, months: Int = 12): Trend {
        val pts = snapshots.sortedBy { it.month }.takeLast(months)
        fun net(n: NetWorthEntity) = BigDecimal.valueOf(n.assetsPaise - n.liabilitiesPaise, 2)
        val first = pts.firstOrNull()?.let(::net)
        val last = pts.lastOrNull()?.let(::net)
        val prev = pts.getOrNull(pts.size - 2)?.let(::net)
        val best = pts.zipWithNext().maxByOrNull { (a, b) -> net(b) - net(a) }?.second?.month
        return Trend(pts, if (first != null && last != null && pts.size > 1) last - first else null, if (prev != null && last != null) last - prev else null, best)
    }

    fun snapshot(nw: NetWorth, month: YearMonth, now: Long) = NetWorthEntity(
        month.toString(),
        nw.totalAssets.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong(),
        nw.totalLiabilities.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong(),
        now,
    )
}

// ---------------------------------------------------------------- Nominee check

enum class NomineeIssueKind(val label: String, val severe: Boolean) {
    MISSING("No nominee", true),
    SELF("Nominee is the holder", true),
    MINOR_NO_GUARDIAN("Minor nominee, no guardian named in your will", true),
    UNKNOWN_PERSON("Nominee is not in your family or contacts", false),
    STALE("Not reviewed in over a year", false),
}

data class NomineeIssue(val record: VaultRecord, val kind: NomineeIssueKind)

data class NomineeReport(val checked: Int, val ok: Int, val issues: List<NomineeIssue>, val byNominee: Map<String, Int>) {
    val severeCount get() = issues.count { it.kind.severe }
}

object NomineeCheck {
    fun run(records: List<VaultRecord>, today: LocalDate, people: Map<String, String>): NomineeReport {
        val byId = records.associateBy { it.id }
        val will = records.firstOrNull { it.type.id == "will_succession" }
        val hasGuardian = !will?.get("guardian").isNullOrBlank()
        val knownNames = records.filter { it.type.id in People.personTypes }.map { People.nameOf(it).lowercase() }.toSet()
        val candidates = records.filter { it.type.nomineeKey != null }
        val issues = mutableListOf<NomineeIssue>()
        val counts = mutableMapOf<String, Int>()
        var ok = 0
        for (r in candidates) {
            val raw = r[r.type.nomineeKey!!]
            val before = issues.size
            if (raw == null) {
                issues += NomineeIssue(r, NomineeIssueKind.MISSING)
            } else {
                val name = People.display(raw, people)
                counts.merge(name, 1, Int::plus)
                val holder = r.type.holderKey?.let { r[it] }
                if (holder != null && (holder == raw || People.display(holder, people).equals(name, true))) {
                    issues += NomineeIssue(r, NomineeIssueKind.SELF)
                }
                val person = People.id(raw)?.let { byId[it] }
                if (person != null) {
                    val dob = person.date("dob")
                    if (dob != null && Period.between(dob, today).years < 18 && !hasGuardian) issues += NomineeIssue(r, NomineeIssueKind.MINOR_NO_GUARDIAN)
                } else if (name.lowercase() !in knownNames) {
                    issues += NomineeIssue(r, NomineeIssueKind.UNKNOWN_PERSON)
                }
            }
            val reviewed = r.lastChecked ?: java.time.Instant.ofEpochMilli(r.updatedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            if (ChronoUnit.DAYS.between(reviewed, today) > 365) issues += NomineeIssue(r, NomineeIssueKind.STALE)
            if (issues.size == before) ok++
        }
        return NomineeReport(candidates.size, ok, issues, counts)
    }
}

// ---------------------------------------------------------------- Money lent

data class LentStatus(val lent: BigDecimal, val repaid: BigDecimal, val interest: BigDecimal, val borrowed: Boolean, val overdue: Boolean) {
    val outstanding: BigDecimal get() = (lent + interest - repaid).max(BigDecimal.ZERO)
    val settled: Boolean get() = outstanding.signum() == 0 && lent.signum() > 0
    val label: String get() = when {
        settled -> "Settled"
        overdue -> "Overdue"
        repaid.signum() > 0 -> "Part repaid"
        else -> "Outstanding"
    }
}

object MoneyLent {
    /** Simple interest on the principal from the lending date, if a yearly rate was entered. */
    fun status(r: VaultRecord, today: LocalDate): LentStatus {
        val amount = r.money("amount") ?: BigDecimal.ZERO
        val repays = Repayments.parse(r["repayments"])
        val repaid = repays.fold(BigDecimal.ZERO) { a, p -> a + p.amount }
        val rate = r.money("interest")
        val start = r.date("date")
        val interest = if (rate != null && start != null && rate.signum() > 0) {
            val days = ChronoUnit.DAYS.between(start, today).coerceAtLeast(0)
            amount.multiply(rate).multiply(BigDecimal.valueOf(days)).divide(BigDecimal(36_500), 2, RoundingMode.HALF_UP)
        } else BigDecimal.ZERO
        val due = r.date("due")
        val outstanding = (amount + interest - repaid).max(BigDecimal.ZERO)
        return LentStatus(amount, repaid, interest, r["direction"] == "I borrowed", due != null && due < today && outstanding.signum() > 0)
    }

    data class Summary(val owedToYou: BigDecimal, val youOwe: BigDecimal, val overdue: Int, val people: Map<String, BigDecimal>)

    fun summary(records: List<VaultRecord>, today: LocalDate, people: Map<String, String>): Summary {
        var toYou = BigDecimal.ZERO
        var youOwe = BigDecimal.ZERO
        var overdue = 0
        val per = mutableMapOf<String, BigDecimal>()
        records.filter { it.type.id == "money_lent" }.forEach { r ->
            val s = status(r, today)
            if (s.borrowed) youOwe += s.outstanding else toYou += s.outstanding
            if (s.overdue) overdue++
            val name = People.display(r["person"] ?: "?", people)
            per.merge(name, if (s.borrowed) s.outstanding.negate() else s.outstanding, BigDecimal::add)
        }
        return Summary(toYou, youOwe, overdue, per)
    }
}

// ---------------------------------------------------------------- Subscriptions

object Subscriptions {
    fun monthlyCost(r: VaultRecord): BigDecimal {
        val a = r.money("amount") ?: return BigDecimal.ZERO
        return when (r["cycle"]?.lowercase()) {
            "weekly" -> a.multiply(BigDecimal("52")).divide(BigDecimal(12), 2, RoundingMode.HALF_UP)
            "quarterly" -> a.divide(BigDecimal(3), 2, RoundingMode.HALF_UP)
            "half-yearly" -> a.divide(BigDecimal(6), 2, RoundingMode.HALF_UP)
            "yearly" -> a.divide(BigDecimal(12), 2, RoundingMode.HALF_UP)
            else -> a
        }
    }

    data class Summary(val active: Int, val monthly: BigDecimal, val yearly: BigDecimal, val trialsEnding: List<VaultRecord>, val unused: List<VaultRecord>)

    fun summary(records: List<VaultRecord>, today: LocalDate, unusedDays: Long = 60): Summary {
        val subs = records.filter { it.type.id == "subscription" && it["status"].let { s -> s == null || s == "Active" } }
        val monthly = subs.fold(BigDecimal.ZERO) { a, r -> a + monthlyCost(r) }
        val trials = subs.filter { r -> r.date("trial_ends")?.let { ChronoUnit.DAYS.between(today, it) in 0..7 } == true }
        val unused = subs.filter { r -> r.date("last_used")?.let { ChronoUnit.DAYS.between(it, today) > unusedDays } == true }
        return Summary(subs.size, monthly, monthly.multiply(BigDecimal(12)), trials, unused)
    }

    data class Suggestion(val payee: String, val amountPaise: Long, val cycle: String, val count: Int, val last: Long)

    /**
     * Spots charges that look like subscriptions in the expenses: the same payee and amount at least
     * three times, about a month (or a year) apart, not already tracked.
     */
    fun detect(expenses: List<ExpenseEntity>, tracked: Set<String>): List<Suggestion> {
        val zone = java.time.ZoneId.systemDefault()
        return expenses.filter { it.direction == "DEBIT" && !it.isTransfer }
            .groupBy { it.payeeKey to it.amountPaise }
            .mapNotNull { (k, list) ->
                if (list.size < 3 || k.first.lowercase() in tracked) return@mapNotNull null
                val days = list.map { java.time.Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() }.sorted()
                val gaps = days.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
                val cycle = when {
                    gaps.all { it in 26..35 } -> "Monthly"
                    gaps.all { it in 5..9 } -> "Weekly"
                    gaps.all { it in 85..95 } -> "Quarterly"
                    else -> return@mapNotNull null
                }
                Suggestion(list.first().payee, k.second, cycle, list.size, list.maxOf { it.timestamp })
            }
    }
}

// ---------------------------------------------------------------- Budgets

data class BudgetLine(val category: String, val spent: BigDecimal, val limit: BigDecimal, val percent: Int, val aheadOfPace: Boolean, val rolloverIn: BigDecimal)

data class BudgetView(val month: YearMonth, val spent: BigDecimal, val limit: BigDecimal, val lines: List<BudgetLine>, val daysLeft: Int) {
    val left: BigDecimal get() = (limit - spent).max(BigDecimal.ZERO)
}

object Budgets {
    /** Spending by category for a month, transfers excluded, refunds netted. */
    fun spendByCategory(expenses: List<ExpenseEntity>): Map<String, BigDecimal> {
        val m = mutableMapOf<String, BigDecimal>()
        expenses.filter { !it.isTransfer }.forEach {
            val v = BigDecimal.valueOf(it.amountPaise, 2)
            m.merge(it.category, if (it.direction == "DEBIT") v else v.negate(), BigDecimal::add)
        }
        return m.mapValues { it.value.max(BigDecimal.ZERO) }.filterValues { it.signum() > 0 }
    }

    /** Pace: if spending runs ahead of the days passed, the bar turns peach before the limit. */
    fun view(month: YearMonth, budgets: List<BudgetEntity>, thisMonth: List<ExpenseEntity>, lastMonth: List<ExpenseEntity>, today: LocalDate): BudgetView {
        val spent = spendByCategory(thisMonth)
        val prevSpent = spendByCategory(lastMonth)
        val days = month.lengthOfMonth()
        val dayOfMonth = if (YearMonth.from(today) == month) today.dayOfMonth else if (YearMonth.from(today) > month) days else 0
        val elapsed = dayOfMonth.toDouble() / days
        val lines = budgets.map { b ->
            val base = BigDecimal.valueOf(b.limitPaise, 2)
            val roll = if (b.rollover) (base - (prevSpent[b.category] ?: BigDecimal.ZERO)).max(BigDecimal.ZERO) else BigDecimal.ZERO
            val limit = base + roll
            val s = spent[b.category] ?: BigDecimal.ZERO
            val pct = if (limit.signum() == 0) 0 else s.multiply(BigDecimal(100)).divide(limit, 0, RoundingMode.HALF_UP).toInt()
            BudgetLine(b.category, s, limit, pct, pct / 100.0 > elapsed + 0.05 && pct < 100, roll)
        }.sortedByDescending { it.percent }
        val totalLimit = lines.fold(BigDecimal.ZERO) { a, l -> a + l.limit }
        val totalSpent = spent.values.fold(BigDecimal.ZERO, BigDecimal::add)
        return BudgetView(month, totalSpent, totalLimit, lines, (days - dayOfMonth).coerceAtLeast(0))
    }

    /** Which alert level (0, 1 or 2) a line has crossed: 80% and 100% by default. */
    fun alertLevel(line: BudgetLine, b: BudgetEntity): Int = when {
        line.percent >= b.alert2 -> 2
        line.percent >= b.alert1 -> 1
        else -> 0
    }
}

// ---------------------------------------------------------------- Wishlist

object Wishlist {
    fun atTarget(w: WishItemEntity) = w.priceSeenPaise != null && w.targetPaise != null && w.priceSeenPaise <= w.targetPaise

    /** Planned spend adds up the target prices (or price seen) of items still waiting. */
    fun plannedSpend(items: List<WishItemEntity>): Long = items.filter { it.status == "WAITING" }.sumOf { it.targetPaise ?: it.priceSeenPaise ?: 0 }

    fun saving(w: WishItemEntity): Long? = if (w.status == "BOUGHT" && w.firstPricePaise != null && w.pricePaidPaise != null) w.firstPricePaise - w.pricePaidPaise else null

    /** Suggest the SMS expense that matches a purchase: same amount within a few days. */
    fun matchExpense(w: WishItemEntity, expenses: List<ExpenseEntity>, boughtAt: Long, pricePaise: Long): ExpenseEntity? =
        expenses.filter { it.direction == "DEBIT" && kotlin.math.abs(it.amountPaise - pricePaise) <= pricePaise / 100 && kotlin.math.abs(it.timestamp - boughtAt) <= 4 * 86_400_000L }
            .minByOrNull { kotlin.math.abs(it.timestamp - boughtAt) }

    /** "Paste a link": keep the link and pull a readable name from its path, nothing fetched. */
    fun nameFromLink(link: String): String? {
        val path = link.substringAfter("://", link).substringAfter('/', "").substringBefore('?')
        val slug = path.split('/').filter { it.length > 3 && !it.all { c -> c.isDigit() } && it !in setOf("dp", "p", "product", "itm", "gp") }
            .maxByOrNull { it.count { c -> c == '-' } } ?: return null
        val words = slug.split('-', '_').filter { it.isNotBlank() && !it.all { c -> c.isDigit() || c.isUpperCase() && it.length > 8 } }
        if (words.size < 2) return null
        return words.take(8).joinToString(" ") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
    }

    /** Shopping apps share "title + link"; split them. */
    fun parseShared(text: String): Pair<String?, String?> {
        val url = Regex("https?://\\S+").find(text)?.value
        val name = text.replace(url ?: "", "").lines().map { it.trim() }.firstOrNull { it.isNotBlank() }
            ?.removePrefix("Check out this")?.removePrefix("Check this out:")?.trim()?.trim(':', '-', ' ')?.takeIf { it.isNotBlank() }
        return (name ?: url?.let { nameFromLink(it) }) to url
    }
}
