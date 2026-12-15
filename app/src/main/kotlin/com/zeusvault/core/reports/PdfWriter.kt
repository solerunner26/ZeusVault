package com.zeusvault.core.reports

import android.content.Context
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.ByteArrayOutputStream

/**
 * Every PDF is password protected with AES-256 and made on the phone. The password is asked each
 * time and never stored.
 */
object PdfWriter {
    private const val MARGIN = 48f
    private const val LINE = 15f

    fun write(context: Context, doc: ReportDoc, password: String?): ByteArray {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { pdf ->
            val fonts = loadFonts(context, pdf)
            val w = Writer(pdf, fonts.first, fonts.second)
            val mark = runCatching { BitmapFactory.decodeResource(context.resources, com.zeusvault.R.drawable.zv_mark) }.getOrNull()
            w.title(doc.title, doc.subtitle, mark)
            doc.sections.forEach { s ->
                w.heading(s.heading)
                s.blocks.forEach { b ->
                    w.block(b.title, b.subtitle)
                    b.rows.forEach { r -> w.row(r.label, r.value) }
                    b.images.forEach { w.image(it) }
                    w.gap()
                }
            }
            w.close()
            if (password != null) {
                val perms = AccessPermission().apply { setCanModify(false); setCanExtractContent(false) }
                val policy = StandardProtectionPolicy(password + "#owner" + System.nanoTime(), password, perms)
                policy.encryptionKeyLength = 256
                pdf.protect(policy)
            }
            return ByteArrayOutputStream().use { pdf.save(it); it.toByteArray() }
        }
    }

    private fun loadFonts(context: Context, pdf: PDDocument): Pair<PDFont, PDFont> = try {
        val regular = context.assets.open("fonts/nunito.ttf").use { PDType0Font.load(pdf, it) }
        regular to regular
    } catch (_: Exception) {
        PDType1Font.HELVETICA to PDType1Font.HELVETICA_BOLD
    }

    private class Writer(val pdf: PDDocument, val font: PDFont, val bold: PDFont) {
        var page: PDPage? = null
        var cs: PDPageContentStream? = null
        var y = 0f
        val width = PDRectangle.A4.width - 2 * MARGIN

        fun safe(f: PDFont, s: String): String {
            val sb = StringBuilder()
            for (ch in s) {
                val c = when (ch) { '₹' -> "Rs "; '•' -> "*"; '·' -> "-"; '–', '—' -> "-"; else -> ch.toString() }
                sb.append(if (c.length == 1 && runCatching { f.getStringWidth(c) }.isFailure) "?" else c)
            }
            return sb.toString()
        }

        fun ensure(space: Float) {
            if (cs == null || y - space < MARGIN) {
                cs?.close()
                val p = PDPage(PDRectangle.A4)
                pdf.addPage(p)
                page = p
                cs = PDPageContentStream(pdf, p)
                y = PDRectangle.A4.height - MARGIN
            }
        }

        fun text(f: PDFont, size: Float, x: Float, s: String) {
            val c = cs!!
            c.beginText(); c.setFont(f, size); c.newLineAtOffset(x, y); c.showText(safe(f, s)); c.endText()
        }

        fun wrap(f: PDFont, size: Float, s: String, maxW: Float): List<String> {
            val words = safe(f, s).split(' ')
            val lines = mutableListOf<String>()
            var cur = ""
            for (w in words) {
                val t = if (cur.isEmpty()) w else "$cur $w"
                if (f.getStringWidth(t) / 1000 * size > maxW && cur.isNotEmpty()) { lines += cur; cur = w } else cur = t
            }
            if (cur.isNotEmpty()) lines += cur
            return lines.ifEmpty { listOf("") }
        }

        fun title(t: String, sub: String, mark: android.graphics.Bitmap? = null) {
            ensure(60f)
            mark?.let {
                val img = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(pdf, it)
                cs!!.drawImage(img, PDRectangle.A4.width - MARGIN - 44f, y - 26f, 44f, 44f)
            }
            text(bold, 22f, MARGIN, t); y -= 24f
            text(font, 11f, MARGIN, sub); y -= 28f
        }

        fun heading(h: String) {
            ensure(40f)
            y -= 6f
            text(bold, 16f, MARGIN, h); y -= 22f
        }

        fun block(t: String, sub: String?) {
            ensure(36f)
            text(bold, 12.5f, MARGIN, t); y -= LINE
            sub?.let { text(font, 9.5f, MARGIN, it); y -= LINE }
        }

        fun row(label: String, value: String) {
            val lines = wrap(font, 10.5f, value, width * 0.6f)
            ensure(LINE * lines.size)
            text(font, 10.5f, MARGIN + 8, label)
            lines.forEach { l -> text(font, 10.5f, MARGIN + width * 0.4f, l); y -= LINE }
        }

        fun image(bytes: ByteArray) {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            val img = JPEGFactory.createFromImage(pdf, bmp, 0.8f)
            val w = width * 0.6f
            val h = w * bmp.height / bmp.width
            ensure(h + 10)
            y -= h
            cs!!.drawImage(img, MARGIN + 8, y, w, h)
            y -= 10f
        }

        fun gap() { y -= 8f }

        fun close() { cs?.close() }
    }
}
