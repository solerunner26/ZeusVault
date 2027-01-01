package com.zeusvault.core.domain

import com.zeusvault.core.brand.Brands
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What the matcher needs to know about a payment, from SMS or a manual entry. */
data class PaymentFacts(
    val amount: BigDecimal,
    val isCredit: Boolean,
    val isCardPayment: Boolean,
    val bankKey: String?,
    val last4: String?,
    val payee: String,
    val date: LocalDate,
)

/**
 * A matching payment SMS marks a reminder paid: same lender, card or insurer, an amount within
 * 1 percent, inside the 7-day window before the due date (or a few days after it).
 */
object PaymentMatcher {
    fun match(p: PaymentFacts, dues: List<DueItem>): DueItem? = dues
        .filter { it.status == DueStatus.OPEN || it.status == DueStatus.OVERDUE }
        .filter { d ->
            val days = ChronoUnit.DAYS.between(p.date, d.date)
            days in -5..7
        }
        .filter { d ->
            when (d.payKind) {
                PayKind.CARD_BILL -> {
                    val bankOk = p.bankKey == null || d.brandKey == null || p.bankKey == (Brands.match(d.brandKey)?.key ?: d.brandKey)
                    p.isCardPayment && p.last4 != null && p.last4 == d.cardLast4 && bankOk
                }
                else -> {
                    if (p.isCredit) return@filter false
                    val sameInstitution = run {
                        val dueBrand = Brands.match(d.brandKey) ?: Brands.byKey(d.brandKey)
                        val payeeBrand = Brands.match(p.payee)
                        val stopWords = setOf("emi", "car", "tax", "pay", "due", "rent", "the", "bill", "loan", "card", "bank", "plan", "auto", "home", "life", "term", "renewal", "premium", "payment", "subscription")
                        when {
                            dueBrand == null -> d.title.split(Regex("[^A-Za-z0-9]+"))
                                .filter { it.length >= 4 && it.lowercase() !in stopWords }
                                .any { w -> Regex("\\b${Regex.escape(w)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(p.payee) }
                            payeeBrand != null -> payeeBrand.key == dueBrand.key
                            else -> Regex("\\b${Regex.escape(dueBrand.short)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(p.payee) ||
                                dueBrand.aliases.any { it.length >= 3 && p.payee.contains(it, ignoreCase = true) }
                        }
                    }
                    val amountOk = d.amount?.let { a ->
                        a.signum() > 0 && (p.amount - a).abs().multiply(BigDecimal(100)) <= a
                    } ?: false
                    sameInstitution && amountOk
                }
            }
        }
        .minByOrNull { kotlin.math.abs(ChronoUnit.DAYS.between(p.date, it.date)) }
}
