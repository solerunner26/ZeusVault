package com.zeusvault.core.smart

import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.schema.Education
import com.zeusvault.core.session.Session
import com.zeusvault.scan.OcrFields

/**
 * The app filing scans by itself, on the phone: what kind of document it is, whose it is, its
 * number, expiry and year. Guesses only fill empty fields; the person can change anything, and a
 * change teaches the model ([learnFrom]).
 */
object SmartFiling {
    private suspend fun docModel(s: Session) = TextModel.load(s.prefs.get(Smart.DOC_STORE), Smart.documentHints)
    private suspend fun eduModel(s: Session) = TextModel.load(s.prefs.get(Smart.EDU_STORE), Smart.educationHints)

    /** The document's own number from the scan, by kind (full number; the field is private and masked). */
    fun numberFor(kind: String?, text: String): String? {
        val found = OcrFields.extract(text)
        val key = when (kind) { "Aadhaar" -> "aadhaar"; "PAN card" -> "pan"; "Driving licence" -> "dl"; "Passport" -> "passport"; else -> null }
        return (key?.let { k -> found.firstOrNull { it.fieldKey == k } } ?: found.firstOrNull { it.fieldKey in setOf("aadhaar", "pan", "dl", "passport") })?.value
    }

    /** A title for a certificate: its first line naming a certificate or marksheet, else the stage. */
    fun certificateTitle(text: String, level: String?): String {
        val line = text.lines().map { it.trim() }.firstOrNull { l ->
            l.length in 6..70 && Regex("(?i)certificate|marksheet|mark sheet|statement of marks|diploma|degree|award|merit").containsMatchIn(l)
        }
        return line?.lowercase()?.replaceFirstChar { it.uppercase() } ?: level ?: "Certificate"
    }

    /** Fields guessed from a scan of a new document ("newdoc") or certificate ("newcert"). */
    suspend fun guess(s: Session, kind: String, text: String, records: List<VaultRecord>, picked: DocCatalog.Entry? = null): Pair<String, Map<String, String>> {
        val people = s.records.peopleOf(records)
        val me = records.firstOrNull { it.type.id == "my_profile" }?.let { People.link(it.id) }
        val person = Smart.personIn(text, people) ?: s.prefs.get("active_profile")?.takeIf { it in people } ?: me
        return if (kind == "newcert") {
            // The person's pick wins; then the course named on the certificate; then the model.
            val course = DocCatalog.courseIn(text)
            val level = picked?.kind?.takeIf { it != "Other" } ?: course?.second ?: eduModel(s).predict(text)?.takeIf { it.second >= 0.4 }?.first
            "certificate" to buildMap {
                put("title", DocCatalog.titleFor(text, picked))
                level?.let { put("level", it) }
                Education.yearIn(text)?.let { put("year", it.toString()) }
                person?.let { put("person", it) }
            }
        } else {
            val doc = picked?.kind?.takeIf { it != "Other" } ?: docModel(s).predict(text)?.takeIf { it.second >= 0.5 }?.first ?: "Other"
            val found = OcrFields.extract(text)
            "document_location" to buildMap {
                put("document", doc)
                person?.let { put("person", it) }
                numberFor(doc, text)?.let { put("doc_no", it) }
                found.firstOrNull { it.fieldKey == "expiry" }?.value?.let { put("expiry", it) }
            }
        }
    }

    /** A scan saved without a record yet: make the record from what was read, and return its id. */
    suspend fun fileNew(s: Session, kind: String, text: String, picked: DocCatalog.Entry? = null): Long {
        val (type, fields) = guess(s, kind, text, s.records.allOnce(), picked)
        return s.records.save(RecordDraft(typeId = type, fields = fields))
    }

    /** A scan added to an existing document or certificate: fill fields that are still empty. */
    suspend fun fillEmpty(s: Session, recordId: Long, text: String) {
        val r = s.records.get(recordId) ?: return
        when (r.type.id) {
            "document_location" -> {
                if (r["doc_no"].isNullOrBlank()) numberFor(r["document"], text)?.let { s.records.setField(recordId, "doc_no", it) }
                if (r["expiry"].isNullOrBlank()) OcrFields.extract(text).firstOrNull { it.fieldKey == "expiry" }?.value?.let { s.records.setField(recordId, "expiry", it) }
            }
            "certificate" -> {
                if (r["year"].isNullOrBlank()) Education.yearIn(text)?.let { s.records.setField(recordId, "year", it.toString()) }
                if (r["level"].isNullOrBlank()) eduModel(s).predict(text)?.takeIf { it.second >= 0.4 }?.first?.let { s.records.setField(recordId, "level", it) }
            }
        }
        s.records.reindex(recordId)
    }

    /**
     * After a document or certificate is saved: learn its scans' words under the label the person
     * kept. If it was a guess they changed, the model unlearns the guess and learns the fix.
     */
    suspend fun learnFrom(s: Session, recordId: Long) {
        val r = s.records.get(recordId) ?: return
        val text = s.db.attachments().forRecordOnce(recordId).mapNotNull { it.ocrText }.joinToString(" ")
        if (text.isBlank()) return
        when (r.type.id) {
            "document_location" -> r["document"]?.takeIf { it != "Other" }?.let { label ->
                val m = docModel(s); m.learn(label, text, "r:$recordId")
                s.prefs.put(Smart.DOC_STORE, TextModel.learnedOnly(m, Smart.documentHints))
            }
            "certificate" -> r["level"]?.let { label ->
                val m = eduModel(s); m.learn(label, text, "r:$recordId")
                s.prefs.put(Smart.EDU_STORE, TextModel.learnedOnly(m, Smart.educationHints))
            }
        }
    }
}
