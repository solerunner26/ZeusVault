package com.zeusvault.core.schema

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Formatting for amounts (INR, Indian digit grouping) and dates, kept pure for tests. */
object Fmt {
    /**
     * Card expiry as you type: digits only, the slash added for you. "1131" -> "11/31", "8" -> "08/",
     * a pasted "11/2031" -> "11/31". Deleting works: backspace over the slash removes it.
     */
    fun expiryInput(previous: String, typed: String): String {
        Regex("""^\s*(\d{1,2})\s*[/-]\s*(\d{4}|\d{2})\s*$""").find(typed)?.let { m ->
            return m.groupValues[1].padStart(2, '0') + "/" + m.groupValues[2].takeLast(2)
        }
        var d = typed.filter { it.isDigit() }.take(4)
        if (d.length == 1 && d[0] in '2'..'9') d = "0$d"
        val growing = typed.length > previous.length
        return when {
            d.length > 2 -> d.take(2) + "/" + d.drop(2)
            d.length == 2 && growing -> "$d/"
            else -> d
        }
    }

    private val dayMonthF = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val fullF = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val monthYearF = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

    fun parseMoney(v: String?): BigDecimal? = v?.replace(",", "")?.replace("₹", "")?.trim()?.takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

    /** 1234567.5 -> "12,34,567.50"; whole rupees drop the decimals. */
    fun group(amount: BigDecimal): String {
        val neg = amount.signum() < 0
        val a = amount.abs().setScale(2, RoundingMode.HALF_UP)
        val whole = a.toBigInteger().toString()
        val frac = a.remainder(BigDecimal.ONE).movePointRight(2).toInt()
        val grouped = if (whole.length <= 3) whole else {
            val last3 = whole.takeLast(3)
            val rest = whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            "$rest,$last3"
        }
        val s = if (frac == 0) grouped else "$grouped.${"%02d".format(frac)}"
        return if (neg) "-$s" else s
    }

    fun money(v: String): String = parseMoney(v)?.let { money(it) } ?: v
    fun money(v: BigDecimal): String = (if (v.signum() < 0) "-₹" else "₹") + group(v.abs())
    fun money(v: Long): String = money(BigDecimal.valueOf(v))

    /** ₹1.42 Cr, ₹44.2 L, ₹46,790. */
    // ---- Dates as typed: DD-MM-YYYY (Indian order). Stored as ISO yyyy-MM-dd inside the vault. ----

    /** "1985-09-07" -> "07091985"; anything that isn't a full ISO date -> its digits, at most 8. */
    fun dateDigits(iso: String?): String {
        val d = date(iso) ?: return (iso ?: "").filter { it.isDigit() }.take(8)
        return "%02d%02d%04d".format(d.dayOfMonth, d.monthValue, d.year)
    }

    /**
     * Digits as the person types them. Separators, spaces and letters are dropped, so "07/09/1985",
     * "07-09-1985" and "07091985" all end up the same. A first day digit above 3 or a first month
     * digit above 1 can only be a single digit, so its 0 is added: "4" -> "04", "0412" -> "0412",
     * "045" -> "0405".
     */
    fun dateInput(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        val out = StringBuilder()
        for (ch in digits) {
            if (out.length >= 8) break
            when (out.length) {
                0 -> if (ch > '3') out.append('0')
                2 -> if (ch > '1') out.append('0')
            }
            out.append(ch)
        }
        return out.toString().take(8)
    }

    /** "070919" -> "07-09-19", "07" -> "07-": what the field shows, dashes added for the person. */
    fun dateShown(digits: String): String = buildString {
        digits.forEachIndexed { i, ch -> append(ch); if ((i == 1 || i == 3) && i < 7) append('-') }
    }

    /** A full, real date from 8 digits DDMMYYYY, or null. */
    fun dateFromDigits(digits: String): LocalDate? {
        if (digits.length != 8) return null
        return runCatching { LocalDate.of(digits.substring(4).toInt(), digits.substring(2, 4).toInt(), digits.substring(0, 2).toInt()) }.getOrNull()
    }

    const val DATE_INCOMPLETE = "Enter the full date, like 07-09-1985"

    /** What's wrong with a typed date, in words; null when it's empty or a real date. */
    fun dateProblem(digits: String): String? {
        if (digits.isEmpty()) return null
        val day = digits.take(2).toIntOrNull()
        val month = if (digits.length >= 4) digits.substring(2, 4).toInt() else null
        return when {
            digits.length >= 2 && (day == null || day !in 1..31) -> "Day must be 01 to 31"
            month != null && month !in 1..12 -> "Month must be 01 to 12"
            digits.length < 8 -> DATE_INCOMPLETE
            digits.substring(4).toInt() < 1900 -> "Year must be 1900 or later"
            dateFromDigits(digits) == null -> "That month doesn't have day $day"
            else -> null
        }
    }

    /** For forms on Save: why a date value can't be saved, or null. Blank is fine unless [required]. */
    fun dateError(value: String?, required: Boolean = false): String? = when {
        value.isNullOrBlank() -> if (required) "Add a date" else null
        date(value) != null -> null
        else -> dateProblem(dateInput(value)) ?: DATE_INCOMPLETE
    }

    /** A stored ISO date shown the way it's typed: "1985-09-07" -> "07-09-1985". */
    fun dateTyped(iso: String?): String = date(iso)?.let { dateShown(dateDigits(iso)) } ?: (iso ?: "")

    /** What's typed into an amount field: digits and one dot, at most 2 decimals, commas and spaces dropped. */
    fun amountInput(raw: String): String {
        val kept = raw.filter { it.isDigit() || it == '.' }
        val dot = kept.indexOf('.')
        if (dot < 0) return kept.take(12)
        return kept.substring(0, dot).take(12) + "." + kept.substring(dot + 1).replace(".", "").take(2)
    }

    /** An amount put back into an input field: "1505.00" -> "1505", "18490.50" -> "18490.5". */
    fun editable(v: BigDecimal): String = v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()

    fun compact(v: BigDecimal): String {
        val a = v.abs()
        val sign = if (v.signum() < 0) "-" else ""
        return when {
            a >= BigDecimal(10_000_000) -> sign + "₹" + a.divide(BigDecimal(10_000_000), 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " Cr"
            a >= BigDecimal(100_000) -> sign + "₹" + a.divide(BigDecimal(100_000), 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + " L"
            else -> sign + "₹" + group(a.setScale(0, RoundingMode.HALF_UP))
        }
    }

    fun date(iso: String?): LocalDate? = try { iso?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) } } catch (_: Exception) { null }
    fun dayMonth(iso: String): String = date(iso)?.format(dayMonthF) ?: iso
    fun dayMonth(d: LocalDate): String = d.format(dayMonthF)
    fun full(iso: String): String = date(iso)?.format(fullF) ?: iso
    fun full(d: LocalDate): String = d.format(fullF)
    fun monthYear(iso: String): String = date(iso)?.format(monthYearF) ?: iso
    fun monthYear(ym: YearMonth): String = ym.format(monthYearF)

    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    /** "In 3 days", "Today", "2 days late". */
    fun relative(due: LocalDate, today: LocalDate): String {
        val d = ChronoUnit.DAYS.between(today, due)
        return when {
            d == 0L -> "Today"
            d == 1L -> "Tomorrow"
            d > 1 -> "In $d days"
            d == -1L -> "1 day late"
            else -> "${-d} days late"
        }
    }

    fun parseMonthYear(mmYy: String): YearMonth? {
        val m = Regex("^(\\d{2})/(\\d{2})$").find(mmYy.replace(" ", "")) ?: return null
        val month = m.groupValues[1].toInt()
        if (month !in 1..12) return null
        return YearMonth.of(2000 + m.groupValues[2].toInt(), month)
    }
}
