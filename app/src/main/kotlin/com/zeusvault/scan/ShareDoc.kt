package com.zeusvault.scan

import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.zeusvault.ui.screens.ocr
import java.io.ByteArrayOutputStream

/**
 * Sharing a document: both sides joined into one image or one PDF, made on the phone from the
 * decrypted scans, with ID numbers masked first if the person keeps that on.
 */
object ShareDoc {
    private val FOUR = Regex("^\\d{4}$")
    private val EIGHT = Regex("^\\d{8}$")
    private val LONG = Regex("^\\d{12}$|^\\d{16}$")
    private val HYP_LONG = Regex("^\\d{4}-\\d{4}-\\d{4}(?:-\\d{4})?$")

    /**
     * Where the Aadhaar number (12 digits, as 4+4+4, 4-4-4-4, 8+4, or joined) and the Virtual ID (16 digits)
     * are printed: everything but the last 4 digits, the way UIDAI's own masked Aadhaar shows it.
     * Works on OCR word boxes: [lines] are (text, box) in reading order, line by line.
     */
    fun idBoxes(lines: List<List<Pair<String, Rect>>>): List<RectF> {
        val out = mutableListOf<RectF>()
        lines.forEach { els ->
            var i = 0
            while (i < els.size) {
                val t = els[i].first
                val digits = t.filter { it.isDigit() }
                when {
                    FOUR.matches(t) -> {
                        var j = i
                        while (j < els.size && FOUR.matches(els[j].first)) j++
                        if (j - i == 3 || j - i == 4) (i until j - 1).forEach { k -> out += RectF(els[k].second) }
                        i = j
                    }
                    EIGHT.matches(t) && i + 1 < els.size && FOUR.matches(els[i + 1].first) -> {
                        out += RectF(els[i].second)
                        i += 2
                    }
                    LONG.matches(t) || HYP_LONG.matches(t) -> {
                        val r = els[i].second
                        val keep = r.width() * 4f / digits.length
                        out += RectF(r.left.toFloat(), r.top.toFloat(), r.right - keep, r.bottom.toFloat())
                        i++
                    }
                    else -> i++
                }
            }
        }
        return out
    }

    /** Covers ID numbers on a copy of [b]; returns the copy and how many numbers were covered. */
    suspend fun mask(b: Bitmap): Pair<Bitmap, Int> {
        val t = ocr(b) ?: return b to 0
        val lines = t.textBlocks.flatMap { it.lines }.map { l -> l.elements.mapNotNull { e -> e.boundingBox?.let { e.text to it } } }
        val boxes = idBoxes(lines)
        if (boxes.isEmpty()) return b to 0
        val copy = b.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(copy)
        val fill = Paint().apply { color = Color.BLACK }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
        boxes.forEach { r ->
            val pad = r.height() * 0.15f
            val box = RectF(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad)
            c.drawRoundRect(box, pad, pad, fill)
            text.textSize = r.height() * 0.8f
            c.drawText("XXXX", box.centerX(), box.centerY() + text.textSize * 0.35f, text)
        }
        return copy to boxes.size
    }

    /** All pages stacked into one image, same width, with a small white gap. */
    fun combine(pages: List<Bitmap>, width: Int = 1400): Bitmap {
        val valid = pages.filter { it.width > 0 && it.height > 0 }
        if (valid.isEmpty()) return createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val scaled = valid.map { p -> p.scale(width, (p.height * width.toFloat() / p.width).toInt().coerceAtLeast(1), true) }
        val gap = 40
        val out = createBitmap(width + gap * 2, scaled.sumOf { it.height } + gap * (scaled.size + 1), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        var y = gap.toFloat()
        try {
            scaled.forEach { c.drawBitmap(it, gap.toFloat(), y, null); y += it.height + gap }
        } finally {
            scaled.forEachIndexed { idx, s -> if (s !== valid[idx]) s.recycle() }
        }
        return out
    }

    fun jpeg(b: Bitmap): ByteArray = ByteArrayOutputStream().use { o -> b.compress(Bitmap.CompressFormat.JPEG, 90, o); o.toByteArray() }

    /** An A4 PDF: two sides of a card or ID share one page (front above back); other pages get a page each. */
    fun pdf(pages: List<Bitmap>, sidesOnOnePage: Boolean): ByteArray {
        val doc = PdfDocument()
        val w = 595; val h = 842; val margin = 36f
        val groups = if (sidesOnOnePage) listOf(pages) else pages.map { listOf(it) }
        groups.forEachIndexed { n, group ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, n + 1).create())
            val c = page.canvas
            val slotH = (h - margin * (group.size + 1)) / group.size
            group.forEachIndexed { i, b ->
                val scale = minOf((w - margin * 2) / b.width, slotH / b.height)
                val dw = b.width * scale; val dh = b.height * scale
                val left = (w - dw) / 2; val top = margin + i * (slotH + margin) + (slotH - dh) / 2
                c.drawBitmap(b, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            doc.finishPage(page)
        }
        return ByteArrayOutputStream().use { o -> doc.writeTo(o); doc.close(); o.toByteArray() }
    }
}
