package com.zeusvault.core.sms

import com.zeusvault.core.brand.Brands
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Direction { DEBIT, CREDIT }
enum class Method { CREDIT_CARD, DEBIT_CARD, UPI, NETBANKING, CASH, OTHER }

data class ParsedTxn(
    val amount: BigDecimal,
    val direction: Direction,
    val payeeRaw: String?,
    val payee: String,
    val payeeKey: String,
    val category: String,
    val bankKey: String?,
    val last4: String?,
    val method: Method,
    val date: LocalDate?,
    val timestamp: Long,
    val reference: String?,
    val balance: BigDecimal?,
    val availableLimit: BigDecimal?,
    val isCardPayment: Boolean,
    val needsReview: Boolean,
    val template: String,
)

sealed class ParseResult {
    data class Ok(val txn: ParsedTxn) : ParseResult()
    /** Saved to "Needs review": an amount was found but not enough else. */
    data class Partial(val txn: ParsedTxn) : ParseResult()
    data class Skipped(val reason: String) : ParseResult()
}

/**
 * The on-phone rule engine: sender filter, drop OTPs and noise, per-bank templates then generic
 * patterns, payee clean-up and category. No network, and the raw SMS is never stored.
 */
object SmsParser {
    private val OTP = Regex("(?i)\\b(otp|one[- ]time password|verification code)\\b")
    private val OTP_SOFT = Regex("(?i)\\bdo not share\\b")
    private val PROMO = Regex("(?i)(offer|cashback upto|apply now|pre-approved|\\bwin\\b)")
    private val DEBIT_WORDS = Regex("(?i)\\b(debited|spent|paid|sent|withdrawn|purchase|dr)\\b")
    private val CREDIT_WORDS = Regex("(?i)\\b(credited|received|refund(?:ed)?|deposited|cr)\\b")
    private val AMOUNT = Regex("(?i)(?:rs\\.?|inr|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)")
    private val AMOUNT_BARE = Regex("(?i)(?:debited|credited|withdrawn)\\s+(?:by|with|for)?\\s*(?:rs\\.?|inr|₹)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)")
    private val ACCOUNT = Regex("(?i)(?:a/?c|acct|account|card)(?:\\s*no\\.?)?[^0-9x*\\n]{0,12}[x*]*([0-9]{3,4})\\b")
    private val PAYEE = Regex("(?i)\\b(?:to|at|towards|trf to|info:?)\\s+([A-Za-z0-9@._&\\- ]{2,40}?)(?=\\s+(?:on|ref|upi|avl|via|\\.)|\\.(?:\\s|$)|$)")
    private val UPI_ID = Regex("[a-z0-9.\\-_]{2,}@[a-z]{2,}", RegexOption.IGNORE_CASE)
    // Separators are required for numeric dates, so "card ending 4295" is never read as a date.
    private val DATE = Regex("\\b(\\d{1,2}[-/ ](?:\\d{1,2}|[A-Za-z]{3})[-/ ]\\d{2,4}|\\d{1,2}[A-Za-z]{3}\\d{2,4}|\\d{4}-\\d{2}-\\d{2})\\b")
    private val REF = Regex("(?i)\\b(?:upi ref(?:erence)?(?: no)?|ref ?no|refno|rrn|txn id|ref)[:.\\s]*([0-9A-Za-z]{6,22})")
    private val BALANCE = Regex("(?i)(?:avl bal|available balance|bal)[:\\s.]*(?:rs\\.?|inr|₹)?\\s*([0-9,]+\\.?[0-9]*)")
    private val AVL_LIMIT = Regex("(?i)(?:avl|available)\\s*(?:cr(?:edit)?\\s*)?limit[-:\\s]*(?:is\\s*)?(?:rs\\.?|inr|₹)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)")
    private val CARD_PAYMENT = Regex("(?i)(payment|pymt).{0,40}(received|credited).{0,60}(credit card|card)|(received|credited).{0,30}payment.{0,40}card")

    data class Template(val name: String, val bank: String, val regex: Regex)

    /** Each bank gets templates for its common alert shapes; a generic set catches the rest. */
    val templates = listOf(
        Template(
            "rbl_card", "rbl",
            Regex("(?i)(?:INR|Rs\\.?|₹)\\s*(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+(?<dir>spent|debited|credited|refunded)\\s+(?:at|on|to)\\s+(?<merchant>.+?)\\s+on\\s+(?<bank>RBL Bank)\\s+(?<type>credit|debit)\\s+card\\s*\\(?(?:x+|\\*+)?(?<last4>\\d{4})\\)?\\s+on\\s+(?<date>\\d{2}-\\d{2}-\\d{4})\\.?\\s*(?:AVL\\s+limit-?\\s*(?:INR|Rs\\.?|₹)\\s*(?<avl>[\\d,]+(?:\\.\\d{1,2})?))?"),
        ),
        Template(
            "hdfc_card", "hdfc",
            Regex("(?i)(?<dir>Spent)\\s+(?:Rs\\.?|INR)\\s*(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+On\\s+HDFC Bank\\s+(?<type>Credit|Debit)?\\s*Card\\s+(?:x+|\\*+)?(?<last4>\\d{4})\\s+At\\s+(?<merchant>.+?)\\s+On\\s+(?<date>\\d{4}-\\d{2}-\\d{2})"),
        ),
        Template(
            "hdfc_upi", "hdfc",
            Regex("(?i)(?<dir>Sent)\\s+(?:Rs\\.?|INR)\\s*(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+From\\s+HDFC Bank\\s+A/?C\\s*[x*]*(?<last4>\\d{4})\\s+To\\s+(?<merchant>.+?)\\s+On\\s+(?<date>\\d{2}/\\d{2}/\\d{2,4})(?:\\s+Ref\\s+(?<ref>\\d{6,22}))?"),
        ),
        Template(
            "sbi_upi", "sbi",
            Regex("(?i)A/?C\\s*[x*]*(?<last4>\\d{4})\\s+(?<dir>debited|credited)\\s+by\\s+(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+on\\s+date\\s+(?<date>\\d{1,2}[A-Za-z]{3}\\d{2})\\s+(?:trf to|transfer from)\\s+(?<merchant>.+?)\\s+Ref\\s*no\\s*(?<ref>\\d{6,22})"),
        ),
        Template(
            "icici_card", "icici",
            Regex("(?i)(?:INR|Rs\\.?)\\s*(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+(?<dir>spent)\\s+using\\s+ICICI Bank\\s+Card\\s+(?:x+|\\*+)?(?<last4>\\d{4})\\s+on\\s+(?<date>\\d{2}-[A-Za-z]{3}-\\d{2})\\s+on\\s+(?<merchant>.+?)\\.\\s*Avl Limit:?\\s*(?:INR|Rs\\.?)\\s*(?<avl>[\\d,]+(?:\\.\\d{1,2})?)"),
        ),
        Template(
            "axis_card", "axis",
            Regex("(?i)(?<dir>Spent)\\s+(?:INR|Rs\\.?)\\s*(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+Axis Bank Card no\\.?\\s*(?:x+|\\*+)?(?<last4>\\d{4})\\s+(?<date>\\d{2}-\\d{2}-\\d{2})\\s+[\\d:]+\\s+IST\\s+(?<merchant>.+?)\\s+Avl Limit:?\\s*(?:INR|Rs\\.?)\\s*(?<avl>[\\d,]+(?:\\.\\d{1,2})?)"),
        ),
        Template(
            "kotak_upi", "kotak",
            Regex("(?i)(?<dir>Sent)\\s+Rs\\.?\\s*(?<amount>[\\d,]+(?:\\.\\d{1,2})?)\\s+from\\s+Kotak Bank\\s+AC\\s+[x*]*(?<last4>\\d{4})\\s+to\\s+(?<merchant>\\S+)\\s+on\\s+(?<date>\\d{2}-\\d{2}-\\d{2})\\.?\\s*UPI Ref\\s*(?<ref>\\d{6,22})"),
        ),
    )

    /** Not a money movement yet: reminders, requests, mandates, failed payments, statements. */
    private val NOT_A_TXN = Regex("(?i)(will be (?:debited|deducted|charged)|is due|due (?:on|by|date)|(?:total|minimum|min\\.?) (?:amount )?due|has requested|requested (?:money|rs|inr|₹)|collect request|payment request|\\b(?:failed|declined|unsuccessful)\\b|e-?mandate|autopay (?:is )?(?:set|registered|created)|standing instruction|statement (?:is |has been )?generated|bill (?:is |has been )?generated|bill (?:of|for) (?:rs|inr|₹).{0,40}(?:due|generated)|pre-?approved|emi (?:is )?due)")

    fun isOtpOrNoise(body: String): String? {
        if (OTP.containsMatchIn(body)) return "otp"
        val hasDir = DEBIT_WORDS.containsMatchIn(body) || CREDIT_WORDS.containsMatchIn(body)
        val hasConfirmedRef = REF.containsMatchIn(body)
        if (OTP_SOFT.containsMatchIn(body) && !(hasDir && hasConfirmedRef)) return "otp"
        if (NOT_A_TXN.containsMatchIn(body)) return "not a payment"
        if (PROMO.containsMatchIn(body) && !hasConfirmedRef) return "promotion"
        if (!AMOUNT.containsMatchIn(body) && !AMOUNT_BARE.containsMatchIn(body)) return "no amount"
        return null
    }

    fun parse(sender: String, body: String, receivedAt: Long, zone: ZoneId = ZoneId.systemDefault(), allowAnySender: Boolean = false): ParseResult {
        val brand = Brands.bySender(sender)
        if (brand == null && !allowAnySender) return ParseResult.Skipped("sender not on the allow-list")
        isOtpOrNoise(body)?.let { return ParseResult.Skipped(it) }

        for (t in templates) {
            val m = t.regex.find(body) ?: continue
            val g = m.groups
            val amount = money(g["amount"]?.value) ?: continue
            val dirWord = g["dir"]?.value?.lowercase() ?: ""
            val dir = if (dirWord.startsWith("credit") || dirWord.startsWith("refund")) Direction.CREDIT else Direction.DEBIT
            val type = runCatching { g["type"]?.value }.getOrNull()?.lowercase()
            val method = when {
                type == "credit" -> Method.CREDIT_CARD
                type == "debit" -> Method.DEBIT_CARD
                t.name.endsWith("_card") -> if (body.contains("debit card", true)) Method.DEBIT_CARD else Method.CREDIT_CARD
                t.name.endsWith("_upi") -> Method.UPI
                else -> methodOf(body)
            }
            val merchantRaw = g["merchant"]?.value?.trim()
            val date = runCatching { g["date"]?.value }.getOrNull()?.let(::parseDate)
            val ref = runCatching { g["ref"]?.value }.getOrNull() ?: REF.find(body)?.groupValues?.get(1)
            val avl = runCatching { g["avl"]?.value }.getOrNull()?.let(::money)
            return ParseResult.Ok(build(amount, dir, merchantRaw, t.bank, g["last4"]?.value, method, date, receivedAt, zone, ref, BALANCE.find(body)?.groupValues?.get(1)?.let(::money), avl, false, t.name))
        }
        return generic(body, brand?.key, receivedAt, zone)
    }

    private fun generic(body: String, bankKey: String?, receivedAt: Long, zone: ZoneId): ParseResult {
        val amountMatches = (AMOUNT.findAll(body) + AMOUNT_BARE.findAll(body)).toList()
        val debits = DEBIT_WORDS.findAll(body).toList()
        val credits = CREDIT_WORDS.findAll(body).toList()
        if (amountMatches.isEmpty()) return ParseResult.Skipped("no amount")
        val cardPayment = CARD_PAYMENT.containsMatchIn(body)

        // The first amount near a debit or credit word wins; when both appear, the closest word decides.
        val words = (debits.map { it to Direction.DEBIT } + credits.map { it to Direction.CREDIT })
        val pick = amountMatches.minByOrNull { a ->
            words.minOfOrNull { (w, _) -> kotlin.math.abs(w.range.first - a.range.first) } ?: Int.MAX_VALUE
        } ?: amountMatches.first()
        // Balance and limit amounts are never the transaction amount.
        val balLimitRe = Regex("(?i)\\b(?:(?:avl|available)\\s*)?(?:bal(?:ance)?|limit)\\b")
        val txnAmount = amountMatches.filterNot { a ->
            val before = body.substring(maxOf(0, a.range.first - 22), a.range.first)
            balLimitRe.containsMatchIn(before)
        }.let { cands -> if (pick in cands) pick else cands.firstOrNull() ?: pick }
        val amount = money(txnAmount.groupValues[1]) ?: return ParseResult.Skipped("bad amount")
        val near = words.minByOrNull { (w, _) -> kotlin.math.abs(w.range.first - txnAmount.range.first) }?.second
        // Money leaving a bank account to pay a credit card bill: a transfer, not new spending.
        val billDebit = !cardPayment && near == Direction.DEBIT && com.zeusvault.core.domain.MoneyFlow.isBillSms(body)
        val dir = if (cardPayment) Direction.CREDIT else near

        val last4 = ACCOUNT.find(body)?.groupValues?.get(1)
        val upi = UPI_ID.findAll(body).map { it.value }.firstOrNull()
        val payeeRaw = PAYEE.findAll(body).map { it.groupValues[1].trim() }
            .firstOrNull { p -> !Regex("(?i)^(your|a/?c|ac|account|card|rs|inr)\\b").containsMatchIn(p) && p.any { it.isLetter() } }
            ?: upi
        val dateMatch = DATE.findAll(body).mapNotNull { parseDate(it.value) }.firstOrNull()
        val ref = REF.find(body)?.groupValues?.get(1)?.takeIf { it.any(Char::isDigit) }
        val bal = BALANCE.find(body)?.groupValues?.get(1)?.let(::money)
        val avl = AVL_LIMIT.find(body)?.groupValues?.get(1)?.let(::money)
        val method = methodOf(body)
        if (dir == null) {
            return ParseResult.Partial(build(amount, Direction.DEBIT, payeeRaw, bankKey, last4, method, dateMatch, receivedAt, zone, ref, bal, avl, cardPayment, "generic", forceReview = true))
        }
        if (billDebit) return ParseResult.Ok(build(amount, dir!!, "Credit card bill", bankKey, last4, if (method == Method.CREDIT_CARD) Method.NETBANKING else method, dateMatch, receivedAt, zone, ref, bal, avl, true, "card_bill"))
        val t = build(amount, dir, payeeRaw, bankKey, last4, method, dateMatch, receivedAt, zone, ref, bal, avl, cardPayment, "generic")
        return if (t.needsReview) ParseResult.Partial(t) else ParseResult.Ok(t)
    }

    private fun methodOf(body: String): Method {
        val b = body.lowercase()
        return when {
            b.contains("credit card") || Regex("\\bcc\\b").containsMatchIn(b) -> Method.CREDIT_CARD
            b.contains("debit card") -> Method.DEBIT_CARD
            b.contains("upi") || b.contains("vpa") || UPI_ID.containsMatchIn(body) -> Method.UPI
            b.contains("atm") || b.contains("withdrawn") || b.contains("cash wdl") -> Method.CASH
            b.contains("neft") || b.contains("imps") || b.contains("rtgs") || b.contains("net banking") || b.contains("netbanking") -> Method.NETBANKING
            b.contains("card") && (b.contains("avl limit") || b.contains("available limit")) -> Method.CREDIT_CARD
            b.contains("card") -> Method.DEBIT_CARD
            else -> Method.OTHER
        }
    }

    private fun build(
        amount: BigDecimal, dir: Direction, payeeRaw: String?, bankKey: String?, last4: String?, method: Method, date: LocalDate?,
        receivedAt: Long, zone: ZoneId, ref: String?, bal: BigDecimal?, avl: BigDecimal?, cardPayment: Boolean, template: String,
        forceReview: Boolean = false,
    ): ParsedTxn {
        val clean = cleanPayee(payeeRaw, method)
        val category = when {
            cardPayment -> "Transfers"
            method == Method.CASH -> "Cash"
            dir == Direction.CREDIT && Merchants.categorise(clean) == null -> "Income"
            else -> Merchants.categorise(clean) ?: "Other"
        }
        // Keep the message's date with the SMS time of day; fall back to the SMS time.
        // A date far from when the SMS arrived is a misread (an account number, say), not the date.
        val received0 = java.time.Instant.ofEpochMilli(receivedAt).atZone(zone).toLocalDate()
        val date = date?.takeIf { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it, received0)) <= 366 }
        val ts = date?.let {
            val received = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(receivedAt), zone)
            if (it == received.toLocalDate()) receivedAt else it.atTime(received.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
        } ?: receivedAt
        val review = forceReview || (category == "Other" && !cardPayment) || clean.isBlank() || clean == "Unknown"
        return ParsedTxn(amount, dir, payeeRaw, clean.ifBlank { "Unknown" }, payeeKey(clean), category, bankKey, last4, method, date, ts, ref, bal, avl, cardPayment, review, template)
    }

    private val NOISE = Regex("(?i)\\b(upi|pos|ecom|e-com|pvt|private|ltd|limited|llp|in|india|ind|txn|payment|paytm-?|razorpay|rzp|payu|ccavenue|billdesk\\*?|vpa|mb|imps|neft)\\b")
    private val CITIES = Regex("(?i)\\b(mumbai|bangalore|bengaluru|delhi|new delhi|gurgaon|gurugram|noida|pune|hyderabad|chennai|kolkata|ahmedabad|gandhinagar|surat|jaipur|lucknow|kochi|indore|vadodara|nagpur|bhopal|chandigarh)\\b")

    /** Strip noise words, trailing city names and numbers, then title-case. UPI IDs keep their handle. */
    fun cleanPayee(raw: String?, method: Method = Method.OTHER): String {
        if (raw.isNullOrBlank()) return ""
        val t = raw.trim().trimEnd('.', ',').replace(Regex("(?i)^(vpa|upi)[\\s:-]+"), "")
        if (UPI_ID.matches(t)) {
            val local = t.substringBefore('@')
            val known = Merchants.categorise(local)
            return if (known != null) titleCase(local.replace(Regex("[._\\-0-9]+"), " ").trim()) else t.lowercase()
        }
        var s = t.replace('*', ' ').replace('_', ' ')
        s = NOISE.replace(s, " ")
        s = CITIES.replace(s, " ")
        s = s.replace(Regex("\\b\\d{3,}\\b"), " ").replace(Regex("[^A-Za-z0-9&@.' ]"), " ")
        s = s.replace(Regex("\\s+"), " ").trim().trimEnd('.')
        return titleCase(s)
    }

    private fun titleCase(s: String) = s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w ->
        if (w.length <= 3 && w.all { it.isUpperCase() } && w !in setOf("THE", "AND")) w else w.lowercase().replaceFirstChar { it.uppercase() }
    }

    fun payeeKey(clean: String) = clean.lowercase().replace(Regex("[^a-z0-9@.]"), "")

    fun money(s: String?): BigDecimal? = s?.replace(",", "")?.trim()?.trimEnd('.')?.toBigDecimalOrNull()?.setScale(2, java.math.RoundingMode.HALF_UP)

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parseDate(s: String): LocalDate? {
        val t = s.trim()
        runCatching { return LocalDate.parse(t, DateTimeFormatter.ISO_LOCAL_DATE) }
        val m = Regex("^(\\d{1,2})[-/ ]?(\\d{1,2}|[A-Za-z]{3})[-/ ]?(\\d{2,4})$").find(t) ?: return null
        val day = m.groupValues[1].toInt()
        val mon = m.groupValues[2].let { it.toIntOrNull() ?: (MONTHS.indexOf(it.lowercase(Locale.ENGLISH)) + 1) }
        var year = m.groupValues[3].toInt()
        if (year < 100) year += 2000
        return runCatching { LocalDate.of(year, mon, day) }.getOrNull()
    }
}

/** Banks often send two alerts for one payment: same amount and account within 10 minutes, or the same reference. */
object Dedupe {
    const val WINDOW_MS = 10 * 60_000L

    data class Key(val amountPaise: Long, val last4: String?, val timestamp: Long, val reference: String?)

    fun isDuplicate(new: Key, existing: List<Key>): Boolean = existing.any { e ->
        (new.reference != null && new.reference == e.reference) ||
            (new.amountPaise == e.amountPaise && kotlin.math.abs(new.timestamp - e.timestamp) <= WINDOW_MS &&
                (new.last4 == null || e.last4 == null || new.last4 == e.last4))
    }
}
