package com.zeusvault.core.brand

import androidx.core.graphics.createBitmap
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * The bundled logo pack: res/drawable(-nodpi)/brand_<key> (vector or image), built on a PC by
 * tools/fetch_logos.py. Nothing is downloaded by the app. A brand without a logo returns 0/null and
 * its coloured initials are used instead.
 */
object BrandArt {
    private val ids = ConcurrentHashMap<String, Int>()
    private val bitmaps = ConcurrentHashMap<String, Bitmap>()

    /** Drawable resource id for a brand key, or 0. */
    fun resId(context: Context, key: String?): Int {
        if (key.isNullOrBlank()) return 0
        return ids.getOrPut(key) {
            @Suppress("DiscouragedApi")
            context.resources.getIdentifier("brand_$key", "drawable", context.packageName)
        }
    }

    /** True for a vector mark (drawn in the brand colour, wants white space round it); false for an app icon. */
    fun isVector(context: Context, id: Int): Boolean = runCatching {
        val v = android.util.TypedValue(); context.resources.getValue(id, v, true); v.string?.toString()?.endsWith(".xml") == true
    }.getOrDefault(false)

    /** The logo of whatever [nameOrKey] names ("HDFC Bank", "hdfc", "Netflix"), or 0. */
    fun resFor(context: Context, nameOrKey: String?): Int {
        if (nameOrKey.isNullOrBlank()) return 0
        val key = Brands.match(nameOrKey)?.key ?: nameOrKey.lowercase()
        return resId(context, key)
    }

    /** The logo drawn on white at [px] square, for notifications and widgets; null without a logo. */
    fun bitmap(context: Context, nameOrKey: String?, px: Int = 128): Bitmap? {
        val id = resFor(context, nameOrKey).takeIf { it != 0 } ?: return null
        return bitmaps.getOrPut("$id@$px") {
            val d = ContextCompat.getDrawable(context, id) ?: return null
            createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.drawColor(android.graphics.Color.WHITE)
                val pad = px / 8
                d.setBounds(pad, pad, px - pad, px - pad)
                d.draw(c)
            }
        }
    }

    /** The app's own mark, for notifications about Zeus Vault itself. */
    fun appMark(context: Context, px: Int = 128): Bitmap? = bitmaps.getOrPut("zv@$px") {
        val d = ContextCompat.getDrawable(context, com.zeusvault.R.drawable.zv_mark) ?: return null
        createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, px, px); d.draw(Canvas(b)) }
    }
}
