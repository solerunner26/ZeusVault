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
 * Layout: a letterhead with the Zeus Vault logo and name, the report title in large dark type,
 * tinted section bands, records with an accent bar and striped rows set in 11 pt high-contrast text,
 * the logo as a faint watermark in the middle of every page, and a footer with the small logo,
 * "Confidential", whether numbers are masked, and page n of N.
 */
object PdfWriter {
    private const val MARGIN = 48f
    private const val LINE = 16f
    private val VIOLET = floatArrayOf(0x6F / 255f, 0x5C / 255f, 0xE8 / 255f)
    private val INK = floatArrayOf(0x3E / 255f, 0x2F / 255f, 0xA6 / 255f)
    private val TEXT = floatArrayOf(0x16 / 255f, 0x13 / 255f, 0x2E / 255f)
    private val LABEL = floatArrayOf(0x4A / 255f, 0x45 / 255f, 0x66 / 255f)
    private val MUTED = floatArrayOf(0x5E / 255f, 0x59 / 255f, 0x7A / 255f)
    private val TINT = floatArrayOf(0xEE / 255f, 0xEA / 255f, 0xFF / 255f)
    private val STRIPE = floatArrayOf(0xF8 / 255f, 0xF7 / 255f, 0xFC / 255f)
    private val LINE_C = floatArrayOf(0xDD / 255f, 0xD6 / 255f, 0xF5 / 255f)
    private val PEACH = floatArrayOf(0xFF / 255f, 0x86 / 255f, 0x56 / 255f)

    fun write(context: Context, doc: ReportDoc, password: String?, masked: Boolean = true): ByteArray {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { pdf ->
            val fonts = loadFonts(context, pdf)
            val mark = runCatching { BitmapFactory.decodeResource(context.resources, com.zeusvault.R.drawable.zv_mark) }.getOrNull()
            val w = Writer(pdf, fonts.first, fonts.second, doc.title, mark)
            w.title(doc.title, doc.subtitle, masked)
            doc.sections.forEach { s ->
                w.heading(s.heading)
                s.blocks.forEach { b ->
                    w.block(b.title, b.subtitle)
                    b.rows.forEachIndexed { i, r -> w.row(r.label, r.value, i % 2 == 0) }
                    b.images.forEach { w.image(it) }
                    w.gap()
                }
            }
            w.close()
            w.decorate(masked)
            if (password != null) {
                val perms = AccessPermission().apply { setCanModify(false); setCanExtractContent(false) }
                val ownerPw = com.zeusvault.core.crypto.Crypto.randomBytes(16).joinToString("") { "%02x".format(it) }
                val policy = StandardProtectionPolicy(ownerPw, password, perms)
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

    private class Writer(val pdf: PDDocument, val font: PDFont, val bold: PDFont, val docTitle: String, val markBmp: android.graphics.Bitmap?) {
        var page: PDPage? = null
        var cs: PDPageContentStream? = null
        var y = 0f
        val pageW = PDRectangle.A4.width
        val pageH = PDRectangle.A4.height
        val width = pageW - 2 * MARGIN
        val bottom = MARGIN + 34f // room for the footer
        val mark by lazy { markBmp?.let { com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(pdf, it) } }
        /** The watermark: the logo faded into white ahead of time, so no transparency is needed. */
        val faint by lazy {
            markBmp?.let { m ->
                // Blend each pixel 6 % into white by hand (canvas alpha is not drawn the same on every phone).
                val px = IntArray(m.width * m.height).also { m.getPixels(it, 0, m.width, 0, 0, m.width, m.height) }
                for (i in px.indices) {
                    val p = px[i]; val a = (p ushr 24) / 255f * 0.06f
                    fun ch(sh: Int) = (255 - (255 - ((p shr sh) and 0xFF)) * a).toInt().coerceIn(0, 255)
                    px[i] = (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
                }
                val b = android.graphics.Bitmap.createBitmap(px, m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    JPEGFactory.createFromImage(pdf, b, 0.9f)
                } finally {
                    b.recycle()
                }
            }
        }
        /** The font file has one weight, so headings are drawn with a thin outline to make them bold. */
        val fakeBold = font === bold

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
                    // Running header on later pages: small logo, report title.
                    mark?.let { cs!!.drawImage(it, MARGIN, y - 6f, 18f, 18f) }
                    textAt(bold, 10f, MARGIN + 26f, y, docTitle, INK, true)
                    rect(MARGIN, y - 12f, width, 0.8f, LINE_C)
                    y -= 34f
                }
            }
        }

        fun textAt(f: PDFont, size: Float, x: Float, yy: Float, s: String, color: FloatArray, heavy: Boolean = false) {
            val c = cs!!
            fill(color)
            c.beginText()
            if (fakeBold) {
                // A thin outline on every letter gives the light font a solid, readable weight; more for headings.
                stroke(color); c.setLineWidth(size * (if (heavy) 0.07f else 0.018f))
                c.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.FILL_STROKE)
            }
            c.setFont(f, size); c.newLineAtOffset(x, yy); c.showText(safe(f, s)); c.endText()
        }

        fun text(f: PDFont, size: Float, x: Float, s: String, color: FloatArray = TEXT, heavy: Boolean = false) = textAt(f, size, x, y, s, color, heavy)

        fun wrap(f: PDFont, size: Float, s: String, maxW: Float): List<String> {
            fun fits(t: String) = (runCatching { f.getStringWidth(t) }.getOrDefault(0f) / 1000 * size) <= maxW
            val lines = mutableListOf<String>()
            safe(f, s).split('\n').forEach { para ->
                var cur = ""
                for (w in para.split(' ')) {
                    val t = if (cur.isEmpty()) w else "$cur $w"
                    if (!fits(t) && cur.isNotEmpty()) { lines += cur; cur = "" }
                    if (!fits(w)) {
                        var piece = ""
                        for (ch in w) {
                            if (piece.isNotEmpty() && !fits(piece + ch)) { lines += piece; piece = ch.toString() }
                            else piece += ch
                        }
                        cur = piece
                    } else {
                        cur = if (cur.isEmpty()) w else "$cur $w"
                    }
                }
                lines += cur
            }
            return lines.ifEmpty { listOf("") }
        }

        /** Letterhead: the logo with the app's name, then the title in large dark type and a short rule. */
        fun title(t: String, sub: String, masked: Boolean) {
            ensure(200f)
            val top = pageH - MARGIN
            mark?.let { cs!!.drawImage(it, MARGIN, top - 54f, 54f, 54f) }
            val x = MARGIN + (if (mark != null) 66f else 0f)
            textAt(bold, 18f, x, top - 22f, "Zeus Vault", INK, true)
            textAt(font, 10f, x, top - 40f, "Family records, private and encrypted", MUTED)
            val made = "Made on " + com.zeusvault.core.schema.Fmt.full(java.time.LocalDate.now())
            textAt(font, 10f, MARGIN + width - widthOf(font, 10f, made), top - 22f, made, MUTED)
            val conf = if (masked) "Confidential  -  numbers masked" else "Confidential  -  full numbers"
            fill(TINT); roundRect(MARGIN + width - widthOf(font, 9.5f, conf) - 20f, top - 47f, widthOf(font, 9.5f, conf) + 20f, 18f, 9f); cs!!.fill()
            textAt(font, 9.5f, MARGIN + width - widthOf(font, 9.5f, conf) - 10f, top - 41.5f, conf, INK)
            rect(MARGIN, top - 70f, width, 1.2f, VIOLET)
            rect(MARGIN, top - 70f, 64f, 3f, PEACH)
            y = top - 106f
            wrap(bold, 26f, t, width).forEach { l -> text(bold, 26f, MARGIN, l, TEXT, true); y -= 32f }
            y += 8f
            wrap(font, 12f, sub, width).forEach { l -> text(font, 12f, MARGIN, l, LABEL); y -= 17f }
            y -= 18f
        }

        fun heading(h: String) {
            ensure(60f)
            y -= 6f
            fill(TINT); roundRect(MARGIN, y - 9f, width, 28f, 8f); cs!!.fill()
            rect(MARGIN, y - 9f, 4f, 28f, VIOLET)
            text(bold, 14f, MARGIN + 14f, h, INK, true)
            y -= 36f
        }

        fun block(t: String, sub: String?) {
            ensure(56f)
            val h = if (sub != null) 34f else 18f
            rect(MARGIN, y - h + 13f, 3f, h, PEACH)
            text(bold, 13f, MARGIN + 11f, t, TEXT, true); y -= LINE + 1f
            sub?.let { text(font, 10f, MARGIN + 11f, it, MUTED); y -= LINE }
            y -= 3f
        }

        fun row(label: String, value: String, striped: Boolean) {
            val labelLines = wrap(font, 10f, label, width * 0.34f)
            val lines = wrap(font, 11f, value, width * 0.58f)
            val n = maxOf(lines.size, labelLines.size)
            val h = LINE * n + 6f
            ensure(h)
            if (striped) rect(MARGIN, y - h + 12f, width, h, STRIPE)
            val y0 = y
            labelLines.forEachIndexed { i, l -> textAt(font, 10f, MARGIN + 11f, y0 - i * LINE, l, LABEL) }
            lines.forEachIndexed { i, l -> textAt(font, 11f, MARGIN + width * 0.38f, y0 - i * LINE, l, TEXT) }
            y -= LINE * n + 6f
        }

        fun image(bytes: ByteArray) {
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            try {
                if (bmp.width <= 0 || bmp.height <= 0) return
                val img = JPEGFactory.createFromImage(pdf, bmp, 0.85f)
                val maxW = width * 0.7f
                val h = minOf(maxW * bmp.height / bmp.width, pageH - MARGIN * 2 - 100f)
                val w = h * bmp.width / bmp.height
                ensure(h + 16)
                y -= h
                cs!!.drawImage(img, MARGIN + 11, y, w, h)
                stroke(LINE_C); cs!!.setLineWidth(0.8f); cs!!.addRect(MARGIN + 11, y, w, h); cs!!.stroke()
                y -= 14f
            } finally {
                bmp.recycle()
            }
        }

        fun gap() { y -= 12f }

        fun close() { cs?.close(); cs = null }

        /** Once the page count is known: a faint logo watermark behind each page, and the footer. */
        fun decorate(masked: Boolean) {
            val n = pdf.numberOfPages
            pdf.pages.forEachIndexed { i, p ->
                // Watermark goes underneath the page's content.
                PDPageContentStream(pdf, p, PDPageContentStream.AppendMode.PREPEND, true, true).use { c ->
                    cs = c
                    faint?.let { m ->
                        val s = 300f
                        c.drawImage(m, (pageW - s) / 2, (pageH - s) / 2 - 20f, s, s)
                    }
                }
                PDPageContentStream(pdf, p, PDPageContentStream.AppendMode.APPEND, true, true).use { c ->
                    cs = c
                    rect(MARGIN, MARGIN + 16f, width, 0.8f, LINE_C)
                    mark?.let { c.drawImage(it, MARGIN, MARGIN - 4f, 14f, 14f) }
                    textAt(font, 9f, MARGIN + 20f, MARGIN, "Zeus Vault  |  Confidential" + if (masked) "  |  Numbers masked" else "  |  Full numbers shown", MUTED)
                    val pg = "Page ${i + 1} of $n"
                    textAt(font, 9f, MARGIN + width - widthOf(font, 9f, pg), MARGIN, pg, MUTED)
                }
            }
            cs = null
        }
    }
}
