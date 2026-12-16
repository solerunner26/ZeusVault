package com.zeusvault.core.domain

import com.zeusvault.core.data.RecordEntity
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.Registry
import com.zeusvault.core.schema.RecordType
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate

/** A record with its schema and decoded field bag. Secret values are never held here. */
data class VaultRecord(
    val id: Long,
    val type: RecordType,
    val fields: Map<String, String>,
    val title: String,
    val subtitle: String,
    val refCode: String,
    val belongsTo: String? = null,
    val docLocation: String? = null,
    val lastChecked: LocalDate? = null,
    val nextReview: LocalDate? = null,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    val pinned: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val secretChangedAt: Long? = null,
) {
    operator fun get(key: String): String? = fields[key]?.takeIf { it.isNotBlank() }
    fun money(key: String): BigDecimal? = Fmt.parseMoney(this[key])
    fun date(key: String): LocalDate? = Fmt.date(this[key])

    companion object {
        fun from(e: RecordEntity): VaultRecord? {
            val type = Registry.find(e.typeId) ?: return null
            return VaultRecord(
                id = e.id, type = type, fields = decodeFields(e.fieldsJson), title = e.title, subtitle = e.subtitle,
                refCode = e.refCode, belongsTo = e.belongsTo, docLocation = e.docLocation, lastChecked = Fmt.date(e.lastChecked),
                nextReview = Fmt.date(e.nextReview), notes = e.notes, tags = e.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                pinned = e.pinned, createdAt = e.createdAt, updatedAt = e.updatedAt, secretChangedAt = e.secretChangedAt,
            )
        }

        fun decodeFields(json: String): Map<String, String> {
            val o = JSONObject(json)
            return o.keys().asSequence().associateWith { o.optString(it) }
        }

        fun encodeFields(m: Map<String, String>): String {
            val o = JSONObject()
            m.forEach { (k, v) -> if (v.isNotBlank()) o.put(k, v) }
            return o.toString()
        }
    }
}

/** Title and subtitle derived from the schema: first filled title key, then the type's subtitle line. */
fun RecordType.titleFor(fields: Map<String, String>, people: Map<String, String> = emptyMap()): String {
    when (id) {
        "locker" -> fields["locker_no"]?.takeIf { it.isNotBlank() }?.let { return "Locker $it" }
        "property" -> fields["property_type"]?.takeIf { it.isNotBlank() }?.let { t ->
            val city = fields["city"]?.split(Regex("[\\s,]+"))?.firstOrNull { it.any(Char::isLetter) }
            return if (city != null) "$t, $city" else t
        }
        "my_profile" -> listOfNotNull(fields["first_name"], fields["last_name"]).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }?.let { return it }
    }
    val raw = titleKeys.firstNotNullOfOrNull { k -> fields[k]?.takeIf { it.isNotBlank() } } ?: title
    return People.display(raw, people)
}

fun RecordType.subtitleFor(fields: Map<String, String>, people: Map<String, String> = emptyMap()): String =
    runCatching { subtitle(fields.mapValues { (_, v) -> People.display(v, people) }) }.getOrDefault("")

/**
 * Person fields hold either a free-text name or a link "rec:<id>" to a family member, key person,
 * contact or the profile. [display] turns links into names.
 */
object People {
    fun isLink(v: String) = v.startsWith("rec:")
    fun id(v: String): Long? = if (isLink(v)) v.removePrefix("rec:").toLongOrNull() else null
    fun link(id: Long) = "rec:$id"

    fun display(v: String, people: Map<String, String>): String {
        // A list (people fields): each entry is a link or a typed name, in any mix.
        if (v.contains(',') && v.split(',').any { isLink(it.trim()) }) {
            return v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ") { display(it, people) }
        }
        return if (isLink(v)) people[v] ?: "Someone" else v
    }

    fun list(v: String?): List<String> = v?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    /** Person-type records and how each is named. */
    val personTypes = setOf("my_profile", "family_member", "key_person", "important_contact", "professional_service")

    fun nameOf(r: VaultRecord): String = when (r.type.id) {
        "my_profile" -> listOfNotNull(r["first_name"], r["last_name"]).joinToString(" ").ifBlank { "You" }
        else -> r["name"] ?: r.title
    }
}

/** Repayments on a money-lent record: [{"date":"2026-11-02","amount":"5000"}]. */
data class Repayment(val date: LocalDate, val amount: BigDecimal)

object Repayments {
    fun parse(json: String?): List<Repayment> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val a = JSONArray(json)
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val d = Fmt.date(o.optString("date")) ?: return@mapNotNull null
                val amt = Fmt.parseMoney(o.optString("amount")) ?: return@mapNotNull null
                Repayment(d, amt)
            }
        }.getOrDefault(emptyList())
    }

    fun encode(list: List<Repayment>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("date", it.date.toString()).put("amount", it.amount.toPlainString())) }
    }.toString()
}
