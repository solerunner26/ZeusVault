package com.zeusvault.ui.screens

import androidx.compose.runtime.mutableIntStateOf
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.crypto.GeneratorOptions
import com.zeusvault.core.crypto.PasswordCheck
import com.zeusvault.core.crypto.PasswordGenerator
import com.zeusvault.core.crypto.PasswordIssue
import com.zeusvault.core.crypto.PasswordStrength
import com.zeusvault.core.crypto.SecureClipboard
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.schema.Category
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalAuth
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.Fab
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ProgressTrack
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.SuccessState
import com.zeusvault.ui.components.SwitchRow
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.temporal.ChronoUnit

@Composable
fun PasswordsScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val c = Clay.colors
    val records by remember(s) { s.records.byCategory(Category.PASSWORDS) }.collectAsStateWithLifecycle(null)
    val autoLockSecs = remember { app.settings.blocking().autoLockSeconds }
    var q by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("All") }
    val list = records
    Box(Modifier.fillMaxSize()) {
        Screen("Passwords", "Locked again after ${if (autoLockSecs >= 60) "${autoLockSecs / 60} minute${if (autoLockSecs >= 120) "s" else ""}" else "$autoLockSecs seconds"}", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }) {
            if (list == null) { item { SkeletonRows() }; return@Screen }
            item { ClayField("Search ${list.size} passwords", q, { q = it }, hint = "Names and websites only") }
            val logins = list.filter { it.type.id == "login" }
            val pins = list.filter { it.type.id == "pin_entry" }
            val notes = list.filter { it.type.id == "secure_note" }
            item { ChipRow(listOf("All ${list.size}", "Logins ${logins.size}", "PINs ${pins.size}", "Notes ${notes.size}"), listOf("All ${list.size}", "Logins ${logins.size}", "PINs ${pins.size}", "Notes ${notes.size}").first { it.startsWith(kind) }) { kind = it.substringBefore(' ') } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ClayCard(Modifier.weight(1f), tone = Tone.PEACH, onClick = { nav.navigate("password_check") }) {
                        IconBlob(ZIcons.Shield, peach = true, size = 36.dp, iconSize = 18.dp)
                        Text("Password check", style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 8.dp))
                        Text("Weak, reused and old", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    ClayCard(Modifier.weight(1f), onClick = { nav.navigate("generator") }) {
                        IconBlob(ZIcons.Wand, size = 36.dp, iconSize = 18.dp)
                        Text("Generate", style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 8.dp))
                        Text("Letters, numbers, symbols", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
            }
            val shown = list.filter { r ->
                (kind == "All" || (kind == "Logins" && r.type.id == "login") || (kind == "PINs" && r.type.id == "pin_entry") || (kind == "Notes" && r.type.id == "secure_note")) &&
                    (q.isBlank() || r.title.contains(q, true) || (r["website"] ?: "").contains(q, true) || (r["where"] ?: "").contains(q, true))
            }
            if (list.isEmpty()) item { EmptyState(ZIcons.Key, "No passwords yet", "Logins, PINs and secure notes, kept only on this phone.", "Add a login") { nav.navigate("edit/login/0") } }
            shown.groupBy { if (it.type.id == "login") (it["group"] ?: "Other") + " logins" else it.type.section }.forEach { (g, items) ->
                item { SectionHeader(g, items.size) }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        items.forEachIndexed { i, r ->
                            if (i > 0) Divider()
                            val age = r.secretChangedAt?.let { ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(it), java.time.Instant.now()) }
                            RecordRow(r.title, listOfNotNull(r["username"]?.let { "user name saved" }, age?.let { if (it > 30) "changed ${it / 30} months ago" else "changed recently" }, r["where"]).joinToString(" · "),
                                brand = if (r.type.id == "login") r["name"] else null, icon = if (r.type.id != "login") ZIcons.Key else null, onClick = { nav.navigate("record/${r.id}") })
                        }
                    }
                }
            }
            item {
                val afm = context.getSystemService(AutofillManager::class.java)
                val enabled = afm?.hasEnabledAutofillServices() == true
                ClayCard(Modifier.fillMaxWidth()) {
                    Text("Autofill in other apps", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text(if (enabled) "On. Logins are offered after a fingerprint check, matched by app or website." else "Off until you turn it on in Android settings.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    if (!enabled) Pill("Turn on", onClick = {
                        app.autoLock.suspended = true
                        runCatching { context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).setData("package:${context.packageName}".toUri())) }
                    })
                }
            }
            item { Pill("Import from Google or Apple CSV", onClick = { nav.navigate("password_import") }) }
        }
        Fab("Add a password", { nav.navigate("add/PASSWORDS") }, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 30.dp))
    }
}

@Composable
fun PasswordCheckScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var issues by remember { mutableStateOf<List<PasswordIssue>?>(null) }
    var checked by remember { mutableIntStateOf(0) }
    Screen("Password check", "On this phone only. No online breach check.", onBack = { nav.popBackStack() }) {
        val list = issues
        if (list == null) {
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Text("Checking reads every password for a moment, so it asks for your fingerprint or PIN.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    ClayButton("Run the check", Modifier.padding(top = 10.dp)) {
                        auth.withFieldKey("Check your passwords") { priv ->
                            priv ?: return@withFieldKey
                            val logins = s.records.allOnce().filter { it.type.id == "login" }
                            val entries = logins.mapNotNull { r ->
                                val cph = s.records.secretCipher(r.id, "password") ?: return@mapNotNull null
                                runCatching { Triple(r.id, r.title, s.records.decryptSecret(r.id, "password", cph, priv)) }.getOrNull()
                            }
                            checked = entries.size
                            val changed = logins.associate { it.id to (it.secretChangedAt ?: it.createdAt) }
                            issues = PasswordCheck.check(entries, changed, System.currentTimeMillis())
                        }
                    }
                }
            }
            return@Screen
        }
        item {
            ClayCard(Modifier.fillMaxWidth(), tone = if (list.isEmpty()) Tone.VIOLET_TINT else Tone.PEACH) {
                Text("${list.count { it.weak }} weak · ${list.count { it.reused }} reused · ${list.count { it.old }} over a year old", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("$checked passwords checked", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        if (list.isEmpty()) item { SuccessState("All good", "No weak, reused or old passwords.") }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                list.forEach { i ->
                    RecordRow(i.title, listOfNotNull(if (i.weak) "Weak" else null, if (i.reused) "Reused" else null, if (i.old) "Old" else null).joinToString(" · ") + " · change suggested",
                        brand = i.title, subtitlePeach = true, onClick = { nav.navigate("edit/login/${i.recordId}") })
                }
            }
        }
    }
}

/** Length 8 to 64, letters, numbers and symbols, skip look-alikes, or a word passphrase. */
@Composable
fun GeneratorScreen(onUse: ((String) -> Unit)?) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val words by androidx.compose.runtime.produceState<List<String>>(initialValue = emptyList(), app) {
        value = kotlinx.coroutines.withContext(Dispatchers.IO) { app.phrases.wordList }
    }
    val gen = remember(words) { PasswordGenerator(words.ifEmpty { listOf("vault") }) }
    var o by remember { mutableStateOf(GeneratorOptions()) }
    var value by remember(o, words.isNotEmpty()) { mutableStateOf(if (o.passphrase && words.isEmpty()) "" else gen.generate(o)) }
    val strength = PasswordStrength.estimate(value)
    Screen("New password", "From a secure random source", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                Text(value, style = MaterialTheme.typography.titleLarge.tabular, color = c.text, modifier = Modifier.testTag("generated"))
                ProgressTrack((strength.score + 1) / 5f, Modifier.padding(top = 10.dp), peach = strength.score < 2)
                Text("${strength.label} · ${value.length} long", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("New", onClick = { value = gen.generate(o) })
                    Pill("Copy", onClick = { SecureClipboard.copy(context, "zv:password", value); snacks.show("Copied. Clears in 30 s") })
                    Pill("Use it", peach = true, onClick = {
                        if (onUse != null) onUse(value)
                        else {
                            app.pendingGeneratedPassword.value = value
                            nav.navigate("edit/login/0")
                        }
                    })
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Word passphrase", "Easier to type, still strong", o.passphrase) { o = o.copy(passphrase = it) }
                if (o.passphrase) {
                    Text("${o.words} words", color = c.text)
                    Slider(o.words.toFloat(), { o = o.copy(words = it.toInt()) }, valueRange = 3f..12f, steps = 8, colors = SliderDefaults.colors(thumbColor = c.violet5, activeTrackColor = c.violet5))
                } else {
                    Text("${o.length} characters", color = c.text)
                    Slider(o.length.toFloat(), { o = o.copy(length = it.toInt()) }, valueRange = 8f..64f, colors = SliderDefaults.colors(thumbColor = c.violet5, activeTrackColor = c.violet5))
                    SwitchRow("A–Z", null, o.upper) { o = o.copy(upper = it) }
                    SwitchRow("a–z", null, o.lower) { o = o.copy(lower = it) }
                    SwitchRow("0–9", null, o.digits) { o = o.copy(digits = it) }
                    SwitchRow("!@#", null, o.symbols) { o = o.copy(symbols = it) }
                    SwitchRow("Skip look-alikes", "No I, l, 1, O or 0", o.avoidLookAlikes) { o = o.copy(avoidLookAlikes = it) }
                }
            }
        }
    }
}

/** Reads a CSV exported from Google Password Manager or Apple Passwords, on the phone. */
@Composable
fun PasswordImportScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val c = Clay.colors
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var done by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        error = null
        importing = true
        scope.launch(Dispatchers.Main) {
            try {
                val text = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
                }
                if (text == null) { haptics(com.zeusvault.ui.theme.Haptic.ERROR); error = "Could not read that file"; return@launch }
                val rows = kotlinx.coroutines.withContext(Dispatchers.Default) { PasswordCsv.parse(text) }
                if (rows.isEmpty()) { haptics(com.zeusvault.ui.theme.Haptic.ERROR); error = "No logins found. Export a CSV from Google Password Manager or Apple Passwords."; return@launch }
                rows.forEach { r ->
                    s.records.save(RecordDraft(typeId = "login", fields = buildMap {
                        put("name", r.name); r.username?.let { put("username", it) }; r.url?.let { put("website", it) }; put("group", "Other")
                    }, secrets = mapOf("password" to r.password), notes = r.note))
                }
                app.refreshAll()
                haptics(com.zeusvault.ui.theme.Haptic.SUCCESS)
                done = rows.size
            } finally {
                importing = false
            }
        }
    }
    Screen("Import passwords", "Google Password Manager or Apple Passwords CSV", onBack = { nav.popBackStack() }) {
        if (done != null) {
            item { SuccessState("Imported $done logins", "Now delete the CSV file you exported: it is not encrypted.", "Done") { nav.popBackStack() } }
            return@Screen
        }
        item { Text("The file is read on this phone and never leaves it.", style = MaterialTheme.typography.bodyMedium, color = c.muted) }
        error?.let { msg -> item { com.zeusvault.ui.components.ErrorState("Import failed", msg, retryLabel = "Choose another CSV") { pick.launch(arrayOf("text/*", "text/csv", "*/*")) } } }
        item { ClayButton(if (importing) "Importing…" else "Choose CSV file", Modifier.fillMaxWidth(), busy = importing) { pick.launch(arrayOf("text/*", "text/csv", "*/*")) } }
    }
}

data class CsvLogin(val name: String, val url: String?, val username: String?, val password: String, val note: String?)

object PasswordCsv {
    fun split(line: String): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder(); var q = false; var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> q = !q
                ch == ',' && !q -> { out += sb.toString(); sb.clear() }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private fun splitRecords(text: String): List<String> {
        val records = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' && inQuotes && i + 1 < text.length && text[i + 1] == '"' -> { sb.append("\"\""); i++ }
                ch == '"' -> { inQuotes = !inQuotes; sb.append(ch) }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    if (sb.isNotBlank()) records += sb.toString()
                    sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        if (sb.isNotBlank()) records += sb.toString()
        return records
    }

    /** Google: name,url,username,password,note. Apple: Title,URL,Username,Password,Notes,OTPAuth. */
    fun parse(text: String): List<CsvLogin> {
        val lines = splitRecords(text)
        if (lines.isEmpty()) return emptyList()
        val h = split(lines.first()).map { it.trim().lowercase() }
        val iName = h.indexOfFirst { it == "name" || it == "title" }
        val iUrl = h.indexOfFirst { it == "url" }
        val iUser = h.indexOfFirst { it == "username" }
        val iPw = h.indexOfFirst { it == "password" }
        val iNote = h.indexOfFirst { it == "note" || it == "notes" }
        if (iPw < 0) return emptyList()
        return lines.drop(1).mapNotNull { l ->
            val c = split(l)
            val pw = c.getOrNull(iPw)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val url = c.getOrNull(iUrl)?.takeIf { it.isNotBlank() }
            val name = c.getOrNull(iName)?.takeIf { it.isNotBlank() } ?: url?.let { com.zeusvault.autofill.LoginMatcher.hostOf(it) } ?: "Login"
            CsvLogin(name, url, c.getOrNull(iUser)?.takeIf { it.isNotBlank() }, pw, c.getOrNull(iNote)?.takeIf { it.isNotBlank() })
        }
    }
}
