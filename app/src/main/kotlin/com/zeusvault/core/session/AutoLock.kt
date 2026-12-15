package com.zeusvault.core.session

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Auto-lock: when the app leaves the screen, after the chosen idle time (default 1 minute;
 * immediately, 30 seconds, 1 or 5 minutes). Locks at once when the screen turns off.
 */
class AutoLock(private val app: AppContainer) {
    private val handler = Handler(Looper.getMainLooper())
    private var lastTouch = SystemClock.elapsedRealtime()
    private var backgroundAt: Long? = null
    /** Set while the app hands off to the system camera, file picker or a payment app. */
    @Volatile var suspended = false

    private val idleCheck = object : Runnable {
        override fun run() {
            if (app.session.value != null && !suspended) {
                val limit = timeoutMs()
                if (limit > 0 && SystemClock.elapsedRealtime() - lastTouch >= limit) app.lock()
            }
            handler.postDelayed(this, 5_000)
        }
    }

    private val backgroundLock = Runnable { if (!suspended) app.lock() }

    private fun timeoutMs(): Long = app.settings.blocking().autoLockSeconds * 1000L

    fun start() {
        handler.removeCallbacks(idleCheck)
        handler.postDelayed(idleCheck, 5_000)
    }

    fun touch() { lastTouch = SystemClock.elapsedRealtime() }

    fun onBackground() {
        backgroundAt = SystemClock.elapsedRealtime()
        if (suspended) return
        val t = timeoutMs()
        if (t <= 0) app.lock() else handler.postDelayed(backgroundLock, t)
    }

    fun onForeground() {
        handler.removeCallbacks(backgroundLock)
        val at = backgroundAt
        if (at != null && !suspended && SystemClock.elapsedRealtime() - at >= timeoutMs()) app.lock()
        backgroundAt = null
        touch()
    }

    fun onScreenOff() { if (!suspended) app.lock() }
}
