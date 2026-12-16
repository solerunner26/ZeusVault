package com.zeusvault.core.reports

import com.zeusvault.core.brand.Brands
import com.zeusvault.core.data.BudgetEntity
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.data.fromPaise
import com.zeusvault.core.data.sourceLabel
import com.zeusvault.core.data.toLocalDate
import com.zeusvault.core.domain.Budgets
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.domain.Wishlist
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.FieldType
import com.zeusvault.core.schema.Fmt
import java.math.BigDecimal
import java.time.LocalDate

data class ReportRow(val label: String, val value: String)
data class ReportBlock(val title: String, val subtitle: String? = null, val rows: List<ReportRow> = emptyList(), val images: List<ByteArray> = emptyList())
data class ReportSection(val heading: String, val blocks: List<ReportBlock>)
/** Who made the report: printed as a stamp at the end and on every page's footer. */
data class Stamp(val name: String, val phone: String?, val date: LocalDate)

data class ReportDoc(val title: String, val subtitle: String, val sections: List<ReportSection>, val stamp: Stamp? = null) {
    val pageEstimate: Int get() = maxOf(1, (sections.sumOf { s -> 3 + s.blocks.sumOf { 2 + it.rows.size + it.images.size * 12 } } + 47) / 48)
}

data class ReportOptions(
    val hideFullNumbers: Boolean = true,
    val includeScans: Boolean = false,
    val includePasswords: Boolean = false,
)

enum class ReportKind(val label: String) { WHOLE("Whole vault"), SECTION("One section"), CHOSEN("Chosen records"), EXPENSES("Expenses"), WISHLIST("Wishlist"), EMERGENCY("Emergency sheet") }

/** Builds report content; secret fields are never printed unless passwords were explicitly included. */
object ReportBuilder {
    private fun valueOf(r: VaultRecord, key: String, type: FieldType, private: Boolean, people: Map<String, String>, o: ReportOptions): String? {
        val v = r[key] ?: return null
        return when {
            type == FieldType.PERSON || type == FieldType.PEOPLE || type == FieldType.LINK -> People.display(v, people)
            type == FieldType.MONEY -> Fmt.money(v)
            type == FieldType.DATE -> Fmt.full(v)
            type == FieldType.REPAYMENTS -> com.zeusvault.core.domain.Repayments.parse(v).joinToString("; ") { "${Fmt.full(it.date)} ${Fmt.money(it.amount)}" }
            private && o.hideFullNumbers && type == FieldType.LONG_TEXT -> "Hidden"
            private && o.hideFullNumbers -> "XXXX " + v.filter { !it.isWhitespace() }.takeLast(4)
            else -> v
        }
    }

    fun recordBlock(r: VaultRecord, people: Map<String, String>, o: ReportOptions, revealed: Map<String, String> = emptyMap(), images: List<ByteArray> = emptyList()): ReportBlock {
        val rows = mutableListOf<ReportRow>()
        r.type.fields.forEach { f ->
            if (f.secret) {
                if (o.includePasswords) revealed[f.key]?.let { rows += ReportRow(f.label, it) }
                return@forEach
            }
            valueOf(r, f.key, f.type, f.private, people, o)?.let { rows += ReportRow(f.label, it) }
        }
        r.docLocation?.let { rows += ReportRow("Paper original kept at", it) }
        r.lastChecked?.let { rows += ReportRow("Last checked", Fmt.full(it)) }
        r.notes?.let { rows += ReportRow("Notes", it) }
        return ReportBlock(r.title, "${r.refCode} · ${r.type.title}", rows, if (o.includeScans) images else emptyList())
    }

    fun vault(records: List<VaultRecord>, categories: List<Category>, people: Map<String, String>, o: ReportOptions, revealed: Map<Long, Map<String, String>> = emptyMap(), images: Map<Long, List<ByteArray>> = emptyMap(), title: String = "Zeus Vault"): ReportDoc {
        val sections = categories.mapNotNull { c ->
            val inCat = records.filter { it.type.category == c }
            if (inCat.isEmpty()) null else ReportSection(c.title, inCat.sortedWith(compareBy({ it.type.section }, { it.title })).map { recordBlock(it, people, o, revealed[it.id] ?: emptyMap(), images[it.id] ?: emptyList()) })
        }
        return ReportDoc(title, "Made on this phone, ${Fmt.full(LocalDate.now())}", sections)
    }

    enum class GroupBy { SOURCE, CATEGORY }

    fun expenses(list: List<ExpenseEntity>, from: LocalDate, to: LocalDate, groupBy: GroupBy, budgets: List<BudgetEntity>, o: ReportOptions): ReportDoc {
        val inRange = list.filter { it.timestamp.toLocalDate() in from..to && !it.isTransfer }
        val debits = inRange.filter { it.direction == "DEBIT" }
        val groups = debits.groupBy { if (groupBy == GroupBy.SOURCE) it.sourceLabel() else it.category }
        val blocks = groups.entries.sortedByDescending { e -> e.value.sumOf { it.amountPaise } }.map { (k, v) ->
            ReportBlock(
                k, "Total ${Fmt.money(v.sumOf { it.amountPaise }.fromPaise())}",
                v.sortedBy { it.timestamp }.map { e ->
                    val card = e.last4?.let { if (o.hideFullNumbers) " ··${it}" else " $it" } ?: ""
                    ReportRow("${Fmt.dayMonth(e.timestamp.toLocalDate())}  ${e.payee}", Fmt.money(e.amountPaise.fromPaise()) + (Brands.byKey(e.bankKey)?.short?.let { " · $it$card" } ?: ""))
                },
            )
        }
        val spent = debits.sumOf { it.amountPaise }.fromPaise()
        val received = inRange.filter { it.direction == "CREDIT" }.sumOf { it.amountPaise }.fromPaise()
        val summary = mutableListOf(ReportRow("Spent", Fmt.money(spent)), ReportRow("Received", Fmt.money(received)), ReportRow("Difference", Fmt.money(received - spent)))
        if (budgets.isNotEmpty()) {
            val by = Budgets.spendByCategory(debits)
            budgets.forEach { b -> summary += ReportRow("Budget: ${b.category}", "${Fmt.money(by[b.category] ?: BigDecimal.ZERO)} of ${Fmt.money(b.limitPaise.fromPaise())}") }
        }
        return ReportDoc("Expenses", "${Fmt.full(from)} to ${Fmt.full(to)}", listOf(ReportSection("Summary", listOf(ReportBlock("Totals", null, summary)))) + ReportSection(if (groupBy == GroupBy.SOURCE) "By card, UPI and net banking" else "By category", blocks))
    }

    fun wishlist(items: List<WishItemEntity>): ReportDoc {
        val waiting = items.filter { it.status == "WAITING" }
        val blocks = waiting.map { w ->
            ReportBlock(w.name, w.priority + " priority", listOfNotNull(
                w.priceSeenPaise?.let { ReportRow("Price seen", Fmt.money(it.fromPaise()) + (w.priceSeenDate?.let { d -> " on ${Fmt.full(d)}" } ?: "")) },
                w.targetPaise?.let { ReportRow("Target price", Fmt.money(it.fromPaise())) },
                w.plannedFor?.let { ReportRow("Planned for", it) },
                if (Wishlist.atTarget(w)) ReportRow("Status", "At target") else null,
            ))
        }
        val bought = items.filter { it.status == "BOUGHT" }.map { w -> ReportRow(w.name, listOfNotNull(w.pricePaidPaise?.let { Fmt.money(it.fromPaise()) }, w.boughtDate?.let { Fmt.full(it) }).joinToString(" · ")) }
        return ReportDoc("Wishlist", "Planned spend ${Fmt.money(Wishlist.plannedSpend(items).fromPaise())}", listOf(ReportSection("Waiting", blocks), ReportSection("Bought", listOf(ReportBlock("Bought", null, bought)))))
    }

    data class EmergencySheet(val people: List<ReportRow>, val places: List<ReportRow>)

    /** The booklet's Family emergency action sheet, filled from trusted people and document records. */
    fun emergencySheet(records: List<VaultRecord>, peopleNames: Map<String, String>): EmergencySheet {
        fun phoneOf(v: String?): String? {
            val id = v?.let { People.id(it) } ?: return null
            val r = records.firstOrNull { it.id == id } ?: return null
            return r["mobile"] ?: r["mobile1"] ?: r["contact1"] ?: r["contact"]
        }
        fun personLine(raw: String?, extraPhone: String? = null): String? = raw?.let { p ->
            val name = People.display(p, peopleNames)
            val rec = People.id(p)?.let { id -> records.firstOrNull { it.id == id } }
            val rel = rec?.get("relation")?.lowercase() ?: rec?.get("role")?.lowercase()
            listOfNotNull(listOfNotNull(name, rel).joinToString(", "), extraPhone ?: phoneOf(p)).joinToString(" · ")
        }
        val control = records.firstOrNull { it.type.id == "vault_control" }
        val trusted = records.filter { it.type.id == "trusted_person" }
        val keyPeople = records.filter { it.type.id == "key_person" || it.type.id == "professional_service" }
        val will = records.firstOrNull { it.type.id == "will_succession" }
        val adviser = keyPeople.firstOrNull { (it["role"] ?: it["service"] ?: "").contains("financial", true) || (it["role"] ?: it["service"] ?: "").contains("chartered", true) }
        val legal = keyPeople.firstOrNull { (it["role"] ?: it["service"] ?: "").contains("advocate", true) }
        val people = listOf(
            "Primary family contact" to (personLine(control?.get("primary_contact"), control?.get("primary_phone")) ?: trusted.firstOrNull { it["role"] == "Family coordinator" }?.let { personLine(it["person"], it["phone"]) }),
            "Alternate family contact" to (personLine(control?.get("alternate_contact"), control?.get("alternate_phone")) ?: trusted.firstOrNull { it["role"] == "Dependants contact" }?.let { personLine(it["person"], it["phone"]) }),
            "Financial adviser" to adviser?.let { listOfNotNull(it["name"], it["role"] ?: it["service"], it["contact1"] ?: it["contact"]).joinToString(" · ") },
            "Legal adviser or executor" to (legal?.let { listOfNotNull(it["name"], it["role"] ?: it["service"], it["contact1"] ?: it["contact"]).joinToString(" · ") } ?: will?.get("executor")?.let { personLine(it) }),
        ).map { (k, v) -> ReportRow(k, v ?: "Not added yet") }
        val docs = records.filter { it.type.id == "document_location" }
        fun place(vararg kinds: String) = docs.firstOrNull { d -> kinds.any { k -> d["document"]?.contains(k, true) == true } }?.get("original_location")
        val places = listOf(
            "Insurance and policy records" to place("insurance"),
            "ID and important documents" to (place("passport", "birth", "aadhaar", "pan", "driving") ?: records.firstOrNull { it.type.id == "my_profile" }?.docLocation),
            "Will and estate instructions" to (will?.get("will_location") ?: place("will")),
            "Keys and access" to records.firstOrNull { it.type.id == "household_service" && it["service"] == "Keys and access" }?.let { it["account_location"] ?: it["provider"] },
        ).map { (k, v) -> ReportRow(k, v ?: "Not added yet") }
        return EmergencySheet(people, places)
    }

    fun emergencyDoc(sheet: EmergencySheet): ReportDoc = ReportDoc(
        "Family emergency action sheet", "Filled from Zeus Vault on ${Fmt.full(LocalDate.now())}",
        listOf(ReportSection("People to contact first", listOf(ReportBlock("Contacts", null, sheet.people))), ReportSection("Where the essentials are kept", listOf(ReportBlock("Places", null, sheet.places)))),
    )
}
