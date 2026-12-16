package com.zeusvault.core.schema

import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Mediclaim (health insurance) policies and claims: choices, how they describe themselves, and the sums. */
object Mediclaim {
    val policyTypes = listOf("Family floater", "Individual", "Group (employer)", "Senior citizen", "Top-up", "Super top-up")
    val claimStatuses = listOf("Intimated", "Documents pending", "Under review", "Approved", "Partly approved", "Settled", "Rejected")
    /** Claims still waiting on someone. */
    val openStatuses = setOf("Intimated", "Documents pending", "Under review", "Approved")

    enum class Renewal { NONE, OK, SOON, URGENT, LAPSED }

    /** Where a policy stands on [today]: 30 days ahead is "soon", 7 is "urgent", past the end "lapsed". */
    fun renewal(nextDue: String?, today: LocalDate = LocalDate.now()): Renewal {
        val d = Fmt.date(nextDue) ?: return Renewal.NONE
        val days = ChronoUnit.DAYS.between(today, d)
        return when {
            days < 0 -> Renewal.LAPSED
            days <= 7 -> Renewal.URGENT
            days <= 30 -> Renewal.SOON
            else -> Renewal.OK
        }
    }

    /** "Renews in 12 days", "Renews 12 Mar 2027", "Ended 3 days ago". */
    fun renewalText(nextDue: String?, today: LocalDate = LocalDate.now()): String? {
        val d = Fmt.date(nextDue) ?: return null
        val days = ChronoUnit.DAYS.between(today, d)
        return when {
            days < -1 -> "Ended ${-days} days ago, renew now"
            days == -1L -> "Ended yesterday, renew now"
            days == 0L -> "Renews today"
            days == 1L -> "Renews tomorrow"
            days <= 30 -> "Renews in $days days"
            else -> "Renews ${Fmt.full(d)}"
        }
    }

    /** Base cover plus any top-up, in rupees. */
    fun cover(fields: Map<String, String>): BigDecimal? {
        val base = Fmt.parseMoney(fields["sum_assured"] ?: "")
        val top = Fmt.parseMoney(fields["top_up"] ?: "")
        return if (base == null && top == null) null else (base ?: BigDecimal.ZERO) + (top ?: BigDecimal.ZERO)
    }

    fun subtitle(m: Map<String, String>): String = listOfNotNull(
        renewalText(m["next_due"]),
        cover(m)?.let { "${Fmt.compact(it)} cover" },
        m["policy_type"]?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    fun claimSubtitle(m: Map<String, String>): String = listOfNotNull(
        m["status"]?.takeIf { it.isNotBlank() },
        m["member"]?.takeIf { it.isNotBlank() },
        Fmt.parseMoney(m["claimed"] ?: "")?.let { "claimed ${Fmt.compact(it)}" },
        Fmt.parseMoney(m["approved"] ?: "")?.let { "approved ${Fmt.compact(it)}" },
    ).joinToString(" · ")
}
