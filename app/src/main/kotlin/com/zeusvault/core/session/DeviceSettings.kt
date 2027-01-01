package com.zeusvault.core.session

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zeusvault.core.crypto.AttemptStore
import com.zeusvault.ui.theme.AppearanceSettings
import com.zeusvault.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.time.LocalTime

private val Context.store by preferencesDataStore("device_settings")

/** Device-level settings that hold nothing private: theme, lock timing, widget and notice choices. */
data class Settings(
    val appearance: AppearanceSettings = AppearanceSettings(),
    val autoLockSeconds: Int = 60,
    val wipeAfterFailures: Boolean = false,
    val widgetsShowAmounts: Boolean = false,
    val widgetsWhenLocked: Boolean = true,
    val notifShowAmounts: Boolean = false,
    val reminderMinuteOfDay: Int = 9 * 60,
    val smsEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val lastBackupAt: Long = 0,
    val hintsShown: Set<String> = emptySet(),
    val batteryPromptShown: Boolean = false,
    val notifPromptShown: Boolean = false,
    val storeFullCardNumbers: Boolean = false,
    val includeUpiPins: Boolean = false,
    val pinLength: Int = 4,
    val showcaseSeen: Boolean = false,
    val extraSenders: Set<String> = emptySet(),
    /** Ask GitHub once a day whether a newer Zeus Vault has been released. */
    val updateChecks: Boolean = true,
    /** Download and install a new version by itself while the app isn't on screen. */
    val autoInstallUpdates: Boolean = true,
    /** The first-run permission screen was shown (SMS, notifications, battery). */
    val permissionsAsked: Boolean = false,
)

class DeviceSettings(private val context: Context) {
    private object K {
        val mode = stringPreferencesKey("theme_mode")
        val lightFrom = intPreferencesKey("light_from")
        val darkFrom = intPreferencesKey("dark_from")
        val followSystem = booleanPreferencesKey("follow_system")
        val palette = stringPreferencesKey("palette")
        val haptics = booleanPreferencesKey("haptics")
        val autoLock = intPreferencesKey("auto_lock")
        val wipe = booleanPreferencesKey("wipe_after_15")
        val widgetAmounts = booleanPreferencesKey("widget_amounts")
        val widgetsLocked = booleanPreferencesKey("widgets_when_locked")
        val notifAmounts = booleanPreferencesKey("notif_amounts")
        val remTime = intPreferencesKey("reminder_time")
        val sms = booleanPreferencesKey("sms_enabled")
        val notifListener = booleanPreferencesKey("notif_listener")
        val lastBackup = longPreferencesKey("last_backup")
        val hints = stringSetPreferencesKey("hints")
        val battery = booleanPreferencesKey("battery_prompt")
        val notif = booleanPreferencesKey("notif_prompt")
        val fullCard = booleanPreferencesKey("full_card")
        val upiPins = booleanPreferencesKey("upi_pins")
        val pinLength = intPreferencesKey("pin_length")
        val showcase = booleanPreferencesKey("showcase_seen")
        val senders = stringSetPreferencesKey("extra_senders")
        val lite = booleanPreferencesKey("lite_mode")
        val glass = booleanPreferencesKey("glass_style")
        val style = stringPreferencesKey("surface_style")
        val updates = booleanPreferencesKey("update_checks")
        val autoInstall = booleanPreferencesKey("auto_install_updates")
        val permsAsked = booleanPreferencesKey("permissions_asked")
        val failures = intPreferencesKey("failures")
        val lockedUntil = longPreferencesKey("locked_until")
    }

    private fun minutes(t: LocalTime) = t.hour * 60 + t.minute
    private fun time(m: Int): LocalTime {
        val clamped = m.coerceIn(0, 24 * 60 - 1)
        return LocalTime.of(clamped / 60, clamped % 60)
    }

    private fun read(p: Preferences) = Settings(
        appearance = AppearanceSettings(
            mode = p[K.mode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.AUTOMATIC,
            lightFrom = time(p[K.lightFrom] ?: 390),
            darkFrom = time(p[K.darkFrom] ?: 1110),
            followSystem = p[K.followSystem] ?: false,
            palette = p[K.palette] ?: "violet",
            haptics = p[K.haptics] ?: true,
            lite = p[K.lite] ?: false,
            // 1.3 stored only "glass on or off"; a stored "on" keeps the glass look.
            style = com.zeusvault.ui.theme.SurfaceStyle.of(p[K.style]) ?: if (p[K.glass] == true) com.zeusvault.ui.theme.SurfaceStyle.GLASS else com.zeusvault.ui.theme.SurfaceStyle.CLAY,
        ),
        autoLockSeconds = p[K.autoLock] ?: 60,
        wipeAfterFailures = p[K.wipe] ?: false,
        widgetsShowAmounts = p[K.widgetAmounts] ?: false,
        widgetsWhenLocked = p[K.widgetsLocked] ?: true,
        notifShowAmounts = p[K.notifAmounts] ?: false,
        reminderMinuteOfDay = p[K.remTime] ?: 540,
        smsEnabled = p[K.sms] ?: false,
        notificationListenerEnabled = p[K.notifListener] ?: false,
        lastBackupAt = p[K.lastBackup] ?: 0,
        hintsShown = p[K.hints] ?: emptySet(),
        batteryPromptShown = p[K.battery] ?: false,
        notifPromptShown = p[K.notif] ?: false,
        storeFullCardNumbers = p[K.fullCard] ?: false,
        includeUpiPins = p[K.upiPins] ?: false,
        pinLength = p[K.pinLength] ?: 4,
        showcaseSeen = p[K.showcase] ?: false,
        extraSenders = p[K.senders] ?: emptySet(),
        updateChecks = p[K.updates] ?: true,
        autoInstallUpdates = p[K.autoInstall] ?: true,
        permissionsAsked = p[K.permsAsked] ?: false,
    )

    @Volatile private var cached: Settings? = null

    val flow: Flow<Settings> = context.store.data.map { p -> read(p).also { cached = it } }
    suspend fun current(): Settings = flow.first()
    /** Returns the latest in-memory snapshot when already loaded so UI/main-thread callers avoid blocking. */
    fun cachedOrDefault(): Settings = cached ?: Settings()
    fun blocking(): Settings = cached ?: runBlocking { current() }

    suspend fun update(f: (Settings) -> Settings) {
        context.store.edit { p ->
            val n = f(read(p))
            cached = n
            p[K.mode] = n.appearance.mode.name
            p[K.lightFrom] = minutes(n.appearance.lightFrom)
            p[K.darkFrom] = minutes(n.appearance.darkFrom)
            p[K.followSystem] = n.appearance.followSystem
            p[K.palette] = n.appearance.palette
            p[K.haptics] = n.appearance.haptics
            p[K.autoLock] = n.autoLockSeconds
            p[K.wipe] = n.wipeAfterFailures
            p[K.widgetAmounts] = n.widgetsShowAmounts
            p[K.widgetsLocked] = n.widgetsWhenLocked
            p[K.notifAmounts] = n.notifShowAmounts
            p[K.remTime] = n.reminderMinuteOfDay
            p[K.sms] = n.smsEnabled
            p[K.notifListener] = n.notificationListenerEnabled
            p[K.lastBackup] = n.lastBackupAt
            p[K.hints] = n.hintsShown
            p[K.battery] = n.batteryPromptShown
            p[K.notif] = n.notifPromptShown
            p[K.fullCard] = n.storeFullCardNumbers
            p[K.upiPins] = n.includeUpiPins
            p[K.pinLength] = n.pinLength
            p[K.showcase] = n.showcaseSeen
            p[K.senders] = n.extraSenders
            p[K.lite] = n.appearance.lite
            p[K.glass] = n.appearance.glass
            p[K.style] = n.appearance.style.name
            p[K.updates] = n.updateChecks
            p[K.autoInstall] = n.autoInstallUpdates
            p[K.permsAsked] = n.permissionsAsked
        }
    }

    /** Wrong-PIN counting persisted across restarts; shared by both vaults so guessing is no easier. */
    val attempts = object : AttemptStore {
        override var failures: Int
            get() = runBlocking { context.store.data.first()[K.failures] ?: 0 }
            set(v) { runBlocking { context.store.edit { it[K.failures] = v } } }
        override var lockedUntil: Long
            get() = runBlocking { context.store.data.first()[K.lockedUntil] ?: 0 }
            set(v) { runBlocking { context.store.edit { it[K.lockedUntil] = v } } }
    }

    suspend fun clearAll() {
        cached = Settings()
        context.store.edit { it.clear() }
    }
}
