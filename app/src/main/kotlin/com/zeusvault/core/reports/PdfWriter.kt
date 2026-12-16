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
 *
 * Layout: a violet title band, tinted section bands, records with an accent bar and striped rows,
 * a footer on every page (confidential, masked or not, who made it, page n of N) and, when the
 * person asks for it, a stamp with their name and mobile at the end.
 */
object PdfWriter {
    private const val MARGIN = 44f
    private const val LINE = 15f
    private val VIOLET = floatArrayOf(0x6F / 255f, 0x5C / 255f, 0xE8 / 255f)
    private val INK = floatArrayOf(0x4A / 255f, 0x3B / 255f, 0xB5 / 255f)
    private val TEXT = floatArrayOf(0x2B / 255f, 0x25 / 255f, 0x50 / 255f)
    private val MUTED = floatArrayOf(0x6A / 255f, 0x63 / 255f, 0x8F / 255f)
    private val TINT = floatArrayOf(0xE9 / 255f, 0xE3 / 255f, 0xFF / 255f)
    private val STRIPE = floatArrayOf(0xF7 / 255f, 0xF5 / 255f, 0xFF / 255f)
    private val LINE_C = floatArrayOf(0xD3 / 255f, 0xC8 / 255f, 0xFF / 255f)
    private val PEACH = floatArrayOf(0xFF / 255f, 0x86 / 255f, 0x56 / 255f)
    private val WHITE = floatArrayOf(1f, 1f, 1f)

    fun write(context: Context, doc: ReportDoc, password: String?, masked: Boolean = true): ByteArray {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { pdf ->
            val fonts = loadFonts(context, pdf)
            val w = Writer(pdf, fonts.first, fonts.second, doc.title)
            val mark = runCatching { BitmapFactory.decodeResource(context.resources, com.zeusvault.R.drawable.zv_mark) }.getOrNull()
            w.title(doc.title, doc.subtitle, doc.stamp, mark)
            doc.sections.forEach { s ->
                w.heading(s.heading)
                s.blocks.forEach { b ->
                    w.block(b.title, b.subtitle)
                    b.rows.forEachIndexed { i, r -> w.row(r.label, r.value, i % 2 == 0) }
                    b.images.forEach { w.image(it) }
                    w.gap()
                }
            }
            doc.stamp?.let { w.stamp(it) }
            w.close()
            w.footers(masked, doc.stamp)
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

    private class Writer(val pdf: PDDocument, val font: PDFont, val bold: PDFont, val docTitle: String) {
        var page: PDPage? = null
        var cs: PDPageContentStream? = null
        var y = 0f
        val pageW = PDRectangle.A4.width
        val pageH = PDRectangle.A4.height
        val width = pageW - 2 * MARGIN
        val bottom = MARGIN + 26f // room for the footer

        fun safe(f: PDFont, s: String): String {
            val sb = StringBuilder()
            for (ch in s) {
                val c = when (ch) { '₹' -> "Rs "; '•' -> "*"; '·' -> "-"; '–', '—' -> "-"; '…' -> "..."; else -> ch.toString() }
                sb.append(if (c.length == 1 && runCatching { f.getStringWidth(c) }.isFailure) "?" else c)
            }
            return sb.toString()
        }

        fun widthOf(f: PDFont, size: Float, s: String) = runCatching { f.getStringWidth(safe(f, s)) / 1000 * size }.getOrDefault(0f)

        fun fill(c: FloatArray) = cs!!.setNonStrokingColor(c[0], c[1], c[2])
        fun stroke(c: FloatArray) = cs!!.setStrokingColor(c[0], c[1], c[2])

        fun rect(x: Float, y0: Float, w: Float, h: Float, c: FloatArray) { fill(c); cs!!.addRect(x, y0, w, h); cs!!.fill() }

        fun roundRect(x: Float, y0: Float, w: Float, h: Float, r: Float) {
            val k = 0.5523f * r
            val c = cs!!
            c.moveTo(x + r, y0); c.lineTo(x + w - r, y0)
            c.curveTo(x + w - r + k, y0, x + w, y0 + r - k, x + w, y0 + r); c.lineTo(x + w, y0 + h - r)
            c.curveTo(x + w, y0 + h - r + k, x + w - r + k, y0 + h, x + w - r, y0 + h); c.lineTo(x + r, y0 + h)
            c.curveTo(x + r - k, y0 + h, x, y0 + h - r + k, x, y0 + h - r); c.lineTo(x, y0 + r)
            c.curveTo(x, y0 + r - k, x + r - k, y0, x + r, y0); c.closePath()
        }

        fun ensure(space: Float) {
            if (cs == null || y - space < bottom) {
                cs?.close()
                val p = PDPage(PDRectangle.A4)
                pdf.addPage(p)
                page = p
                cs = PDPageContentStream(pdf, p)
                y = pageH - MARGIN
                if (pdf.numberOfPages > 1) {
                    // A slim running header on later pages.
                    text(font, 9f, MARGIN, docTitle, MUTED)
                    rect(MARGIN, y - 6f, width, 0.8f, LINE_C)
                    y -= 24f
                }
            }
        }

        fun text(f: PDFont, size: Float, x: Float, s: String, color: FloatArray = TEXT) {
            val c = cs!!
            fill(color)
            c.beginText(); c.setFont(f, size); c.newLineAtOffset(x, y); c.showText(safe(f, s)); c.endText()
        }

        fun textAt(f: PDFont, size: Float, x: Float, yy: Float, s: String, color: FloatArray) {
            val c = cs!!
            fill(color)
            c.beginText(); c.setFont(f, size); c.newLineAtOffset(x, yy); c.showText(safe(f, s)); c.endText()
        }

        fun wrap(f: PDFont, size: Float, s: String, maxW: Float): List<String> {
            val lines = mutableListOf<String>()
            safe(f, s).split('\n').forEach { para ->
                var cur = ""
                for (w in para.split(' ')) {
                    val t = if (cur.isEmpty()) w else "$cur $w"
                    if (f.getStringWidth(t) / 1000 * size > maxW && cur.isNotEmpty()) { lines += cur; cur = w } else cur = t
                }
                lines += cur
            }
            return lines.ifEmpty { listOf("") }
        }

        fun title(t: String, sub: String, stamp: Stamp?, mark: android.graphics.Bitmap? = null) {
            ensure(140f)
            // Full-width violet band with a peach edge.
            val bandH = 118f
            rect(0f, pageH - bandH, pageW, bandH, VIOLET)
            rect(0f, pageH - bandH - 4f, pageW, 4f, PEACH)
            mark?.let {
                val img = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(pdf, it)
                fill(WHITE); roundRect(pageW - MARGIN - 56f, pageH - 86f, 56f, 56f, 16f); cs!!.fill()
                cs!!.drawImage(img, pageW - MARGIN - 50f, pageH - 80f, 44f, 44f)
            }
            textAt(bold, 24f, MARGIN, pageH - 58f, t, WHITE)
            textAt(font, 11f, MARGIN, pageH - 78f, sub, WHITE)
            stamp?.let { textAt(font, 10f, MARGIN, pageH - 96f, listOfNotNull("Prepared by ${it.name}", it.phone).joinToString("  |  "), TINT) }
            y = pageH - bandH - 30f
        }

        fun heading(h: String) {
            ensure(48f)
            y -= 4f
            fill(TINT); roundRect(MARGIN, y - 8f, width, 26f, 8f); cs!!.fill()
            rect(MARGIN, y - 8f, 4f, 26f, VIOLET)
            textAt(bold, 13.5f, MARGIN + 14f, y, h.uppercase(), INK)
            y -= 34f
        }

        fun block(t: String, sub: String?) {
            ensure(46f)
            val h = if (sub != null) 30f else 16f
            rect(MARGIN, y - h + 12f, 3f, h, PEACH)
            text(bold, 12.5f, MARGIN + 10f, t); y -= LINE
            sub?.let { text(font, 9f, MARGIN + 10f, it, MUTED); y -= LINE }
            y -= 3f
        }

        fun row(label: String, value: String, striped: Boolean) {
            val lines = wrap(font, 10.5f, value, width * 0.58f)
            val h = LINE * lines.size + 4f
            ensure(h)
            if (striped) rect(MARGIN, y - h + 11f, width, h, STRIPE)
            text(font, 10f, MARGIN + 10f, label, MUTED)
            lines.forEach { l -> text(font, 10.5f, MARGIN + width * 0.40f, l, TEXT); y -= LINE }
            y -= 4f
        }

        fun image(bytes: ByteArray) {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            val img = JPEGFactory.createFromImage(pdf, bmp, 0.8f)
            val w = width * 0.6f
            val h = minOf(w * bmp.height / bmp.width, pageH - MARGIN * 2 - 80f)
            ensure(h + 14)
            y -= h
            cs!!.drawImage(img, MARGIN + 10, y, w * (h / (w * bmp.height / bmp.width)), h)
            stroke(LINE_C); cs!!.setLineWidth(0.8f); cs!!.addRect(MARGIN + 10, y, w * (h / (w * bmp.height / bmp.width)), h); cs!!.stroke()
            y -= 12f
        }

        /** The rubber stamp: name, mobile and date in a tilted double frame. */
        fun stamp(s: Stamp) {
            ensure(130f)
            val w = 190f; val h = 92f
            val cx = MARGIN + width - w / 2 - 6f
            val cy = y - h / 2 - 14f
            val c = cs!!
            c.saveGraphicsState()
            val gs = com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.88f; strokingAlphaConstant = 0.88f }
            c.setGraphicsStateParameters(gs)
            c.transform(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(Math.toRadians(-8.0), cx, cy))
            stroke(INK)
            c.setLineWidth(2.4f); roundRect(-w / 2, -h / 2, w, h, 12f); c.stroke()
            c.setLineWidth(0.9f); roundRect(-w / 2 + 5f, -h / 2 + 5f, w - 10f, h - 10f, 9f); c.stroke()
            fun centred(f: PDFont, size: Float, yy: Float, str: String) = textAt(f, size, -widthOf(f, size, str) / 2, yy, str, INK)
            centred(font, 8f, h / 2 - 20f, "P R E P A R E D   B Y")
            centred(bold, 15f, 4f, s.name.uppercase())
            s.phone?.let { centred(font, 10.5f, -13f, it) }
            centred(font, 8.5f, -h / 2 + 14f, com.zeusvault.core.schema.Fmt.full(s.date).uppercase())
            c.restoreGraphicsState()
            y -= h + 30f
        }

        fun gap() { y -= 10f }

        fun close() { cs?.close(); cs = null }

        /** Footer on every page, added once the page count is known. */
        fun footers(masked: Boolean, stamp: Stamp?) {
            val n = pdf.numberOfPages
            pdf.pages.forEachIndexed { i, p ->
                PDPageContentStream(pdf, p, PDPageContentStream.AppendMode.APPEND, true, true).use { c ->
                    cs = c
                    rect(MARGIN, MARGIN + 12f, width, 0.8f, LINE_C)
                    textAt(font, 8.5f, MARGIN, MARGIN, "Zeus Vault  |  Confidential" + if (masked) "  |  Numbers masked" else "  |  Full numbers shown", MUTED)
                    stamp?.let { st ->
                        val who = listOfNotNull(st.name, st.phone).joinToString("  ")
                        textAt(font, 8.5f, MARGIN + width / 2 - widthOf(font, 8.5f, who) / 2 + 40f, MARGIN, who, INK)
                    }
                    val pg = "Page ${i + 1} of $n"
                    textAt(font, 8.5f, MARGIN + width - widthOf(font, 8.5f, pg), MARGIN, pg, MUTED)
                }
            }
            cs = null
        }
    }
}
