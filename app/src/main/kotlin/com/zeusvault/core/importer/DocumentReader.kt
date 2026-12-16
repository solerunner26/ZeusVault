package com.zeusvault.core.importer

import com.zeusvault.core.brand.BrandKind
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.schema.CardNetworks
import com.zeusvault.core.schema.Check
import com.zeusvault.core.schema.Validators

/**
 * Reads text taken from a screenshot, PDF or Word file (on the phone) and works out what it holds
 * and where it belongs in the vault: cards, bank accounts, logins, UPI IDs, ID numbers and
 * Mediclaim policies.
 * Nothing is saved here; the person reviews what was found first. CVVs are never kept.
 */
object DocumentReader {

    /** One thing found. [typeId] is the vault record type; [toProfile] means "add to My profile". */
    data class Found(
        val typeId: String,
        val title: String,
        val fields: Map<String, String>,
        val secrets: Map<String, String> = emptyMap(),
        /** What the person sees before saving, already masked. */
        val shown: List<Pair<String, String>>,
        val toProfile: Boolean = false,
        /** Used to spot something already in the vault (card last 4, account number, PAN…). */
        val dedupeKey: String,
    )

    data class Result(val found: List<Found>, val cvvDropped: Boolean)

    private val CARD = Regex("(?<![\\d])(?:\\d[ -]?){12,18}\\d(?![\\d])")
    private val EXPIRY = Regex("(?<![\\d/])(0?[1-9]|1[0-2])\\s*/\\s*(\\d{4}|\\d{2})(?![\\d/])")
    private val EXPIRY_LABEL = Regex("(?i)(valid\\s*(thru|through|till|upto|up to|to)|exp(iry|ires|\\.)?|\\bv\\s*/\\s*t\\b|good\\s*thru)")
    private val CVV = Regex("(?i)\\b(cvv2?|cvc2?|cid|security\\s*code)\\b\\D{0,8}(\\d{3,4})")
    private val HOLDER = Regex("(?i)(?:card\\s*holder(?:'s)?(?:\\s*name)?|name\\s*on\\s*(?:the\\s*)?card|holder\\s*name|account\\s*holder|\\bname)\\s*[:=\\-]?\\s*([A-Za-z][A-Za-z.' ]{1,40}[A-Za-z.])")
    private val LIMIT = Regex("(?i)(?:credit\\s*)?limit\\s*[:=\\-]?\\s*(?:rs\\.?|inr|₹)?\\s*([\\d,]{3,12}(?:\\.\\d{1,2})?)")
    private val ACCOUNT = Regex("(?i)(?:a/?c|acct|account)\\s*(?:no\\.?|number|num|#)?\\s*[:=\\-]?\\s*(\\d[\\d ]{7,20}\\d)")
    private val IFSC = Regex("\\b([A-Z]{4}0[A-Z0-9]{6})\\b")
    private val USER = Regex("(?i)(?:user\\s*(?:name|id)|login\\s*(?:id|name)?|customer\\s*id|cust\\s*id|client\\s*id|e-?mail(?:\\s*id)?)\\s*[:=\\-]\\s*(\\S{2,80})")
    private val PASSWORD = Regex("(?i)(?:password|passwd|pwd|pass\\s*code|passcode)\\s*[:=\\-]\\s*(\\S{3,128})")
    private val TXN_PIN = Regex("(?i)(?:m-?pin|txn\\s*pin|transaction\\s*(?:pin|password)|upi\\s*pin)\\s*[:=\\-]\\s*(\\S{4,12})")
    private val WEBSITE = Regex("(?i)\\b((?:https?://)?(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|in|co\\.in|net|org|bank\\.in|gov\\.in|io|app)(?:/\\S*)?)")
    private val UPI = Regex("\\b([A-Za-z0-9._-]{2,64}@[A-Za-z]{2,32})\\b(?!\\.)")
    private val PAN = Regex("\\b([A-Z]{5}[0-9]{4}[A-Z])\\b")
    private val AADHAAR = Regex("(?<!\\d)([2-9]\\d{3})\\s?(\\d{4})\\s?(\\d{4})(?!\\d)")
    private val PASSPORT = Regex("(?i)passport\\D{0,20}\\b([A-Z][0-9]{7})\\b")
    private val DL = Regex("\\b([A-Z]{2}[0-9OIl]{2})[ -]?([0-9]{4})([0-9]{7})\\b")
    private val ACCOUNT_TYPE = Regex("(?i)\\b(savings|current|salary|nre|nro)\\b")

    fun read(raw: String): Result {
        // Windows line endings, tabs and stray spaces: one clean line per line, so blank lines separate blocks.
        val text = raw.replace(' ', ' ').replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ')
            .lines().joinToString("\n") { it.trim() }
        val found = mutableListOf<Found>()
        val cvvDropped = CVV.containsMatchIn(text)
        // CVV digits must never end up anywhere, not even as "another number".
        val clean = CVV.replace(text) { "" }

        // Cards: a Luhn-valid 13-19 digit number. The text around it says which bank, credit or debit.
        val cards = CARD.findAll(clean).mapNotNull { m ->
            val d = m.value.filter { it.isDigit() }
            val before = clean.substring(maxOf(0, m.range.first - 24), m.range.first)
            when {
                d.length !in 13..19 || !Validators.luhnValid(d) || d.toSet().size == 1 -> null
                CardNetworks.detect(d) == null -> null
                // "A/c no 5010…" is an account number, even when it happens to pass the card check.
                Regex("""(?i)(a/?c|acct|account)\s*(no\.?|number|num|#)?\s*[:=\-]?\s*$""").containsMatchIn(before) -> null
                else -> m to d
            }
        }.distinctBy { it.second }.toList()
        cards.forEachIndexed { i, (m, number) ->
            // The window for this card: up to the next card (or 300 characters either side).
            val start = if (i == 0) maxOf(0, m.range.first - 300) else cards[i - 1].first.range.last + 1
            val end = if (i == cards.lastIndex) minOf(clean.length, m.range.last + 300) else cards[i + 1].first.range.first
            val win = clean.substring(start, end)
            val before = clean.substring(start, m.range.first)
            val after = clean.substring(m.range.last + 1, end)
            // What sits nearest the number belongs to it: the words just before, then just after.
            val near = before.takeLast(80) + " " + after.take(60)
            val debit = Regex("(?i)\\bdebit\\b").containsMatchIn(near) && !Regex("(?i)\\bcredit\\b").containsMatchIn(before.takeLast(40))
            val expiry = expiryIn(after) ?: expiryIn(win)
            val bank = brandIn(before, setOf(BrandKind.BANK), last = true) ?: bankIn(after)
            val holder = HOLDER.find(win)?.groupValues?.get(1)?.let(::tidyName)?.takeIf { looksLikeName(it) }
            val network = CardNetworks.detect(number)?.label
            val limit = if (!debit) LIMIT.find(win)?.groupValues?.get(1)?.replace(",", "") else null
            val last4 = number.takeLast(4)
            val fields = buildMap {
                bank?.let { put("bank", it) }
                holder?.let { put("holder", it) }
                put("last4", last4)
                network?.let { put("network", it) }
                expiry?.let { put("valid_till", it) }
                limit?.let { put("limit", it) }
            }
            found += Found(
                typeId = if (debit) "debit_card" else "credit_card",
                title = listOfNotNull(bank, if (debit) "debit card" else "credit card").joinToString(" "),
                fields = fields,
                secrets = mapOf("number" to number),
                shown = listOfNotNull(
                    "Card" to "•••• $last4",
                    network?.let { "Network" to it },
                    expiry?.let { "Valid till" to it },
                    holder?.let { "Name" to it },
                    limit?.let { "Limit" to "₹$it" },
                ),
                dedupeKey = "card:$last4",
            )
        }
        val cardDigits = cards.map { it.second }.toSet()

        // Bank accounts: an account number next to a label, ideally with an IFSC.
        ACCOUNT.findAll(clean).forEach { m ->
            val acct = m.groupValues[1].filter { it.isDigit() }
            if (acct.length !in 9..18 || cardDigits.any { it.contains(acct) }) return@forEach
            if (found.any { it.dedupeKey == "acct:$acct" }) return@forEach
            val win = clean.substring(maxOf(0, m.range.first - 250), minOf(clean.length, m.range.last + 250))
            val ifsc = IFSC.find(win)?.groupValues?.get(1)
            val bank = bankIn(win) ?: ifsc?.let { bankByIfsc(it) }
            val holder = HOLDER.find(win)?.groupValues?.get(1)?.let(::tidyName)?.takeIf { looksLikeName(it) }
            val type = ACCOUNT_TYPE.find(win)?.groupValues?.get(1)?.let { t -> listOf("Savings", "Current", "Salary", "NRE", "NRO").first { it.equals(t, true) } }
            found += Found(
                typeId = "bank_account",
                title = listOfNotNull(bank, "account").joinToString(" "),
                fields = buildMap {
                    bank?.let { put("bank", it) }; holder?.let { put("holders", it) }
                    put("account_no", acct); ifsc?.let { put("ifsc", it) }; type?.let { put("account_type", it) }
                },
                shown = listOfNotNull("Account" to "•••• ${acct.takeLast(4)}", ifsc?.let { "IFSC" to it }, type?.let { "Type" to it }, holder?.let { "Holder" to it }),
                dedupeKey = "acct:$acct",
            )
        }

        // Logins: a password next to a user name, with the site or bank as the name.
        PASSWORD.findAll(clean).forEach { pm ->
            // A login is its own paragraph of the note: from the blank line before the password to the
            // blank line after it. The bank or app named there is its name, not one from a block above.
            val blockStart = clean.lastIndexOf("\n\n", pm.range.first).let { if (it < 0) maxOf(0, pm.range.first - 250) else it + 2 }
            val blockEnd = clean.indexOf("\n\n", pm.range.last).let { if (it < 0) minOf(clean.length, pm.range.last + 120) else it }
            val winStart = maxOf(blockStart, pm.range.first - 250)
            val win = clean.substring(winStart, blockEnd)
            val pwdAt = pm.range.first - winStart
            // The user name written just before the password, else just after it.
            val user = (USER.findAll(win).lastOrNull { it.range.first < pwdAt } ?: USER.find(win))?.groupValues?.get(1)
            // A website, but not the domain of an email address.
            val site = WEBSITE.findAll(win).firstOrNull { m -> m.range.first == 0 || win[m.range.first - 1] != '@' }?.groupValues?.get(1)
            val name = bankIn(win) ?: serviceIn(win) ?: site?.let { siteName(it) } ?: firstLine(win) ?: "Login"
            val pin = TXN_PIN.find(win)?.groupValues?.get(1)
            val key = "login:${name.lowercase()}:${user?.lowercase()}"
            if (found.any { it.dedupeKey == key }) return@forEach
            found += Found(
                typeId = "login",
                title = name,
                fields = buildMap { put("name", name); user?.let { put("username", it) }; site?.let { put("website", it) } },
                secrets = buildMap { put("password", pm.groupValues[1]); pin?.let { put("txn_pin", it) } },
                shown = listOfNotNull(user?.let { "User name" to it }, "Password" to "••••••••", pin?.let { "Transaction PIN" to "••••" }, site?.let { "Website" to it }),
                dedupeKey = key,
            )
        }

        // UPI IDs (handles, not email addresses).
        UPI.findAll(clean).map { it.groupValues[1] }
            .filter { id -> val h = id.substringAfter('@').lowercase(); '.' !in h && Validators.validate(Check.UPI, id) == null && !h.matches(Regex("gmail|yahoo|outlook|hotmail|icloud|rediffmail")) }
            .distinct().forEach { id ->
                found += Found("upi_id", id, mapOf("upi" to id), shown = listOf("UPI ID" to id), dedupeKey = "upi:${id.lowercase()}")
            }

        // ID numbers go on My profile.
        val ids = buildMap {
            PAN.find(clean)?.groupValues?.get(1)?.let { put("pan", it) }
            AADHAAR.findAll(clean).map { it.groupValues.drop(1).joinToString("") }
                .firstOrNull { a -> Validators.verhoeffValid(a) && cardDigits.none { it.contains(a) } }?.let { put("aadhaar", it) }
            PASSPORT.find(clean)?.groupValues?.get(1)?.uppercase()?.let { put("passport", it) }
            DL.find(clean)?.let { m ->
                val rto = m.groupValues[1].take(2) + m.groupValues[1].drop(2).replace('O', '0').replace('I', '1').replace('l', '1')
                put("dl", rto + m.groupValues[2] + m.groupValues[3])
            }
        }
        ids.forEach { (k, v) ->
            val label = mapOf("pan" to "PAN", "aadhaar" to "Aadhaar", "passport" to "Passport", "dl" to "Driving licence")[k]!!
            val masked = when (k) { "aadhaar" -> Validators.maskAadhaar(v); "pan" -> "•••••${v.takeLast(5)}"; else -> "••••${v.takeLast(4)}" }
            found += Found("my_profile", "$label on My profile", mapOf(k to v), shown = listOf(label to masked), toProfile = true, dedupeKey = "id:$k")
        }
        // A Mediclaim policy schedule: one policy with everything it says, listed first.
        MediclaimReader.read(clean)?.let { found.add(0, it) }
        return Result(found, cvvDropped)
    }

    /** MM/YY, preferring a date labelled "valid thru/expiry", then the later of two (from/thru). */
    private fun expiryIn(win: String): String? {
        val all = EXPIRY.findAll(win).toList()
        if (all.isEmpty()) return null
        val labelled = all.firstOrNull { m -> EXPIRY_LABEL.containsMatchIn(win.substring(maxOf(0, m.range.first - 24), m.range.first)) }
        val pick = labelled ?: all.maxByOrNull { m -> m.groupValues[2].takeLast(2).toInt() * 100 + m.groupValues[1].toInt() }!!
        return pick.groupValues[1].padStart(2, '0') + "/" + pick.groupValues[2].takeLast(2)
    }

    /** A bank named anywhere in the text: "HDFC Bank", "ICICI", "State Bank of India"… */
    internal fun bankIn(text: String): String? = brandIn(text, setOf(BrandKind.BANK))

    private fun serviceIn(text: String): String? = brandIn(text, setOf(BrandKind.SERVICE, BrandKind.BROKER, BrandKind.FUND_HOUSE, BrandKind.INSURER, BrandKind.PAY_APP))

    /** The first brand named in [text], or with [last] the one named closest to its end. */
    private fun brandIn(text: String, kinds: Set<BrandKind>, last: Boolean = false): String? {
        val words = text.split(Regex("[^A-Za-z0-9&+]+")).filter { it.isNotBlank() }
        var found: String? = null
        for (i in words.indices) {
            val w = words[i]
            if (w.length < 2 || w.all { it.isDigit() }) continue
            val phrase = words.subList(i, minOf(words.size, i + 5)).joinToString(" ")
            Brands.match(phrase)?.takeIf { it.kind in kinds }?.let { if (!last) return it.name; found = it.name }
        }
        return found
    }

    private fun bankByIfsc(ifsc: String): String? {
        val prefix = mapOf(
            "HDFC" to "HDFC", "ICIC" to "ICICI", "SBIN" to "SBI", "UTIB" to "Axis", "KKBK" to "Kotak", "PUNB" to "PNB", "BARB" to "Bank of Baroda",
            "CNRB" to "Canara", "UBIN" to "Union Bank", "IDIB" to "Indian Bank", "BKID" to "Bank of India", "YESB" to "Yes Bank", "INDB" to "IndusInd",
            "IDFB" to "IDFC FIRST", "RATN" to "RBL", "FDRL" to "Federal", "MAHB" to "Bank of Maharashtra", "IOBA" to "Indian Overseas", "CBIN" to "Central Bank",
            "UCBA" to "UCO", "PSIB" to "Punjab & Sind", "AUBL" to "AU Small Finance", "SCBL" to "Standard Chartered", "HSBC" to "HSBC", "DBSS" to "DBS",
        )[ifsc.take(4)] ?: return null
        return Brands.match(prefix)?.name ?: prefix
    }

    private fun siteName(site: String) = site.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/')
        .substringBefore('.').replaceFirstChar { it.uppercase() }

    private fun firstLine(win: String) = win.lines().map { it.trim() }.firstOrNull { l ->
        l.length in 3..40 && l.any { it.isLetter() } && !PASSWORD.containsMatchIn(l) && !USER.containsMatchIn(l)
    }

    private fun tidyName(n: String) = n.trim().replace(Regex("\\s+"), " ")
        .split(' ').joinToString(" ") { w -> if (w.length <= 2 && w.endsWith('.')) w.uppercase() else w.lowercase().replaceFirstChar { it.uppercase() } }

    private val NOT_NAMES = setOf("valid", "thru", "card", "bank", "credit", "debit", "visa", "mastercard", "rupay", "platinum", "gold", "member", "since", "expiry", "number", "account")
    private fun looksLikeName(n: String): Boolean {
        val words = n.lowercase().split(' ').filter { it.isNotBlank() }
        return words.size in 1..4 && words.none { it.trimEnd('.') in NOT_NAMES } && n.count { it.isLetter() } >= 3
    }
}
