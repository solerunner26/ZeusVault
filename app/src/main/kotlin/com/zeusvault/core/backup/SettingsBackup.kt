package com.zeusvault.core.backup

import com.zeusvault.core.session.Settings
import com.zeusvault.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime

/**
 * The device settings that travel inside an encrypted backup, so a restored phone looks and behaves
 * like the old one: theme and colours, auto-lock, reminder time, SMS senders, widget and
 * notification choices. Left out on purpose: wrong-PIN counters, "last backup" time, one-time hints
 * and permission prompts (they belong to the phone, not the vault), and PIN length (a new PIN is set
 * during restore).
 */
object SettingsBackup {
    fun toJson(s: Settings): String = JSONObject()
        .put("v", 1)
        .put("themeMode", s.appearance.mode.name)
        .put("lightFrom", s.appearance.lightFrom.toSecondOfDay() / 60)
        .put("darkFrom", s.appearance.darkFrom.toSecondOfDay() / 60)
        .put("followSystem", s.appearance.followSystem)
        .put("palette", s.appearance.palette)
        .put("haptics", s.appearance.haptics)
        .put("lite", s.appearance.lite)
        .put("glass", s.appearance.glass)
        .put("style", s.appearance.style.name)
        .put("autoLockSeconds", s.autoLockSeconds)
        .put("wipeAfterFailures", s.wipeAfterFailures)
        .put("widgetsShowAmounts", s.widgetsShowAmounts)
        .put("widgetsWhenLocked", s.widgetsWhenLocked)
        .put("notifShowAmounts", s.notifShowAmounts)
        .put("reminderMinuteOfDay", s.reminderMinuteOfDay)
        .put("smsEnabled", s.smsEnabled)
        .put("storeFullCardNumbers", s.storeFullCardNumbers)
        .put("includeUpiPins", s.includeUpiPins)
        .put("extraSenders", JSONArray(s.extraSenders.sorted()))
        .put("updateChecks", s.updateChecks)
        .put("autoInstallUpdates", s.autoInstallUpdates)
        .toString()

    /** [current] with the backed-up values laid over it. Unknown or damaged values keep the current one. */
    fun apply(current: Settings, json: String): Settings {
        val j = runCatching { JSONObject(json) }.getOrNull() ?: return current
        fun minutes(key: String, fallback: LocalTime) = j.optInt(key, -1).takeIf { it in 0 until 24 * 60 }?.let { LocalTime.of(it / 60, it % 60) } ?: fallback
        val a = current.appearance
        return current.copy(
            appearance = a.copy(
                mode = runCatching { ThemeMode.valueOf(j.getString("themeMode")) }.getOrDefault(a.mode),
                lightFrom = minutes("lightFrom", a.lightFrom),
                darkFrom = minutes("darkFrom", a.darkFrom),
                followSystem = j.optBoolean("followSystem", a.followSystem),
                palette = j.optString("palette", a.palette).takeIf { id -> com.zeusvault.ui.theme.Palettes.all.any { it.id == id } } ?: a.palette,
                haptics = j.optBoolean("haptics", a.haptics),
                lite = j.optBoolean("lite", a.lite),
                style = com.zeusvault.ui.theme.SurfaceStyle.of(j.optString("style"))
                    ?: if (j.has("glass")) (if (j.optBoolean("glass")) com.zeusvault.ui.theme.SurfaceStyle.GLASS else com.zeusvault.ui.theme.SurfaceStyle.CLAY) else a.style,
            ),
            autoLockSeconds = j.optInt("autoLockSeconds", current.autoLockSeconds).takeIf { it >= 0 } ?: current.autoLockSeconds,
            wipeAfterFailures = j.optBoolean("wipeAfterFailures", current.wipeAfterFailures),
            widgetsShowAmounts = j.optBoolean("widgetsShowAmounts", current.widgetsShowAmounts),
            widgetsWhenLocked = j.optBoolean("widgetsWhenLocked", current.widgetsWhenLocked),
            notifShowAmounts = j.optBoolean("notifShowAmounts", current.notifShowAmounts),
            reminderMinuteOfDay = j.optInt("reminderMinuteOfDay", -1).takeIf { it in 0 until 24 * 60 } ?: current.reminderMinuteOfDay,
            smsEnabled = j.optBoolean("smsEnabled", current.smsEnabled),
            storeFullCardNumbers = j.optBoolean("storeFullCardNumbers", current.storeFullCardNumbers),
            includeUpiPins = j.optBoolean("includeUpiPins", current.includeUpiPins),
            extraSenders = j.optJSONArray("extraSenders")?.let { arr -> (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toSet() } ?: current.extraSenders,
            updateChecks = j.optBoolean("updateChecks", current.updateChecks),
            autoInstallUpdates = j.optBoolean("autoInstallUpdates", current.autoInstallUpdates),
        )
    }
}

/** What a backup holds, in words, from its readable header (nothing secret is in the header). */
object BackupSummary {
    fun describe(h: JSONObject): String {
        val parts = mutableListOf<String>()
        h.optLong("created").takeIf { it > 0 }?.let { ms ->
            val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
            parts += "Made " + com.zeusvault.core.schema.Fmt.full(t.toLocalDate()) + ", " + t.toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
        }
        h.optInt("records", -1).takeIf { it >= 0 }?.let { parts += com.zeusvault.ui.components.plural(it, "record") }
        if (h.has("files")) parts += com.zeusvault.ui.components.plural(h.optInt("files"), "photo or file", "photos and files")
        parts += if (h.optBoolean("settings")) "your settings" else "no settings (made before version 1.2)"
        return parts.joinToString(" · ")
    }
}
