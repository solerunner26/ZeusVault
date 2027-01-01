package com.zeusvault.core.crypto

import java.security.SecureRandom
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max

data class GeneratorOptions(
    val length: Int = 20,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val avoidLookAlikes: Boolean = false,
    val passphrase: Boolean = false,
    val words: Int = 5,
    val separator: String = "-",
)

/** Length 8 to 64, letters, numbers and symbols, look-alike skipping and a word passphrase mode. */
class PasswordGenerator(private val wordList: List<String>, private val random: SecureRandom = SecureRandom()) {
    companion object {
        const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        const val LOWER = "abcdefghijklmnopqrstuvwxyz"
        const val DIGITS = "0123456789"
        const val SYMBOLS = "!@#\$%^&*()-_=+[]{};:,.?/"
        const val LOOK_ALIKES = "Il1O0o|`'\""
    }

    fun generate(o: GeneratorOptions): String {
        if (o.passphrase) {
            val n = o.words.coerceIn(3, 12)
            return (1..n).joinToString(o.separator) { wordList[random.nextInt(wordList.size)] }
        }
        val len = o.length.coerceIn(8, 64)
        fun clean(s: String) = if (o.avoidLookAlikes) s.filterNot { it in LOOK_ALIKES } else s
        val sets = buildList {
            if (o.upper) add(clean(UPPER))
            if (o.lower) add(clean(LOWER))
            if (o.digits) add(clean(DIGITS))
            if (o.symbols) add(clean(SYMBOLS))
        }.ifEmpty { listOf(clean(LOWER)) }
        val all = sets.joinToString("")
        // One from each chosen class, the rest from all, then a Fisher-Yates shuffle.
        val chars = sets.map { it[random.nextInt(it.length)] }.toMutableList()
        while (chars.size < len) chars += all[random.nextInt(all.length)]
        for (i in chars.indices.reversed()) {
            val j = random.nextInt(i + 1)
            val t = chars[i]; chars[i] = chars[j]; chars[j] = t
        }
        return chars.joinToString("")
    }
}

enum class Strength(val label: String, val score: Int) { VERY_WEAK("Very weak", 0), WEAK("Weak", 1), FAIR("Fair", 2), STRONG("Strong", 3), VERY_STRONG("Very strong", 4) }

/** An on-device estimate: character-pool entropy with penalties for common patterns. No breach lookup. */
object PasswordStrength {
    private val common = setOf(
        "password", "123456", "12345678", "qwerty", "abc123", "111111", "iloveyou", "admin", "welcome", "letmein",
        "monkey", "dragon", "sunshine", "princess", "football", "india123", "password1", "qwerty123", "123123", "000000",
    )

    fun entropyBits(pw: String): Double {
        if (pw.isEmpty()) return 0.0
        var pool = 0
        if (pw.any { it.isLowerCase() }) pool += 26
        if (pw.any { it.isUpperCase() }) pool += 26
        if (pw.any { it.isDigit() }) pool += 10
        if (pw.any { !it.isLetterOrDigit() }) pool += 33
        var bits = pw.length * log2(max(pool, 2).toDouble())
        val lower = pw.lowercase()
        if (common.any { lower == it || (pw.length <= 16 && lower.contains(it)) }) bits = minOf(bits, 10.0)
        else if (common.any { lower.contains(it) }) bits -= 24.0
        // Repeats and runs (aaaa, 1234, abcd) add little.
        val runs = pw.zipWithNext().count { (a, b) -> b == a || b == a + 1 || b == a - 1 }
        bits -= runs * 2.5
        if (Regex("(19|20)\\d{2}").containsMatchIn(pw)) bits -= 6
        if (pw.toSet().size <= 3) bits = minOf(bits, 8.0)
        return bits.coerceAtLeast(0.0)
    }

    fun estimate(pw: String): Strength {
        val dictionaryish = pw.contains('-') && pw.split('-').size >= 4 && pw.length >= 20
        val b = if (dictionaryish) max(entropyBits(pw), pw.split('-').size * ln(2048.0) / ln(2.0)) else entropyBits(pw)
        return when {
            b < 28 -> Strength.VERY_WEAK
            b < 40 -> Strength.WEAK
            b < 60 -> Strength.FAIR
            b < 80 -> Strength.STRONG
            else -> Strength.VERY_STRONG
        }
    }
}

data class PasswordIssue(val recordId: Long, val title: String, val weak: Boolean, val reused: Boolean, val old: Boolean)

/** Password check: weak, reused and old passwords. Runs over already-revealed values in memory. */
object PasswordCheck {
    fun check(entries: List<Triple<Long, String, String>>, changedAt: Map<Long, Long>, now: Long, maxAgeDays: Int = 365): List<PasswordIssue> {
        val counts = entries.groupingBy { it.third }.eachCount()
        return entries.mapNotNull { (id, title, pw) ->
            if (pw.isEmpty()) return@mapNotNull null
            val weak = PasswordStrength.estimate(pw).score <= Strength.WEAK.score
            val reused = (counts[pw] ?: 0) > 1
            val old = changedAt[id]?.let { now - it > maxAgeDays * 86_400_000L } ?: false
            if (weak || reused || old) PasswordIssue(id, title, weak, reused, old) else null
        }
    }
}
