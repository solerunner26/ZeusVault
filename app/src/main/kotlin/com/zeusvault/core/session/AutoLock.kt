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
    @Volatile private var suspendedAt = 0L

    /**
     * Set while the app hands off to the system camera, a file picker, Android settings or a payment
     * app, so coming back doesn't land on the lock screen. It covers one trip out of the app: it ends
     * when Zeus Vault is back on screen, and it runs out after [MAX_HANDOFF_MS] whatever happens.
     */
    var suspended: Boolean
        get() = suspendedAt != 0L && SystemClock.elapsedRealtime() - suspendedAt < MAX_HANDOFF_MS
        set(v) { suspendedAt = if (v) SystemClock.elapsedRealtime() else 0L }

    companion object {
        const val MAX_HANDOFF_MS = 10 * 60_000L
        /** Turning the screen off locks, unless a hand-off (taking a photo, say) began this recently. */
        const val SCREEN_OFF_GRACE_MS = 60_000L
    }

    private val idleCheck = object : Runnable {
        override fun run() {
            val active = app.session.value != null
            if (active && !suspended) {
                val limit = timeoutMs()
                if (limit > 0 && SystemClock.elapsedRealtime() - lastTouch >= limit) {
                    app.lock()
                    return
                }
            }
            if (active && backgroundAt == null) handler.postDelayed(this, 5_000)
        }
    }

    private val backgroundLock = Runnable { if (!suspended) app.lock() }

    private fun timeoutMs(): Long = app.settings.cachedOrDefault().autoLockSeconds * 1000L

    fun start() {
        handler.removeCallbacks(idleCheck)
        if (app.session.value != null && backgroundAt == null) handler.postDelayed(idleCheck, 5_000)
    }

    fun touch() {
        lastTouch = SystemClock.elapsedRealtime()
        if (app.session.value != null && backgroundAt == null) {
            handler.removeCallbacks(idleCheck)
            handler.postDelayed(idleCheck, 5_000)
        }
    }

    fun onBackground() {
        backgroundAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(idleCheck)
        if (suspended) return
        val t = timeoutMs()
        if (t <= 0) app.lock() else handler.postDelayed(backgroundLock, t)
    }

    fun onForeground() {
        handler.removeCallbacks(backgroundLock)
        com.zeusvault.core.crypto.SecureClipboard.clearIfExpired(app.context)
        val at = backgroundAt
        val handedOff = suspended
        if (at != null && !handedOff && SystemClock.elapsedRealtime() - at >= timeoutMs()) app.lock()
        backgroundAt = null
        // Back from the other app: the hand-off is over, normal locking resumes.
        if (at != null) suspended = false
        touch()
    }

    fun onScreenOff() {
        val inGrace = suspendedAt != 0L && SystemClock.elapsedRealtime() - suspendedAt < SCREEN_OFF_GRACE_MS
        if (!inGrace) app.lock()
    }
}
