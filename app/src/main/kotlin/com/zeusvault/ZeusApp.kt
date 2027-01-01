package com.zeusvault

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.Notifier
import com.zeusvault.reminders.ReminderScheduler
import com.zeusvault.widgets.Widgets

class ZeusApp : Application() {
    lateinit var container: AppContainer
        private set

    companion object {
        @Volatile var isForeground: Boolean = false
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Load the on-phone text reader in the background now, so scans and search never wait on setup.
        if (android.app.Application.getProcessName() == packageName) com.zeusvault.scan.OcrEngine.warmUp(container.scope)
        Notifier.createChannels(this)
        container.onVaultChanged = { app ->
            ReminderScheduler.schedule(app.context, app.settings.current().reminderMinuteOfDay)
            Widgets.updateAll(app.context)
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isForeground = true
                container.autoLock.onForeground()
            }
            override fun onStop(owner: LifecycleOwner) {
                isForeground = false
                container.autoLock.onBackground()
                Widgets.flushPending(this@ZeusApp)
            }
        })
        container.autoLock.start()
        // Once a day: is a newer Zeus Vault on GitHub? (Switchable off in Me > Updates.)
        runCatching { com.zeusvault.update.UpdateWorker.schedule(this) }
        // Lock at once on screen off; refresh widgets when the phone is unlocked or locked.
        val filter = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT) }
        androidx.core.content.ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) container.autoLock.onScreenOff()
                Widgets.updateAll(context)
            }
        }, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        if (container.isSetUp) ReminderScheduler.schedule(this, container.settings.blocking().reminderMinuteOfDay)
    }

    /** Lets instrumented tests swap in a container with test settings. */
    fun replaceContainer(c: AppContainer) {
        container.lock()
        container = c
    }
}
