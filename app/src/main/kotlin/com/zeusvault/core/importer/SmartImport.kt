package com.zeusvault.core.importer

import androidx.core.graphics.createBitmap
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.session.Session
import com.zeusvault.core.domain.VaultRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.ZipInputStream

/** A file that can't be read, with a message the person can act on. */
class ImportProblem(message: String) : Exception(message)

/**
 * Pulls the text out of a shared or picked file, on the phone: screenshots and photos through
 * on-device text recognition, PDFs through their text layer (or recognition of the pages if they
 * are scans), Word .docx by unpacking it. The file is read in memory and never copied anywhere.
 */
object TextExtract {
    const val MAX_BYTES = 30L * 1024 * 1024
    private const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    val MIME_TYPES = arrayOf("image/*", "application/pdf", DOCX, "text/plain")

    data class Source(val name: String, val kind: String)

    fun describe(context: Context, uri: Uri): Source {
        var name = "file"
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) { name = c.getString(0) ?: name; if (!c.isNull(1)) size = c.getLong(1) }
            }
        }
        if (size > MAX_BYTES) throw ImportProblem("This file is over 30 MB. Share a screenshot of the part you need instead.")
        val mime = context.contentResolver.getType(uri) ?: ""
        val lower = name.lowercase()
        val kind = when {
            mime.startsWith("image/") || lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") -> "image"
            mime == "application/pdf" || lower.endsWith(".pdf") -> "pdf"
            mime == DOCX || lower.endsWith(".docx") -> "docx"
            mime == "application/msword" || lower.endsWith(".doc") -> throw ImportProblem("Old Word files (.doc) can't be read. Save it as .docx or PDF and share it again.")
            mime.startsWith("text/") || lower.endsWith(".txt") -> "text"
            else -> throw ImportProblem("Zeus Vault can read screenshots, photos, PDFs and Word (.docx) files.")
        }
        return Source(name, kind)
    }

    suspend fun text(context: Context, uri: Uri, kind: String, onStep: (String) -> Unit = {}): String = withContext(Dispatchers.IO) {
        when (kind) {
            "image" -> { onStep("Reading the text in the image"); imageText(context, uri) }
            "pdf" -> pdfText(context, uri, onStep)
            "docx" -> { onStep("Reading the document"); docxText(context, uri) }
            else -> context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: ""
        }
    }

    private suspend fun imageText(context: Context, uri: Uri): String {
        val bmp = decodeScaled(context, uri, 2400) ?: throw ImportProblem("That image couldn't be opened.")
        return com.zeusvault.ui.screens.ocr(bmp)?.text ?: throw ImportProblem("Text recognition didn't work on this image. Try again.")
    }

    /** Large screenshots are scaled down (text recognition needs ~2000 px, not 8000). */
    private fun decodeScaled(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { inp ->
                when (androidx.exifinterface.media.ExifInterface(inp).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL)) {
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
        if (rotation == 0f) return bmp
        val m = android.graphics.Matrix().apply { postRotate(rotation) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    }

    private suspend fun pdfText(context: Context, uri: Uri, onStep: (String) -> Unit): String {
        onStep("Reading the PDF")
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context.applicationContext)
        val text = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                com.tom_roush.pdfbox.pdmodel.PDDocument.load(input).use { doc ->
                    com.tom_roush.pdfbox.text.PDFTextStripper().apply { endPage = 30 }.getText(doc)
                }
            } ?: ""
        } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            throw ImportProblem("This PDF is locked with a password. Open it, save a copy without the password, and share that.")
        }
        if (text.count { it.isLetterOrDigit() } >= 20) return text
        // A scanned PDF: no text layer, so read the pages as pictures.
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return text
        return pfd.use { fd ->
            PdfRenderer(fd).use { r ->
                val pages = minOf(r.pageCount, 6)
                val out = StringBuilder()
                for (i in 0 until pages) {
                    onStep("Reading page ${i + 1} of $pages")
                    val bmp = r.openPage(i).use { page ->
                        val maxDim = maxOf(page.width, page.height)
                        if (maxDim <= 0) return@use null
                        val scale = 1800f / maxDim
                        val w = (page.width * scale).toInt().coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                            b.eraseColor(Color.WHITE)
                            page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    if (bmp != null) {
                        try {
                            out.append(com.zeusvault.ui.screens.ocr(bmp)?.text ?: "").append('\n')
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
                out.toString()
            }
        }
    }

    /** A .docx is a zip: the words are in word/document.xml, one <w:p> per paragraph. */
    internal fun docxText(context: Context, uri: Uri): String =
        context.contentResolver.openInputStream(uri)?.use { docxText(it) } ?: ""

    private const val MAX_DOCX_XML_BYTES = 16 * 1024 * 1024

    internal fun docxText(input: java.io.InputStream): String {
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == "word/document.xml") {
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_DOCX_XML_BYTES) throw ImportProblem("This Word file is too large to read safely.")
                        out.write(buf, 0, n)
                    }
                    return xmlToText(out.toByteArray().decodeToString())
                }
            }
        }
        throw ImportProblem("This Word file looks damaged.")
    }

    internal fun xmlToText(xml: String): String = xml
        .replace(Regex("</w:p>"), "\n").replace(Regex("<w:(tab|br)\\b[^>]*/>"), " ")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("&#x([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: m.value }
        .replace(Regex("&#([0-9]+);")) { m -> m.groupValues[1].toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }.replace(Regex("\n{3,}"), "\n\n").trim()
}

/** Saves what the person kept from a file, each in its place. */
object ImportSaver {
    data class Outcome(val saved: List<Pair<Long, String>>, val profileFields: List<String>, val skipped: List<String>)

    /** Already in the vault? Matched by card last 4, account number, login name + user, UPI ID, or the same ID number. */
    fun alreadyThere(f: DocumentReader.Found, all: List<VaultRecord>): Boolean = when {
        f.toProfile -> all.firstOrNull { it.type.id == "my_profile" }?.get(f.fields.keys.first())?.let { it.equals(f.fields.values.first(), ignoreCase = true) } == true
        f.typeId == "credit_card" || f.typeId == "debit_card" -> all.any {
            it.type.id == f.typeId && it["last4"] == f.fields["last4"] &&
                (f.fields["bank"].isNullOrBlank() || it["bank"].isNullOrBlank() ||
                    com.zeusvault.core.brand.Brands.match(it["bank"])?.key == com.zeusvault.core.brand.Brands.match(f.fields["bank"])?.key)
        }
        f.typeId == "bank_account" -> all.any { it.type.id == "bank_account" && it["account_no"] == f.fields["account_no"] }
        f.typeId == "login" -> all.any { it.type.id == "login" && it["name"].equals(f.fields["name"], true) && it["username"] == f.fields["username"] }
        f.typeId == "upi_id" -> all.any { it.type.id == "upi_id" && it["upi"].equals(f.fields["upi"], true) }
        f.typeId == "health_insurance" -> f.fields["policy_no"]?.let { no -> all.any { it.type.id == "health_insurance" && it["policy_no"].equals(no, true) } } == true
        else -> false
    }

    suspend fun save(s: Session, chosen: List<DocumentReader.Found>, all: List<VaultRecord>, note: String): Outcome {
        val people = s.records.peopleOf(all)
        val profile = all.firstOrNull { it.type.id == "my_profile" }
        val saved = mutableListOf<Pair<Long, String>>()
        val skipped = mutableListOf<String>()
        val profileAdds = linkedMapOf<String, String>()
        for (f in chosen) {
            if (f.toProfile) {
                val (k, v) = f.fields.entries.first()
                val now = profile?.get(k)
                if (now == null) profileAdds[k] = v else if (!now.equals(v, true)) skipped += "${f.shown.first().first}: My profile already has a different one"
                continue
            }
            // Names on cards, accounts and policies link to the family member with that name, when there is one.
            fun person(v: String) = people.entries.firstOrNull {
                it.value.equals(v, true) || it.value.split(' ').first().equals(v.split(' ').first(), true) && it.value.split(' ').last().equals(v.split(' ').last(), true)
            }?.key ?: v
            val fields = f.fields.mapValues { (k, v) ->
                when (k) {
                    "holder", "nominee" -> person(v)
                    "members" -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",") { person(it) }
                    else -> v
                }
            }
            val id = s.records.save(RecordDraft(typeId = f.typeId, fields = fields, secrets = f.secrets, notes = note))
            saved += id to f.title
        }
        if (profileAdds.isNotEmpty() && profile != null) {
            s.records.save(RecordDraft(
                id = profile.id, typeId = profile.type.id, fields = profile.fields + profileAdds,
                belongsTo = profile.belongsTo, docLocation = profile.docLocation, lastChecked = profile.lastChecked?.toString(),
                nextReview = profile.nextReview?.toString(), notes = profile.notes, tags = profile.tags.joinToString(","), refCode = profile.refCode,
            ))
        } else if (profileAdds.isNotEmpty()) skipped += "ID numbers: set up My profile first"
        return Outcome(saved, profileAdds.keys.toList(), skipped)
    }
}
