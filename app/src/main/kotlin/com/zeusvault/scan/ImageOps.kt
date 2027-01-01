package com.zeusvault.scan

import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.sqrt

/** A found page outline in 0..1 coordinates: top-left, top-right, bottom-right, bottom-left. */
data class Quad(val tl: PointF, val tr: PointF, val br: PointF, val bl: PointF) {
    fun points() = listOf(tl, tr, br, bl)
    companion object {
        fun of(r: RectF) = Quad(PointF(r.left, r.top), PointF(r.right, r.top), PointF(r.right, r.bottom), PointF(r.left, r.bottom))
        val FULL = of(RectF(0.04f, 0.04f, 0.96f, 0.96f))
    }
}

/**
 * Live edge detection on the camera's luminance plane: gradient magnitude on a downscaled frame,
 * then the band of rows and columns where edges concentrate. Cheap enough for every frame.
 */
object EdgeDetector {
    fun detect(y: ByteArray, width: Int, height: Int, rowStride: Int = width): RectF? {
        val step = maxOf(1, width / 120)
        val w = width / step
        val h = height / step
        if (w < 8 || h < 8 || rowStride <= 0) return null
        val maxIdx = ((h - 1) * step) * rowStride + (w - 1) * step
        if (maxIdx >= y.size) return null
        val lum = IntArray(w * h)
        for (j in 0 until h) for (i in 0 until w) lum[j * w + i] = y[(j * step) * rowStride + i * step].toInt() and 0xFF
        val mag = IntArray(w * h)
        var sum = 0L
        var sumSq = 0L
        for (j in 1 until h - 1) for (i in 1 until w - 1) {
            val gx = lum[j * w + i + 1] - lum[j * w + i - 1]
            val gy = lum[(j + 1) * w + i] - lum[(j - 1) * w + i]
            val m = kotlin.math.abs(gx) + kotlin.math.abs(gy)
            mag[j * w + i] = m
            sum += m; sumSq += m.toLong() * m
        }
        val n = (w - 2) * (h - 2)
        val mean = sum.toDouble() / n
        val std = sqrt((sumSq.toDouble() / n - mean * mean).coerceAtLeast(0.0))
        val thr = (mean + 2 * std).coerceAtLeast(24.0)
        val cols = IntArray(w)
        val rows = IntArray(h)
        for (j in 1 until h - 1) for (i in 1 until w - 1) if (mag[j * w + i] > thr) { cols[i]++; rows[j]++ }
        val colMax = cols.maxOrNull() ?: 0
        val rowMax = rows.maxOrNull() ?: 0
        if (colMax < h / 8 || rowMax < w / 8) return null
        val left = cols.indexOfFirst { it > colMax * 0.35 }
        val right = cols.indexOfLast { it > colMax * 0.35 }
        val top = rows.indexOfFirst { it > rowMax * 0.35 }
        val bottom = rows.indexOfLast { it > rowMax * 0.35 }
        if (left < 0 || top < 0 || right - left < w / 5 || bottom - top < h / 5) return null
        return RectF(left / w.toFloat(), top / h.toFloat(), (right + 1) / w.toFloat(), (bottom + 1) / h.toFloat())
    }

    /** Steady when consecutive outlines move less than 2% of the frame. */
    fun similar(a: RectF?, b: RectF?): Boolean = a != null && b != null &&
        listOf(a.left - b.left, a.top - b.top, a.right - b.right, a.bottom - b.bottom).all { kotlin.math.abs(it) < 0.02f }
}

enum class ScanFilter(val label: String) { COLOUR("Colour"), GREY("Grey"), CONTRAST("High contrast") }

object ImageOps {
    fun rotate(b: Bitmap, degrees: Int): Bitmap = if (degrees == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

    /** Crop and perspective fix: maps the quad to a flat rectangle. */
    fun warp(src: Bitmap, q: Quad): Bitmap {
        val pts = q.points().map { PointF(it.x * src.width, it.y * src.height) }
        val outW = ((hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y) + hypot(pts[2].x - pts[3].x, pts[2].y - pts[3].y)) / 2).toInt().coerceIn(16, 4096)
        val outH = ((hypot(pts[3].x - pts[0].x, pts[3].y - pts[0].y) + hypot(pts[2].x - pts[1].x, pts[2].y - pts[1].y)) / 2).toInt().coerceIn(16, 4096)
        val m = Matrix()
        val s = floatArrayOf(pts[0].x, pts[0].y, pts[1].x, pts[1].y, pts[2].x, pts[2].y, pts[3].x, pts[3].y)
        val d = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        if (!m.setPolyToPoly(s, 0, d, 0, 4)) return src
        val out = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun filter(src: Bitmap, f: ScanFilter): Bitmap {
        if (f == ScanFilter.COLOUR) return src
        val cm = ColorMatrix().apply { setSaturation(0f) }
        if (f == ScanFilter.CONTRAST) {
            val k = 1.7f; val t = (-0.5f * k + 0.5f) * 255f
            cm.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, t, 0f, k, 0f, 0f, t, 0f, 0f, k, 0f, t, 0f, 0f, 0f, 1f, 0f)))
        }
        val out = createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
        return out
    }

    /** The CVV area is covered before saving; the app never keeps a CVV. */
    fun cover(src: Bitmap, boxes: List<RectF>): Bitmap {
        if (boxes.isEmpty()) return src
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val p = Paint().apply { color = android.graphics.Color.BLACK }
        boxes.forEach { r -> c.drawRect(r.left * out.width, r.top * out.height, r.right * out.width, r.bottom * out.height, p) }
        return out
    }

    fun jpeg(b: Bitmap, quality: Int = 88, maxSide: Int = 2200): ByteArray {
        val longest = maxOf(b.width, b.height)
        val scale = if (longest <= 0 || maxSide <= 0) 1f else minOf(1f, maxSide / longest.toFloat())
        val s = if (scale < 1f) b.scale(maxOf(1, (b.width * scale).toInt()), maxOf(1, (b.height * scale).toInt()), true) else b
        return try {
            ByteArrayOutputStream().use { s.compress(Bitmap.CompressFormat.JPEG, quality, it); it.toByteArray() }
        } finally {
            if (s !== b) s.recycle()
        }
    }
}

/** Fields read from a scan, on the phone; the user confirms before anything is saved. */
object OcrFields {
    data class Found(val label: String, val value: String, val fieldKey: String?, val display: String = value)

    private val DATE = Regex("\\b(\\d{2})[-/.](\\d{2})[-/.](\\d{4})\\b")

    fun dates(text: String) = DATE.findAll(text).mapNotNull { m ->
        runCatching { java.time.LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
    }.toList()

    fun extract(text: String): List<Found> {
        val t = text.replace('\n', ' ')
        val out = mutableListOf<Found>()
        // OCR often reads the RTO digits as letters (GJO1, MH l2); fix only those two positions.
        Regex("\\b([A-Z]{2}[0-9OIl]{2})[ -]?([0-9]{4})([0-9]{7})\\b").find(t)?.let {
            val rto = it.groupValues[1].take(2) + it.groupValues[1].drop(2).replace('O', '0').replace('I', '1').replace('l', '1')
            val v = rto + it.groupValues[2] + it.groupValues[3]
            out += Found("Licence number", v, "dl", "$rto •••• ${v.takeLast(4)}")
        }
        Regex("\\b[A-Z]{5}[0-9]{4}[A-Z]\\b").find(t)?.let { out += Found("PAN", it.value, "pan", "•••• ${it.value.takeLast(3)}") }
        Regex("\\b([2-9][0-9]{3})\\s?([0-9]{4})\\s?([0-9]{4})\\b").find(t)?.let {
            val v = it.groupValues.drop(1).joinToString("")
            if (com.zeusvault.core.schema.Validators.verhoeffValid(v)) out += Found("Aadhaar", v, "aadhaar", "XXXX XXXX ${v.takeLast(4)}")
        }
        Regex("\\b[A-Z][0-9]{7}\\b").find(t)?.let { out += Found("Passport number", it.value, "passport") }
        val ds = dates(t).sorted()
        val now = java.time.LocalDate.now()
        ds.firstOrNull { it.isBefore(now.minusYears(10)) }?.let { out += Found("Date of birth", it.toString(), "dob", com.zeusvault.core.schema.Fmt.full(it)) }
        ds.lastOrNull { it.isAfter(now) }?.let { out += Found("Valid till", it.toString(), "expiry", com.zeusvault.core.schema.Fmt.full(it)) }
        return out
    }

    /** OCR text kept for search, without card numbers or CVVs. */
    fun searchable(text: String): String = text
        .replace(Regex("\\b(?:\\d[ -]?){12,19}\\b"), " ")
        .replace(Regex("\\b\\d{3,4}\\b"), " ")
        .replace(Regex("\\s+"), " ").trim()
}
