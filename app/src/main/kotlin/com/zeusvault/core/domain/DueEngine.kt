package com.zeusvault.core.domain

import com.zeusvault.core.data.AttachmentEntity
import com.zeusvault.core.data.CustomReminderEntity
import com.zeusvault.core.data.ReminderStateEntity
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.schema.DueRule
import com.zeusvault.core.schema.Fmt
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class DueStatus { OPEN, OVERDUE, PAID, SNOOZED }
enum class PayKind { CARD_BILL, PREMIUM, EMI, RENT, SUBSCRIPTION, OTHER }

data class DueItem(
    val key: String,
    val source: String, // record, custom, attachment, wish
    val sourceId: Long,
    val title: String,
    val what: String,
    val date: LocalDate,
    val amount: BigDecimal?,
    val brandKey: String?,
    val typeId: String?,
    val leadDays: Int,
    val status: DueStatus,
    val payKind: PayKind = PayKind.OTHER,
    val cardLast4: String? = null,
    val payFrom: String? = null,
    val upiId: String? = null,
) {
    fun daysLeft(today: LocalDate) = ChronoUnit.DAYS.between(today, date)
}

/**
 * Turns records into due dates: premiums, EMIs, card bills, maturities, renewals, subscriptions,
 * money due back, document expiry and your own reminders. Pure, so it is unit-tested.
 */
object DueEngine {
    fun monthsOf(freq: String?): Long? = when (freq?.lowercase()) {
        "monthly" -> 1; "quarterly" -> 3; "half-yearly" -> 6; "yearly" -> 12; else -> null
    }

    /** Every occurrence of [rule] for [r] inside [from]..[to]. */
    fun occurrences(rule: DueRule, r: VaultRecord, from: LocalDate, to: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        when (rule) {
            is DueRule.Periodic -> {
                val next = rule.nextKey?.let { r.date(it) }
                val anchor = next ?: rule.startKey?.let { r.date(it) } ?: return emptyList()
                val end = rule.endKey?.let { r.date(it) }
                val freq = r[rule.freqKey]?.takeIf { it.isNotBlank() } ?: rule.defaultFreq
                if (freq.equals("weekly", true)) {
                    var d = anchor
                    if (d < from) {
                        val weeks = java.time.temporal.ChronoUnit.WEEKS.between(d, from).coerceAtLeast(0)
                        d = anchor.plusWeeks(weeks)
                        while (d < from) d = d.plusWeeks(1)
                    }
                    while (d <= to && (end == null || d < end)) { out += d; d = d.plusWeeks(1) }
                } else {
                    val m = monthsOf(freq)
                    if (m == null) {
                        if (anchor in from..to) out += anchor
                    } else {
                        var k = if (anchor < from) {
                            (java.time.temporal.ChronoUnit.MONTHS.between(anchor, from) / m).coerceAtLeast(0)
                        } else 0L
                        // When only the start date is known, the first payment is the start itself.
                        var d = anchor.plusMonths(k * m)
                        while (d < from) { k++; d = anchor.plusMonths(k * m) }
                        while (d <= to && (end == null || d < end)) { out += d; k++; d = anchor.plusMonths(k * m) }
                    }
                }
            }
            is DueRule.MonthlyFromStart -> {
                val start = r.date(rule.startKey) ?: return emptyList()
                val end = r.date(rule.endKey) ?: start.plusYears(30)
                var ym = YearMonth.from(maxOf(start, from))
                while (true) {
                    val d = ym.atDay(minOf(start.dayOfMonth, ym.lengthOfMonth()))
                    if (d > to || d > end) break
                    if (d >= from && d >= start) out += d
                    ym = ym.plusMonths(1)
                }
            }
            is DueRule.MonthlyDay -> {
                val day = r[rule.dayKey]?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it in 1..31 } ?: return emptyList()
                var ym = YearMonth.from(from)
                while (true) {
                    val d = ym.atDay(minOf(day, ym.lengthOfMonth()))
                    if (d > to) break
                    if (d >= from) out += d
                    ym = ym.plusMonths(1)
                }
            }
            is DueRule.OnDate -> r.date(rule.dateKey)?.let { if (it in from..to) out += it }
            is DueRule.MonthYear -> r[rule.key]?.let { Fmt.parseMonthYear(it) }?.atEndOfMonth()?.let { if (it in from..to) out += it }
            is DueRule.Yearly -> {
                for (y in from.year..to.year) {
                    val maxDay = YearMonth.of(y, rule.month).lengthOfMonth()
                    val d = LocalDate.of(y, rule.month, minOf(rule.day, maxDay))
                    if (d in from..to) out += d
                }
            }
        }
        return out
    }

    private fun leadFor(rule: DueRule): Int = when (rule) {
        is DueRule.OnDate -> rule.leadDays
        is DueRule.MonthYear -> rule.leadDays
        is DueRule.Periodic -> rule.leadDays
        else -> 7
    }

    private fun payKind(typeId: String, rule: DueRule) = when {
        typeId == "credit_card" && rule is DueRule.MonthlyDay -> PayKind.CARD_BILL
        rule is DueRule.MonthlyFromStart -> PayKind.EMI
        typeId.endsWith("_insurance") && rule is DueRule.Periodic -> PayKind.PREMIUM
        typeId == "locker" -> PayKind.RENT
        typeId == "subscription" && rule is DueRule.Periodic -> PayKind.SUBSCRIPTION
        else -> PayKind.OTHER
    }

    private fun skipRecord(r: VaultRecord, today: LocalDate): Boolean = when (r.type.id) {
        "subscription" -> r["status"].let { it == "Cancelled" || it == "Paused" }
        "money_lent" -> MoneyLent.status(r, today).settled
        else -> false
    }

    private fun amountFor(r: VaultRecord, rule: DueRule, today: LocalDate): BigDecimal? = when (rule) {
        is DueRule.Periodic -> rule.amountKey?.let { r.money(it) }
        is DueRule.MonthlyFromStart -> rule.amountKey?.let { r.money(it) }
        is DueRule.MonthlyDay -> rule.amountKey?.let { r.money(it) }
        is DueRule.OnDate -> if (r.type.id == "money_lent") MoneyLent.status(r, today).outstanding else rule.amountKey?.let { r.money(it) }
        is DueRule.Yearly -> rule.amountKey?.let { r.money(it) }
        is DueRule.MonthYear -> null
    }

    private fun whatFor(r: VaultRecord, rule: DueRule): String = when {
        r.type.id == "money_lent" && r["direction"] == "I borrowed" -> "repay"
        else -> rule.label
    }

    private fun titleFor(r: VaultRecord, rule: DueRule): String = when {
        r.type.id == "credit_card" && rule is DueRule.MonthlyDay -> "${r.title} card bill"
        r.type.id == "credit_card" || r.type.id == "debit_card" -> "${r.title} card expiry"
        rule is DueRule.MonthlyFromStart -> "${r.title} EMI"
        r.type.id == "health_insurance" && rule is DueRule.Periodic -> "${r.title} renewal"
        r.type.id.endsWith("_insurance") && rule is DueRule.Periodic -> "${r.title} premium"
        r.type.id == "locker" -> "Locker rent"
        r.type.id == "money_lent" -> if (r["direction"] == "I borrowed") "Repay ${r.title}" else "${r.title} owes you"
        r.type.id == "fixed_deposit" -> "FD matures"
        else -> "${r.title} ${rule.label}"
    }

    /**
     * Open items from [today] - 45 days up to [today] + [horizonDays]: unpaid past occurrences are overdue,
     * and each rule contributes its next unpaid upcoming occurrence (recurring dues roll forward once paid).
     */
    fun compute(
        records: List<VaultRecord>,
        custom: List<CustomReminderEntity>,
        attachments: List<AttachmentEntity>,
        wishes: List<WishItemEntity>,
        states: List<ReminderStateEntity>,
        today: LocalDate,
        nowMillis: Long,
        horizonDays: Long = 400,
        leadOverrides: Map<String, Int> = emptyMap(),
    ): List<DueItem> {
        val stateBy = states.associateBy { it.key }
        val from = today.minusDays(45)
        val to = today.plusDays(horizonDays)
        val out = mutableListOf<DueItem>()

        fun emit(base: DueItem, dates: List<LocalDate>) {
            var upcomingTaken = false
            for (d in dates.sorted()) {
                val k = base.key + d
                val st = stateBy[k]
                if (st?.status == "PAID") continue
                val snoozed = st?.status == "SNOOZED" && (st.snoozeUntil ?: 0) > nowMillis
                if (d < today) {
                    out += base.copy(key = k, date = d, status = if (snoozed) DueStatus.SNOOZED else DueStatus.OVERDUE)
                } else if (!upcomingTaken) {
                    upcomingTaken = true
                    out += base.copy(key = k, date = d, status = if (snoozed) DueStatus.SNOOZED else DueStatus.OPEN)
                }
            }
        }

        for (r in records) {
            if (skipRecord(r, today)) continue
            // Nothing is overdue from before the record was added to the vault.
            val added = if (r.createdAt > 0) java.time.Instant.ofEpochMilli(r.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() else from
            val recFrom = maxOf(from, added)
            r.type.dues.forEachIndexed { i, rule ->
                val ruleId = "${rule.label}#$i"
                val baseKey = "record:${r.id}:$ruleId:"
                val lead = leadOverrides["record:${r.id}:$ruleId"] ?: leadFor(rule)
                emit(
                    DueItem(
                        key = baseKey, source = "record", sourceId = r.id, title = titleFor(r, rule), what = whatFor(r, rule),
                        date = today, amount = amountFor(r, rule, today), brandKey = r.type.brandKey?.let { r[it] }, typeId = r.type.id,
                        leadDays = lead, status = DueStatus.OPEN, payKind = payKind(r.type.id, rule), cardLast4 = r["last4"],
                        payFrom = r["pays_from"] ?: r["emi_bank"],
                    ),
                    occurrences(rule, r, recFrom, to),
                )
            }
        }
        // "Remind to change" on logins: due a set number of months after the password last changed.
        for (r in records.filter { it.type.id == "login" }) {
            val months = when (r["rotate"]) { "Every 3 months" -> 3L; "Every 6 months" -> 6L; "Every year" -> 12L; else -> null } ?: continue
            val changed = (r.secretChangedAt ?: r.createdAt).takeIf { it > 0 } ?: continue
            val due = java.time.Instant.ofEpochMilli(changed).atZone(java.time.ZoneId.systemDefault()).toLocalDate().plusMonths(months)
            if (due !in from..to) continue
            emit(DueItem("record:${r.id}:rotate:", "record", r.id, "Change ${r.title} password", "change password", today, null, r.type.brandKey?.let { r[it] }, r.type.id, 7, DueStatus.OPEN), listOf(due))
        }
        for (c in custom) {
            val start = Fmt.date(c.date) ?: continue
            val dates = mutableListOf<LocalDate>()
            var d = start
            var guard = 0
            while (d <= to && guard++ < 2000) {
                if (d >= from) dates += d
                d = when (c.repeat) {
                    "MONTHLY" -> start.plusMonths(guard.toLong())
                    "YEARLY" -> start.plusYears(guard.toLong())
                    "CUSTOM" -> d.plusDays((c.everyDays ?: 30).toLong())
                    else -> to.plusDays(1)
                }
            }
            emit(DueItem("custom:${c.id}:own:", "custom", c.id, c.title, "reminder", today, c.amountPaise?.let { BigDecimal.valueOf(it, 2) }, null, null, c.leadDays, DueStatus.OPEN, upiId = c.upiId), dates)
        }
        for (a in attachments) {
            val exp = Fmt.date(a.expiry) ?: continue
            if (exp !in from..to) continue
            emit(DueItem("attachment:${a.id}:expiry:", "attachment", a.id, "${a.name} expires", "expires", today, null, null, null, 60, DueStatus.OPEN), listOf(exp))
        }
        for (w in wishes) {
            if (w.status != "WAITING") continue
            val d = Fmt.date(w.plannedDate) ?: continue
            if (d !in from..to) continue
            emit(DueItem("wish:${w.id}:sale:", "wish", w.id, "${w.name}: ${w.plannedFor ?: "planned buy"}", "planned buy", today, w.targetPaise?.let { BigDecimal.valueOf(it, 2) }, null, null, w.remindDaysBefore ?: 3, DueStatus.OPEN), listOf(d))
        }
        return out.sortedWith(compareBy<DueItem> { if (it.status == DueStatus.OVERDUE) 0 else 1 }.thenBy { it.date })
    }

    /** All occurrences in one month for the calendar view, including paid ones. */
    fun month(records: List<VaultRecord>, custom: List<CustomReminderEntity>, ym: YearMonth, states: List<ReminderStateEntity>, today: LocalDate = LocalDate.now()): List<DueItem> {
        val from = ym.atDay(1)
        val to = ym.atEndOfMonth()
        val paid = states.filter { it.status == "PAID" }.map { it.key }.toSet()
        val out = mutableListOf<DueItem>()
        for (r in records) {
            if (skipRecord(r, today)) continue
            r.type.dues.forEachIndexed { i, rule ->
                val ruleId = "${rule.label}#$i"
                for (d in occurrences(rule, r, from, to)) {
                    val k = "record:${r.id}:$ruleId:$d"
                    out += DueItem(k, "record", r.id, titleFor(r, rule), whatFor(r, rule), d, amountFor(r, rule, today), r.type.brandKey?.let { r[it] }, r.type.id, leadFor(rule),
                        if (k in paid) DueStatus.PAID else DueStatus.OPEN, payKind(r.type.id, rule), r["last4"], r["pays_from"] ?: r["emi_bank"])
                }
            }
        }
        for (c in custom) {
            val d = Fmt.date(c.date) ?: continue
            val dates = when (c.repeat) {
                "MONTHLY" -> listOfNotNull(if (YearMonth.from(d) <= ym) ym.atDay(minOf(d.dayOfMonth, ym.lengthOfMonth())) else null)
                "YEARLY" -> listOfNotNull(if (d.monthValue == ym.monthValue && d.year <= ym.year) ym.atDay(minOf(d.dayOfMonth, ym.lengthOfMonth())) else null)
                else -> listOfNotNull(d.takeIf { it in from..to })
            }
            dates.forEach { dd ->
                val k = "custom:${c.id}:own:$dd"
                out += DueItem(k, "custom", c.id, c.title, "reminder", dd, c.amountPaise?.let { BigDecimal.valueOf(it, 2) }, null, null, c.leadDays, if (k in paid) DueStatus.PAID else DueStatus.OPEN)
            }
        }
        return out.sortedBy { it.date }
    }
}

enum class NoticeSlot { MORNING, EVENING }

data class Notice(val item: DueItem, val text: String, val overdue: Boolean)

/**
 * First notice [DueItem.leadDays] before the due date, then one every day (for leads over a week: at the
 * lead, at 15 days, then daily in the last 7); a second notice at 6 PM on the
 * due date if unpaid; one "overdue" notice the next morning, after which it only shows in the Overdue list.
 */
object NoticePlanner {
    fun notices(items: List<DueItem>, date: LocalDate, slot: NoticeSlot): List<Notice> = items.mapNotNull { it ->
        if (it.status == DueStatus.PAID || it.status == DueStatus.SNOOZED) return@mapNotNull null
        val days = ChronoUnit.DAYS.between(date, it.date)
        when (slot) {
            NoticeSlot.MORNING -> when {
                // Long lead times (Mediclaim renewals, card expiry) don't nag daily for a month: the first
                // notice, one at 15 days, then daily in the last week.
                days in 0..it.leadDays.toLong() && (it.leadDays <= 7 || days <= 7 || days == 15L || days == it.leadDays.toLong()) -> Notice(it, when (days) {
                    0L -> "${it.title} due today"
                    1L -> "${it.title} due tomorrow"
                    else -> "${it.title} due in $days days"
                }, false)
                days == -1L -> Notice(it, "${it.title} is overdue", true)
                else -> null
            }
            NoticeSlot.EVENING -> if (days == 0L) Notice(it, "${it.title} still due today", false) else null
        }
    }
}
