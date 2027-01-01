package com.zeusvault.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.backup.BackupFormat
import com.zeusvault.core.backup.BackupOps
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.PinPolicy
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.data.fromPaise
import com.zeusvault.core.data.toLocalDate
import com.zeusvault.core.domain.People
import com.zeusvault.core.reports.PdfWriter
import com.zeusvault.core.reports.ReportBuilder
import com.zeusvault.core.reports.ReportKind
import com.zeusvault.core.reports.ReportOptions
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.FieldType
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.Registry
import com.zeusvault.reminders.ReminderScheduler
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalAuth
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.ConfirmDialog
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ProgressCard
import com.zeusvault.ui.components.RadioRow
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SuccessState
import com.zeusvault.ui.components.SwitchRow
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.DarkClay
import com.zeusvault.ui.theme.LightClay
import com.zeusvault.ui.theme.ThemeMode
import com.zeusvault.ui.theme.clay
import com.zeusvault.widgets.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun MeScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    val profile = records.firstOrNull { it.type.id == "my_profile" }
    val family = records.filter { it.type.id == "family_member" }
    val trusted = records.filter { it.type.id == "trusted_person" }
    val people = remember(records) { s.records.peopleOf(records) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(records) { photo = app.ambient.read().photo }
    val context = LocalContext.current
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val snacks = LocalSnacks.current
    fun savePhoto(jpeg: ByteArray) = scope.launch(Dispatchers.Main) {
        val p = profile ?: return@launch
        app.saveProfilePhoto(s, p.id, jpeg); app.refreshAll(); photo = app.ambient.read().photo; snacks.show("Photo updated")
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { readBitmap(context, it) }?.let { savePhoto(squareJpeg(it)) } }
    val camSnacks = com.zeusvault.ui.components.LocalSnacks.current
    val takePhoto = com.zeusvault.ui.components.rememberCameraPhoto(onError = { camSnacks.error(it) }) { savePhoto(squareJpeg(it)) }
    Screen("Me", "Profile, family and settings") {
        item {
            ClayCard(Modifier.fillMaxWidth(), onClick = { profile?.let { nav.navigate("edit/my_profile/${it.id}") } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhotoAvatar(photo, profile?.get("first_name") ?: "", 64, onCamera = takePhoto, onGallery = { pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile?.let { People.nameOf(it) } ?: "Your profile", style = MaterialTheme.typography.titleLarge, color = c.text)
                        Text(profile?.subtitle?.ifBlank { null } ?: "Tap to edit", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    Pill("Edit")
                }
            }
        }
        item { SectionHeader("Family", family.size, "Add") { nav.navigate("edit/family_member/0") } }
        if (family.isNotEmpty()) item { ClayCard(Modifier.fillMaxWidth()) { family.forEach { r -> RecordRow(r.title, r.subtitle, icon = ZIcons.Person, onClick = { nav.navigate("profile/${r.id}") }) } } }
        item { SectionHeader("Trusted people", trusted.size, "Add") { nav.navigate("edit/trusted_person/0") } }
        if (trusted.isNotEmpty()) item { ClayCard(Modifier.fillMaxWidth()) { trusted.forEach { r -> RecordRow(People.display(r["person"] ?: "", people), r["role"], icon = ZIcons.Shield, onClick = { nav.navigate("record/${r.id}") }) } } }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                RecordRow("Emergency sheet", "For your family", icon = ZIcons.Warning, peachIcon = true, onClick = { nav.navigate("planning/emergency") })
                RecordRow("Annual review", "The booklet's 10-point check", icon = ZIcons.Planning, onClick = { nav.navigate("planning/review") })
                RecordRow("Reminders", "Every due date", icon = ZIcons.Bell, onClick = { nav.navigate("reminders") })
                RecordRow("Reports", "Password-locked PDFs", icon = ZIcons.Pdf, onClick = { nav.navigate("reports") })
            }
        }
        item { SectionHeader("Settings") }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                RecordRow("Appearance and haptics", "Day, night, automatic", icon = ZIcons.Sun, onClick = { nav.navigate("settings/appearance") })
                RecordRow("Security", "Fingerprint, PIN, auto-lock", icon = ZIcons.Lock, onClick = { nav.navigate("settings/security") })
                RecordRow("Backup and export", "Encrypted .uvault, CSV", icon = ZIcons.Backup, onClick = { nav.navigate("settings/backup") })
                RecordRow("Notifications and widgets", "Reminder time, amounts, widgets", icon = ZIcons.Bell, onClick = { nav.navigate("settings/notifications") })
                RecordRow("SMS and import", "Expenses from bank SMS", icon = ZIcons.Mail, onClick = { nav.navigate("sms") })
                RecordRow("Permissions", "SMS, notifications, background", icon = ZIcons.Check, onClick = { nav.navigate("permissions") })
                RecordRow("Updates", com.zeusvault.update.UpdateState.latest(app.context)?.let { "Version $it is ready" } ?: "From GitHub, checked daily", icon = ZIcons.Refresh, onClick = { nav.navigate("update") })
                if (s.slot == Slot.MAIN) RecordRow("Decoy PIN", "A second PIN that opens a separate vault", icon = ZIcons.Key, onClick = { nav.navigate("settings/decoy") })
            }
        }
        item { ClayButton("Lock now", Modifier.fillMaxWidth().testTag("lock_now"), secondary = true, icon = ZIcons.Lock) { app.lock() } }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                com.zeusvault.ui.components.ZeusLogo(96.dp)
                val version = remember { runCatching { app.context.packageManager.getPackageInfo(app.context.packageName, 0).versionName }.getOrNull() ?: "" }
                Text("Version $version · private, on this phone", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Check for updates", onClick = { nav.navigate("update") })
                    Pill("See the intro again", onClick = { nav.navigate("intro") })
                }
            }
        }
    }
}

@Composable
fun AppearanceScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    val a = settings?.appearance ?: return
    fun set(f: (com.zeusvault.ui.theme.AppearanceSettings) -> com.zeusvault.ui.theme.AppearanceSettings) = scope.launch(Dispatchers.Main) { app.settings.update { it.copy(appearance = f(it.appearance)) } }
    Screen("Appearance", "Light by day, dark at night", onBack = { nav.popBackStack() }) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val chosen = com.zeusvault.ui.theme.Palettes.byId(a.palette)
                listOf(chosen.light to "Day", chosen.dark to "Night").forEach { (pal, label) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(26.dp)).background(pal.background).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth().height(40.dp).clay(pal, 14.dp, pal.violet5, androidx.compose.ui.graphics.Brush.linearGradient(listOf(pal.violet3, pal.violet5))))
                        Box(Modifier.fillMaxWidth().height(28.dp).clay(pal, 12.dp, pal.surface))
                        Text(label, color = pal.text, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        item { SectionHeader("Colour theme") }
        item {
            Column(Modifier.testTag("palettes"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                com.zeusvault.ui.theme.Palettes.all.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { p ->
                            val sel = p.id == a.palette
                            val pc = if (c.isDark) p.dark else p.light
                            ClayCard(Modifier.weight(1f).testTag("palette_${p.id}"), radius = 22.dp, padding = androidx.compose.foundation.layout.PaddingValues(12.dp), onClick = { set { it.copy(palette = p.id) } }, clickLabel = "Use ${p.name}") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    listOf(pc.violet5, pc.violet3, pc.peach5, pc.peach2).forEach { col ->
                                        Box(Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(col))
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if (sel) Box(Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.violet5), contentAlignment = Alignment.Center) {
                                        androidx.compose.material3.Icon(ZIcons.Check, null, Modifier.size(14.dp), tint = androidx.compose.ui.graphics.Color.White)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.text)
                                Text(if (sel) "In use" else "Tap to try", style = MaterialTheme.typography.bodySmall, color = if (sel) c.violet5 else c.muted)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                RadioRow("Automatic", "Light by day, dark at night", a.mode == ThemeMode.AUTOMATIC) { set { it.copy(mode = ThemeMode.AUTOMATIC) } }
                if (a.mode == ThemeMode.AUTOMATIC) {
                    TimeRow("Light from", a.lightFrom) { t -> set { it.copy(lightFrom = t) } }
                    TimeRow("Dark from", a.darkFrom) { t -> set { it.copy(darkFrom = t) } }
                    SwitchRow("Follow the phone's dark mode instead", null, a.followSystem) { v -> set { it.copy(followSystem = v) } }
                }
                RadioRow("Always light", null, a.mode == ThemeMode.LIGHT) { set { it.copy(mode = ThemeMode.LIGHT) } }
                RadioRow("Always dark", null, a.mode == ThemeMode.DARK) { set { it.copy(mode = ThemeMode.DARK) } }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Haptics", "Gentle buzz on taps, saves and errors", a.haptics) { v -> set { it.copy(haptics = v) } }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("style_card")) {
                Text("Style", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(if (a.lite) "Lite mode is on, so cards are flat. Turn it off to see these styles." else "How cards, buttons and boxes look across the app.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(10.dp))
                com.zeusvault.ui.theme.SurfaceStyle.entries.chunked(2).forEach { pair ->
                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { st -> StylePreview(st, a.style == st, a.palette, Modifier.weight(1f)) { set { it.copy(style = st, palette = if (st == com.zeusvault.ui.theme.SurfaceStyle.WALLET && it.palette == "violet") "wallet" else it.palette) } } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("lite_card")) {
                SwitchRow("Lite mode", "No animations, and flat cards instead of soft shadows. Turn on if the app feels slow on this phone.", a.lite) { v -> set { it.copy(lite = v) } }
                if (!a.lite && com.zeusvault.ui.theme.systemReducesMotion(androidx.compose.ui.platform.LocalContext.current)) {
                    Text("Animations are already off because Android's \"Remove animations\" setting is on.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
    }
}

@Composable
private fun TimeRow(label: String, t: LocalTime, onChange: (LocalTime) -> Unit) {
    val c = Clay.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = c.text, style = MaterialTheme.typography.titleMedium)
        Pill("−", onClick = { onChange(t.minusMinutes(30)) })
        Spacer(Modifier.width(8.dp))
        Text("%d:%02d %s".format((t.hour + 11) % 12 + 1, t.minute, if (t.hour < 12) "AM" else "PM"), color = c.violet5, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Pill("+", onClick = { onChange(t.plusMinutes(30)) })
    }
}

/** Local root and tamper check (Play Integrity needs the network): warn, never block. */
fun looksRooted(): Boolean {
    val paths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/app/Superuser.apk", "/data/local/xbin/su", "/data/adb/magisk")
    return paths.any { File(it).exists() } || Build.TAGS?.contains("test-keys") == true
}

@Composable
fun SecurityScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    var bioOn by remember { mutableStateOf(app.keys.hasBiometric()) }
    var changing by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var confirmWipeSetting by remember { mutableStateOf(false) }
    var confirmFullCard by remember { mutableStateOf(false) }
    var confirmBioOff by remember { mutableStateOf(false) }
    val st = settings ?: return
    Screen("Security", "Encrypted on this phone with AES-256", onBack = { nav.popBackStack() }) {
        if (looksRooted()) item { ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH) { Text("This phone looks rooted or modified. Your vault still works, but other apps may be able to read more than usual.", color = c.peachInk, style = MaterialTheme.typography.bodyMedium) } }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                if (app.hw.hasStrongBiometric() && s.slot == Slot.MAIN) SwitchRow("Unlock with fingerprint", "PIN still works as a backup", bioOn) { on ->
                    if (!on && !confirmBioOff) { confirmBioOff = true; return@SwitchRow }
                    confirmBioOff = false
                    auth.request(if (on) "Turn on fingerprint unlock" else "Turn off fingerprint unlock") { u ->
                        if (u == null) return@request
                        if (!on) { app.keys.disableBiometric(); bioOn = false; Crypto.wipe(u.vaultKey); u.wipeFieldKey(); return@request }
                        val cipher = runCatching { app.keys.bioEnrollCipher() }.getOrNull()
                        if (cipher == null || activity == null) { Crypto.wipe(u.vaultKey); u.wipeFieldKey(); return@request }
                        bioPrompt(activity, "Turn on fingerprint unlock", cipher, "Cancel") { authed ->
                            authed?.let { runCatching { app.keys.completeBioEnroll(it, u) }.onSuccess { bioOn = true; snacks.show("Fingerprint unlock on") } }
                            Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                        }
                    }
                }
                RecordRow("Change PIN", "Needs your current PIN or fingerprint", icon = ZIcons.Key, onClick = { changing = true })
            }
        }
        if (changing) item {
            ClayCard(Modifier.fillMaxWidth()) {
                ClayField("New ${st.pinLength}-digit PIN", newPin, { newPin = it.filter(Char::isDigit).take(6) }, keyboard = KeyboardType.NumberPassword, secret = true,
                    error = PinPolicy.problem(newPin).takeIf { newPin.length >= 4 })
                Spacer(Modifier.height(8.dp))
                ClayButton("Change PIN", enabled = (newPin.length == 4 || newPin.length == 6) && PinPolicy.problem(newPin) == null) {
                    auth.request("Confirm it's you") { u ->
                        u ?: return@request
                        scope.launch(Dispatchers.Default) {
                            val changedPin = newPin
                            try {
                                app.keys.rewrapPin(u, changedPin)
                                if (u.slot == com.zeusvault.core.crypto.Slot.MAIN) {
                                    app.settings.update { it.copy(pinLength = changedPin.length) }
                                }
                            } finally {
                                Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                            }
                            withContext(Dispatchers.Main) { changing = false; newPin = ""; snacks.show("PIN changed") }
                        }
                    }
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Auto-lock", style = MaterialTheme.typography.titleMedium, color = c.text)
                listOf(0 to "Immediately", 30 to "After 30 seconds", 60 to "After 1 minute", 300 to "After 5 minutes").forEach { (sec, label) ->
                    RadioRow(label, null, st.autoLockSeconds == sec) { scope.launch(Dispatchers.Main) { app.settings.update { it.copy(autoLockSeconds = sec) } } }
                }
                Text("Always locks at once when the screen turns off.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Erase after 15 wrong PINs", "Off by default. Erases everything on this phone.", st.wipeAfterFailures) { on ->
                    if (on) confirmWipeSetting = true else scope.launch(Dispatchers.Main) { app.settings.update { it.copy(wipeAfterFailures = false) } }
                }
                SwitchRow("Store full card numbers", "Off: only the last 4 digits are kept", st.storeFullCardNumbers) { on ->
                    if (on) confirmFullCard = true else scope.launch(Dispatchers.Main) { app.settings.update { it.copy(storeFullCardNumbers = false) } }
                }
                Text("Card PINs and CVVs are never stored. UPI PINs stay out too.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        item {
            val pm = context.getSystemService(PowerManager::class.java)
            val ignoring = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Reliable reminders", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(if (ignoring) "Battery optimisation is off for Zeus Vault." else "Some phones (Xiaomi, Oppo, Vivo, Realme, OnePlus) stop background alarms. Allow Zeus Vault to run in the background.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                if (!ignoring) Pill("Allow", onClick = {
                    app.autoLock.suspended = true
                    runCatching { context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
                })
            }
        }
        item { Text("No analytics, no account. Internet is used only to check GitHub for Zeus Vault updates; nothing from your vault is sent. Screenshots are blocked and the keyboard is asked not to learn what you type.", style = MaterialTheme.typography.bodySmall, color = c.muted) }
    }
    if (confirmBioOff) ConfirmDialog("Turn off fingerprint unlock?", "You'll open Zeus Vault with your PIN only. You can turn it on again here.", "Turn off",
        onConfirm = {
            auth.request("Turn off fingerprint unlock") { u ->
                confirmBioOff = false
                if (u == null) return@request
                app.keys.disableBiometric(); bioOn = false; Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                snacks.show("Fingerprint unlock off")
            }
        }, onDismiss = { confirmBioOff = false })
    if (confirmWipeSetting) ConfirmDialog("Erase after 15 wrong PINs?", "If someone, or you, enters a wrong PIN 15 times, the vault and every attachment on this phone are erased for good. Only a backup can bring them back.", "Turn on",
        onConfirm = { confirmWipeSetting = false; scope.launch(Dispatchers.Main) { app.settings.update { it.copy(wipeAfterFailures = true) } } }, onDismiss = { confirmWipeSetting = false })
    if (confirmFullCard) ConfirmDialog("Store full card numbers?", "Full numbers are kept as secret fields: hidden, behind your fingerprint, never searched or printed.", "Store them",
        onConfirm = { confirmFullCard = false; scope.launch(Dispatchers.Main) { app.settings.update { it.copy(storeFullCardNumbers = true) } } }, onDismiss = { confirmFullCard = false })
}

@Composable
fun BackupScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    var method by remember { mutableStateOf(BackupFormat.Method.PHRASE) }
    var secret by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }
    var csvCat by remember { mutableStateOf<Category?>(null) }
    var csvText by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pending
        pending = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.Main) {
            withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("No output stream") } }
                .onSuccess {
                    haptics(com.zeusvault.ui.theme.Haptic.SUCCESS)
                    app.settings.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
                    done = "Encrypted, ${"%.1f".format(bytes.size / 1_048_576.0)} MB"
                }.onFailure { haptics(com.zeusvault.ui.theme.Haptic.ERROR); snacks.error("Could not save the file") }
        }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val t = csvText; csvText = null
        if (uri != null && t != null) scope.launch(Dispatchers.Main) {
            withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(t.toByteArray()) } } }
                .onSuccess { snacks.show("CSV saved") }
        }
    }
    Screen("Backup and export", settings?.lastBackupAt?.takeIf { it > 0 }?.let { "Last backup ${Fmt.full(it.toLocalDate())}" } ?: "No backup yet", onBack = { nav.popBackStack() }) {
        done?.let { item { SuccessState("Backup done", "$it. Keep the file somewhere safe: a folder, a USB drive or Google Drive.", "OK") { done = null } } }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Encrypted backup (.uvault)", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Everything: every record, photo, scan and PDF, your expenses and lists, and your settings. Locked with your recovery words or a separate backup password, which restoring needs.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                RadioRow("Lock with my recovery words", null, method == BackupFormat.Method.PHRASE) { method = BackupFormat.Method.PHRASE }
                RadioRow("Lock with a backup password", null, method == BackupFormat.Method.PASSWORD) { method = BackupFormat.Method.PASSWORD }
                ClayField(if (method == BackupFormat.Method.PHRASE) "Your 24 recovery words" else "Backup password (12+ characters)", secret, { secret = it },
                    secret = method == BackupFormat.Method.PASSWORD, singleLine = method == BackupFormat.Method.PASSWORD)
                Spacer(Modifier.height(10.dp))
                if (busy) ProgressCard("Encrypting backup", 0, 0, "Your files are being sealed on this phone")
                else ClayButton("Create backup", enabled = !busy && secret.isNotBlank(), busy = busy) {
                    val rawSecret = secret
                    val chosenMethod = method
                    busy = true
                    scope.launch(Dispatchers.Main) {
                        val secretBytes = withContext(Dispatchers.Default) {
                            if (chosenMethod == BackupFormat.Method.PHRASE) {
                                val words = app.phrases.normalise(rawSecret)
                                if (!app.keys.phraseMatches(words, app.phrases)) null else app.phrases.toEntropy(words)
                            } else {
                                if (rawSecret.length < 12) null else rawSecret.toByteArray()
                            }
                        }
                        if (secretBytes == null) {
                            busy = false
                            snacks.show(if (chosenMethod == BackupFormat.Method.PHRASE) "Those aren't this vault's recovery words" else "Use at least 12 characters")
                            return@launch
                        }
                        busy = false
                        auth.request("Create a backup") { u ->
                            if (u == null) { Crypto.wipe(secretBytes); return@request }
                            busy = true
                            scope.launch(Dispatchers.Main) {
                                try {
                                    runCatching { BackupOps.create(app, u, secretBytes, chosenMethod) }
                                        .onSuccess { pending = it; app.autoLock.suspended = true; save.launch("ZeusVault-${LocalDate.now()}.uvault") }
                                        .onFailure { snacks.show("Backup failed: ${it.message}") }
                                } finally {
                                    Crypto.wipe(u.vaultKey); u.wipeFieldKey(); Crypto.wipe(secretBytes)
                                    busy = false; secret = ""
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("CSV export", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("A plain, unencrypted file. Secret fields are left out.", style = MaterialTheme.typography.bodySmall, color = c.peachInk)
                ChipRow(Category.entries.map { it.title }, csvCat?.title) { t -> csvCat = Category.entries.first { it.title == t } }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Restore", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Restoring on this phone replaces the current vault. Lock the vault and use Forgot PIN, or set up a new phone with Restore a backup.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
    csvCat?.let { cat ->
        ConfirmDialog("Export ${cat.title} as CSV?", "CSV files are not encrypted. Anyone with the file can read it. Secret fields are left out.", "Export", onConfirm = {
            csvCat = null
            auth.request("Export ${cat.title}") { u ->
                u ?: return@request
                Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                scope.launch(Dispatchers.Main) {
                    val records = s.records.allOnce()
                    val people = s.records.peopleOf(records)
                    csvText = CsvExport.category(records.filter { it.type.category == cat }, people)
                    app.autoLock.suspended = true
                    saveCsv.launch("ZeusVault-${cat.title.replace(' ', '-')}.csv")
                }
            }
        }, onDismiss = { csvCat = null }, keep = "Cancel")
    }
}

object CsvExport {
    private fun esc(v: String): String {
        val safe = if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun category(records: List<com.zeusvault.core.domain.VaultRecord>, people: Map<String, String>): String {
        val sb = StringBuilder()
        records.groupBy { it.type }.forEach { (type, rs) ->
            val cols = type.fields.filter { !it.secret }
            sb.append(esc(type.title)).append('\n')
            sb.append((listOf("Reference") + cols.map { it.label } + listOf("Document location", "Last checked", "Notes")).joinToString(",") { esc(it) }).append('\n')
            rs.forEach { r ->
                val row = listOf(r.refCode) + cols.map { f ->
                    val v = r[f.key] ?: ""
                    if (f.type == FieldType.PERSON || f.type == FieldType.PEOPLE || f.type == FieldType.LINK) People.display(v, people) else v
                } + listOf(r.docLocation ?: "", r.lastChecked?.toString() ?: "", r.notes ?: "")
                sb.append(row.joinToString(",") { esc(it) }).append('\n')
            }
            sb.append('\n')
        }
        return sb.toString()
    }
}

@Composable
fun NotificationsScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    val st = settings ?: return
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun update(f: (com.zeusvault.core.session.Settings) -> com.zeusvault.core.session.Settings) = scope.launch(Dispatchers.Main) {
        app.settings.update(f)
        ReminderScheduler.schedule(context, app.settings.current().reminderMinuteOfDay)
        Widgets.updateAll(context)
    }
    Screen("Notifications", "And home screen widgets. Notices never show account or card numbers.", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                if (Build.VERSION.SDK_INT >= 33) Pill("Allow notifications", onClick = { notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) })
                TimeRow("Daily reminder time", LocalTime.of(st.reminderMinuteOfDay / 60, st.reminderMinuteOfDay % 60)) { t -> update { it.copy(reminderMinuteOfDay = t.hour * 60 + t.minute) } }
                SwitchRow("Show amounts in notifications", "Off: amounts appear only after unlock", st.notifShowAmounts) { v -> update { it.copy(notifShowAmounts = v) } }
                val am = context.getSystemService(AlarmManager::class.java)
                if (Build.VERSION.SDK_INT >= 31 && am?.canScheduleExactAlarms() == false) Pill("Allow exact alarms", onClick = {
                    app.autoLock.suspended = true
                    runCatching { context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                })
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Home screen widgets", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Upcoming dues (2×2, 4×2) and Spending this month (4×2, 4×3). Long-press your home screen to add them.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                if (!st.hintsShown.contains("widgets")) com.zeusvault.ui.components.HintBubble("Tapping a widget opens Zeus Vault behind your lock, straight to dues or spending.") {
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(hintsShown = it.hintsShown + "widgets") } }
                }
                SwitchRow("Show amounts on widgets", "Off: amounts show as ₹ ••••", st.widgetsShowAmounts) { v -> update { it.copy(widgetsShowAmounts = v) } }
                SwitchRow("Show widgets while the phone is locked", null, st.widgetsWhenLocked) { v -> update { it.copy(widgetsWhenLocked = v) } }
            }
        }
    }
}

@Composable
fun DecoyScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val decoySettings by app.settings.flow.collectAsStateWithLifecycle(app.settings.cachedOrDefault())
    val pinLen = decoySettings.pinLength
    var has by remember { mutableStateOf(app.keys.hasDecoy()) }
    var decoyPin by remember { mutableStateOf("") }
    var mainPin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    Screen("Decoy PIN", "For a moment when someone forces you to unlock", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("A second PIN opens a separate, believable vault with its own key and database. Nothing in it mentions this one. Fingerprint always opens the real vault. Wrong-PIN counting is shared.", style = MaterialTheme.typography.bodyMedium, color = c.text)
                Spacer(Modifier.height(8.dp))
                Text("Honest limit: this hides the real vault from a casual look, not from forensic analysis of the phone's storage.", style = MaterialTheme.typography.bodySmall, color = c.peachInk)
            }
        }
        if (has) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Decoy PIN is on. To add a few harmless records, lock and open with the decoy PIN.", color = c.text)
                Spacer(Modifier.height(8.dp))
                ClayButton("Turn off and erase the decoy", peach = true) { confirmRemove = true }
            }
        } else item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayField("Decoy PIN ($pinLen digits)", decoyPin, { decoyPin = it.filter(Char::isDigit).take(pinLen) }, keyboard = KeyboardType.NumberPassword, secret = true,
                        error = PinPolicy.problem(decoyPin).takeIf { decoyPin.length == pinLen })
                    ClayField("Your real PIN, to confirm", mainPin, { mainPin = it.filter(Char::isDigit).take(6) }, keyboard = KeyboardType.NumberPassword, secret = true)
                    ClayButton(if (busy) "Setting up…" else "Turn on decoy PIN", enabled = !busy && decoyPin.length == pinLen && PinPolicy.problem(decoyPin) == null && mainPin.length >= 4, busy = busy) {
                        busy = true
                        scope.launch(Dispatchers.Main) {
                            val ok = app.freshWithPin(mainPin)?.let { u -> Crypto.wipe(u.vaultKey); u.wipeFieldKey(); app.setUpDecoy(decoyPin, mainPin) } ?: false
                            busy = false
                            if (ok) { has = true; snacks.show("Decoy PIN on") } else snacks.show("Check your real PIN, and pick a different decoy PIN")
                            decoyPin = ""; mainPin = ""
                        }
                    }
                }
            }
        }
    }
    if (confirmRemove) ConfirmDialog("Erase the decoy vault?", "The decoy PIN stops working and its records are erased.", "Erase", onConfirm = {
        confirmRemove = false
        scope.launch(Dispatchers.Main) {
            withContext(Dispatchers.IO) { app.removeDecoy() }
            has = false
        }
    }, onDismiss = { confirmRemove = false })
}

/** Any part of the vault as a password-protected PDF, made on the phone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var kind by remember { mutableStateOf(ReportKind.WHOLE) }
    var section by remember { mutableStateOf(Category.INSURANCE) }
    val chosen = remember { mutableStateListOf<Long>() }
    var from by remember { mutableStateOf(LocalDate.now().minusMonths(1).withDayOfMonth(1).toString()) }
    var to by remember { mutableStateOf(LocalDate.now().toString()) }
    var bySource by remember { mutableStateOf(true) }
    var hide by remember { mutableStateOf(true) }
    var scans by remember { mutableStateOf(false) }
    var passwords by remember { mutableStateOf(false) }
    var askMask by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var made by remember { mutableStateOf<String?>(null) }
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    Screen("Reports", "PDF, password protected", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                ReportKind.entries.forEach { k -> RadioRow(k.label, null, kind == k) { kind = k } }
            }
        }
        when (kind) {
            ReportKind.SECTION -> item { ChipRow(Category.entries.map { it.title }, section.title) { t -> section = Category.entries.first { it.title == t } } }
            ReportKind.CHOSEN -> item {
                ClayCard(Modifier.fillMaxWidth()) {
                    records.take(200).forEach { r -> RadioRow(r.title, r.type.title, r.id in chosen) { if (r.id in chosen) chosen.remove(r.id) else chosen.add(r.id) } }
                }
            }
            ReportKind.EXPENSES -> item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ClayField("From", from, { from = it }, Modifier.weight(1f)); ClayField("To", to, { to = it }, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    ChipRow(listOf("Card, UPI, net banking", "Category"), if (bySource) "Card, UPI, net banking" else "Category") { bySource = it.startsWith("Card") }
                }
            }
            else -> {}
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Hide full numbers", "Show only the last 4 digits", hide) { hide = it }
                SwitchRow("Add document scans", if (hide) "Pictures attached to records, with Aadhaar and ID numbers covered" else "Pictures attached to records", scans) { scans = it }
                if (kind == ReportKind.WHOLE || kind == ReportKind.SECTION || kind == ReportKind.CHOSEN) SwitchRow("Include passwords", "Off by default. Only in a password-locked PDF.", passwords) { passwords = it }
            }
        }
        if (busy) item { com.zeusvault.ui.components.ProgressCard("Making your locked PDF", 0, 0, "Encrypting on this phone with AES-256") }
        made?.let { item { SuccessState("PDF ready", it) } }
        item {
            ClayButton(if (busy) "Making PDF…" else "Create locked PDF", Modifier.fillMaxWidth(), enabled = !busy, busy = busy, icon = ZIcons.Pdf) {
                // Reports with people's details ask about masking every time, before anything is made.
                if (kind == ReportKind.EXPENSES || kind == ReportKind.WISHLIST) pw = "" else askMask = true
            }
        }
    }
    if (askMask) androidx.compose.material3.AlertDialog(
        onDismissRequest = { askMask = false },
        containerColor = c.surface,
        title = { Text("Mask personal details?", color = c.text) },
        text = {
            Text(
                "This report can hold Aadhaar, PAN, account, card and policy numbers. Masked, they show only the last 4 digits, and ID numbers on scans are covered. Choose masked if you will send it to anyone.",
                style = MaterialTheme.typography.bodyMedium, color = c.muted,
            )
        },
        confirmButton = { ClayButton("Mask them") { hide = true; askMask = false; pw = "" } },
        dismissButton = { ClayButton("Show in full", secondary = true) { hide = false; askMask = false; pw = "" } },
    )
    pw?.let { v ->
        PdfPasswordDialog(v, { pw = it }, { pw = null }) { password ->
            pw = null
            auth.request("Create a report") { u ->
                u ?: return@request
                val priv = if (passwords) app.fieldPrivate(u) else null
                Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                busy = true
                scope.launch(Dispatchers.Main) {
                    val result = try {
                        withContext(Dispatchers.Default) {
                            val all = s.records.allOnce()
                            val people = s.records.peopleOf(all)
                            val opts = ReportOptions(hideFullNumbers = hide, includeScans = scans, includePasswords = passwords)
                            val pick = when (kind) {
                                ReportKind.SECTION -> all.filter { it.type.category == section }
                                ReportKind.CHOSEN -> all.filter { it.id in chosen }
                                else -> all
                            }
                            val revealed = if (priv != null) pick.associate { r ->
                                r.id to r.type.secretKeys.mapNotNull { k -> s.records.secretCipher(r.id, k)?.let { cph -> runCatching { k to s.records.decryptSecret(r.id, k, cph, priv) }.getOrNull() } }.toMap()
                            } else emptyMap()
                            val images = if (scans) pick.associate { r ->
                                r.id to s.db.attachments().forRecordOnce(r.id).filter { it.mime.startsWith("image") && it.name != com.zeusvault.core.session.AppContainer.PROFILE_PHOTO }.map { a ->
                                    val rawBytes = s.files.read(a.fileName)
                                    if (!hide) rawBytes else {
                                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                        android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                                        var sample = 1
                                        while (bounds.outWidth / (sample * 2) >= 1600 || bounds.outHeight / (sample * 2) >= 1600) sample *= 2
                                        val b = android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                                        if (b == null) rawBytes else try {
                                            val masked = com.zeusvault.scan.ShareDoc.mask(b).first
                                            try { com.zeusvault.scan.ShareDoc.jpeg(masked) } finally { if (masked !== b) masked.recycle() }
                                        } finally {
                                            b.recycle()
                                        }
                                    }
                                }
                            } else emptyMap()
                            val doc = when (kind) {
                                ReportKind.WHOLE -> ReportBuilder.vault(pick, Category.booklet + listOf(Category.EDUCATION, Category.PASSWORDS, Category.SUBSCRIPTIONS, Category.LENT), people, opts, revealed, images)
                                ReportKind.SECTION -> ReportBuilder.vault(pick, listOf(section), people, opts, revealed, images, section.title)
                                ReportKind.CHOSEN -> ReportBuilder.vault(pick, Category.entries, people, opts, revealed, images, "Chosen records")
                                ReportKind.EXPENSES -> ReportBuilder.expenses(s.db.expenses().allOnce(), Fmt.date(from) ?: LocalDate.now().minusMonths(1), Fmt.date(to) ?: LocalDate.now(),
                                    if (bySource) ReportBuilder.GroupBy.SOURCE else ReportBuilder.GroupBy.CATEGORY, s.db.budgets().allOnce(), opts)
                                ReportKind.WISHLIST -> ReportBuilder.wishlist(s.db.lists().wishes().first())
                                ReportKind.EMERGENCY -> ReportBuilder.emergencyDoc(ReportBuilder.emergencySheet(all, people))
                            }
                            Pair("${doc.title} · about ${doc.pageEstimate} pages · made on this phone", PdfWriter.write(context, doc, password, masked = hide))
                        }
                    } finally {
                        priv?.let { Crypto.wipe(it) }
                        busy = false
                    }
                    made = result.first
                    sharePdf(context, app, result.second, kind.label)
                }
            }
        }
    }
}

/** A small page and card drawn in [style], with its name and what it looks like. */
@Composable
private fun StylePreview(style: com.zeusvault.ui.theme.SurfaceStyle, selected: Boolean, palette: String, modifier: Modifier, onPick: () -> Unit) {
    val c = Clay.colors
    val pal = com.zeusvault.ui.theme.Palettes.byId(if (style == com.zeusvault.ui.theme.SurfaceStyle.WALLET && palette == "violet") "wallet" else palette).let { if (c.isDark) it.dark else it.light }
    val pc = pal.copy(
        surface = if (style == com.zeusvault.ui.theme.SurfaceStyle.NEUMORPHIC) pal.background else pal.surface,
        glass = style == com.zeusvault.ui.theme.SurfaceStyle.GLASS, style = style,
    )
    androidx.compose.foundation.layout.Column(
        modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .then(if (selected) Modifier.border(2.dp, c.violet5, androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) else Modifier)
            .clickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClickLabel = "Use ${style.label}") { onPick() }
            .semantics { this.selected = selected }
            .testTag("style_${style.name}"),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth().height(96.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .drawBehind {
                    when (style) {
                        com.zeusvault.ui.theme.SurfaceStyle.AURORA -> with(com.zeusvault.ui.theme.StylesPreview) { aurora(pc) }
                        com.zeusvault.ui.theme.SurfaceStyle.GLASS -> with(com.zeusvault.ui.theme.StylesPreview) { scene(pc) }
                        else -> drawRect(pc.background)
                    }
                }
                .padding(16.dp),
        ) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(52.dp).clay(pc, 16.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.padding(12.dp).size(28.dp).clay(pc, 10.dp, pc.violet5, androidx.compose.ui.graphics.Brush.linearGradient(listOf(pc.violet3, pc.violet5)), elevation = 0.5f))
            }
        }
        androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(style.label, style = MaterialTheme.typography.titleSmall, color = if (selected) c.violet5 else c.text)
            Text(style.blurb, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 3)
        }
    }
}
