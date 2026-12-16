package com.zeusvault.core.domain

import com.zeusvault.core.brand.Brands
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.fromPaise
import java.math.BigDecimal

/**
 * Turns the raw list of bank SMS entries into what a person means by "my spending":
 *  - a credit card bill paid from a bank account is not new spending (the card spends were already
 *    counted), so it is settled against the card instead of being counted twice;
 *  - entries are grouped by where the money came from: each credit card, each bank account
 *    (UPI, debit card and net banking together), cash.
 */
object MoneyFlow {
    /** Words in a payee or SMS that mean "paying a credit card bill". */
    val BILL = Regex("(?i)\\b(cred(?:\\s*club)?|credit\\s*card|cc\\s*(?:bill|payment|pymt|pay)|card\\s*(?:bill|payment|pymt|dues?)|billdesk\\W*(?:cc|card)|bbps\\W*(?:cc|credit)|onecard|amex\\s*payment|sbi\\s*card|card\\s*services)\\b")

    fun isBillPayee(text: String?): Boolean = text != null && BILL.containsMatchIn(text)

    /** A bank SMS about paying a card bill (not a spend made on a card). */
    private val BILL_SMS = Regex("(?i)(credit\\s*card\\s*(?:bill|payment|pymt|dues)|\\bcc\\s*(?:bill|payment|pymt)|card\\s*bill|towards\\s+(?:your\\s+)?(?:\\w+\\s+){0,3}credit\\s*card|\\bcred\\b|cred\\s*club|bbps.{0,20}(?:credit|card))")
    private val SPENT_ON_CARD = Regex("(?i)\\bspent\\b|\\bpurchase\\b|\\bused\\s+(?:at|on|for)\\b")
    fun isBillSms(body: String): Boolean = BILL_SMS.containsMatchIn(body) && !SPENT_ON_CARD.containsMatchIn(body)

    /**
     * Ids of bank-side debits that are really card bill payments:
     *  1. the payee says so (CRED, "credit card", "CC payment"…), or
     *  2. a card shows "payment received" for the same amount within 4 days.
     * Only debits not already marked as transfers, and not on a credit card itself, are returned.
     */
    fun billPayments(list: List<ExpenseEntity>): Set<Long> {
        val dayMs = 86_400_000L
        val cardCredits = list.filter { it.direction == "CREDIT" && it.method == "CREDIT_CARD" && it.isTransfer }
        return list.filter { it.direction == "DEBIT" && !it.isTransfer && it.method != "CREDIT_CARD" && it.method != "CASH" }
            .filter { d -> isBillPayee(d.payee) || cardCredits.any { c -> c.amountPaise == d.amountPaise && kotlin.math.abs(c.timestamp - d.timestamp) <= 4 * dayMs } }
            .map { it.id }.toSet()
    }

    enum class Kind { CARD, BANK, CASH, OTHER }

    data class Account(
        val key: String, val label: String, val kind: Kind, val bankKey: String?, val last4: String?,
        val spent: BigDecimal, val count: Int, val received: BigDecimal, val billPaid: BigDecimal,
        val byMethod: List<Pair<String, BigDecimal>>, val topCategories: List<Pair<String, BigDecimal>>,
    )

    fun keyOf(e: ExpenseEntity): String = when {
        e.method == "CASH" -> "cash"
        e.method == "CREDIT_CARD" -> "card:${e.bankKey ?: "?"}:${e.last4 ?: ""}"
        e.bankKey != null -> "bank:${e.bankKey}"
        e.method == "UPI" -> "upi"
        else -> "other"
    }

    private fun methodName(m: String) = when (m) { "UPI" -> "UPI"; "DEBIT_CARD" -> "Debit card"; "NETBANKING" -> "Net banking"; "CASH" -> "Cash"; "CREDIT_CARD" -> "Card"; else -> "Other" }

    /** One summary per card, bank account and cash, most spent first. Transfers are not spending. */
    fun accounts(list: List<ExpenseEntity>): List<Account> = list.groupBy(::keyOf).map { (key, items) ->
        val first = items.first()
        val bank = Brands.byKey(first.bankKey)?.short
        val kind = when { key == "cash" -> Kind.CASH; key.startsWith("card:") -> Kind.CARD; key.startsWith("bank:") -> Kind.BANK; else -> Kind.OTHER }
        val label = when (kind) {
            Kind.CASH -> "Cash"
            Kind.CARD -> listOfNotNull(bank ?: "Credit", "card", first.last4?.let { "••$it" }).joinToString(" ")
            Kind.BANK -> "${bank ?: "Bank"} account"
            Kind.OTHER -> if (key == "upi") "UPI (bank not known)" else "Other"
        }
        val spends = items.filter { it.direction == "DEBIT" && !it.isTransfer }
        fun sum(l: List<ExpenseEntity>) = l.sumOf { it.amountPaise }.fromPaise()
        Account(
            key, label, kind, first.bankKey, first.last4.takeIf { kind == Kind.CARD },
            sum(spends), spends.size,
            sum(items.filter { it.direction == "CREDIT" && !it.isTransfer }),
            sum(items.filter { it.direction == "CREDIT" && it.isTransfer && kind == Kind.CARD }),
            spends.groupBy { methodName(it.method) }.map { it.key to sum(it.value) }.sortedByDescending { it.second },
            spends.groupBy { it.category }.map { it.key to sum(it.value) }.sortedByDescending { it.second }.take(3),
        )
    }.filter { it.count > 0 || it.received.signum() > 0 || it.billPaid.signum() > 0 }.sortedByDescending { it.spent }
}
