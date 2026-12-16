package com.zeusvault.ui.screens

import com.zeusvault.ui.theme.screenBackground
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zeusvault.core.session.AppContainer
import com.zeusvault.sms.SmsImporter
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ProgressCard
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.ZeusMark
import com.zeusvault.ui.theme.Clay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shown once, right after setup (and once after updating to 1.2): asks for the permissions the app
 * needs to work on its own (SMS for expenses, notifications for reminders, running in the background
 * for reminders on time), each with its reason. With SMS allowed, reading turns on and the last 90
 * days of bank SMS are imported with a progress bar. "Not now" skips; everything stays in Settings.
 */
@Composable
fun PermissionsScreen(app: AppContainer, onDone: () -> Unit) {
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    fun smsNow() = granted(Manifest.permission.RECEIVE_SMS) && granted(Manifest.permission.READ_SMS)
    fun notifNow() = Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)
    var sms by remember { mutableStateOf(smsNow()) }
    var notif by remember { mutableStateOf(notifNow()) }
    var battery by remember { mutableStateOf(ReliableReminders.ignoring(context)) }
    var asked by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<SmsImporter.Progress?>(null) }
    var imported by remember { mutableIntStateOf(-1) }

    // Coming back from Android's battery screen or app settings: read the real state again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { sms = smsNow(); notif = notifNow(); battery = ReliableReminders.ignoring(context) } }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    fun startImport() {
        if (importing || imported >= 0) return
        importing = true
        // On the app's own scope, so leaving this screen ("Keep going in the background") doesn't stop it.
        // A progress notice shows while it runs, and a "done" notice when it ends.
        app.scope.launch {
            app.settings.update { it.copy(smsEnabled = true) }
            val id = 7101
            val n = runCatching {
                SmsImporter.import(app, days = 90) { p ->
                    progress = p
                    com.zeusvault.core.session.Notifier.progress(app.context, id, "Reading your bank SMS", p.done, p.total, "${p.saved} spends so far")
                }
            }.getOrDefault(0)
            runCatching { app.refreshAll() }
            com.zeusvault.core.session.Notifier.done(app.context, id, "Bank SMS read", if (n > 0) "$n spends from the last 90 days are in Expenses" else "No bank spends found in the last 90 days", "expenses")
            imported = n; importing = false
        }
    }
    fun finish() {
        scope.launch(Dispatchers.Main) {
            app.settings.update { it.copy(permissionsAsked = true, notifPromptShown = true, batteryPromptShown = it.batteryPromptShown || battery) }
            onDone()
        }
    }

    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        battery = ReliableReminders.ignoring(context)
        if (sms) startImport()
    }
    fun askBattery() {
        if (ReliableReminders.ignoring(context)) { if (sms) startImport(); return }
        app.autoLock.suspended = true
        runCatching { batteryLauncher.launch(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
            .onFailure { app.autoLock.suspended = false; if (sms) startImport() }
    }
    val permsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        sms = smsNow(); notif = notifNow(); asked = true
        askBattery()
    }
    fun askAll() {
        val wanted = buildList {
            if (!smsNow()) { add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.READ_SMS) }
            if (Build.VERSION.SDK_INT >= 33 && !notifNow()) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (wanted.isEmpty()) { asked = true; askBattery() } else permsLauncher.launch(wanted.toTypedArray())
    }
    fun openAppSettings() {
        app.autoLock.suspended = true
        runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
            .onFailure { app.autoLock.suspended = false }
    }

    Column(
        Modifier.fillMaxSize().screenBackground(c).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp).testTag("permissions"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ZeusMark(56.dp)
        Text("Let Zeus Vault work for you", style = MaterialTheme.typography.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })
        Text("Three permissions, each for one job. Everything they touch stays on this phone.", style = MaterialTheme.typography.bodyLarge, color = c.muted)
        PermissionRow(ZIcons.Mail, "Read bank SMS", "Spends from bank and UPI alerts are logged and sorted by themselves. OTPs are skipped; only the amount, payee and account are kept, encrypted.", sms)
        PermissionRow(ZIcons.Bell, "Notifications", "Reminders for premiums, EMIs, card bills and Mediclaim renewals, and when a long job finishes.", notif)
        PermissionRow(ZIcons.Refresh, "Run in the background", ReliableReminders.advice(), battery)

        when {
            importing -> ProgressCard("Reading your bank SMS", progress?.done ?: 0, progress?.total ?: 0, "The last 90 days. OTPs are skipped and never saved.")
            imported >= 0 -> ClayCard(Modifier.fillMaxWidth().testTag("import_done")) {
                Text(if (imported > 0) "$imported spends found in the last 90 days" else "No bank spends found in the last 90 days", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("New ones will appear in Expenses as the SMS arrive.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }

        val allDone = sms && notif && battery
        if (!asked && !allDone) {
            ClayButton("Allow all", Modifier.fillMaxWidth().testTag("allow_all"), icon = ZIcons.Check) { askAll() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Pill("Not now", onClick = { finish() }) }
        } else {
            if (asked && (!sms || !notif)) {
                Text("Something wasn't allowed. You can allow it in Android's settings for Zeus Vault, or later from Settings in the app.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Pill("Open Android settings", onClick = { openAppSettings() })
            }
            if (sms && imported < 0 && !importing) LaunchedStartImport { startImport() }
            ClayButton(if (importing) "Keep going in the background" else "Continue", Modifier.fillMaxWidth().testTag("permissions_done"), icon = ZIcons.Chevron) { finish() }
        }
    }
}

/** Runs [block] once when it first appears. */
@Composable
private fun LaunchedStartImport(block: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(Unit) { block() }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, why: String, allowed: Boolean) {
    val c = Clay.colors
    ClayCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            IconBlob(icon, peach = !allowed, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
                    if (allowed) Box(Modifier.size(22.dp).clip(CircleShape).background(c.success), contentAlignment = Alignment.Center) {
                        Icon(ZIcons.Check, "Allowed", Modifier.size(14.dp), tint = androidx.compose.ui.graphics.Color.White)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(why, style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
}
