package com.zeusvault.core.schema

/**
 * Indian ID and banking validation, as listed in the plan. Each check returns null when the
 * value is valid, or a one-line fix to show under the field.
 */
enum class Check { PAN, AADHAAR, VOTER_ID, PASSPORT, IFSC, MICR, PRAN, PIN_CODE, PHONE, EMAIL, CARD, UPI, VEHICLE_REG, URL, MONTH_YEAR, DAY_OF_MONTH, DIGITS }

object Validators {
    private val PAN_RE = Regex("^[A-Z]{5}[0-9]{4}[A-Z]$")
    private val VOTER_RE = Regex("^[A-Z]{3}[0-9]{7}$")
    private val PASSPORT_RE = Regex("^[A-Z][0-9]{7}$")
    private val IFSC_RE = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    private val MICR_RE = Regex("^[0-9]{9}$")
    private val PRAN_RE = Regex("^[0-9]{12}$")
    private val PIN_RE = Regex("^[1-9][0-9]{5}$")
    private val PHONE_RE = Regex("^[6-9][0-9]{9}$")
    private val EMAIL_RE = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val UPI_RE = Regex("^[A-Za-z0-9.\\-_]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}$")
    // Indian plates: GJ01AB1234, DL3CAF1234, and Bharat series 22BH1234AA.
    private val VEHICLE_RE = Regex("^([A-Z]{2}[0-9]{1,2}[A-Z]{0,3}[0-9]{4}|[0-9]{2}BH[0-9]{4}[A-Z]{1,2})$")
    private val URL_RE = Regex("^(https?://)?[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(/\\S*)?$")
    private val MONTH_YEAR_RE = Regex("^(0[1-9]|1[0-2])/([0-9]{2})$")

    fun normalise(check: Check, raw: String): String = when (check) {
        Check.PAN, Check.VOTER_ID, Check.PASSPORT, Check.IFSC, Check.VEHICLE_REG -> raw.uppercase().replace(" ", "").replace("-", "")
        Check.AADHAAR, Check.CARD, Check.PRAN, Check.MICR, Check.PIN_CODE, Check.DIGITS -> raw.filter { it.isDigit() }
        Check.PHONE -> raw.filter { it.isDigit() }.let { if (it.length == 12 && it.startsWith("91")) it.drop(2) else if (it.length == 11 && it.startsWith("0")) it.drop(1) else it }
        Check.UPI, Check.EMAIL -> raw.trim().lowercase()
        Check.MONTH_YEAR -> raw.replace(" ", "")
        else -> raw.trim()
    }

    fun validate(check: Check, raw: String): String? {
        if (raw.isBlank()) return null
        val v = normalise(check, raw)
        return when (check) {
            Check.PAN -> if (PAN_RE.matches(v)) null else "PAN has 5 letters, 4 digits and 1 letter, like ABCDE1234F"
            Check.AADHAAR -> when {
                v.length != 12 -> "Aadhaar has 12 digits"
                v.startsWith("0") || v.startsWith("1") -> "Aadhaar never starts with 0 or 1"
                !verhoeffValid(v) -> "This Aadhaar number has a typo; check the digits"
                else -> null
            }
            Check.VOTER_ID -> if (VOTER_RE.matches(v)) null else "Voter ID has 3 letters and 7 digits, like ABC1234567"
            Check.PASSPORT -> if (PASSPORT_RE.matches(v)) null else "Passport number is 1 letter and 7 digits, like K1234567"
            Check.IFSC -> if (IFSC_RE.matches(v)) null else "IFSC has 11 characters, like SBIN0001234"
            Check.MICR -> if (MICR_RE.matches(v)) null else "MICR has 9 digits"
            Check.PRAN -> if (PRAN_RE.matches(v)) null else "PRAN has 12 digits"
            Check.PIN_CODE -> if (PIN_RE.matches(v)) null else "PIN code has 6 digits"
            Check.PHONE -> if (PHONE_RE.matches(v)) null else "Mobile numbers have 10 digits and start with 6 to 9"
            Check.EMAIL -> if (EMAIL_RE.matches(v)) null else "Email looks like name@example.com"
            Check.CARD -> when {
                v.length !in 12..19 -> "Card numbers have 12 to 19 digits"
                !luhnValid(v) -> "This card number has a typo; check the digits"
                else -> null
            }
            Check.UPI -> if (UPI_RE.matches(v)) null else "UPI ID looks like name@bank"
            Check.VEHICLE_REG -> if (VEHICLE_RE.matches(v)) null else "Registration looks like GJ01AB1234"
            Check.URL -> if (URL_RE.matches(raw.trim())) null else "Enter a web address like example.com"
            Check.MONTH_YEAR -> if (MONTH_YEAR_RE.matches(v)) null else "Use MM/YY, like 08/29"
            // (Before 1.4 a valid day also fell through to the error, so no day could be saved.)
            Check.DAY_OF_MONTH -> if (v.filter { it.isDigit() }.toIntOrNull()?.let { it in 1..31 } == true) null else "Pick a day from 1 to 31"
            Check.DIGITS -> if (v.isNotEmpty()) null else "Digits only"
        }
    }

    fun luhnValid(digits: String): Boolean {
        if (digits.isEmpty() || !digits.all { it.isDigit() }) return false
        var sum = 0
        var dbl = false
        for (i in digits.indices.reversed()) {
            var d = digits[i] - '0'
            if (dbl) { d *= 2; if (d > 9) d -= 9 }
            sum += d
            dbl = !dbl
        }
        return sum % 10 == 0
    }

    private val verhoeffD = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
        intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6), intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
        intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8), intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
        intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2), intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
        intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4), intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0),
    )
    private val verhoeffP = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
        intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2), intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7),
        intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0), intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
        intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5), intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8),
    )
    private val verhoeffInv = intArrayOf(0, 4, 3, 2, 1, 5, 6, 7, 8, 9)

    fun verhoeffValid(num: String): Boolean {
        if (num.isEmpty() || !num.all { it.isDigit() }) return false
        var c = 0
        num.reversed().forEachIndexed { i, ch -> c = verhoeffD[c][verhoeffP[i % 8][ch - '0']] }
        return c == 0
    }

    /** Check digit that makes [num] + digit Verhoeff-valid (used by tests and sample data). */
    fun verhoeffDigit(num: String): Int {
        var c = 0
        num.reversed().forEachIndexed { i, ch -> c = verhoeffD[c][verhoeffP[(i + 1) % 8][ch - '0']] }
        return verhoeffInv[c]
    }

    /** Aadhaar shown as XXXX XXXX 1234. */
    fun maskAadhaar(v: String): String = normalise(Check.AADHAAR, v).let { if (it.length >= 4) "XXXX XXXX ${it.takeLast(4)}" else it }
}

/** Card network detection from the first digits, offline, per the plan's range table. */
enum class CardNetwork(val label: String) { VISA("Visa"), MASTERCARD("Mastercard"), RUPAY("RuPay"), AMEX("Amex"), DINERS("Diners"), DISCOVER("Discover"), JCB("JCB") }

object CardNetworks {
    fun detect(number: String): CardNetwork? {
        val d = number.filter { it.isDigit() }
        if (d.isEmpty()) return null
        fun p(n: Int) = d.take(n).toIntOrNull() ?: -1
        return when {
            d.startsWith("4") -> CardNetwork.VISA
            p(2) == 34 || p(2) == 37 -> CardNetwork.AMEX
            // RuPay and Discover share ranges; Indian-issued cards default to RuPay.
            p(2) == 60 || p(2) == 65 || p(2) == 81 || p(2) == 82 || p(3) == 508 || p(3) == 353 || p(3) == 356 -> CardNetwork.RUPAY
            d.length >= 2 && p(2) in 51..55 -> CardNetwork.MASTERCARD
            d.length >= 4 && p(4) in 2221..2720 -> CardNetwork.MASTERCARD
            p(2) == 36 || p(2) == 38 || (d.length >= 3 && p(3) in 300..305) -> CardNetwork.DINERS
            p(4) == 6011 || (d.length >= 3 && p(3) in 644..649) -> CardNetwork.DISCOVER
            d.length >= 4 && p(4) in 3528..3589 -> CardNetwork.JCB
            else -> null
        }
    }
}
