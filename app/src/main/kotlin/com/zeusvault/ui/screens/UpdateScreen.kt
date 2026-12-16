package com.zeusvault.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ProgressCard
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SwitchRow
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.ZeusMark
import com.zeusvault.ui.theme.Clay
import com.zeusvault.update.UpdateState
import com.zeusvault.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Me > Updates: the version you have, whether a newer one is on GitHub, and installing it in place. */
@Composable
fun UpdateScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    var state by remember { mutableStateOf<Updater.Check?>(null) }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var canInstall by remember { mutableStateOf(Updater.canInstall(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) canInstall = Updater.canInstall(context) }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    fun check() {
        checking = true; error = null
        scope.launch(Dispatchers.Main) {
            state = Updater.check(context)
            (state as? Updater.Check.Available)?.let { UpdateState.remember(context, it.release.version) }
            checking = false
        }
    }
    LaunchedEffect(Unit) { check() }
    fun install(r: Updater.Release) {
        error = null; downloading = 0L to r.apkSize
        scope.launch(Dispatchers.Main) {
            runCatching {
                val apk = Updater.download(context, r) { d, t -> downloading = d to t }
                app.autoLock.suspended = true
                Updater.install(context, apk)
            }.onFailure { error = it.message ?: "The update couldn't be installed"; app.autoLock.suspended = false }
            downloading = null
        }
    }

    Screen("Updates", "You have version ${Updater.installedVersion(context)}", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("update_status"), tone = if (state is Updater.Check.Available) Tone.HERO else Tone.PLAIN) {
                val on = state is Updater.Check.Available
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZeusMark(48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        val s = state
                        Text(
                            when {
                                checking -> "Checking GitHub…"
                                s is Updater.Check.Available -> "Zeus Vault ${s.release.version} is ready"
                                s is Updater.Check.UpToDate -> "You have the latest version"
                                s is Updater.Check.Failed -> "Couldn't check just now"
                                else -> "Updates"
                            },
                            style = MaterialTheme.typography.titleMedium, color = if (on) c.onHero else c.text,
                        )
                        Text(
                            when (s) {
                                is Updater.Check.Available -> "%.1f MB · replaces this version, keeps your vault and settings".format(s.release.apkSize / 1_048_576.0)
                                is Updater.Check.UpToDate -> "Version ${Updater.installedVersion(context)}"
                                is Updater.Check.Failed -> s.reason
                                else -> ""
                            },
                            style = MaterialTheme.typography.bodySmall, color = if (on) c.onHero.copy(alpha = 0.85f) else c.muted,
                        )
                    }
                }
            }
        }
        val s = state
        if (s is Updater.Check.Available) {
            if (s.release.notes.isNotBlank()) item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Text("What's new", style = MaterialTheme.typography.titleSmall, color = c.muted)
                    Spacer(Modifier.height(6.dp))
                    Text(s.release.notes.lines().take(24).joinToString("\n"), style = MaterialTheme.typography.bodyMedium, color = c.text)
                }
            }
            item {
                val d = downloading
                when {
                    d != null -> ProgressCard("Downloading the update", (d.first / 1024).toInt(), (d.second / 1024).toInt().coerceAtLeast(0), "Checked against Zeus Vault's signing key before it installs")
                    !canInstall -> ClayCard(Modifier.fillMaxWidth().testTag("allow_installs"), tone = Tone.VIOLET_TINT) {
                        Text("One-time step", style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text("Android asks you to allow Zeus Vault to install its own updates. Turn on \"Allow from this source\", then come back.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Spacer(Modifier.height(8.dp))
                        ClayButton("Allow Zeus Vault to update itself", Modifier.fillMaxWidth()) {
                            app.autoLock.suspended = true
                            runCatching { context.startActivity(Updater.allowInstallsIntent(context)) }.onFailure { app.autoLock.suspended = false }
                        }
                    }
                    else -> ClayButton("Download and install", Modifier.fillMaxWidth().testTag("install_update"), icon = ZIcons.Backup) { install(s.release) }
                }
            }
        } else item {
            ClayButton(if (checking) "Checking…" else "Check now", Modifier.fillMaxWidth().testTag("check_updates"), secondary = true, busy = checking, icon = ZIcons.Refresh) { if (!checking) check() }
        }
        error?.let { e -> item { Text(e, style = MaterialTheme.typography.bodyMedium, color = c.peachInk) } }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Check every day", "Asks GitHub once a day while you have internet", settings?.updateChecks != false) { v -> scope.launch(Dispatchers.Main) { app.settings.update { it.copy(updateChecks = v) } } }
                SwitchRow("Install updates by themselves", "When Zeus Vault isn't open. The first update may need one tap to confirm.", settings?.autoInstallUpdates != false && settings?.updateChecks != false) { v ->
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(autoInstallUpdates = v) } }
                }
            }
        }
        item {
            Text(
                "Updates come from github.com/${Updater.REPO}, which holds only Zeus Vault releases. Only the version check and the download use the internet; nothing from your vault, your phone or you is sent. An update installs only if it's signed with Zeus Vault's own key.",
                style = MaterialTheme.typography.bodySmall, color = c.muted,
            )
        }
    }
}
