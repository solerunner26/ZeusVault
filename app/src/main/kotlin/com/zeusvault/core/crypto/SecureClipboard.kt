package com.zeusvault.core.crypto

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/** Copied values are marked sensitive (Android 13+) and cleared after 30 seconds. */
object SecureClipboard {
    const val CLEAR_AFTER_MS = 30_000L
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    @Volatile private var lastValueHash: Int? = null
    @Volatile private var clearAtWallMs: Long = 0L

    fun copy(context: Context, label: String, value: String, sensitive: Boolean = true) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, value)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                if (Build.VERSION.SDK_INT >= 33) putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                else putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        cm.setPrimaryClip(clip)
        pending?.let(handler::removeCallbacks)
        lastValueHash = value.hashCode()
        clearAtWallMs = System.currentTimeMillis() + CLEAR_AFTER_MS
        val clear = Runnable {
            val current = cm.primaryClip
            val still = current != null && current.itemCount > 0 && current.getItemAt(0).text?.toString() == value
            if (still) cm.clearPrimaryClip()
            lastValueHash = null
            clearAtWallMs = 0L
        }
        pending = clear
        handler.postDelayed(clear, CLEAR_AFTER_MS)
    }

    /** Fallback clear when the app returns to foreground after the 30-second window (e.g. after Doze). */
    fun clearIfExpired(context: Context) {
        val due = clearAtWallMs
        val hash = lastValueHash ?: return
        if (due == 0L || System.currentTimeMillis() < due) return
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val current = cm.primaryClip
        val text = if (current != null && current.itemCount > 0) current.getItemAt(0).text?.toString() else null
        if (text != null && text.hashCode() == hash) cm.clearPrimaryClip()
        pending?.let(handler::removeCallbacks)
        pending = null
        lastValueHash = null
        clearAtWallMs = 0L
    }
}
