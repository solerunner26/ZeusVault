package com.zeusvault.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.importer.DocumentReader
import com.zeusvault.core.importer.ImportProblem
import com.zeusvault.core.importer.ImportSaver
import com.zeusvault.core.importer.TextExtract
import com.zeusvault.core.schema.Registry
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.BrandTile
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.SuccessState
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.plural
import com.zeusvault.ui.components.rememberBusy
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.Haptic
import com.zeusvault.ui.theme.rememberHaptics
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

private sealed interface ImportState {
    data object Choose : ImportState
    data class Reading(val name: String, val step: String) : ImportState
    data class Review(val name: String, val result: DocumentReader.Result) : ImportState
    data class Nothing(val name: String) : ImportState
    data class Failed(val message: String) : ImportState
    data class Done(val outcome: ImportSaver.Outcome) : ImportState
}

/**
 * Fill the vault from a file: a screenshot (a Google Keep note, a photo of a card), a PDF or a
 * Word file. Read on this phone, sorted into the right sections, checked by the person, saved.
 */
@Composable
fun ImportScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val busy = rememberBusy()
    val c = Clay.colors
    val all by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    var state by remember { mutableStateOf<ImportState>(ImportState.Choose) }
    var source by remember { mutableStateOf<Uri?>(null) }
    val chosen = remember { mutableStateMapOf<Int, Boolean>() }
    val touched = remember { mutableStateMapOf<Int, Boolean>() }

    suspend fun readText(name: String, text: String) {
        val result = DocumentReader.read(text)
        chosen.clear(); touched.clear()
        result.found.forEachIndexed { i, f -> chosen[i] = !ImportSaver.alreadyThere(f, all) }
        state = if (result.found.isEmpty()) ImportState.Nothing(name) else ImportState.Review(name, result)
        haptics(if (result.found.isEmpty()) Haptic.ERROR else Haptic.SUCCESS)
    }

    suspend fun read(uri: Uri) {
        source = uri
        try {
            val src = TextExtract.describe(context, uri)
            state = ImportState.Reading(src.name, "Opening the file")
            val text = TextExtract.text(context, uri, src.kind) { step -> state = ImportState.Reading(src.name, step) }
            readText(src.name, text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportProblem) {
            haptics(Haptic.ERROR); state = ImportState.Failed(e.message ?: "This file couldn't be read.")
        } catch (e: SecurityException) {
            haptics(Haptic.ERROR); state = ImportState.Failed("Zeus Vault lost permission to read this file. Share it again.")
        } catch (e: Exception) {
            android.util.Log.w("ZeusVault", "Import read failed: ${e.javaClass.simpleName}")
            haptics(Haptic.ERROR); state = ImportState.Failed("This file couldn't be read. It may be damaged or in a format Zeus Vault doesn't know.")
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) source = uri.also { state = ImportState.Reading("file", "Opening the file") } }
    // A file or note shared from another app (Google Keep, Files, Gmail) arrives here once unlocked.
    LaunchedEffect(Unit) {
        app.pendingImportText.value?.let { t -> app.pendingImportText.value = null; state = ImportState.Reading("shared note", "Reading the note"); readText("the shared note", t) }
        app.pendingImport.value?.let { u -> app.pendingImport.value = null; read(u) }
    }
    LaunchedEffect(source, state is ImportState.Reading) {
        val u = source
        if (u != null && state is ImportState.Reading && (state as ImportState.Reading).name == "file") read(u)
    }
    // The vault may finish loading after the file is read: untick what's already there, unless changed by hand.
    LaunchedEffect(all, state) {
        (state as? ImportState.Review)?.result?.found?.forEachIndexed { i, f -> if (touched[i] != true && ImportSaver.alreadyThere(f, all)) chosen[i] = false }
    }
    fun choose() { app.autoLock.suspended = true; pick.launch(TextExtract.MIME_TYPES) }

    Screen("Add from a file", "Screenshots, PDFs and Word files, read on this phone", onBack = { nav.popBackStack() }, bottomPadding = false) {
        when (val st = state) {
            ImportState.Choose -> {
                item {
                    ClayCard(Modifier.fillMaxWidth(), tone = Tone.HERO) {
                        IconBlob(ZIcons.Document, peach = true)
                        Spacer(Modifier.padding(6.dp))
                        Text("Let Zeus Vault file it for you", style = MaterialTheme.typography.titleLarge, color = c.onHero)
                        Text("Give it a screenshot of a Google Keep note, a photo of a card, a bank letter as PDF or a Word file. It finds cards, bank accounts, logins, UPI IDs and ID numbers, and puts each in its place. You check everything before it's saved.",
                            style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.88f), modifier = Modifier.padding(top = 6.dp))
                    }
                }
                item { ClayButton("Choose a file", Modifier.fillMaxWidth().testTag("choose_file"), icon = ZIcons.Plus) { choose() } }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        Text("From Google Keep", style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text("Open the note, tap the three dots, then Send, and pick Zeus Vault. Screenshots work too: share them from Photos.",
                            style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
                        Spacer(Modifier.padding(6.dp))
                        Text("Private by design", style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text("The file is read in memory on this phone and never copied. CVVs are never kept, even when the file has one.",
                            style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            is ImportState.Reading -> {
                item {
                    ClayCard(Modifier.fillMaxWidth().testTag("import_reading")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(26.dp), color = c.violet5, strokeWidth = 3.dp)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(st.step + "…", style = MaterialTheme.typography.titleMedium, color = c.text)
                                Text("On this phone. Nothing leaves it.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                            }
                        }
                    }
                }
                item { SkeletonRows(3) }
            }
            is ImportState.Review -> {
                val found = st.result.found
                item {
                    Text("Found ${plural(found.size, "thing")} in ${st.name}. Untick anything you don't want.",
                        style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
                if (st.result.cvvDropped) item {
                    ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH) {
                        Text("A CVV was in this file. Zeus Vault never stores CVVs, so it was left out.", style = MaterialTheme.typography.bodyMedium, color = c.text)
                    }
                }
                found.forEachIndexed { i, f ->
                    item {
                        val there = ImportSaver.alreadyThere(f, all)
                        val on = chosen[i] == true
                        val type = runCatching { Registry.type(f.typeId) }.getOrNull()
                        ClayCard(Modifier.fillMaxWidth().testTag("found_$i"), onClick = { chosen[i] = !on; touched[i] = true }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (f.fields["bank"] != null || f.fields["name"] != null) BrandTile(f.fields["bank"] ?: f.fields["name"], 40.dp, f.title)
                                else IconBlob(if (f.toProfile) ZIcons.Person else ZIcons.Vault, size = 40.dp, iconSize = 20.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(f.title.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium, color = c.text)
                                    Text(if (f.toProfile) "Goes to My profile" else "Goes to ${type?.category?.title ?: "your vault"} › ${type?.title ?: ""}",
                                        style = MaterialTheme.typography.bodySmall, color = c.muted)
                                }
                                Checkbox(on, { chosen[i] = it; touched[i] = true }, Modifier.semantics { contentDescription = "Save ${f.title}" },
                                    colors = CheckboxDefaults.colors(checkedColor = c.violet5))
                            }
                            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                f.shown.forEach { (k, v) ->
                                    Row { Text(k, Modifier.width(120.dp), style = MaterialTheme.typography.bodySmall, color = c.muted); Text(v, style = MaterialTheme.typography.bodyMedium, color = c.text) }
                                }
                            }
                            if (there) Row(Modifier.padding(top = 8.dp)) { Pill("Already in your vault", peach = true) }
                        }
                    }
                }
                item {
                    val n = chosen.count { it.value }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ClayButton(if (n == 0) "Nothing selected" else "Save ${plural(n, "item")}", Modifier.fillMaxWidth().testTag("save_import"), enabled = n > 0, busy = busy.active) {
                            busy.run {
                                val pick = found.filterIndexed { i, _ -> chosen[i] == true }
                                val outcome = ImportSaver.save(s, pick, all, "Added from ${st.name} on ${com.zeusvault.core.schema.Fmt.full(LocalDate.now())}")
                                app.refreshAll()
                                haptics(Haptic.SUCCESS)
                                state = ImportState.Done(outcome)
                            }
                        }
                        ClayButton("Choose another file", Modifier.fillMaxWidth(), secondary = true, enabled = !busy.active) { choose() }
                    }
                }
            }
            is ImportState.Nothing -> item {
                EmptyState(ZIcons.Search, "Nothing to file", "No card, bank account, login, UPI ID or ID number was found in ${st.name}. If it's a photo, try a sharper one with the text straight.",
                    "Choose another file") { choose() }
            }
            is ImportState.Failed -> {
                item { EmptyState(ZIcons.Warning, "Couldn't read that", st.message, if (source != null) "Try again" else "Choose a file") { source?.let { u -> state = ImportState.Reading("file", "Opening the file"); source = null; source = u } ?: choose() } }
                if (source != null) item { ClayButton("Choose another file", Modifier.fillMaxWidth(), secondary = true) { choose() } }
            }
            is ImportState.Done -> {
                val o = st.outcome
                val parts = listOfNotNull(
                    o.saved.size.takeIf { it > 0 }?.let { plural(it, "record") + " saved" },
                    o.profileFields.size.takeIf { it > 0 }?.let { plural(it, "ID number") + " added to My profile" },
                )
                item { SuccessState("All filed", parts.joinToString(" · ").ifEmpty { "Nothing new to save" }) }
                if (o.skipped.isNotEmpty()) item {
                    ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH) {
                        Text("Left out", style = MaterialTheme.typography.titleMedium, color = c.text)
                        o.skipped.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.text) }
                    }
                }
                o.saved.forEach { (id, title) ->
                    item { ClayCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("record/$id") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title.replaceFirstChar { it.uppercase() }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = c.text)
                            Text("Open", style = MaterialTheme.typography.labelLarge, color = c.violet5)
                        }
                    } }
                }
                item {
                    ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                        Text("Now delete the original", style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text("The screenshot, note or file isn't encrypted. Your details are safe in Zeus Vault now, so remove the copy in Google Keep, Photos or Files.",
                            style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ClayButton("Done", Modifier.fillMaxWidth().testTag("import_done")) { nav.popBackStack() }
                        ClayButton("Add from another file", Modifier.fillMaxWidth(), secondary = true) { state = ImportState.Choose; choose() }
                    }
                }
            }
        }
    }
}
