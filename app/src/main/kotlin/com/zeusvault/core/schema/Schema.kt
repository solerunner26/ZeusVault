package com.zeusvault.core.schema

/** Field types from the plan: text, long text, phone, email, date, money, number, percent, choice, person, photo, file. */
enum class FieldType { TEXT, LONG_TEXT, PHONE, EMAIL, DATE, MONEY, NUMBER, PERCENT, CHOICE, PERSON, PEOPLE, LINK, YES_NO, MONTH_YEAR, DAY_OF_MONTH, URL, BRAND, REPAYMENTS }

/** R required, P private (masked in lists), S secret (masked, fresh auth to reveal, never searched). */
data class FieldDef(
    val key: String,
    val label: String,
    val type: FieldType = FieldType.TEXT,
    val required: Boolean = false,
    val private: Boolean = false,
    val secret: Boolean = false,
    val choices: List<String> = emptyList(),
    val check: Check? = null,
    val more: Boolean = false,
    /** For LINK fields: which record types may be linked. */
    val linkTypes: List<String> = emptyList(),
    val hint: String? = null,
)

enum class Category(val code: String, val title: String, val blurb: String) {
    FAMILY("FAM", "Me and family", "You, your family and key people"),
    DOCUMENTS("DOC", "Documents", "Scans and files, encrypted, ready to share"),
    EDUCATION("EDU", "Education", "Certificates and achievements, year by year"),
    DIGITAL("DIG", "Digital", "Online accounts, devices and recovery"),
    INSURANCE("INS", "Insurance", "Life, health, vehicle, property, accident"),
    BANKING("BANK", "Banking", "Accounts, cards, lockers and UPI"),
    LOANS("LOAN", "Loans", "Property and vehicle loans"),
    INVESTMENTS("INV", "Investments", "Deposits, funds, demat, NPS and more"),
    PROPERTY("PROP", "Property and gold", "Property, gold and silver"),
    CONTACTS("CON", "Contacts", "People, services and advice"),
    PLANNING("PLAN", "Planning", "Succession, review and money check"),
    PASSWORDS("PASS", "Passwords", "Logins, PINs and secure notes"),
    SUBSCRIPTIONS("SUB", "Subscriptions", "Streaming, apps and memberships"),
    LENT("LENT", "Money lent", "Money you lent or borrowed"),
    ;

    companion object {
        /** The 10 booklet categories shown in the Vault grid. */
        val booklet = listOf(BANKING, INSURANCE, INVESTMENTS, FAMILY, DOCUMENTS, DIGITAL, LOANS, PROPERTY, CONTACTS, PLANNING)
    }
}

enum class AssetClass(val label: String) {
    PROPERTY("Property"),
    SECURITIES("Mutual funds and securities"),
    BANK("Bank balances and deposits"),
    GOLD_SILVER("Gold and silver"),
    SAVINGS("PPF, NSC and savings"),
    PENSION("Pension and retirement"),
    RECEIVABLE("Money lent to others"),
    OTHER("Other assets"),
}

enum class LiabilityClass(val label: String) { LOANS("Property and vehicle loans"), OWED("Other amounts owed") }

/** How a record type feeds Payments and renewals. */
sealed class DueRule(open val label: String) {
    /** Insurance premiums and subscriptions: next date from start and frequency, or an explicit next date. */
    data class Periodic(
        override val label: String, val nextKey: String?, val startKey: String?, val freqKey: String, val amountKey: String?, val endKey: String? = null,
        /** How many days ahead the first notice comes. */
        val leadDays: Int = 7,
        /** Used when the frequency field is empty (Mediclaim renews yearly). */
        val defaultFreq: String? = null,
    ) : DueRule(label)
    /** EMIs: same day every month between start and end. */
    data class MonthlyFromStart(override val label: String, val startKey: String, val endKey: String, val amountKey: String?) : DueRule(label)
    /** Card bills: a day of the month. */
    data class MonthlyDay(override val label: String, val dayKey: String, val amountKey: String?) : DueRule(label)
    /** A single date: maturity, renewal, validity. */
    data class OnDate(override val label: String, val dateKey: String, val amountKey: String? = null, val leadDays: Int = 7) : DueRule(label)
    /** Card expiry stored as MM/YY. */
    data class MonthYear(override val label: String, val key: String, val leadDays: Int = 30) : DueRule(label)
    /** PPF yearly deposit before 31 March. */
    data class Yearly(override val label: String, val month: Int, val day: Int, val amountKey: String? = null) : DueRule(label)
}

data class RecordType(
    val id: String,
    val category: Category,
    val title: String,
    val section: String,
    val code: String,
    val fields: List<FieldDef>,
    val single: Boolean = false,
    val titleKeys: List<String>,
    val subtitle: (Map<String, String>) -> String = { "" },
    val brandKey: String? = null,
    val nomineeKey: String? = null,
    val holderKey: String? = null,
    val asset: AssetClass? = null,
    val liability: LiabilityClass? = null,
    val valueKeys: List<String> = emptyList(),
    val dues: List<DueRule> = emptyList(),
    val suggestions: List<String> = emptyList(),
) {
    fun field(key: String) = fields.firstOrNull { it.key == key }
    val secretKeys: Set<String> get() = fields.filter { it.secret }.map { it.key }.toSet()
    val requiredKeys: List<String> get() = fields.filter { it.required }.map { it.key }
}

// ---- A small DSL so every record type reads like the plan's table row. ----
class FieldsBuilder {
    val list = mutableListOf<FieldDef>()
    private fun add(f: FieldDef) { list += f }
    fun text(key: String, label: String, r: Boolean = false, p: Boolean = false, s: Boolean = false, check: Check? = null, more: Boolean = false, hint: String? = null) =
        add(FieldDef(key, label, FieldType.TEXT, r, p, s, check = check, more = more, hint = hint))
    fun long(key: String, label: String, p: Boolean = false, more: Boolean = false, r: Boolean = false) = add(FieldDef(key, label, FieldType.LONG_TEXT, required = r, private = p, more = more))
    fun phone(key: String, label: String, r: Boolean = false, more: Boolean = false) = add(FieldDef(key, label, FieldType.PHONE, r, check = Check.PHONE, more = more))
    fun email(key: String, label: String, more: Boolean = false) = add(FieldDef(key, label, FieldType.EMAIL, check = Check.EMAIL, more = more))
    fun date(key: String, label: String, r: Boolean = false, more: Boolean = false, hint: String? = null) = add(FieldDef(key, label, FieldType.DATE, r, more = more, hint = hint))
    fun money(key: String, label: String, r: Boolean = false, more: Boolean = false) = add(FieldDef(key, label, FieldType.MONEY, r, more = more))
    fun number(key: String, label: String, r: Boolean = false, more: Boolean = false, hint: String? = null) = add(FieldDef(key, label, FieldType.NUMBER, r, more = more, hint = hint))
    fun percent(key: String, label: String, more: Boolean = false) = add(FieldDef(key, label, FieldType.PERCENT, more = more))
    fun choice(key: String, label: String, options: List<String>, r: Boolean = false, more: Boolean = false) = add(FieldDef(key, label, FieldType.CHOICE, r, choices = options, more = more))
    fun person(key: String, label: String, r: Boolean = false, more: Boolean = false) = add(FieldDef(key, label, FieldType.PERSON, r, more = more))
    fun people(key: String, label: String, more: Boolean = false) = add(FieldDef(key, label, FieldType.PEOPLE, more = more))
    fun link(key: String, label: String, types: List<String>, r: Boolean = false, more: Boolean = false) = add(FieldDef(key, label, FieldType.LINK, r, linkTypes = types, more = more))
    fun yesNo(key: String, label: String, more: Boolean = false) = add(FieldDef(key, label, FieldType.YES_NO, more = more))
    fun monthYear(key: String, label: String) = add(FieldDef(key, label, FieldType.MONTH_YEAR, check = Check.MONTH_YEAR))
    fun day(key: String, label: String) = add(FieldDef(key, label, FieldType.DAY_OF_MONTH, check = Check.DAY_OF_MONTH))
    fun url(key: String, label: String, more: Boolean = false) = add(FieldDef(key, label, FieldType.URL, check = Check.URL, more = more))
    fun brand(key: String, label: String, r: Boolean = false, hint: String? = null) = add(FieldDef(key, label, FieldType.BRAND, r, hint = hint))
    fun secret(key: String, label: String, r: Boolean = false, check: Check? = null) = add(FieldDef(key, label, FieldType.TEXT, r, secret = true, check = check))
    fun repayments(key: String, label: String) = add(FieldDef(key, label, FieldType.REPAYMENTS))
    fun field(f: FieldDef) = add(f)
}

private fun fields(block: FieldsBuilder.() -> Unit) = FieldsBuilder().apply(block).list

object Choices {
    val bloodGroups = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")
    val relations = listOf("Spouse", "Child", "Father", "Mother", "Sibling", "Other")
    val premiumFreq = listOf("Monthly", "Quarterly", "Half-yearly", "Yearly", "Single")
    val networks = listOf("Visa", "Mastercard", "RuPay", "Amex", "Diners")
    val subscriptionCycle = listOf("Weekly", "Monthly", "Quarterly", "Half-yearly", "Yearly")
}

/** Kinds of documents, and which have a front and a back (scanned as two sides, shared as one). */
object Documents {
    val kinds = listOf("Aadhaar", "PAN card", "Passport", "Driving licence", "Voter ID", "Ration card", "Birth certificate", "Marriage certificate", "Domicile certificate", "Caste certificate", "Income certificate", "Property documents", "Vehicle RC", "Insurance policies", "Investment papers", "Personal will", "Spouse's will", "Cheque book", "Pass book", "Cards", "Medical records", "Other certificate",
        "Employee ID", "Death certificate", "Disability certificate", "Health card", "Vaccination certificate", "Rent agreement", "Power of attorney", "Other")
    private val twoSided = setOf("Aadhaar", "Passport", "Driving licence", "Voter ID", "Vehicle RC", "Cards", "Ration card", "Employee ID", "Health card")
    fun hasTwoSides(kind: String?) = kind in twoSided
}

/** Stages of education, in order, for the certificates timeline. */
object Education {
    val levels = listOf("Pre-primary", "Primary (class 1 to 5)", "Middle (class 6 to 8)", "Secondary (class 9 and 10)", "Higher secondary (class 11 and 12)", "Diploma", "Graduation", "Post-graduation", "Doctorate", "Professional course", "Online course", "Sports", "Arts and culture", "Competition or olympiad", "Award", "Other")

    /** The year an achievement belongs to: the Year field, else the issue date's year. */
    fun yearOf(m: Map<String, String>): Int? = m["year"]?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it in 1900..2100 }
        ?: m["issued"]?.take(4)?.toIntOrNull()

    /** A year printed on a certificate, read from its scan: the latest plausible year that isn't in the future. */
    fun yearIn(text: String, now: Int = java.time.LocalDate.now().year): Int? =
        Regex("\\b(19[5-9][0-9]|20[0-9]{2})\\b").findAll(text).map { it.value.toInt() }.filter { it <= now }.maxOrNull()
}

fun mask(v: String?, keep: Int = 4): String = if (v.isNullOrBlank()) "" else "•••• " + v.filter { !it.isWhitespace() }.takeLast(keep)

/** All record types. Adding a type is a schema entry, not a new screen. */
object Registry {
    private val insuranceCore = fields {
        person("holder", "Policy holder", r = true)
        brand("company", "Company and branch", r = true, hint = "LIC, HDFC Life…")
        text("branch_address", "Branch address", more = true)
        text("plan", "Plan name")
        text("policy_no", "Policy number", r = true, p = true)
        person("nominee", "Nominee")
        money("sum_assured", "Sum assured")
        date("start", "Start date")
        date("maturity", "Maturity date")
        number("term", "Term in years", more = true)
        number("ppt", "Premium paying term (years)", more = true)
        money("premium", "Premium amount")
        choice("frequency", "Premium frequency", Choices.premiumFreq)
        date("next_due", "Next due date")
        text("advisor", "Advisor name", more = true)
        phone("advisor_phone", "Advisor phone", more = true)
        link("pays_from", "Pays from", listOf("bank_account", "credit_card"), more = true)
    }
    private val premiumDues = listOf(
        DueRule.Periodic("premium", "next_due", "start", "frequency", "premium", "maturity"),
        DueRule.OnDate("matures", "maturity", "sum_assured"),
    )
    private fun insSub(m: Map<String, String>) = listOfNotNull(
        m["next_due"]?.let { "Next premium ${Fmt.dayMonth(it)}" },
    ).joinToString(" · ")

    val types: List<RecordType> = listOf(
        // 1. Me and family
        RecordType(
            "my_profile", Category.FAMILY, "My profile", "My profile", "FAM", single = true,
            titleKeys = listOf("first_name"),
            subtitle = { m -> listOfNotNull(m["blood_group"]?.let { "Blood group $it" }, if (!m["pan"].isNullOrBlank()) "PAN saved" else null).joinToString(" · ") },
            fields = fields {
                text("first_name", "First name", r = true); text("last_name", "Last name", r = true)
                phone("mobile1", "Mobile 1", r = true); phone("mobile2", "Mobile 2", more = true)
                email("email1", "Email 1"); email("email2", "Email 2", more = true)
                date("dob", "Date of birth")
                choice("blood_group", "Blood group", Choices.bloodGroups)
                long("res_address", "Residential address"); long("office_address", "Office address", more = true); long("perm_address", "Permanent address", more = true)
                phone("office_phone", "Office phone", more = true)
                text("aadhaar", "Aadhaar", p = true, check = Check.AADHAAR); text("pan", "PAN", p = true, check = Check.PAN)
                text("voter_id", "Voter ID", p = true, check = Check.VOTER_ID, more = true); text("passport", "Passport no.", p = true, check = Check.PASSPORT, more = true)
                text("dl", "Driving licence no.", p = true, more = true)
                long("emergency_contacts", "Emergency contacts (name and phone, one per line)", more = true)
            },
        ),
        RecordType(
            "family_member", Category.FAMILY, "Family member", "Family", "FAM",
            titleKeys = listOf("name"),
            subtitle = { m -> listOfNotNull(m["relation"], m["blood_group"], m["school"]).joinToString(" · ") },
            fields = fields {
                choice("relation", "Relation", Choices.relations, r = true); text("name", "Name", r = true)
                date("dob", "Date of birth"); phone("mobile", "Mobile"); email("email", "Email")
                choice("blood_group", "Blood group", Choices.bloodGroups)
                text("pan", "PAN", p = true, check = Check.PAN); text("aadhaar", "Aadhaar", p = true, check = Check.AADHAAR)
                text("passport", "Passport", p = true, check = Check.PASSPORT, more = true); text("dl", "Driving licence", p = true, more = true)
                text("voter_id", "Voter ID", p = true, check = Check.VOTER_ID, more = true)
                long("address", "Addresses", more = true); phone("office_phone", "Office phone", more = true)
                text("school", "School name", more = true); phone("school_phone", "School phone", more = true)
            },
        ),
        RecordType(
            "key_person", Category.FAMILY, "Key person", "Key people", "FAM",
            titleKeys = listOf("name"), subtitle = { it["role"] ?: "" },
            fields = fields {
                choice("role", "Role", listOf("Family doctor", "Chartered accountant", "Tax consultant", "Advocate", "Financial advisor", "Accountant", "Life insurance advisor", "Health insurance advisor", "Vehicle insurance advisor", "Best friend", "Other"), r = true)
                text("name", "Name", r = true); phone("contact1", "Contact 1"); phone("contact2", "Contact 2")
            },
            suggestions = listOf("Family doctor", "Chartered accountant", "Tax consultant", "Advocate", "Financial advisor", "Accountant", "Life insurance advisor", "Health insurance advisor", "Vehicle insurance advisor", "Best friend", "Other"),
        ),
        RecordType(
            "care_summary", Category.FAMILY, "Care summary", "Care summaries", "FAM",
            titleKeys = listOf("person"), subtitle = { m -> m["doctor"]?.let { "Doctor: $it" } ?: "" },
            fields = fields {
                person("person", "Person", r = true); text("doctor", "Doctor or care contact"); text("care_plan_location", "Care-plan location")
                long("health_notes", "Health notes", p = true); text("medicine_list_location", "Medicine-list location")
                text("health_ins_contact", "Health insurance contact", more = true); long("day_care", "Day-to-day care arrangements", more = true)
                text("school_caregiver", "School or caregiver contact", more = true); long("other_instructions", "Other instructions and location", more = true)
                text("checked_with", "Checked with", more = true)
            },
        ),
        RecordType(
            "household_service", Category.FAMILY, "Household service", "Household services", "FAM",
            titleKeys = listOf("service"), subtitle = { it["provider"] ?: "" },
            fields = fields {
                choice("service", "Service", listOf("Electricity / gas / water", "Internet and phone", "Housing society", "Home maintenance", "Keys and access", "Vehicle service", "Warranty / service contract", "Other"), r = true)
                text("provider", "Provider or contact"); text("account_location", "Account or instruction location"); date("contract_end", "Warranty or contract end", more = true)
            },
            dues = listOf(DueRule.OnDate("contract ends", "contract_end")),
            suggestions = listOf("Electricity / gas / water", "Internet and phone", "Housing society", "Home maintenance", "Keys and access", "Vehicle service", "Warranty / service contract", "Other"),
        ),

        // 2. Documents
        // The id stays "document_location" (stored in vaults); the record is now the document itself:
        // its scans or files live as attachments, and where the paper original is kept is optional.
        RecordType(
            "document_location", Category.DOCUMENTS, "Document", "Documents", "DOC",
            titleKeys = listOf("document", "person"),
            subtitle = { m -> listOfNotNull(m["doc_no"]?.let { mask(it) }, m["expiry"]?.let { "Valid till ${Fmt.full(it)}" }).joinToString(" · ") },
            holderKey = "person",
            fields = fields {
                choice("document", "Document", Documents.kinds, r = true)
                person("person", "Whose document")
                text("doc_no", "Document number", p = true)
                date("issued", "Issued on", more = true)
                date("expiry", "Valid till")
                text("issued_by", "Issued by", more = true)
                text("original_location", "Where the paper original is kept (optional)", more = true)
                yesNo("copy", "Copy available", more = true); date("reviewed_on", "Reviewed on", more = true)
            },
            dues = listOf(DueRule.OnDate("expires", "expiry", leadDays = 60)),
            suggestions = listOf("Aadhaar", "PAN card", "Passport", "Driving licence", "Voter ID", "Birth certificate", "Marriage certificate", "Property documents", "Insurance policies", "Personal will"),
        ),

        // Education: every certificate and achievement, from school to the last degree, listed by year.
        RecordType(
            "certificate", Category.EDUCATION, "Certificate or achievement", "Certificates", "EDU",
            titleKeys = listOf("title"), holderKey = "person",
            subtitle = { m -> listOfNotNull(m["year"], m["level"], m["result"]).joinToString(" · ") },
            fields = fields {
                person("person", "Whose certificate", r = true)
                text("title", "Certificate or achievement", r = true, hint = "Class 10 marksheet, Science fair winner…")
                choice("level", "Stage", Education.levels)
                number("year", "Year", hint = "2014")
                text("institution", "School, college or organiser")
                text("board", "Board or university", more = true)
                text("result", "Grade, marks or position", hint = "A1, 92%, First prize")
                text("cert_no", "Certificate or roll number", p = true, more = true)
                date("issued", "Issued on", more = true)
            },
        ),
        // 3. Digital life
        RecordType(
            "online_account", Category.DIGITAL, "Online account", "Online accounts", "DIG",
            titleKeys = listOf("service"), subtitle = { m -> listOfNotNull(m["owner"], m["username"]).joinToString(" · ") }, brandKey = "service",
            fields = fields {
                brand("service", "Service", r = true, hint = "Google, Instagram…"); person("owner", "Owner"); text("username", "Username", r = true)
                secret("password", "Password"); text("linked_contact", "Linked email or mobile")
            },
        ),
        RecordType(
            "device", Category.DIGITAL, "Device", "Devices", "DIG",
            titleKeys = listOf("model", "device_type"), subtitle = { it["device_type"] ?: "" },
            fields = fields {
                choice("device_type", "Device type", listOf("Desktop", "Laptop", "Mobile", "Tablet", "Other"), r = true); text("model", "Model")
                secret("password1", "Password 1"); secret("password2", "Password 2")
            },
        ),
        RecordType(
            "recovery_record", Category.DIGITAL, "Recovery record", "Recovery", "DIG",
            titleKeys = listOf("account"), subtitle = { m -> listOfNotNull(m["instruction_location"]).joinToString() },
            fields = fields {
                text("account", "Account or device", r = true); person("recovery_contact", "Recovery contact")
                choice("two_step", "Two-step method", listOf("Authenticator app", "SMS", "Email", "Security key", "Backup codes")); text("instruction_location", "Instruction location")
            },
        ),
        RecordType(
            "trusted_access", Category.DIGITAL, "Trusted access", "Trusted access", "DIG", single = true,
            titleKeys = listOf("trusted_contact"), subtitle = { "Trusted access" },
            fields = fields {
                person("trusted_contact", "Trusted family contact"); text("codes_location", "Location of recovery codes")
                text("instructions_location", "Location of device and account instructions"); date("last_review", "Last access review")
            },
        ),

        // 4. Insurance
        RecordType("life_insurance", Category.INSURANCE, "Life insurance", "Life", "INS", fields = insuranceCore, titleKeys = listOf("plan", "company"), subtitle = ::insSub, brandKey = "company", nomineeKey = "nominee", holderKey = "holder", dues = premiumDues),
        // Mediclaim. Same id and keys as the old "Health insurance", so existing records carry over.
        RecordType(
            "health_insurance", Category.INSURANCE, "Mediclaim policy", "Health", "INS", titleKeys = listOf("plan", "company"),
            subtitle = { m -> Mediclaim.subtitle(m) }, brandKey = "company", nomineeKey = "nominee", holderKey = "holder",
            valueKeys = emptyList(),
            dues = listOf(DueRule.Periodic("renewal", "next_due", "start", "frequency", "premium", leadDays = 30, defaultFreq = "Yearly")),
            fields = fields {
                person("holder", "Proposer (policy holder)", r = true)
                brand("company", "Insurer", r = true, hint = "Star Health, HDFC ERGO, Niva Bupa…")
                text("plan", "Plan name", hint = "Family Health Optima")
                text("policy_no", "Policy number", r = true, p = true)
                choice("policy_type", "Policy type", Mediclaim.policyTypes)
                people("members", "Members covered")
                money("sum_assured", "Sum insured")
                money("top_up", "Top-up or super top-up cover", more = true)
                money("bonus", "No-claim bonus earned", more = true)
                date("start", "Policy start date")
                date("next_due", "Renewal date (policy ends)", r = true)
                money("premium", "Premium, with GST")
                choice("frequency", "Premium paid", Choices.premiumFreq, more = true)
                text("tpa", "Claims handled by (TPA)", hint = "Medi Assist, or the insurer itself")
                phone("tpa_phone", "Claims helpline")
                phone("insurer_phone", "Insurer customer care", more = true)
                long("member_ids", "Health card or member IDs", p = true)
                text("room_rent", "Room rent limit", more = true)
                number("copay", "Co-pay %", more = true)
                long("waiting", "Waiting periods (pre-existing diseases, specific illnesses)", more = true)
                url("network", "Network hospitals list", more = true)
                person("nominee", "Nominee")
                text("advisor", "Agent or advisor", more = true)
                phone("advisor_phone", "Agent phone", more = true)
                link("pays_from", "Pays from", listOf("bank_account", "credit_card"), more = true)
            },
        ),
        RecordType(
            "health_claim", Category.INSURANCE, "Mediclaim claim", "Health claims", "CLM", titleKeys = listOf("hospital", "illness"),
            subtitle = { m -> Mediclaim.claimSubtitle(m) },
            dues = listOf(DueRule.OnDate("documents", "docs_due", leadDays = 5)),
            fields = fields {
                link("policy", "Policy", listOf("health_insurance"), r = true)
                person("member", "Patient", r = true)
                text("hospital", "Hospital", r = true)
                text("illness", "Illness or treatment")
                choice("claim_kind", "Claim type", listOf("Cashless", "Reimbursement"))
                date("admitted", "Admitted on")
                date("discharged", "Discharged on")
                text("claim_no", "Claim number")
                money("claimed", "Amount claimed")
                money("approved", "Amount approved")
                choice("status", "Status", Mediclaim.claimStatuses, r = true)
                date("docs_due", "Documents due by")
                date("settled_on", "Settled on", more = true)
                long("notes", "Notes")
            },
        ),
        RecordType(
            "vehicle_insurance", Category.INSURANCE, "Vehicle insurance", "Vehicle", "INS", titleKeys = listOf("vehicle", "company"), brandKey = "company", nomineeKey = "nominee", holderKey = "owner",
            subtitle = { m -> m["valid_to"]?.let { "Valid to ${Fmt.dayMonth(it)}" } ?: "" },
            fields = fields {
                person("owner", "Owner", r = true); person("nominee", "Nominee"); text("vehicle", "Vehicle model and year")
                text("reg_no", "Registration number", r = true, check = Check.VEHICLE_REG); date("reg_valid", "Registration valid till")
                choice("cover", "Cover type", listOf("Comprehensive", "Third-party", "Own damage")); brand("company", "Company")
                phone("customer_care", "Customer care number", more = true); text("policy_no", "Policy number", p = true); money("idv", "IDV", more = true)
                date("valid_from", "Valid from"); date("valid_to", "Valid to", r = true); money("premium", "Premium"); phone("advisor_phone", "Advisor phone", more = true)
            },
            dues = listOf(DueRule.OnDate("renewal", "valid_to", "premium"), DueRule.OnDate("registration renewal", "reg_valid", leadDays = 30)),
        ),
        RecordType(
            "property_insurance", Category.INSURANCE, "Property insurance", "Property", "INS", titleKeys = listOf("plan", "company"), subtitle = ::insSub, brandKey = "company", nomineeKey = "nominee", holderKey = "holder", dues = premiumDues,
            fields = insuranceCore + fields { link("property", "Property", listOf("property")) },
        ),
        RecordType("accident_insurance", Category.INSURANCE, "Accident insurance", "Accident", "INS", fields = insuranceCore, titleKeys = listOf("plan", "company"), subtitle = ::insSub, brandKey = "company", nomineeKey = "nominee", holderKey = "holder", dues = premiumDues),

        // 5. Banking
        RecordType(
            "bank_account", Category.BANKING, "Bank account", "Accounts", "BANK", titleKeys = listOf("bank"), brandKey = "bank", nomineeKey = "nominee", holderKey = "holders",
            asset = AssetClass.BANK, valueKeys = listOf("balance"),
            subtitle = { m -> listOfNotNull(m["account_type"], m["account_no"]?.let { "A/c ending ${it.takeLast(4)}" }).joinToString(" · ") },
            fields = fields {
                brand("bank", "Bank name", r = true); text("holders", "Account holder(s)", r = true); text("branch_address", "Branch address", more = true)
                text("account_no", "Account number", r = true, p = true, check = Check.DIGITS)
                choice("account_type", "Account type", listOf("Savings", "Current", "Salary", "NRE", "NRO", "Other"))
                text("ifsc", "IFSC", check = Check.IFSC); text("micr", "MICR", check = Check.MICR, more = true)
                link("debit_card", "Linked debit card", listOf("debit_card"), more = true); person("nominee", "Nominee")
                text("netbanking_id", "Net-banking user ID", p = true, more = true); email("reg_email", "Registered email", more = true)
                phone("reg_mobile", "Registered mobile", more = true); phone("customer_care", "Customer care number", more = true)
                text("rm", "Relationship manager (name and phone)", more = true); money("balance", "Current balance", more = true)
            },
        ),
        RecordType(
            "credit_card", Category.BANKING, "Credit card", "Cards", "BANK", titleKeys = listOf("bank"), brandKey = "bank", holderKey = "holder",
            subtitle = { m -> listOfNotNull(m["network"], m["last4"]?.let { "ending $it" }).joinToString(" · ") },
            fields = fields {
                person("holder", "Card holder", r = true); brand("bank", "Issuing bank", r = true)
                field(FieldDef("number", "Card number", FieldType.TEXT, secret = true, check = Check.CARD))
                text("last4", "Last 4 digits", check = Check.DIGITS)
                choice("network", "Network", Choices.networks); money("limit", "Credit limit"); monthYear("valid_till", "Valid till")
                day("statement_day", "Statement day"); day("due_day", "Bill due day")
                email("linked_email", "Linked email", more = true); phone("linked_mobile", "Linked mobile", more = true)
                money("available_limit", "Latest available limit", more = true)
                long("card_note", "Note (never a PIN or CVV)", more = true)
            },
            dues = listOf(DueRule.MonthlyDay("card bill", "due_day", null), DueRule.MonthYear("card expiry", "valid_till")),
        ),
        RecordType(
            "debit_card", Category.BANKING, "Debit card", "Cards", "BANK", titleKeys = listOf("bank"), brandKey = "bank", holderKey = "holder",
            subtitle = { m -> listOfNotNull(m["network"], m["last4"]?.let { "ending $it" }).joinToString(" · ") },
            fields = fields {
                person("holder", "Card holder", r = true); brand("bank", "Issuing bank", r = true); link("account", "Linked account", listOf("bank_account"))
                field(FieldDef("number", "Card number", FieldType.TEXT, secret = true, check = Check.CARD)); text("last4", "Last 4 digits", check = Check.DIGITS)
                choice("network", "Network", Choices.networks); money("daily_limit", "Daily limit"); monthYear("valid_till", "Valid till")
                email("linked_email", "Linked email", more = true); phone("linked_mobile", "Linked mobile", more = true)
            },
            dues = listOf(DueRule.MonthYear("card expiry", "valid_till")),
        ),
        RecordType(
            "locker", Category.BANKING, "Locker", "Lockers and UPI", "BANK", titleKeys = listOf("locker_no", "bank"), brandKey = "bank",
            subtitle = { m -> m["rent_renewal"]?.let { "Rent due ${Fmt.dayMonth(it)}" } ?: (m["bank"] ?: "") },
            fields = fields {
                people("holders", "Holders (up to 4)"); brand("bank", "Bank and branch", r = true); text("bank_address", "Bank address", more = true)
                text("locker_no", "Locker number", r = true, p = true); money("rent", "Annual rent"); date("rent_renewal", "Rent renewal date")
                phone("customer_care", "Customer care number", more = true); email("helpdesk", "Help-desk email", more = true)
                text("key_location", "Key location"); long("contents", "Contents note", p = true)
            },
            dues = listOf(DueRule.OnDate("locker rent", "rent_renewal", "rent")),
        ),
        RecordType(
            "upi_id", Category.BANKING, "UPI ID", "Lockers and UPI", "BANK", titleKeys = listOf("upi"), brandKey = "app",
            subtitle = { m -> m["account_label"]?.let { "Linked to $it" } ?: (m["app"] ?: "") },
            fields = fields {
                text("upi", "UPI ID", r = true, check = Check.UPI); link("account", "Linked bank account", listOf("bank_account"), r = true)
                choice("app", "UPI app", listOf("Google Pay", "PhonePe", "Paytm", "BHIM", "Bank app", "Other")); phone("reg_mobile", "Registered mobile")
                yesNo("primary", "Primary for this account")
            },
        ),

        // 6. Loans
        RecordType(
            "property_loan", Category.LOANS, "Property loan", "Property loans", "LOAN", titleKeys = listOf("title", "lender"), brandKey = "lender",
            liability = LiabilityClass.LOANS, valueKeys = listOf("outstanding", "loan_amount"),
            subtitle = { m -> listOfNotNull(m["emi"]?.let { "EMI ${Fmt.money(it)}" + (m["emi_start"]?.let { s -> " on the ${Fmt.ordinal(s.takeLast(2).toInt())}" } ?: "") }, m["emi_end"]?.let { "ends ${Fmt.monthYear(it)}" }).joinToString(" · ") },
            fields = fields {
                text("title", "Title", hint = "Home loan"); link("property", "Property", listOf("property")); text("property_address", "Property address", more = true)
                person("co_borrower", "Co-borrower"); brand("lender", "Lender", r = true); text("loan_no", "Loan account number", r = true, p = true)
                money("loan_amount", "Loan amount"); long("mortgage", "Mortgage details", more = true); money("emi", "EMI amount")
                date("emi_start", "EMI start"); date("emi_end", "EMI end"); link("emi_bank", "EMI bank", listOf("bank_account"))
                email("linked_email", "Linked email", more = true); money("outstanding", "Outstanding amount")
            },
            dues = listOf(DueRule.MonthlyFromStart("EMI", "emi_start", "emi_end", "emi")),
        ),
        RecordType(
            "vehicle_loan", Category.LOANS, "Vehicle loan", "Vehicle loans", "LOAN", titleKeys = listOf("title", "lender"), brandKey = "lender", holderKey = "owner",
            liability = LiabilityClass.LOANS, valueKeys = listOf("outstanding", "loan_amount"),
            subtitle = { m -> listOfNotNull(m["emi"]?.let { "EMI ${Fmt.money(it)}" }, m["emi_end"]?.let { "ends ${Fmt.monthYear(it)}" }).joinToString(" · ") },
            fields = fields {
                text("title", "Title", hint = "Car loan"); person("owner", "Owner", r = true); person("co_borrower", "Co-borrower"); brand("lender", "Lender", r = true)
                text("loan_no", "Loan account number", r = true, p = true); money("loan_amount", "Loan amount"); money("emi", "EMI amount")
                date("emi_start", "EMI start"); date("emi_end", "EMI end"); link("emi_bank", "EMI bank", listOf("bank_account"))
                email("linked_email", "Linked email", more = true); text("advisor", "Advisor name and phone", more = true); money("outstanding", "Outstanding amount")
            },
            dues = listOf(DueRule.MonthlyFromStart("EMI", "emi_start", "emi_end", "emi")),
        ),

        // 7. Investments
        RecordType(
            "fixed_deposit", Category.INVESTMENTS, "Fixed deposit", "Deposits", "INV", titleKeys = listOf("bank"), brandKey = "bank", nomineeKey = "nominee", holderKey = "holder",
            asset = AssetClass.BANK, valueKeys = listOf("amount"),
            subtitle = { m -> m["maturity"]?.let { "Matures ${Fmt.dayMonth(it)}" } ?: "" },
            fields = fields {
                person("holder", "Holder", r = true); person("nominee", "Nominee"); brand("bank", "Bank and branch", r = true); text("bank_address", "Bank address", more = true)
                text("receipt_no", "FD receipt number", p = true); money("amount", "Amount", r = true); date("start", "Start date", r = true)
                number("months", "Duration (months)"); percent("rate", "Interest rate"); date("maturity", "Maturity date", r = true); money("maturity_amount", "Maturity amount")
            },
            dues = listOf(DueRule.OnDate("FD matures", "maturity", "maturity_amount")),
        ),
        RecordType(
            "ppf", Category.INVESTMENTS, "PPF account", "Deposits", "INV", titleKeys = listOf("bank"), brandKey = "bank", nomineeKey = "nominee", holderKey = "holder",
            asset = AssetClass.SAVINGS, valueKeys = listOf("balance"),
            subtitle = { "Deposit before 31 Mar" },
            fields = fields {
                person("holder", "Holder", r = true); brand("bank", "Bank or post office", r = true); text("account_no", "PPF account number", r = true, p = true)
                date("start", "Start date"); date("maturity", "Maturity date", hint = "Start + 15 years"); person("nominee", "Nominee"); money("balance", "Current balance")
            },
            dues = listOf(DueRule.Yearly("PPF deposit", 3, 31), DueRule.OnDate("PPF matures", "maturity")),
        ),
        RecordType(
            "nsc", Category.INVESTMENTS, "NSC certificate", "Deposits", "INV", titleKeys = listOf("cert_no"), nomineeKey = "nominee",
            asset = AssetClass.SAVINGS, valueKeys = listOf("amount"),
            subtitle = { m -> m["maturity"]?.let { "Matures ${Fmt.dayMonth(it)}" } ?: "" },
            fields = fields {
                text("cert_no", "Certificate number", r = true, p = true); date("purchase", "Purchase date", r = true); money("amount", "Amount", r = true)
                date("maturity", "Maturity date"); money("maturity_amount", "Maturity amount"); person("nominee", "Nominee")
            },
            dues = listOf(DueRule.OnDate("NSC matures", "maturity", "maturity_amount")),
        ),
        RecordType(
            "mutual_fund", Category.INVESTMENTS, "Mutual fund", "Mutual funds", "INV", titleKeys = listOf("scheme", "fund_house"), brandKey = "fund_house", nomineeKey = "nominee", holderKey = "holder",
            asset = AssetClass.SECURITIES, valueKeys = listOf("current_value"),
            subtitle = { m -> if (m["mode"] == "SIP" && m["sip_amount"] != null) "SIP ${Fmt.money(m["sip_amount"]!!)}" + (m["sip_day"]?.let { " on the ${Fmt.ordinal(it.toIntOrNull() ?: 1)}" } ?: "") else (m["fund_type"] ?: "") },
            fields = fields {
                brand("fund_house", "Fund house", r = true); text("scheme", "Scheme name", r = true); text("folio", "Folio number", r = true, p = true)
                person("holder", "Holder"); person("nominee", "Nominee")
                choice("fund_type", "Fund type", listOf("Equity", "Debt", "Hybrid", "Index", "ELSS", "Liquid", "Other"))
                choice("payout", "Payout option", listOf("Growth", "IDCW payout", "IDCW reinvest")); choice("mode", "Mode", listOf("SIP", "Lump sum"))
                money("sip_amount", "SIP amount"); day("sip_day", "SIP date"); text("sip_tenure", "SIP tenure", more = true)
                text("lock_in", "Lock-in period", more = true); link("bank", "Linked bank account", listOf("bank_account"), more = true)
                text("advisor", "Financial advisor", more = true); money("current_value", "Current value")
            },
        ),
        RecordType(
            "demat", Category.INVESTMENTS, "Demat account", "Demat, NPS and more", "INV", titleKeys = listOf("broker", "depository"), brandKey = "broker", nomineeKey = "nominee", holderKey = "holder",
            asset = AssetClass.SECURITIES, valueKeys = listOf("current_value"),
            subtitle = { it["depository"] ?: "" },
            fields = fields {
                person("holder", "Account holder", r = true); text("demat_no", "Demat account number", r = true, p = true)
                choice("depository", "Depository", listOf("NSDL", "CDSL")); text("depository_address", "Depository address", more = true)
                link("bank", "Linked bank", listOf("bank_account")); text("username", "Username", p = true); secret("password", "Password")
                brand("broker", "Broker name"); phone("broker_phone", "Broker phone", more = true); person("nominee", "Nominee")
                long("other", "Other details", more = true); money("current_value", "Current value")
            },
        ),
        RecordType(
            "stock", Category.INVESTMENTS, "Shares (stock holding)", "Demat, NPS and more", "INV", titleKeys = listOf("company"), holderKey = "holder",
            asset = AssetClass.SECURITIES, valueKeys = listOf("current_value", "invested"),
            subtitle = { m -> listOfNotNull(m["symbol"], m["quantity"]?.let { "$it shares" }, m["exchange"]).joinToString(" · ") },
            fields = fields {
                text("company", "Company", r = true); text("symbol", "Symbol", hint = "RELIANCE, TCS"); choice("exchange", "Exchange", listOf("NSE", "BSE"))
                person("holder", "Holder"); link("demat", "Held in demat account", listOf("demat"))
                number("quantity", "Number of shares"); money("avg_price", "Average buy price")
                money("invested", "Amount invested"); money("current_value", "Current value"); date("bought", "First bought on", more = true)
                long("notes_extra", "Other details (bonus, split, dividends)", more = true)
            },
        ),
        RecordType(
            "nps", Category.INVESTMENTS, "NPS account", "Demat, NPS and more", "INV", titleKeys = listOf("pran", "pop"), nomineeKey = "nominee",
            asset = AssetClass.PENSION, valueKeys = listOf("current_value"),
            subtitle = { m -> m["tier"]?.let { "Tier $it" } ?: "" },
            fields = fields {
                text("pop", "Bank or POP"); text("nps_no", "NPS account number", p = true); text("pran", "PRAN", r = true, p = true, check = Check.PRAN)
                date("start", "Start date"); choice("tier", "Tier", listOf("I", "II")); person("nominee", "Nominee"); money("current_value", "Current value")
            },
        ),
        RecordType(
            "other_investment", Category.INVESTMENTS, "Other investment", "Demat, NPS and more", "INV", titleKeys = listOf("name"),
            asset = AssetClass.OTHER, valueKeys = listOf("current_value", "amount"),
            subtitle = { it["type"] ?: "" },
            fields = fields {
                text("name", "Name", r = true); text("type", "Type"); person("holder", "Holder"); money("amount", "Amount invested"); date("date", "Date")
                date("exit", "Maturity or exit date"); long("details", "Details", more = true); money("current_value", "Current value")
            },
            dues = listOf(DueRule.OnDate("matures", "exit")),
        ),
        RecordType(
            "huf", Category.INVESTMENTS, "HUF", "HUF", "INV", single = true, titleKeys = listOf("name"), subtitle = { m -> m["karta"]?.let { "Karta $it" } ?: "" },
            fields = fields {
                text("name", "HUF name", r = true); person("karta", "Karta"); people("coparceners", "Coparceners"); text("business", "Business")
                brand("bank", "Bank name"); text("account_no", "Account number", p = true); text("pan", "HUF PAN", p = true, check = Check.PAN)
                text("demat_no", "Demat account number", p = true); long("other", "Other details", more = true)
            },
        ),

        // 8. Property and valuables
        RecordType(
            "property", Category.PROPERTY, "Property", "Property", "PROP", titleKeys = listOf("property_type", "address"),
            asset = AssetClass.PROPERTY, valueKeys = listOf("current_value", "registered_value"),
            subtitle = { m -> listOfNotNull(m["city"]).joinToString() },
            fields = fields {
                choice("property_type", "Property type", listOf("Flat", "House", "Plot", "Shop", "Office", "Agricultural land", "Other"))
                long("address", "Address", r = true); text("city", "City and PIN code"); date("reg_date", "Registered date"); money("registered_value", "Registered value")
                text("reg_no", "Registration number", p = true); text("card_no", "Property card number", p = true, more = true)
                link("loan", "Linked loan", listOf("property_loan"), more = true); link("insurance", "Linked insurance", listOf("property_insurance"), more = true)
                people("owners", "Owners", more = true); person("nominee", "Nominee", more = true); money("current_value", "Current value")
            },
            nomineeKey = "nominee",
        ),
        RecordType(
            "gold_item", Category.PROPERTY, "Gold item", "Gold", "GOLD", titleKeys = listOf("item_type"),
            asset = AssetClass.GOLD_SILVER, valueKeys = listOf("current_value"),
            subtitle = { m -> listOfNotNull(m["purity"], m["weight"]?.let { "$it g" }, m["storage"]).joinToString(" · ") },
            fields = fields {
                choice("item_type", "Item type", listOf("Necklace", "Chain", "Ring", "Bangle", "Earrings", "Coin", "Bar", "Set", "Other"), r = true)
                text("description", "Short description"); number("weight", "Weight in grams"); choice("purity", "Purity", listOf("24K", "22K", "18K", "14K", "Other"))
                date("purchase", "Purchase date"); text("bill_ref", "Bill reference"); text("storage", "Storage location"); link("locker", "Locker", listOf("locker"), more = true)
                money("current_value", "Current value")
            },
        ),
        RecordType(
            "silver_item", Category.PROPERTY, "Silver item", "Silver", "SILVER", titleKeys = listOf("item_type"),
            asset = AssetClass.GOLD_SILVER, valueKeys = listOf("current_value"),
            subtitle = { m -> listOfNotNull(m["purity"], m["weight"]?.let { "$it g" }).joinToString(" · ") },
            fields = fields {
                choice("item_type", "Item type", listOf("Pooja set", "Utensil", "Coin", "Bar", "Anklet", "Jewellery", "Other"), r = true)
                text("description", "Short description"); number("weight", "Weight in grams"); choice("purity", "Fineness", listOf("999", "925", "Other"))
                date("purchase", "Purchase date"); text("bill_ref", "Bill reference"); text("storage", "Storage location"); link("locker", "Locker", listOf("locker"), more = true)
                money("current_value", "Current value")
            },
        ),

        // 9. Contacts and organisations
        RecordType(
            "important_contact", Category.CONTACTS, "Important contact", "Important contacts", "CON", titleKeys = listOf("name"),
            subtitle = { m -> listOfNotNull(m["relation"], if (!m["mobile2"].isNullOrBlank()) "2 numbers" else null).joinToString(" · ") },
            fields = fields { text("name", "Name", r = true); text("relation", "Relation"); phone("mobile1", "Mobile 1", r = true); phone("mobile2", "Mobile 2") },
        ),
        RecordType(
            "membership", Category.CONTACTS, "Membership", "Memberships and advice", "CON", titleKeys = listOf("organisation"), subtitle = { it["nature"] ?: "" },
            fields = fields { text("organisation", "Organisation", r = true); choice("nature", "Nature", listOf("Association", "Society", "Trust", "Other")); long("details", "Details") },
        ),
        RecordType(
            "partnership", Category.CONTACTS, "Partnership", "Memberships and advice", "CON", titleKeys = listOf("organisation"), subtitle = { it["nature"] ?: "" },
            fields = fields { text("organisation", "Organisation", r = true); text("nature", "Nature"); long("details", "Details") },
        ),
        RecordType(
            "professional_service", Category.CONTACTS, "Professional service", "Professional services", "CON", titleKeys = listOf("name", "service"), subtitle = { it["service"] ?: "" },
            fields = fields { text("service", "Service", r = true); text("name", "Name"); phone("contact", "Contact number"); text("also", "Also listed as", more = true) },
        ),
        RecordType(
            "expert_recommendation", Category.CONTACTS, "Expert recommendation", "Memberships and advice", "CON", titleKeys = listOf("expert"),
            subtitle = { m -> listOfNotNull(m["date"]?.let { Fmt.dayMonth(it) }, m["recommendation"]?.take(40)).joinToString(": ") },
            fields = fields { text("expert", "Expert", r = true); date("date", "Date"); long("recommendation", "Recommendation") },
        ),
        RecordType(
            "other_detail", Category.CONTACTS, "Other detail", "Other details", "CON", titleKeys = listOf("title"), subtitle = { it["details"]?.take(40) ?: "" },
            fields = fields { text("title", "Title", r = true); long("details", "Details") },
        ),

        // 10. Planning and review
        RecordType(
            "vault_control", Category.PLANNING, "Vault control", "Vault control and tax", "PLAN", single = true, titleKeys = listOf("booklet_location"), subtitle = { m -> m["next_review"]?.let { "Next review ${Fmt.dayMonth(it)}" } ?: "" },
            fields = fields {
                text("booklet_location", "Where the paper booklet is kept"); person("custodian", "Record custodian"); date("last_reviewed", "Last reviewed"); date("next_review", "Next review")
                person("primary_contact", "Primary family contact"); phone("primary_phone", "Primary contact phone"); person("alternate_contact", "Alternate contact"); phone("alternate_phone", "Alternate contact phone")
                yesNo("ready1", "Family knows the vault exists"); yesNo("ready2", "Recovery phrase stored safely"); yesNo("ready3", "Backup taken in the last 30 days"); yesNo("ready4", "Emergency sheet printed")
            },
            dues = listOf(DueRule.OnDate("vault review", "next_review", leadDays = 14)),
        ),
        RecordType(
            "trusted_person", Category.PLANNING, "Trusted person", "Will, people and handover", "PLAN", titleKeys = listOf("person"), subtitle = { it["role"] ?: "" },
            fields = fields {
                choice("role", "Role", listOf("Vault custodian", "Family coordinator", "Financial records contact", "Estate document contact", "Digital recovery contact", "Dependants contact"), r = true)
                person("person", "Person", r = true); phone("phone", "Phone"); text("location", "Record or instruction location")
            },
            suggestions = listOf("Vault custodian", "Family coordinator", "Financial records contact", "Estate document contact", "Digital recovery contact", "Dependants contact"),
        ),
        RecordType(
            "handover_discussion", Category.PLANNING, "Handover discussion", "Will, people and handover", "PLAN", titleKeys = listOf("people"), subtitle = { m -> m["date"]?.let { Fmt.dayMonth(it) } ?: "" },
            fields = fields { date("date", "Date", r = true); text("people", "People present", r = true); long("records_shown", "Records shown"); long("questions", "Outstanding questions"); date("next_date", "Next discussion date") },
            dues = listOf(DueRule.OnDate("handover discussion", "next_date")),
        ),
        RecordType(
            "will_succession", Category.PLANNING, "Will and succession", "Will, people and handover", "PLAN", single = true, titleKeys = listOf("will_location"),
            subtitle = { m -> m["executor"]?.let { "Executor $it" } ?: "" },
            fields = fields { text("will_location", "Will location"); person("executor", "Executor"); long("guardian", "Guardian information"); text("adviser", "Professional adviser") },
        ),
        RecordType(
            "tax_record", Category.PLANNING, "Tax record", "Vault control and tax", "PLAN", titleKeys = listOf("year"), subtitle = { it["filing"] ?: "" },
            fields = fields {
                choice("year", "Assessment year", (2018..2030).map { "AY $it-${(it + 1) % 100}" }, r = true); text("filing", "Filing or record", r = true)
                date("completed", "Completed on"); text("stored_at", "Stored at or adviser"); text("adviser", "Tax adviser", more = true)
                text("cert_location", "Certificate location", more = true); long("to_obtain", "Records to obtain", more = true); date("follow_up", "Next follow-up")
            },
            dues = listOf(DueRule.OnDate("tax follow-up", "follow_up")),
        ),
        RecordType(
            "note", Category.PLANNING, "Note", "Notes", "PLAN", titleKeys = listOf("topic"), subtitle = { m -> m["date"]?.let { Fmt.dayMonth(it) } ?: "" },
            fields = fields { text("topic", "Topic", r = true); date("date", "Date"); long("text", "Text") },
        ),

        // Passwords: logins, PINs and secure notes.
        RecordType(
            "login", Category.PASSWORDS, "Login", "Logins", "PASS", titleKeys = listOf("name", "website"), brandKey = "name",
            subtitle = { m -> listOfNotNull(m["username"]?.let { "user name saved" }, m["website"]).joinToString(" · ") },
            fields = fields {
                brand("name", "Name", r = true, hint = "HDFC NetBanking"); text("username", "User name or customer ID")
                secret("password", "Password"); secret("txn_pin", "Transaction PIN")
                url("website", "App or website"); text("package", "Android app package", more = true)
                choice("group", "Group", listOf("Banking", "Email", "Social", "Shopping", "Work", "Government", "Other"))
                choice("rotate", "Remind to change", listOf("Never", "Every 3 months", "Every 6 months", "Every year"), more = true)
                link("linked", "Linked record", listOf("bank_account", "credit_card", "debit_card", "online_account", "life_insurance", "health_insurance", "demat", "mutual_fund"), more = true)
            },
        ),
        RecordType(
            "pin_entry", Category.PASSWORDS, "PIN", "PINs", "PASS", titleKeys = listOf("name"), subtitle = { it["where"] ?: "Reveal needs fingerprint" },
            fields = fields { text("name", "Name", r = true); secret("pin", "PIN or code", r = true); text("where", "Where it is used") },
        ),
        RecordType(
            "secure_note", Category.PASSWORDS, "Secure note", "Notes", "PASS", titleKeys = listOf("name"), subtitle = { "Secure note" },
            fields = fields { text("name", "Title", r = true); field(FieldDef("note", "Note", FieldType.LONG_TEXT, secret = true)) },
        ),

        // Subscriptions tracker.
        RecordType(
            "subscription", Category.SUBSCRIPTIONS, "Subscription", "Subscriptions", "SUB", titleKeys = listOf("service"), brandKey = "service",
            subtitle = { m -> listOfNotNull(m["amount"]?.let { Fmt.money(it) + " " + (m["cycle"] ?: "").lowercase() }, m["next_renewal"]?.let { "renews ${Fmt.dayMonth(it)}" }).joinToString(" · ") },
            fields = fields {
                brand("service", "Service", r = true, hint = "Netflix, Spotify…"); text("plan", "Plan"); money("amount", "Amount", r = true)
                choice("cycle", "Billing cycle", Choices.subscriptionCycle, r = true); date("next_renewal", "Next renewal", r = true)
                choice("category", "Kind", listOf("Streaming", "Music", "Cloud storage", "News", "Software", "Fitness", "Food delivery", "Mobile and internet", "Other"))
                text("pay_with", "Paid with (card or UPI)"); date("started", "Started on", more = true); date("trial_ends", "Free trial ends")
                yesNo("auto_renew", "Auto-renews"); choice("status", "Status", listOf("Active", "Paused", "Cancelled")); date("last_used", "Last used", more = true)
                people("shared_with", "Shared with", more = true); long("cancel_how", "How to cancel", more = true)
            },
            dues = listOf(DueRule.Periodic("renewal", "next_renewal", "started", "cycle", "amount"), DueRule.OnDate("trial ends", "trial_ends", leadDays = 3)),
        ),

        // Money lent tracker.
        RecordType(
            "money_lent", Category.LENT, "Money lent", "Money lent", "LENT", titleKeys = listOf("person"),
            asset = AssetClass.RECEIVABLE, valueKeys = listOf("amount"),
            subtitle = { m -> listOfNotNull(m["amount"]?.let { Fmt.money(it) }, m["due"]?.let { "back by ${Fmt.dayMonth(it)}" }).joinToString(" · ") },
            fields = fields {
                choice("direction", "Direction", listOf("I lent", "I borrowed"), r = true); person("person", "Person", r = true); money("amount", "Amount", r = true)
                date("date", "Date", r = true); date("due", "Expected back by"); choice("mode", "Paid by", listOf("Cash", "UPI", "Bank transfer", "Cheque", "Other"))
                text("purpose", "Purpose"); percent("interest", "Interest rate (yearly)", more = true); text("witness", "Witness or proof location", more = true)
                repayments("repayments", "Repayments")
            },
            dues = listOf(DueRule.OnDate("money due back", "due", "amount")),
        ),
    )

    private val byId = types.associateBy { it.id }
    fun type(id: String): RecordType = byId[id] ?: error("Unknown record type $id")
    fun find(id: String): RecordType? = byId[id]
    fun inCategory(c: Category) = types.filter { it.category == c }
    val nomineeTypes get() = types.filter { it.nomineeKey != null }
}
