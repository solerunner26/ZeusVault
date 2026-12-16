package com.zeusvault.core.importer

import com.zeusvault.core.brand.BrandKind
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.schema.Fmt
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Month

/**
 * Reads a health insurance (Mediclaim) policy schedule, as text from a PDF or a photo read on the
 * phone, and fills a Mediclaim policy for the person to check: insurer, plan, policy number, type,
 * members, sum insured, period, premium, TPA and helpline, nominee, room rent, co-pay, bonus, agent.
 * Anything it can't find is left empty, never guessed.
 */
object MediclaimReader {
    private val HEALTH_CUE = Regex("(?i)\\b(mediclaim|health\\s*(insurance|policy|plan|guard|optima|companion|shield|protector|infinity|suraksha)|sum\\s*insured|floater|hospitali[sz]ation|cashless|\\bTPA\\b|insured\\s*persons?|insured\\s*members?)\\b")
    private val POLICY_CUE = Regex("(?i)\\bpolicy\\b")

    private const val NUM = """(?:rs\.?|inr|₹|\(₹\)|\(rs\.?\))?\s*([\d,]+(?:\.\d{1,2})?)\s*(lakhs?|lacs?|crores?|cr\b|l\b)?"""
    private val POLICY_NO = Regex("""(?i)policy\s*(?:no\.?|number|#)\s*[:\-–]?\s*([A-Z0-9][A-Z0-9/\-]{5,40})""")
    private val PLAN = Regex("""(?i)(?:plan|product)\s*(?:name)?\s*[:\-–]\s*([^\n]{3,70})""")
    private val SUM_INSURED = Regex("""(?i)(?:basic\s*)?sum\s*insured(?:\s*\(?(?:rs\.?|inr|₹)\)?)?(?:\s*per\s*(?:policy|year|family))?\s*[:\-–]?\s*$NUM""")
    private val TOP_UP = Regex("""(?i)(?:super\s*)?top[\s-]?up\s*(?:sum\s*insured|cover)?\s*[:\-–]\s*$NUM""")
    private val BONUS = Regex("""(?i)(?:no\s*claim\s*bonus|cumulative\s*bonus|\bncb\b|\bcb\b)\s*(?:amount|earned)?\s*[:\-–]\s*$NUM""")
    private val PREMIUM_TOTAL = Regex("""(?i)(?:total|gross|final)\s*premium(?:\s*(?:amount|paid|payable))?(?:\s*\((?:incl|including|inclusive)[^)]*\))?\s*[:\-–]?\s*$NUM""")
    private val PREMIUM_ANY = Regex("""(?i)premium\s*(?:amount|paid|payable)(?:\s*\((?:incl|including|inclusive)[^)]*\))?\s*[:\-–]?\s*$NUM|(?i)premium(?:\s*\((?:incl|including|inclusive)[^)]*\))?\s*[:\-–]\s*$NUM""")
    private const val DATE = """(\d{1,2}(?:st|nd|rd|th)?[\s./-]+(?:\d{1,2}|[A-Za-z]{3,9})[\s.,/-]+\d{4}|[A-Za-z]{3,9}\s+\d{1,2},?\s+\d{4})"""
    private val PERIOD = Regex("""(?i)(?:policy\s*)?(?:period|tenure|duration)\s*(?:of\s*insurance)?\s*[:\-–]?\s*(?:from\s*)?$DATE(?:\s*\(?\d{1,2}[:.]\d{2}\s*(?:hrs|am|pm)?\)?)?\s*(?:to|till|until|-|–)\s*(?:midnight\s*of\s*)?$DATE""")
    private val START = Regex("""(?i)(?:policy\s*)?(?:start|commencement|inception|risk\s*start)\s*date\s*[:\-–]?\s*$DATE""")
    private val END = Regex("""(?i)(?:policy\s*)?(?:end|expiry|expiration|maturity)\s*date\s*[:\-–]?\s*$DATE|(?i)valid\s*(?:till|upto|up\s*to)\s*[:\-–]?\s*$DATE""")
    private val TPA = Regex("""(?i)\bTPA\b\s*(?:name|details)?\s*[:\-–]\s*([A-Za-z][A-Za-z0-9&.,() '-]{2,60})""")
    private val IN_HOUSE = Regex("""(?i)(?:claims?|settle\w*)[^\n]{0,40}in[\s-]?house|in[\s-]?house[^\n]{0,40}(?:claims?|settle\w*|tpa)""")
    private val HELPLINE = Regex("""(?i)(?:toll[\s-]?free|helpline|customer\s*care|call\s*centre|call\s*center|claims?\s*(?:intimation|helpline)?)[^\n\d]{0,30}(1800[\s-]?\d{3}[\s-]?\d{4}|1860[\s-]?\d{3}[\s-]?\d{4}|[6-9]\d{9}|0\d{2,4}[\s-]?\d{6,8})""")
    private val NOMINEE = Regex("""(?i)nominee(?:'s)?\s*(?:name)?\s*[:\-–]\s*([A-Za-z][A-Za-z.' ]{2,40}[A-Za-z.])""")
    private val ROOM = Regex("""(?i)room\s*rent(?:\s*(?:limit|eligibility|capping))?\s*[:\-–]\s*([^\n]{2,60})""")
    private val COPAY = Regex("""(?i)co-?\s*pay(?:ment)?[^\n\d%]{0,25}(\d{1,2})\s*%""")
    private val AGENT = Regex("""(?i)(?:agent|intermediary|advisor|broker)\s*(?:name)?\s*[:\-–]\s*([A-Za-z][A-Za-z.&' ]{2,50}[A-Za-z.])""")
    private val PROPOSER = Regex("""(?i)(?:proposer|policy\s*holder|insured)(?:'s)?\s*(?:name)?\s*[:\-–]\s*(?:mr\.?|mrs\.?|ms\.?|dr\.?)?\s*([A-Za-z][A-Za-z.' ]{2,40}[A-Za-z.])""")
    private val RELATION = Regex("""(?i)\b(self|spouse|wife|husband|son|daughter|father|mother|father[\s-]in[\s-]law|mother[\s-]in[\s-]law|brother|sister|child|dependent\s*(?:son|daughter|child))\b""")
    private val MEMBER_LINE = Regex("""^(?:(?:insured\s*)?(?:members?|persons?|name)\s*(?:name)?\s*[:\-–]\s*)?(?:\d{1,2}\s*[.)]?\s+)?(?:mr\.?\s+|mrs\.?\s+|ms\.?\s+|master\s+|miss\s+|baby\s+)?([A-Z][A-Za-z.']+(?:\s+[A-Z][A-Za-z.']+){0,3})\s*(?:[,|/(\-–]\s*|\s+)(self|spouse|wife|husband|son|daughter|father|mother|father[\s-]in[\s-]law|mother[\s-]in[\s-]law|brother|sister|child)\b""", RegexOption.IGNORE_CASE)

    fun looksLikeHealthPolicy(text: String): Boolean = POLICY_CUE.containsMatchIn(text) && HEALTH_CUE.findAll(text).count() >= 2

    fun read(text: String): DocumentReader.Found? {
        if (!looksLikeHealthPolicy(text)) return null
        val insurer = insurerIn(text)
        val policyNo = POLICY_NO.find(text)?.groupValues?.get(1)?.trimEnd('-', '/')?.takeIf { it.any(Char::isDigit) }
        val plan = PLAN.find(text)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')?.takeIf { it.length >= 3 && !it.contains(Regex("(?i)policy\\s*no")) }
        val sum = SUM_INSURED.find(text)?.let { money(it.groupValues[1], it.groupValues[2]) }
        val topUp = TOP_UP.find(text)?.let { money(it.groupValues[1], it.groupValues[2]) }
        val bonus = BONUS.find(text)?.let { money(it.groupValues[1], it.groupValues[2]) }
        val premium = PREMIUM_TOTAL.find(text)?.let { money(it.groupValues[1], it.groupValues[2]) }
            ?: PREMIUM_ANY.find(text)?.let { m -> if (m.groupValues[1].isNotEmpty()) money(m.groupValues[1], m.groupValues[2]) else money(m.groupValues[3], m.groupValues[4]) }
        val period = PERIOD.find(text)
        val start = period?.groupValues?.get(1)?.let(::date) ?: START.find(text)?.groupValues?.get(1)?.let(::date)
        val end = period?.groupValues?.get(2)?.let(::date) ?: END.find(text)?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).let(::date) }
        val type = typeIn(text)
        val tpa = TPA.find(text)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')?.takeUnless { it.contains(Regex("""(?i)^(name|details|address|not\s*applicable|n\.?a\.?|nil|none)$""")) }
            ?: if (IN_HOUSE.containsMatchIn(text)) "Insurer (in-house)" else null
        val helpline = HELPLINE.find(text)?.groupValues?.get(1)?.filter(Char::isDigit)
        val nominee = NOMINEE.find(text)?.groupValues?.get(1)?.let(::tidy)
        val room = ROOM.find(text)?.groupValues?.get(1)?.trim()?.trimEnd('.', ',')
        val copay = COPAY.find(text)?.groupValues?.get(1)
        val agent = AGENT.find(text)?.groupValues?.get(1)?.let(::tidy)
        val proposer = PROPOSER.find(text)?.groupValues?.get(1)?.let(::tidy)
        val members = membersIn(text)

        val fields = buildMap {
            insurer?.let { put("company", it) }
            plan?.let { put("plan", it) }
            policyNo?.let { put("policy_no", it) }
            type?.let { put("policy_type", it) }
            if (members.isNotEmpty()) put("members", members.joinToString(", "))
            sum?.let { put("sum_assured", it.toPlainString()) }
            topUp?.let { put("top_up", it.toPlainString()) }
            bonus?.let { put("bonus", it.toPlainString()) }
            start?.let { put("start", it.toString()) }
            end?.let { put("next_due", it.toString()) }
            premium?.let { put("premium", it.toPlainString()) }
            tpa?.let { put("tpa", it) }
            helpline?.let { put("tpa_phone", it) }
            nominee?.let { put("nominee", it) }
            room?.let { put("room_rent", it) }
            copay?.let { put("copay", it) }
            agent?.let { put("advisor", it) }
            (proposer ?: members.firstOrNull())?.let { put("holder", it) }
        }
        // Too little to be useful: let the general reader handle the file.
        if (fields.keys.intersect(setOf("policy_no", "sum_assured", "next_due", "company")).size < 2) return null
        val title = listOfNotNull(insurer, plan ?: "health policy").joinToString(" ")
        return DocumentReader.Found(
            typeId = "health_insurance",
            title = title,
            fields = fields,
            shown = listOfNotNull(
                insurer?.let { "Insurer" to it },
                plan?.let { "Plan" to it },
                policyNo?.let { "Policy number" to "•••• ${it.takeLast(4)}" },
                type?.let { "Type" to it },
                members.takeIf { it.isNotEmpty() }?.let { "Members" to it.joinToString(", ") },
                sum?.let { "Sum insured" to Fmt.money(it).substringBefore(".00") },
                topUp?.let { "Top-up" to Fmt.money(it).substringBefore(".00") },
                start?.let { s -> end?.let { e -> "Period" to "${Fmt.full(s)} to ${Fmt.full(e)}" } } ?: end?.let { "Renewal" to Fmt.full(it) },
                premium?.let { "Premium" to Fmt.money(it).substringBefore(".00") },
                tpa?.let { "Claims by" to it },
                helpline?.let { "Helpline" to it },
                nominee?.let { "Nominee" to it },
            ),
            dedupeKey = "policy:${policyNo ?: title.lowercase()}",
        )
    }

    private fun insurerIn(text: String): String? {
        // The insurer is named near the top; prefer the first insurer brand that appears.
        val hits = Brands.all.filter { it.kind == BrandKind.INSURER }.mapNotNull { b ->
            (listOf(b.name) + b.aliases).mapNotNull { a -> Regex("(?i)(?<![a-z])" + Regex.escape(a) + "(?![a-z])").find(text)?.range?.first }.minOrNull()?.let { b to it }
        }
        return hits.minByOrNull { it.second }?.first?.name
    }

    private fun typeIn(text: String): String? = when {
        Regex("(?i)super\\s*top[\\s-]?up").containsMatchIn(text) -> "Super top-up"
        Regex("(?i)\\btop[\\s-]?up\\b").containsMatchIn(text) && !Regex("(?i)top[\\s-]?up\\s*(sum\\s*insured|cover)\\s*[:\\-–]").containsMatchIn(text) -> "Top-up"
        Regex("(?i)\\bfloater\\b").containsMatchIn(text) -> "Family floater"
        Regex("(?i)\\bgroup\\s*(mediclaim|health|insurance|policy)").containsMatchIn(text) -> "Group (employer)"
        Regex("(?i)senior\\s*citi[sz]en").containsMatchIn(text) -> "Senior citizen"
        Regex("(?i)\\bindividual\\b").containsMatchIn(text) -> "Individual"
        else -> null
    }

    /** Insured people: lines that pair a name with a relationship ("Meera Shah  Spouse  12/03/1990"). */
    internal fun membersIn(text: String): List<String> {
        val out = linkedSetOf<String>()
        text.lines().map { it.trim() }.forEach { line ->
            val m = MEMBER_LINE.find(line) ?: return@forEach
            val name = tidy(m.groupValues[1])
            val words = name.split(' ')
            val notAName = Regex("(?i)^(relationship|relation|name|insured|member|proposer|nominee|policy|sum|date|age|gender|sr|s\\.?no)$")
            if (words.any { notAName.matches(it) } || name.length < 3) return@forEach
            out += name
        }
        return out.toList()
    }

    private fun tidy(n: String) = n.trim().replace(Regex("\\s+"), " ").split(' ').joinToString(" ") { w ->
        if (w.length > 1 && w == w.uppercase()) w.lowercase().replaceFirstChar { it.uppercase() } else w
    }

    /** "5,00,000", "5 Lakh", "5L", "1 Crore" -> rupees. */
    internal fun money(num: String, unit: String): BigDecimal? {
        val n = num.replace(",", "").toBigDecimalOrNull() ?: return null
        val u = unit.lowercase()
        val v = when {
            u.startsWith("lakh") || u.startsWith("lac") || u == "l" -> n * BigDecimal(100_000)
            u.startsWith("crore") || u == "cr" -> n * BigDecimal(10_000_000)
            else -> n
        }
        return v.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.takeIf { it.signum() > 0 }
    }

    /** Indian day-first dates in the forms policy schedules use. */
    internal fun date(raw: String): LocalDate? {
        val s = raw.trim().replace(Regex("(?i)(\\d)(st|nd|rd|th)"), "$1")
        Regex("""^(\d{1,2})[\s./-]+(\d{1,2})[\s./-]+(\d{4})$""").find(s)?.let { m ->
            return runCatching { LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
        }
        Regex("""^(\d{1,2})[\s./-]+([A-Za-z]{3,9})[\s.,/-]+(\d{4})$""").find(s)?.let { m ->
            val mon = month(m.groupValues[2]) ?: return null
            return runCatching { LocalDate.of(m.groupValues[3].toInt(), mon, m.groupValues[1].toInt()) }.getOrNull()
        }
        Regex("""^([A-Za-z]{3,9})\s+(\d{1,2}),?\s+(\d{4})$""").find(s)?.let { m ->
            val mon = month(m.groupValues[1]) ?: return null
            return runCatching { LocalDate.of(m.groupValues[3].toInt(), mon, m.groupValues[2].toInt()) }.getOrNull()
        }
        return null
    }

    private fun month(name: String): Month? {
        val n = name.lowercase().take(3)
        return Month.entries.firstOrNull { it.name.lowercase().take(3) == n }
    }
}
