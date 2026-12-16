package com.zeusvault.core.smart

import org.json.JSONObject
import kotlin.math.ln

/**
 * The vault's own small model: a word-count (naive Bayes) text classifier that runs on the phone,
 * needs no network and no library, and keeps learning.
 *
 * It starts from a few built-in hints per label (what an Aadhaar card or a Class 10 marksheet says on
 * it). Each time a person saves a document or certificate, it learns from that scan's text under the
 * label they chose. If they change a label it guessed, it takes back what it learned before and learns
 * the right one twice as strongly, so the same mistake fades quickly. The model is stored inside the
 * encrypted vault (key [STORE_KEY]) and travels in backups; it holds word counts, never whole texts.
 */
class TextModel private constructor(
    private val words: MutableMap<String, MutableMap<String, Double>>,
    private val docs: MutableMap<String, Double>,
    /** What was learned for each saved record, so a correction can undo it: id → label|text hash. */
    private val learned: MutableMap<String, String>,
) {
    fun labels(): Set<String> = docs.keys

    /** The likeliest label and how sure the model is (0..1), or null with nothing to go on. */
    fun predict(text: String): Pair<String, Double>? {
        val toks = Smart.tokens(text)
        if (toks.isEmpty() || docs.isEmpty()) return null
        val vocab = words.values.flatMap { it.keys }.toSet().size.coerceAtLeast(1)
        val totalDocs = docs.values.sum()
        val scores = docs.keys.associateWith { label ->
            val w = words[label].orEmpty()
            val total = w.values.sum()
            ln(docs[label]!! / totalDocs) + toks.sumOf { t -> ln(((w[t] ?: 0.0) + 0.1) / (total + 0.1 * vocab)) }
        }
        val best = scores.maxByOrNull { it.value } ?: return null
        // Softmax over the log scores gives a usable confidence.
        val max = best.value
        val sum = scores.values.sumOf { kotlin.math.exp(it - max) }
        val known = toks.count { t -> words[best.key]?.containsKey(t) == true }
        if (known == 0) return null
        return best.key to (1.0 / sum)
    }

    /** Learns [text] as [label]. [key] names the record, so a later correction can replace what it taught. */
    fun learn(label: String, text: String, key: String? = null) {
        val toks = Smart.tokens(text)
        if (toks.isEmpty() || label.isBlank()) return
        val sig = label + "|" + toks.hashCode()
        var weight = 1.0
        if (key != null) {
            val before = learned[key]
            if (before == sig) return
            if (before != null) {
                val oldLabel = before.substringBefore('|')
                if (oldLabel != label) { forget(oldLabel, toks); weight = 2.0 } // a correction: learn it harder
            }
            learned[key] = sig
        }
        add(label, toks, weight)
    }

    private fun add(label: String, toks: List<String>, weight: Double) {
        val w = words.getOrPut(label) { mutableMapOf() }
        toks.forEach { t -> w[t] = (w[t] ?: 0.0) + weight }
        docs[label] = (docs[label] ?: 0.0) + weight
    }

    private fun forget(label: String, toks: List<String>) {
        val w = words[label] ?: return
        toks.forEach { t -> w[t]?.let { v -> if (v <= 1.0) w.remove(t) else w[t] = v - 1.0 } }
        docs[label] = ((docs[label] ?: 1.0) - 1.0).coerceAtLeast(0.5)
    }

    fun toJson(): String = JSONObject().apply {
        put("v", 1)
        put("words", JSONObject(words.mapValues { JSONObject(it.value as Map<*, *>) }))
        put("docs", JSONObject(docs as Map<*, *>))
        put("learned", JSONObject(learned as Map<*, *>))
    }.toString()

    companion object {
        fun empty() = TextModel(mutableMapOf(), mutableMapOf(), mutableMapOf())

        /** A model seeded with [hints] (label → typical words); [json] adds what it has learned since. */
        fun load(json: String?, hints: Map<String, String>): TextModel {
            val m = empty()
            hints.forEach { (label, words) -> m.add(label, Smart.tokens(words), 1.0) }
            if (json.isNullOrBlank()) return m
            runCatching {
                val o = JSONObject(json)
                o.optJSONObject("words")?.let { ws ->
                    ws.keys().forEach { label ->
                        val inner = ws.getJSONObject(label)
                        val w = m.words.getOrPut(label) { mutableMapOf() }
                        inner.keys().forEach { t -> w[t] = (w[t] ?: 0.0) + inner.getDouble(t) }
                    }
                }
                o.optJSONObject("docs")?.let { d -> d.keys().forEach { l -> m.docs[l] = (m.docs[l] ?: 0.0) + d.getDouble(l) } }
                o.optJSONObject("learned")?.let { d -> d.keys().forEach { k -> m.learned[k] = d.getString(k) } }
            }
            return m
        }

        /** Saves only what was learned, not the hints (they are added again on load). */
        fun learnedOnly(full: TextModel, hints: Map<String, String>): String {
            val copy = load(full.toJson(), emptyMap())
            hints.forEach { (label, words) -> copy.forget(label, Smart.tokens(words)) }
            copy.words.values.forEach { w -> w.entries.removeAll { it.value <= 0.0 } }
            return copy.toJson()
        }
    }
}

/** Text helpers shared by the model, the scanner and search. */
object Smart {
    const val DOC_STORE = "smart_doc_model"
    const val EDU_STORE = "smart_edu_model"
    const val SEARCH_STORE = "smart_search_picks"

    private val stop = setOf("the", "of", "and", "to", "in", "for", "a", "an", "is", "on", "at", "by", "with", "this", "that", "from", "or")

    /** Lower-case words of 2+ letters; numbers are left out so ID numbers never enter the model. */
    fun tokens(text: String): List<String> =
        text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length >= 2 && it !in stop }

    /** What each kind of document typically says on it. */
    val documentHints: Map<String, String> = mapOf(
        "Aadhaar" to "aadhaar unique identification authority india uidai government dob male female enrolment vid mera aadhaar meri pehchaan address",
        "PAN card" to "income tax department permanent account number card govt india father name signature",
        "Passport" to "republic india passport nationality indian place birth issue expiry surname given names type country code",
        "Driving licence" to "driving licence union india transport authority rto validity cov lmv mcwg dl blood group",
        "Voter ID" to "election commission india elector photo identity card epic voter",
        "Ration card" to "ration card food civil supplies public distribution family head",
        "Birth certificate" to "birth certificate registration births deaths date birth place birth registrar child",
        "Marriage certificate" to "marriage certificate registration husband wife solemnized registrar marriages",
        "Vehicle RC" to "registration certificate vehicle owner chassis engine fuel maker class rc transport",
        "Insurance policies" to "policy insurance sum assured premium insured nominee policyholder schedule",
        "Property documents" to "sale deed property registration stamp duty survey plot flat seller buyer",
        "Medical records" to "hospital patient diagnosis prescription doctor report discharge summary",
        "Caste certificate" to "caste certificate tribe category community tahsildar",
        "Income certificate" to "income certificate annual income tahsildar revenue",
    )

    /** What each stage of education typically says on its certificates. */
    val educationHints: Map<String, String> = mapOf(
        "Primary (class 1 to 5)" to "primary school class standard progress report card grade",
        "Middle (class 6 to 8)" to "middle school class vi vii viii standard report card",
        "Secondary (class 9 and 10)" to "secondary school certificate examination ssc class x tenth board marks statement cbse icse",
        "Higher secondary (class 11 and 12)" to "higher secondary certificate examination hsc class xii twelfth board science commerce arts marks",
        "Diploma" to "diploma polytechnic technical education board",
        "Graduation" to "bachelor degree university b tech bsc bcom ba be convocation graduate",
        "Post-graduation" to "master degree university m tech msc mcom ma mba post graduate",
        "Doctorate" to "doctor philosophy phd thesis doctorate",
        "Online course" to "online course coursera udemy completion certificate nptel edx",
        "Sports" to "sports meet tournament athletics championship medal winner football cricket",
        "Arts and culture" to "drawing painting music dance competition cultural elocution",
        "Competition or olympiad" to "olympiad competition rank merit talent search quiz",
        "Award" to "award honour excellence appreciation recognition",
    )

    /** Names from [people] (link → name) that appear in [text]; the longest match wins. */
    fun personIn(text: String, people: Map<String, String>): String? {
        val t = " " + text.lowercase().replace(Regex("[^\\p{L}]+"), " ") + " "
        return people.entries
            .filter { (_, name) -> name.isNotBlank() && name.lowercase().split(' ').filter { it.length >= 3 }.let { parts -> parts.isNotEmpty() && parts.all { " $it " in t } } }
            .maxByOrNull { it.value.length }?.key
    }

    /** Edit distance up to [max], for typo-tolerant search ("adhar" finds "aadhaar"). */
    fun close(a: String, b: String, max: Int): Boolean {
        if (kotlin.math.abs(a.length - b.length) > max) return false
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            var best = cur[0]
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                best = minOf(best, cur[j])
            }
            if (best > max) return false
            prev = cur
        }
        return prev[b.length] <= max
    }

    /** Does [body] contain every query word, allowing small typos in words of 4+ letters? */
    fun fuzzyMatch(query: String, body: String): Boolean {
        val words = body.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.toSet()
        return query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.all { q ->
            words.any { w -> w.startsWith(q) || (q.length >= 4 && close(q, w, if (q.length >= 5) 2 else 1)) }
        }
    }
}
