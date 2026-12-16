package com.zeusvault.core.smart

/**
 * The picker shown before a scan: the person says what they are adding, so the app knows how many
 * sides to ask for, what to call it and where to file it, instead of guessing from the text alone.
 */
object DocCatalog {
    /** [kind] is the Document field value (or certificate Stage); [sides] is 2 for front and back. */
    data class Entry(val label: String, val group: String, val kind: String, val sides: Int = 1, val keywords: String = "")

    val documents = listOf(
        Entry("Aadhaar", "Identity", "Aadhaar", 2, "uidai uid adhar aadhar"),
        Entry("PAN card", "Identity", "PAN card", 1, "income tax pan"),
        Entry("Passport", "Identity", "Passport", 2, "travel visa"),
        Entry("Driving licence", "Identity", "Driving licence", 2, "dl license licence rto"),
        Entry("Voter ID", "Identity", "Voter ID", 2, "epic election"),
        Entry("Ration card", "Identity", "Ration card", 2, "food"),
        Entry("Employee ID", "Identity", "Employee ID", 2, "office company id"),
        Entry("Birth certificate", "Certificates", "Birth certificate", 1, "dob born"),
        Entry("Marriage certificate", "Certificates", "Marriage certificate", 1, "wedding"),
        Entry("Domicile certificate", "Certificates", "Domicile certificate", 1, "residence"),
        Entry("Caste certificate", "Certificates", "Caste certificate", 1, "category obc sc st"),
        Entry("Income certificate", "Certificates", "Income certificate", 1, "salary"),
        Entry("Death certificate", "Certificates", "Death certificate", 1, ""),
        Entry("Disability certificate", "Certificates", "Disability certificate", 1, "udid"),
        Entry("Health card (ABHA, Ayushman)", "Health", "Health card", 2, "abha ayushman pmjay"),
        Entry("Medical records", "Health", "Medical records", 1, "report prescription lab"),
        Entry("Vaccination certificate", "Health", "Vaccination certificate", 1, "cowin vaccine"),
        Entry("Property documents", "Property and vehicles", "Property documents", 1, "sale deed flat house land"),
        Entry("Rent agreement", "Property and vehicles", "Rent agreement", 1, "lease tenant"),
        Entry("Vehicle RC", "Property and vehicles", "Vehicle RC", 2, "registration car bike"),
        Entry("Insurance policy", "Money", "Insurance policies", 1, "lic policy"),
        Entry("Investment papers", "Money", "Investment papers", 1, "shares bonds fd"),
        Entry("Pass book", "Money", "Pass book", 1, "bank"),
        Entry("Cheque book", "Money", "Cheque book", 1, "bank cheque"),
        Entry("Bank or credit card", "Money", "Cards", 2, "debit credit"),
        Entry("Will", "Family and legal", "Personal will", 1, "testament"),
        Entry("Power of attorney", "Family and legal", "Power of attorney", 1, "poa"),
        Entry("Something else", "Other", "Other", 1, ""),
    )

    val certificates = listOf(
        Entry("Report card", "School", "Primary (class 1 to 5)", 1, "progress result"),
        Entry("Class 10 marksheet", "School", "Secondary (class 9 and 10)", 1, "ssc sslc tenth x board"),
        Entry("Class 12 marksheet", "School", "Higher secondary (class 11 and 12)", 1, "hsc twelfth xii board"),
        Entry("School leaving certificate", "School", "Higher secondary (class 11 and 12)", 1, "lc tc transfer"),
        Entry("Diploma", "College", "Diploma", 1, "polytechnic"),
        Entry("B.E. / B.Tech", "College", "Graduation", 1, "engineering bachelor technology"),
        Entry("B.Com", "College", "Graduation", 1, "commerce bachelor"),
        Entry("B.Sc", "College", "Graduation", 1, "science bachelor"),
        Entry("B.A.", "College", "Graduation", 1, "arts bachelor"),
        Entry("BBA", "College", "Graduation", 1, "business bachelor"),
        Entry("BCA", "College", "Graduation", 1, "computer bachelor"),
        Entry("MBBS", "College", "Graduation", 1, "medicine doctor"),
        Entry("LLB", "College", "Graduation", 1, "law"),
        Entry("M.E. / M.Tech", "College", "Post-graduation", 1, "engineering master technology"),
        Entry("M.Com", "College", "Post-graduation", 1, "commerce master"),
        Entry("M.Sc", "College", "Post-graduation", 1, "science master"),
        Entry("M.A.", "College", "Post-graduation", 1, "arts master"),
        Entry("MBA", "College", "Post-graduation", 1, "management business master"),
        Entry("MCA", "College", "Post-graduation", 1, "computer master"),
        Entry("PhD", "College", "Doctorate", 1, "doctorate thesis"),
        Entry("CA, CS or CMA", "Professional", "Professional course", 1, "chartered accountant company secretary icai"),
        Entry("Professional certificate", "Professional", "Professional course", 1, "certification"),
        Entry("Online course", "Professional", "Online course", 1, "coursera udemy nptel"),
        Entry("Sports", "Achievements", "Sports", 1, "medal tournament"),
        Entry("Arts and culture", "Achievements", "Arts and culture", 1, "music dance drawing"),
        Entry("Competition or olympiad", "Achievements", "Competition or olympiad", 1, "quiz contest"),
        Entry("Award or prize", "Achievements", "Award", 1, "merit"),
        Entry("Something else", "Other", "Other", 1, ""),
    )

    fun search(list: List<Entry>, q: String): List<Entry> {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return list
        return list.filter { e -> "${e.label} ${e.keywords} ${e.group}".lowercase().split(' ', '/', ',', '.', '(', ')').any { w -> w.startsWith(t) } || e.label.lowercase().contains(t) }
    }

    /** Degrees and school exams named on a certificate, most specific first: text pattern to (name, stage). */
    private val courses = listOf(
        "bachelor\\s+of\\s+(?:technology|engineering)|\\bb\\.?\\s?tech\\b|\\bb\\.?\\s?e\\.?\\b(?=\\s*\\(|\\s+in\\b)" to ("B.E. / B.Tech" to "Graduation"),
        "master\\s+of\\s+(?:technology|engineering)|\\bm\\.?\\s?tech\\b" to ("M.E. / M.Tech" to "Post-graduation"),
        "master\\s+of\\s+business\\s+administration|\\bm\\.?b\\.?a\\b" to ("MBA" to "Post-graduation"),
        "master\\s+of\\s+computer\\s+applications?|\\bm\\.?c\\.?a\\b" to ("MCA" to "Post-graduation"),
        "bachelor\\s+of\\s+computer\\s+applications?|\\bb\\.?c\\.?a\\b" to ("BCA" to "Graduation"),
        "bachelor\\s+of\\s+business\\s+administration|\\bb\\.?b\\.?a\\b" to ("BBA" to "Graduation"),
        "master\\s+of\\s+commerce|\\bm\\.?\\s?com\\b" to ("M.Com" to "Post-graduation"),
        "bachelor\\s+of\\s+commerce|\\bb\\.?\\s?com\\b" to ("B.Com" to "Graduation"),
        "master\\s+of\\s+science|\\bm\\.?\\s?sc\\b" to ("M.Sc" to "Post-graduation"),
        "bachelor\\s+of\\s+science|\\bb\\.?\\s?sc\\b" to ("B.Sc" to "Graduation"),
        "master\\s+of\\s+arts|\\bm\\.?\\s?a\\.\\s" to ("M.A." to "Post-graduation"),
        "bachelor\\s+of\\s+arts" to ("B.A." to "Graduation"),
        "bachelor\\s+of\\s+medicine|\\bm\\.?b\\.?b\\.?s\\b" to ("MBBS" to "Graduation"),
        "bachelor\\s+of\\s+laws?|\\bll\\.?b\\b" to ("LLB" to "Graduation"),
        "doctor\\s+of\\s+philosophy|\\bph\\.?\\s?d\\b" to ("PhD" to "Doctorate"),
        "\\bdiploma\\b" to ("Diploma" to "Diploma"),
        "chartered\\s+accountant|company\\s+secretar|\\bicai\\b|\\bicsi\\b" to ("CA, CS or CMA" to "Professional course"),
        "higher\\s+secondary\\s+(?:school\\s+)?(?:certificate|examination)|\\bh\\.?s\\.?c\\b|class\\s*(?:xii|12)|\\b12th\\b|twelfth" to ("Class 12" to "Higher secondary (class 11 and 12)"),
        "secondary\\s+school\\s+(?:certificate|examination)|\\bs\\.?s\\.?c\\b|\\bsslc\\b|class\\s*(?:x|10)\\b|\\b10th\\b|tenth|matriculation" to ("Class 10" to "Secondary (class 9 and 10)"),
        // A board's name ("Secondary and Higher Secondary Education Board") names both, so this comes last.
        "higher\\s+secondary" to ("Class 12" to "Higher secondary (class 11 and 12)"),
        "leaving\\s+certificate|transfer\\s+certificate" to ("School leaving certificate" to "Higher secondary (class 11 and 12)"),
    ).map { Regex(it.first, RegexOption.IGNORE_CASE) to it.second }

    private val BRANCH = Regex("(?i)\\b(?:in|branch[:\\s]+|discipline[:\\s]+|specialisation[:\\s]+|specialization[:\\s]+)\\s*([A-Z][A-Za-z &]{3,40}?)(?=\\s*(?:\\n|,|\\.|\\(|with|from|held|$))")

    /** The course a certificate is for, read from its text: ("B.E. / B.Tech", stage), with its branch if named. */
    fun courseIn(text: String): Triple<String, String, String?>? {
        val (name, stage) = courses.firstOrNull { it.first.containsMatchIn(text) }?.second ?: return null
        val at = courses.first { it.second.first == name }.first.find(text)!!.range.last
        val branch = BRANCH.find(text.substring(at + 1).take(120))?.groupValues?.get(1)?.trim()
            ?.takeIf { b -> b.split(' ').size <= 6 && !Regex("(?i)^(the|year|session|examination|month|march|april|may|june)\\b").containsMatchIn(b) }
        return Triple(name, stage, branch)
    }

    /** A good title: "B.Tech, Computer Engineering", "Class 10 marksheet", or the picked label. */
    fun titleFor(text: String, picked: Entry?): String {
        val c = courseIn(text)
        val base = when {
            c == null -> picked?.label?.takeIf { it != "Something else" }
            c.first.startsWith("Class") -> if (Regex("(?i)mark\\s*sheet|statement\\s+of\\s+marks|marks").containsMatchIn(text)) "${c.first} marksheet" else "${c.first} certificate"
            else -> c.first.substringAfter("/ ").trim()
        }
        return listOfNotNull(base, c?.third?.takeIf { !c.first.startsWith("Class") }).joinToString(", ").ifBlank { SmartFiling.certificateTitle(text, picked?.kind) }
    }
}
