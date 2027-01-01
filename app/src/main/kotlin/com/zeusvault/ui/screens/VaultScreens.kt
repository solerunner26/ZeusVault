package com.zeusvault.ui.screens

import androidx.core.net.toUri
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.crypto.SecureClipboard
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.domain.MoneyLent
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.Repayment
import com.zeusvault.core.domain.Repayments
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.reports.PdfWriter
import com.zeusvault.core.reports.ReportBuilder
import com.zeusvault.core.reports.ReportDoc
import com.zeusvault.core.reports.ReportOptions
import com.zeusvault.core.reports.ReportSection
import com.zeusvault.core.schema.CardNetworks
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.FieldDef
import com.zeusvault.core.schema.FieldType
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.Registry
import com.zeusvault.core.schema.RecordType
import com.zeusvault.core.schema.Validators
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalAuth
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.BrandTile
import com.zeusvault.ui.components.CardFace
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.ConfirmDialog
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.Fab
import com.zeusvault.ui.components.HintBubble
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ProgressTrack
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.rememberDirty
import com.zeusvault.ui.components.SwitchRow
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.plural
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.Haptic
import com.zeusvault.ui.theme.rememberHaptics
import com.zeusvault.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun iconFor(c: Category) = when (c) {
    Category.FAMILY -> ZIcons.Family; Category.DOCUMENTS -> ZIcons.Document; Category.DIGITAL -> ZIcons.Globe
    Category.INSURANCE -> ZIcons.Shield; Category.BANKING -> ZIcons.Bank; Category.LOANS -> ZIcons.Loan
    Category.INVESTMENTS -> ZIcons.Chart; Category.PROPERTY -> ZIcons.Gold; Category.CONTACTS -> ZIcons.Contacts
    Category.PLANNING -> ZIcons.Planning; Category.PASSWORDS -> ZIcons.Key; Category.SUBSCRIPTIONS -> ZIcons.Repeat
    Category.LENT -> ZIcons.Handshake; Category.EDUCATION -> ZIcons.Book
}

fun routeFor(c: Category) = when (c) {
    Category.PASSWORDS -> "passwords"; Category.SUBSCRIPTIONS -> "subscriptions"; Category.LENT -> "lent"
    else -> "category/${c.name}"
}

/** Grid of the categories, each with an icon, a record count and a soft progress ring for the booklet checklist. */
@Composable
fun VaultScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val orderPref by remember(s) { s.prefs.observe("vault_order") }.collectAsStateWithLifecycle(null)
    var reordering by remember { mutableStateOf(false) }
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val wishes by remember(s) { s.lists.wishes() }.collectAsStateWithLifecycle(emptyList())
    val shop by remember(s) { s.lists.shop() }.collectAsStateWithLifecycle(emptyList())
    val list = records
    fun count(cat: Category) = list?.count { it.type.category == cat } ?: 0
    // Booklet checklist progress: share of a category's record types that have at least one record.
    fun progress(cat: Category): Float {
        val types = Registry.inCategory(cat)
        if (types.isEmpty() || list == null) return 0f
        return types.count { t -> list.any { it.type.id == t.id } } / types.size.toFloat()
    }
    val sub: Map<Category, String> = mapOf(
        Category.BANKING to listOf("bank_account" to "account", "credit_card" to "card", "locker" to "locker", "upi_id" to "UPI ID").map { (t, l) -> plural(list?.count { it.type.id == t } ?: 0, l) }.joinToString(" · "),
    )
    val defaultOrder = Category.booklet.drop(1).flatMap { if (it == Category.DOCUMENTS) listOf(it, Category.EDUCATION) else listOf(it) } + listOf(Category.PASSWORDS, Category.SUBSCRIPTIONS, Category.LENT)
    val ordered = VaultOrder.apply(orderPref, defaultOrder)
    val hiddenPref by remember(s) { s.prefs.observe(VaultOrder.HIDDEN) }.collectAsStateWithLifecycle(null)
    val nudgePref by remember(s) { s.prefs.observe(VaultOrder.NUDGE) }.collectAsStateWithLifecycle(null)
    val hidden = VaultOrder.hidden(hiddenPref)
    // Mediclaim is its own section, shown right after Insurance.
    val tiles: List<String> = listOf(Category.BANKING.name) + ordered.flatMap { if (it == Category.INSURANCE) listOf(it.name, VaultOrder.MEDICLAIM) else listOf(it.name) }
    val healthCount = list?.count { it.type.id == "health_insurance" || it.type.id == "health_claim" } ?: 0
    fun countKey(k: String) = if (k == VaultOrder.MEDICLAIM) healthCount else Category.valueOf(k).let { count(it) }
    val visible = tiles.filter { it !in hidden }
    Screen("Vault", list?.let { "${plural(it.size, "record")} in ${visible.size + 1} sections" } ?: "Opening your vault…", onRefresh = { app.refreshAll() }, actions = {
        IconAction(if (reordering) ZIcons.Check else ZIcons.Filter, if (reordering) "Done" else "Arrange and hide sections") { reordering = !reordering }
        Spacer(Modifier.width(8.dp))
        IconAction(ZIcons.Plus, "Add a record") { nav.navigate("add") }
    }) {
        if (list == null) { item { SkeletonRows() }; return@Screen }
        if (reordering) {
            item { Text("Move the sections you use most to the top. Switch off the ones you don't use; their records stay safe and searchable.", style = MaterialTheme.typography.bodyMedium, color = c.muted) }
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("hide_list")) {
                    Text("Show in the Vault", style = MaterialTheme.typography.titleMedium, color = c.text)
                    tiles.forEach { k ->
                        val title = if (k == VaultOrder.MEDICLAIM) "Mediclaim" else Category.valueOf(k).title
                        Box(Modifier.testTag("show_$k")) {
                            SwitchRow(title, plural(countKey(k), "record"), k !in hidden) { on ->
                                scope.launch(Dispatchers.Main) { s.prefs.put(VaultOrder.HIDDEN, VaultOrder.encodeHidden(if (on) hidden - k else hidden + k)) }
                            }
                        }
                    }
                }
            }
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("reorder_list")) {
                    ordered.forEachIndexed { i, cat ->
                        RecordRow(cat.title, plural(count(cat), "record"), icon = iconFor(cat)) {
                            IconAction(ZIcons.Back, "Move ${cat.title} up", Modifier.graphicsLayer { rotationZ = 90f }) {
                                if (i > 0) scope.launch(Dispatchers.Main) { s.prefs.put("vault_order", VaultOrder.encode(VaultOrder.move(ordered, i, i - 1))) }
                            }
                            Spacer(Modifier.width(6.dp))
                            IconAction(ZIcons.Back, "Move ${cat.title} down", Modifier.graphicsLayer { rotationZ = -90f }) {
                                if (i < ordered.lastIndex) scope.launch(Dispatchers.Main) { s.prefs.put("vault_order", VaultOrder.encode(VaultOrder.move(ordered, i, i + 1))) }
                            }
                        }
                    }
                }
            }
            item { Pill("Reset to the booklet order", onClick = { scope.launch(Dispatchers.Main) { s.prefs.remove("vault_order") } }) }
            return@Screen
        }
        val unused = VaultOrder.unused(visible.filter { it != Category.BANKING.name }.associateWith { countKey(it) }, list.size, nudgePref, LocalDate.now())
        if (unused.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth().testTag("hide_nudge"), tone = Tone.VIOLET_TINT) {
                Text("Tidy up your Vault", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("You haven't used ${unused.joinToString(", ") { if (it == VaultOrder.MEDICLAIM) "Mediclaim" else Category.valueOf(it).title }} yet. Hide them to keep the Vault short. You can show them again from the sections button.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton("Hide them", Modifier.weight(1f).testTag("hide_unused")) { scope.launch(Dispatchers.Main) { s.prefs.put(VaultOrder.HIDDEN, VaultOrder.encodeHidden(hidden + unused)) } }
                    ClayButton("Not now", Modifier.weight(1f), secondary = true) { scope.launch(Dispatchers.Main) { s.prefs.put(VaultOrder.NUDGE, LocalDate.now().toString()) } }
                }
            }
        }
        if (Category.BANKING.name in visible) item {
            ClayCard(Modifier.fillMaxWidth().testTag("tile_BANKING"), tone = Tone.HERO, onClick = { nav.navigate("category/BANKING") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBlob(ZIcons.Bank)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Banking", style = MaterialTheme.typography.headlineSmall, color = c.onHero)
                        Text(sub[Category.BANKING] ?: "", style = MaterialTheme.typography.bodySmall, color = c.onHero.copy(alpha = 0.85f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.filter { it.type.category == Category.BANKING }.mapNotNull { r -> r.type.brandKey?.let { r[it] } }.map { Brands.match(it)?.key ?: it }.distinct().take(5)
                        .forEach { BrandTile(it, 34.dp) }
                }
            }
        }
        visible.filter { it != Category.BANKING.name }.chunked(2).forEach { pair ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    pair.forEach { key ->
                        if (key == VaultOrder.MEDICLAIM) {
                            ClayCard(Modifier.weight(1f).height(150.dp).testTag("tile_MEDICLAIM"), tone = Tone.VIOLET_TINT, onClick = { nav.navigate("mediclaim") }, clickLabel = "Open Mediclaim") {
                                IconBlob(ZIcons.Shield, size = 42.dp, iconSize = 21.dp)
                                Spacer(Modifier.weight(1f))
                                Text("Mediclaim", style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1)
                                Text(if (healthCount == 0) "Add your health cover" else plural(healthCount, "record"), style = MaterialTheme.typography.bodySmall, color = c.muted)
                            }
                            return@forEach
                        }
                        val cat = Category.valueOf(key)
                        ClayCard(Modifier.weight(1f).height(150.dp).testTag("tile_${cat.name}"), tone = if (cat.ordinal % 3 == 1) Tone.PEACH else Tone.PLAIN, onClick = { nav.navigate(routeFor(cat)) }, clickLabel = "Open ${cat.title}") {
                            Row {
                                IconBlob(iconFor(cat), peach = cat.ordinal % 2 == 1, size = 42.dp, iconSize = 21.dp)
                                Spacer(Modifier.weight(1f))
                                if (cat in Category.booklet) com.zeusvault.ui.components.Ring(progress(cat), 30.dp, 5.dp, description = "Booklet checklist progress")
                            }
                            Spacer(Modifier.weight(1f))
                            Text(cat.title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plural(count(cat), "record"), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("lists") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBlob(ZIcons.Cart, peach = true, size = 42.dp, iconSize = 21.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Lists", style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text("Wishlist ${wishes.count { it.status == "WAITING" }}, shop ${shop.count { !it.done }}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
            }
        }
    }
}

private val planningPages = listOf(
    Triple("For your family", "Emergency action sheet", "planning/emergency"),
    Triple("For your family", "Nominations and nominee check", "planning/nominations"),
    Triple("Money check", "Assets, liabilities and net worth trend", "planning/assets"),
    Triple("Money check", "Payments and renewals", "calendar"),
    Triple("Money check", "Monthly cash flow", "planning/cashflow"),
    Triple("Review", "Annual review", "planning/review"),
    Triple("Review", "Change log", "planning/changelog"),
)

@Composable
fun CategoryScreen(cat: Category) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val records by remember(s, cat) { s.records.byCategory(cat) }.collectAsStateWithLifecycle(null)
    var sort by remember { mutableStateOf("Name") }
    var person by remember { mutableStateOf<String?>(null) }
    val people by remember(s) { s.records.people() }.collectAsStateWithLifecycle(emptyMap())
    val files by remember(s) { s.db.attachments().allFlow() }.collectAsStateWithLifecycle(emptyList())
    val withFiles = remember(files) { files.mapNotNull { it.recordId }.toSet() }
    val list = records
    if (cat == Category.EDUCATION) { EducationScreen(list, people, files); return }
    Screen(cat.title, "${plural(list?.size ?: 0, "record")} · ${cat.blurb}", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }, actions = { IconAction(ZIcons.Plus, "Add to ${cat.title}") { nav.navigate("add/${cat.name}") } }) {
        if (cat == Category.PLANNING) {
            planningPages.groupBy { it.first }.forEach { (group, pages) ->
                item { SectionHeader(group) }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        pages.forEach { (_, title, route) -> RecordRow(title, null, icon = ZIcons.Planning, onClick = { nav.navigate(route) }) }
                    }
                }
            }
        }
        if (list == null) { item { SkeletonRows() }; return@Screen }
        if (cat == Category.INSURANCE) item {
            // Mediclaim has its own page: family cover, renewals, who's covered and claims.
            val health = list.filter { it.type.id == "health_insurance" }
            val soonest = health.mapNotNull { r -> com.zeusvault.core.schema.Fmt.date(r["next_due"])?.let { r to it } }.minByOrNull { it.second }
            ClayCard(Modifier.fillMaxWidth().testTag("mediclaim_entry"), tone = Tone.VIOLET_TINT, onClick = { nav.navigate("mediclaim") }, clickLabel = "Open Mediclaim") {
                RecordRow(
                    "Mediclaim", if (health.isEmpty()) "Add your health policy, or read it from its PDF"
                        else listOfNotNull(plural(health.size, "policy", "policies"), soonest?.let { com.zeusvault.core.schema.Mediclaim.renewalText(it.first["next_due"]) }).joinToString(" · "),
                    icon = ZIcons.Shield, subtitlePeach = soonest?.let { com.zeusvault.core.schema.Mediclaim.renewal(it.first["next_due"]) in setOf(com.zeusvault.core.schema.Mediclaim.Renewal.SOON, com.zeusvault.core.schema.Mediclaim.Renewal.URGENT, com.zeusvault.core.schema.Mediclaim.Renewal.LAPSED) } == true,
                    onClick = { nav.navigate("mediclaim") },
                )
            }
        }
        if (cat == Category.DOCUMENTS) item {
            ClayCard(Modifier.fillMaxWidth().testTag("add_document"), tone = Tone.VIOLET_TINT) {
                Text("Add a document", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Scan it (both sides for Aadhaar, PAN and licences) or pick a photo or PDF. The app works out what it is and whose, on this phone.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton("Scan", Modifier.weight(1f)) { nav.navigate("scan/0/newdoc") }
                    ClayButton("Photo or PDF", Modifier.weight(1f), secondary = true) { nav.navigate("scan/0/newdoc_import") }
                }
                Spacer(Modifier.height(4.dp))
                Pill("Or type the details", onClick = { nav.navigate("edit/document_location/0") })
            }
        }
        if (cat != Category.PLANNING) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow(listOf("Name", "Date", "Amount"), sort) { sort = it }
                val holders = list.mapNotNull { r -> (r.belongsTo ?: r.type.holderKey?.let { r[it] }) }.distinct()
                if (holders.size > 1) ChipRow(listOf("Everyone") + holders.map { People.display(it, people) }, person?.let { People.display(it, people) } ?: "Everyone") { sel ->
                    person = holders.firstOrNull { People.display(it, people) == sel }
                }
            }
        }
        val types = Registry.inCategory(cat)
        if (list.isEmpty() && cat != Category.PLANNING) {
            item { EmptyState(iconFor(cat), "Nothing in ${cat.title} yet", cat.blurb, "Add the first one") { nav.navigate("add/${cat.name}") } }
        }
        types.groupBy { it.section }.forEach { (section, ts) ->
            val inSection = list.filter { r -> r.type in ts && (person == null || r.belongsTo == person || r.type.holderKey?.let { r[it] } == person) }
                .let { l ->
                    when (sort) {
                        "Date" -> l.sortedByDescending { it.updatedAt }
                        "Amount" -> l.sortedByDescending { r -> r.type.valueKeys.firstNotNullOfOrNull { r.money(it) } ?: r.money("premium") ?: r.money("amount") ?: BigDecimal.ZERO }
                        else -> l.sortedBy { it.title.lowercase() }
                    }
                }
            if (inSection.isEmpty() && list.isNotEmpty()) return@forEach
            if (inSection.isEmpty()) return@forEach
            item { SectionHeader(section, inSection.size, "Add") { nav.navigate(if (ts.size == 1) "edit/${ts[0].id}/0" else "add/${cat.name}") } }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    inSection.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        RecordRow(
                            r.title, r.subtitle, brand = r.type.brandKey?.let { r[it] }, icon = if (r.type.brandKey == null) iconFor(cat) else null,
                            trailing = r.type.valueKeys.firstNotNullOfOrNull { r.money(it) }?.let { Fmt.compact(it) } ?: r.money("premium")?.let { Fmt.money(it) },
                            subtitlePeach = r.subtitle.startsWith("Expired") || r.subtitle.contains("No nominee"),
                            onClick = { nav.navigate("record/${r.id}") },
                        )
                    }
                }
            }
        }
        if (cat == Category.DOCUMENTS && list.isNotEmpty()) {
            val docs = list.filter { it.type.id == "document_location" }
            val scanned = docs.count { it.id in withFiles }
            item {
                ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                    Text("Digital copies", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text(if (scanned == docs.size) "Every document has its scan or file" else "$scanned of ${docs.size} have a scan or file. Open one to add it.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    Spacer(Modifier.height(8.dp))
                    ProgressTrack(if (docs.isEmpty()) 0f else scanned / docs.size.toFloat())
                }
            }
        }
    }
}

/** Pick a record type, grouped by category; singletons that exist open their record instead. */
@Composable
fun AddPicker(cat: Category?) {
    val nav = LocalNav.current
    val s = LocalSession.current
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    val cats = if (cat != null) listOf(cat) else Category.entries
    Screen(if (cat != null) "Add to ${cat.title}" else "Add a record", "Pick what you want to save", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("add_from_file"), tone = Tone.VIOLET_TINT, onClick = { nav.navigate("import") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBlob(ZIcons.Document, size = 44.dp, iconSize = 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Add from a file", style = MaterialTheme.typography.titleMedium, color = Clay.colors.text)
                        Text("A screenshot, PDF or Word file: cards, accounts, logins and IDs are filed for you", style = MaterialTheme.typography.bodySmall, color = Clay.colors.muted)
                    }
                }
            }
        }
        cats.forEach { c ->
            val types = Registry.inCategory(c)
            if (cat == null) item { SectionHeader(c.title) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    types.forEach { t ->
                        val existing = if (t.single) records.firstOrNull { it.type.id == t.id } else null
                        RecordRow(t.title, if (existing != null) "Already added, tap to open" else t.fields.filter { !it.more }.take(3).joinToString(", ") { it.label.lowercase() }.replaceFirstChar { it.uppercase() } + "…", icon = iconFor(c), onClick = {
                            nav.navigate(if (existing != null) "record/${existing.id}" else "edit/${t.id}/0") { popUpTo("add") { inclusive = true } }
                        })
                    }
                }
            }
        }
    }
}

private fun displayValue(f: FieldDef, v: String, people: Map<String, String>, records: List<VaultRecord>): String = when (f.type) {
    FieldType.MONEY -> Fmt.money(v)
    FieldType.DATE -> Fmt.full(v)
    FieldType.PERCENT -> "$v%"
    FieldType.YES_NO -> if (v == "true") "Yes" else "No"
    FieldType.PERSON, FieldType.PEOPLE -> People.display(v, people)
    FieldType.LINK -> People.id(v)?.let { id -> records.firstOrNull { it.id == id }?.title } ?: v
    FieldType.DAY_OF_MONTH -> v.toIntOrNull()?.let { Fmt.ordinal(it) } ?: v
    FieldType.NUMBER -> if (f.key == "weight") "$v g" else v
    else -> if (f.check == com.zeusvault.core.schema.Check.AADHAAR) Validators.maskAadhaar(v) else v
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordDetail(id: Long) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val haptics = rememberHaptics()
    val record by remember(s, id) { s.records.observe(id) }.collectAsStateWithLifecycle(null)
    val all by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    val secrets by remember(s) { s.records.secretKeys() }.collectAsStateWithLifecycle(emptyMap())
    val attachments by remember(s, id) { s.db.attachments().forRecord(id) }.collectAsStateWithLifecycle(emptyList())
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    val shownPrivate = remember { mutableStateMapOf<String, Boolean>() }
    val revealed = remember { mutableStateMapOf<String, String>() }
    var confirmDelete by remember { mutableStateOf(false) }
    var pdfPassword by remember { mutableStateOf<String?>(null) }
    var addRepayment by remember { mutableStateOf(false) }
    val r = record ?: run {
        Screen("", onBack = { nav.popBackStack() }) { item { SkeletonRows() } }
        return
    }
    val people = remember(all) { s.records.peopleOf(all) }
    val stored = secrets[id] ?: emptySet()

    // Revealed secrets hide again after 30 seconds.
    LaunchedEffect(revealed.keys.toSet()) { if (revealed.isNotEmpty()) { delay(30_000); revealed.clear() } }

    fun reveal(key: String, thenCopy: Boolean) = auth.withFieldKey("Reveal ${r.type.field(key)?.label ?: "secret"}") { priv ->
        if (priv == null) return@withFieldKey
        val cipher = s.records.secretCipher(id, key) ?: return@withFieldKey
        val v = runCatching { s.records.decryptSecret(id, key, cipher, priv) }.getOrNull() ?: return@withFieldKey
        if (thenCopy) { SecureClipboard.copy(context, "zv:${r.title}", v); snacks.show("Copied. Clears in 30 s") } else revealed[key] = v
        haptics(Haptic.SUCCESS)
    }

    val due = remember(r) { com.zeusvault.core.domain.DueEngine.compute(listOf(r), emptyList(), emptyList(), emptyList(), emptyList(), LocalDate.now(), System.currentTimeMillis()).firstOrNull { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), it.date) <= 30 } }
    val backLinks = all.filter { o -> o.id != id && o.type.fields.any { f -> (f.type == FieldType.LINK && o[f.key] == People.link(id)) } }
    val loginFor = all.filter { it.type.id == "login" && it["linked"] == People.link(id) }

    Screen(r.title, listOfNotNull(r.type.title, r.subtitle.takeIf { it.isNotBlank() }).joinToString(" · "), onBack = { nav.popBackStack() }, actions = {
        IconAction(ZIcons.Edit, "Edit") { nav.navigate("edit/${r.type.id}/$id") }
    }) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.type.brandKey != null) BrandTile(r[r.type.brandKey], 64.dp, r.title) else IconBlob(iconFor(r.type.category), size = 64.dp, iconSize = 30.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.refCode, style = MaterialTheme.typography.labelMedium, color = c.violet5)
                    due?.let { Pill("${it.what.replaceFirstChar { ch -> ch.uppercase() }} ${Fmt.relative(it.date, LocalDate.now()).lowercase()}", peach = true) }
                    if (loginFor.isNotEmpty()) Pill("Login saved", onClick = { nav.navigate("record/${loginFor.first().id}") })
                }
                IconAction(if (r.pinned) ZIcons.Star else ZIcons.Star, if (r.pinned) "Unpin" else "Pin to Home", tint = if (r.pinned) c.peach5 else c.muted) { scope.launch(Dispatchers.Main) { s.records.togglePin(id) } }
            }
        }
        if (r.type.id == "credit_card" || r.type.id == "debit_card") item {
            CardFace(r[r.type.brandKey ?: "bank"], r["network"], r["last4"], People.display(r["holder"] ?: "", people), r["valid_till"])
        }
        if (r.type.id == "money_lent") item {
            val st = MoneyLent.status(r, LocalDate.now())
            ClayCard(Modifier.fillMaxWidth(), tone = if (st.overdue) Tone.PEACH else Tone.VIOLET_TINT) {
                Text(st.label, style = MaterialTheme.typography.titleSmall, color = if (st.overdue) c.peachInk else c.violet5)
                Text(Fmt.money(st.outstanding), style = MaterialTheme.typography.headlineLarge.tabular, color = c.text)
                Text(if (st.borrowed) "You still owe" else "Still owed to you", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                ProgressTrack(if (st.lent.signum() == 0) 0f else (st.repaid.toFloat() / (st.lent + st.interest).toFloat()))
                Spacer(Modifier.height(8.dp))
                ClayButton("Add a repayment", secondary = true) { addRepayment = true }
            }
        }
        listOf(false, true).forEach { moreGroup ->
            val fs = r.type.fields.filter { it.more == moreGroup && (r[it.key] != null || it.key in stored) && it.type != FieldType.REPAYMENTS }
            if (fs.isEmpty()) return@forEach
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    if (moreGroup) Text("More details", style = MaterialTheme.typography.titleSmall, color = c.muted)
                    fs.forEach { f ->
                        val raw = r[f.key]
                        when {
                            f.secret -> FieldLine(f.label, revealed[f.key] ?: "••••••••", mono = true) {
                                IconAction(if (revealed.containsKey(f.key)) ZIcons.EyeOff else ZIcons.Eye, if (revealed.containsKey(f.key)) "Hide ${f.label}" else "Reveal ${f.label}") {
                                    if (revealed.containsKey(f.key)) revealed.remove(f.key) else reveal(f.key, false)
                                }
                                Spacer(Modifier.width(8.dp))
                                IconAction(ZIcons.Copy, "Copy ${f.label}") { reveal(f.key, true) }
                            }
                            f.private && raw != null -> FieldLine(f.label, if (shownPrivate[f.key] == true) raw else "•••• " + raw.filter { !it.isWhitespace() }.takeLast(if (f.check == com.zeusvault.core.schema.Check.AADHAAR) 4 else 4), mono = true) {
                                IconAction(if (shownPrivate[f.key] == true) ZIcons.EyeOff else ZIcons.Eye, "Show ${f.label}") { shownPrivate[f.key] = !(shownPrivate[f.key] ?: false) }
                                Spacer(Modifier.width(8.dp))
                                IconAction(ZIcons.Copy, "Copy ${f.label}") { SecureClipboard.copy(context, "zv:${f.label}", raw); snacks.show("Copied. Clears in 30 s") }
                            }
                            raw != null -> FieldLine(f.label, displayValue(f, raw, people, all)) {
                                when (f.type) {
                                    FieldType.PHONE -> IconAction(ZIcons.Phone, "Call") { context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$raw".toUri())) }
                                    FieldType.EMAIL -> IconAction(ZIcons.Mail, "Email") { runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$raw".toUri())) } }
                                    FieldType.LINK -> People.id(raw)?.let { lid -> IconAction(ZIcons.Chevron, "Open linked record") { nav.navigate("record/$lid") } }
                                    FieldType.PERSON -> People.id(raw)?.let { lid -> IconAction(ZIcons.Chevron, "Open person") { nav.navigate("record/$lid") } }
                                    else -> if ((f.check != null && f.check !in setOf(com.zeusvault.core.schema.Check.DAY_OF_MONTH, com.zeusvault.core.schema.Check.MONTH_YEAR)) || f.key.endsWith("_no") || f.key == "ifsc" || f.key == "upi") {
                                        IconAction(ZIcons.Copy, "Copy ${f.label}") { SecureClipboard.copy(context, "zv:${f.label}", raw, sensitive = false); snacks.show("Copied") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val customDefs = CustomFields.parse(r["custom"])
        if (customDefs.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Custom fields", style = MaterialTheme.typography.titleSmall, color = c.muted)
                customDefs.forEach { d ->
                    if (d.secret) FieldLine(d.label, revealed[d.key] ?: "••••••••", mono = true) {
                        IconAction(if (revealed.containsKey(d.key)) ZIcons.EyeOff else ZIcons.Eye, "Reveal ${d.label}") { if (revealed.containsKey(d.key)) revealed.remove(d.key) else reveal(d.key, false) }
                        Spacer(Modifier.width(8.dp))
                        IconAction(ZIcons.Copy, "Copy ${d.label}") { reveal(d.key, true) }
                    } else r[d.key]?.let { v -> FieldLine(d.label, v) { IconAction(ZIcons.Copy, "Copy ${d.label}") { SecureClipboard.copy(context, "zv:${d.label}", v); snacks.show("Copied. Clears in 30 s") } } }
                }
            }
        }
        val hasSecrets = stored.isNotEmpty() || customDefs.any { it.secret }
        if (hasSecrets && settings?.hintsShown?.contains("reveal") == false) item {
            HintBubble("Tap the eye to reveal. It hides again after 30 seconds. Copied values clear from the clipboard after 30 seconds too.") {
                scope.launch(Dispatchers.Main) { app.settings.update { it.copy(hintsShown = it.hintsShown + "reveal") } }
            }
        }
        if (r.type.id == "money_lent") {
            val reps = Repayments.parse(r["repayments"])
            if (reps.isNotEmpty()) item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Text("Repayments", style = MaterialTheme.typography.titleSmall, color = c.muted)
                    reps.forEach { p -> FieldLine(Fmt.full(p.date), Fmt.money(p.amount)) {} }
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                r.belongsTo?.let { FieldLine("Belongs to", People.display(it, people)) {} }
                r.docLocation?.let { FieldLine("Paper original kept at", it) {} }
                FieldLine("Last checked", r.lastChecked?.let { Fmt.full(it) } ?: "Never") { Pill("Mark checked", onClick = { scope.launch(Dispatchers.Main) { s.records.markChecked(id); snacks.show("Marked checked") } }) }
                r.nextReview?.let { FieldLine("Next review", Fmt.full(it)) {} }
                r.notes?.let { FieldLine("Notes", it) {} }
                if (r.tags.isNotEmpty()) FieldLine("Tags", r.tags.joinToString(", ")) {}
            }
        }
        val docLike = r.type.id == "document_location" || r.type.id == "certificate"
        val scanKind = when {
            r.type.id.endsWith("_card") -> "card"
            r.type.id == "document_location" && com.zeusvault.core.schema.Documents.hasTwoSides(r["document"]) -> "id"
            else -> "document"
        }
        val files = attachments.filter { it.name != com.zeusvault.core.session.AppContainer.PROFILE_PHOTO }
        if (docLike && files.isEmpty()) item {
            ClayCard(Modifier.fillMaxWidth().testTag("add_document_file"), tone = Tone.VIOLET_TINT) {
                Text("Add the ${if (r.type.id == "certificate") "certificate" else "document"}", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(
                    if (scanKind == "id") "Scan the front, then the back. They are kept encrypted and shared together as one image or PDF."
                    else "Scan it with the camera or pick a photo or PDF. It is kept encrypted, never in your gallery.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton("Scan", Modifier.weight(1f)) { nav.navigate("scan/$id/$scanKind") }
                    ClayButton("Photo or PDF", Modifier.weight(1f), secondary = true) { nav.navigate("scan/$id/import") }
                }
            }
        }
        item { SectionHeader(if (docLike) "Scans and files" else "Attachments", files.size) }
        item {
            val hintKey = "scan"
            val showHint = settings?.hintsShown?.contains(hintKey) == false
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    attachments.filter { it.name != com.zeusvault.core.session.AppContainer.PROFILE_PHOTO }.groupBy { it.groupId ?: it.id.toString() }.forEach { (_, pages) ->
                        val a = pages.first()
                        Pill("${a.name}${if (pages.size > 1) " · ${pages.size} pages" else ""}", onClick = { nav.navigate("viewer/${a.id}") })
                    }
                    Pill("+ Scan", onClick = { nav.navigate("scan/$id/$scanKind") })
                    Pill("+ Photo or PDF", onClick = { nav.navigate("scan/$id/import") })
                }
                if (showHint) HintBubble("Scan cards and papers here. Scans stay encrypted, never in your gallery.") {
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(hintsShown = it.hintsShown + hintKey) } }
                }
            }
        }
        if (backLinks.isNotEmpty()) {
            item { SectionHeader("Linked records", backLinks.size) }
            item { ClayCard(Modifier.fillMaxWidth()) { backLinks.forEach { o -> RecordRow(o.title, o.type.title, brand = o.type.brandKey?.let { o[it] }, onClick = { nav.navigate("record/${o.id}") }) } } }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ClayButton("Share as PDF", secondary = true, icon = ZIcons.Pdf) { pdfPassword = "" }
                ClayButton("Delete", peach = true, icon = ZIcons.Trash) { confirmDelete = true }
            }
        }
    }

    if (addRepayment) RepaymentDialog(onDismiss = { addRepayment = false }) { date, amount ->
        addRepayment = false
        scope.launch(Dispatchers.Main) {
            val list = Repayments.parse(r["repayments"]) + Repayment(date, amount)
            s.records.setField(id, "repayments", Repayments.encode(list))
            snacks.show("Repayment added")
        }
    }

    if (confirmDelete) {
        val due2 = com.zeusvault.core.domain.DueEngine.compute(listOf(r), emptyList(), emptyList(), emptyList(), emptyList(), LocalDate.now(), 0).size
        ConfirmDialog(
            "Delete ${r.title}?",
            listOfNotNull(if (due2 > 0) "Its $due2 reminder${if (due2 > 1) "s go" else " goes"} too." else null, if (attachments.isNotEmpty()) "${attachments.size} attachments go too." else null, "You can undo for 10 seconds.").joinToString(" "),
            "Delete",
            onConfirm = {
                confirmDelete = false
                scope.launch(Dispatchers.Main) {
                    val snap = s.records.delete(id) ?: return@launch
                    nav.popBackStack()
                    snacks.undo("${r.title} deleted", onUndo = { s.records.restore(snap); app.refreshAll() }, onTimeout = { snap.attachments.forEach { s.files.delete(it.fileName) }; app.refreshAll() })
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
    pdfPassword?.let { pw ->
        PdfPasswordDialog(pw, onChange = { pdfPassword = it }, onDismiss = { pdfPassword = null }) { password ->
            pdfPassword = null
            auth.request("Create a locked PDF") { u ->
                if (u == null) return@request
                com.zeusvault.core.crypto.Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                scope.launch(Dispatchers.Main) {
                    val bytes = withContext(Dispatchers.Default) {
                        val doc = ReportDoc(r.title, r.type.title, listOf(ReportSection(r.type.category.title, listOf(ReportBuilder.recordBlock(r, people, ReportOptions())))))
                        PdfWriter.write(context, doc, password)
                    }
                    sharePdf(context, app, bytes, r.title)
                }
            }
        }
    }
}

@Composable
fun FieldLine(label: String, value: String, mono: Boolean = false, trailing: @Composable () -> Unit) {
    val c = Clay.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = c.muted)
            Text(value, style = if (mono) MaterialTheme.typography.titleMedium.tabular else MaterialTheme.typography.titleMedium, color = c.text)
        }
        trailing()
    }
}

/** Any file to the share sheet via a private cache file that is deleted on the next share. */
fun shareFile(context: android.content.Context, app: com.zeusvault.core.session.AppContainer, bytes: ByteArray, name: String, ext: String, mime: String) {
    val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
    val f = java.io.File(dir, name.replace(Regex("[^A-Za-z0-9 ]"), "").trim().ifEmpty { "Zeus Vault" } + "." + ext)
    f.writeBytes(bytes)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    app.autoLock.suspended = true
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
}

/** Saves a PDF to the share sheet via a private cache file that is deleted on the next share. */
fun sharePdf(context: android.content.Context, app: com.zeusvault.core.session.AppContainer, bytes: ByteArray, name: String) {
    val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
    val f = java.io.File(dir, name.replace(Regex("[^A-Za-z0-9 ]"), "").trim().ifEmpty { "Zeus Vault" } + ".pdf")
    f.writeBytes(bytes)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    app.autoLock.suspended = true
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Save or share PDF"))
}

@Composable
fun PdfPasswordDialog(value: String, onChange: (String) -> Unit, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Clay.colors.surface,
        title = { Text("PDF password", color = Clay.colors.text) },
        text = {
            Column {
                Text("Asked each time and never stored. Share it separately.", style = MaterialTheme.typography.bodySmall, color = Clay.colors.muted)
                Spacer(Modifier.height(8.dp))
                ClayField("Password", value, onChange, secret = true, error = if (value.isNotEmpty() && value.length < 6) "Use at least 6 characters" else null)
            }
        },
        confirmButton = { ClayButton("Create", enabled = value.length >= 6) { onOk(value) } },
        dismissButton = { ClayButton("Cancel", secondary = true, onClick = onDismiss) },
    )
}

@Composable
private fun RepaymentDialog(onDismiss: () -> Unit, onAdd: (LocalDate, BigDecimal) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = Clay.colors.surface,
        title = { Text("Add a repayment", color = Clay.colors.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClayField("Amount", amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, keyboard = KeyboardType.Decimal, prefix = "₹")
                com.zeusvault.ui.components.DateField("Date", date, { date = it }, error = Fmt.dateError(date).takeIf { date.length >= 10 })
            }
        },
        confirmButton = {
            val d = Fmt.date(date); val a = Fmt.parseMoney(amount)
            ClayButton("Add", enabled = d != null && a != null && a.signum() > 0) { onAdd(d!!, a!!) }
        },
        dismissButton = { ClayButton("Cancel", secondary = true, onClick = onDismiss) },
    )
}

// ---------------------------------------------------------------- Add / edit

private fun parsePrefill(p: String?): Map<String, String> = com.zeusvault.ui.NavArgs.parsePrefill(p)

/**
 * One scrolling form per record type, with the most used fields open and "More details" for the
 * rest. Checked as you type; save, save and add another, discard.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordEdit(typeId: String, id: Long, prefill: String?) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val haptics = rememberHaptics()
    val type = remember(typeId) { Registry.type(typeId) }
    val values = remember { mutableStateMapOf<String, String>() }
    val secretValues = remember { mutableStateMapOf<String, String>() }
    val removedSecrets = remember { mutableStateListOf<String>() }
    val common = remember { mutableStateMapOf<String, String>() }
    var loaded by remember { mutableStateOf(id == 0L) }
    var more by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }
    var storedSecrets by remember { mutableStateOf<Set<String>>(emptySet()) }
    val all by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    val people = remember(all) { s.records.peopleOf(all) }
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)

    LaunchedEffect(id) {
        if (id != 0L) {
            s.records.get(id)?.let { r ->
                values.putAll(r.fields)
                r.belongsTo?.let { common["belongsTo"] = it }; r.docLocation?.let { common["docLocation"] = it }
                r.lastChecked?.let { common["lastChecked"] = it.toString() }; r.nextReview?.let { common["nextReview"] = it.toString() }
                r.notes?.let { common["notes"] = it }; common["tags"] = r.tags.joinToString(", "); common["refCode"] = r.refCode
            }
            storedSecrets = s.db.secrets().forRecord(id).map { it.fieldKey }.toSet()
        } else {
            parsePrefill(prefill).forEach { (k, v) -> if (type.field(k)?.secret == true) secretValues[k] = v else values[k] = v }
            if (typeId == "login") app.pendingGeneratedPassword.value?.let { pw ->
                secretValues["password"] = pw
                app.pendingGeneratedPassword.value = null
            }
            // A new record made while a family member's profile is open belongs to them.
            Profiles.ownerKey(type)?.let { k -> if (values[k].isNullOrBlank()) s.prefs.get(Profiles.ACTIVE)?.takeIf { it.isNotBlank() }?.let { values[k] = it } }
        }
        loaded = true
    }

    // A bank's own handle (@sbi, @hdfcbank…) suggests the saved account at that bank; app handles don't.
    LaunchedEffect(values["upi"], all) {
        if (typeId != "upi_id" || !values["account"].isNullOrBlank()) return@LaunchedEffect
        val bank = Brands.bankForUpiHandle(values["upi"] ?: "") ?: return@LaunchedEffect
        all.filter { it.type.id == "bank_account" && Brands.match(it["bank"])?.key == bank.key }.singleOrNull()?.let { values["account"] = People.link(it.id) }
    }

    fun errorFor(f: FieldDef): String? {
        val v = if (f.secret) secretValues[f.key] ?: "" else values[f.key] ?: ""
        if (f.required && v.isBlank() && !(f.secret && f.key in storedSecrets)) return if (showErrors) "${f.label} is needed" else null
        if (f.check != null && v.isNotBlank()) return Validators.validate(f.check, v).takeIf { showErrors || v.length >= 4 }
        if (f.type == FieldType.DATE && v.isNotBlank() && Fmt.date(v) == null) return Fmt.dateError(v).takeIf { showErrors || v.length >= 10 }
        if (f.type == FieldType.MONEY && v.isNotBlank() && Fmt.parseMoney(v) == null) return "Enter an amount, like 24580"
        return null
    }

    suspend fun save(): Long? {
        showErrors = true
        val bad = type.fields.firstOrNull { errorFor(it) != null }
        if (bad != null) { haptics(Haptic.ERROR); snacks.show("Check ${bad.label}"); if (bad.more) more = true; return null }
        listOf("lastChecked" to "Last checked", "nextReview" to "Next review").firstOrNull { (k, _) -> Fmt.dateError(common[k]) != null }?.let { (_, label) ->
            haptics(Haptic.ERROR); snacks.show("Check $label"); more = true; return null
        }
        val newId = s.records.save(
            RecordDraft(
                id = id.takeIf { it != 0L }, typeId = typeId, fields = values.toMap(),
                secrets = secretValues.filterValues { it.isNotEmpty() }.mapValues<String, String, String?> { it.value } + removedSecrets.associateWith { null },
                belongsTo = common["belongsTo"]?.takeIf { it.isNotBlank() }, docLocation = common["docLocation"]?.takeIf { it.isNotBlank() },
                lastChecked = common["lastChecked"]?.takeIf { Fmt.date(it) != null }, nextReview = common["nextReview"]?.takeIf { Fmt.date(it) != null },
                notes = common["notes"]?.takeIf { it.isNotBlank() }, tags = common["tags"] ?: "", refCode = common["refCode"],
            ),
        )
        // The on-phone model learns from the label kept for this document's or certificate's scans.
        if (typeId == "document_location" || typeId == "certificate") runCatching { com.zeusvault.core.smart.SmartFiling.learnFrom(s, newId) }
        haptics(Haptic.SUCCESS)
        app.refreshAllAsync()
        return newId
    }

    val busy = com.zeusvault.ui.components.rememberBusy()
    val dirty = rememberDirty(loaded) { listOf(values.toMap(), secretValues.toMap(), common.toMap(), removedSecrets.toList()) }
    Screen(if (id == 0L) "Add ${type.title.lowercase()}" else "Edit ${type.title.lowercase()}", type.category.title, onBack = { nav.popBackStack() }, bottomPadding = false, dirty = dirty) {
        if (!loaded) { item { SkeletonRows() }; return@Screen }
        if (typeId == "credit_card" || typeId == "debit_card") item {
            val num = secretValues["number"] ?: ""
            val net = CardNetworks.detect(num)?.label ?: values["network"]
            CardFace(values["bank"], net, num.filter { it.isDigit() }.takeLast(4).ifEmpty { values["last4"] }, People.display(values["holder"] ?: "", people), values["valid_till"])
            if (num.length >= 6) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                net?.let { Pill("$it detected") }
                Brands.match(values["bank"])?.let { Pill("${it.name}") }
            }
        }
        val main = type.fields.filter { !it.more }
        val extra = type.fields.filter { it.more }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    main.forEach { f -> FieldEditor(f, values, secretValues, storedSecrets, people, all, ::errorFor, storeFullCard = settings?.storeFullCardNumbers == true) }
                }
            }
        }
        item {
            Text(if (more) "Fewer details" else "More details", color = c.violet5, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { more = !more }.padding(10.dp).testTag("more_details"))
        }
        if (type.category == Category.PASSWORDS) item {
            CustomFieldsEditor(values, secretValues, removedSecrets, storedSecrets)
        }
        if (more) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    extra.forEach { f -> FieldEditor(f, values, secretValues, storedSecrets, people, all, ::errorFor, storeFullCard = false) }
                    PersonPicker("Belongs to", common["belongsTo"], people) { common["belongsTo"] = it ?: "" }
                    // Where a paper original is kept: only shown on records that already have it.
                    if (!common["docLocation"].isNullOrBlank()) ClayField("Where the paper original is kept", common["docLocation"] ?: "", { common["docLocation"] = it })
                    com.zeusvault.ui.components.DateField("Last checked", common["lastChecked"] ?: "", { common["lastChecked"] = it }, error = Fmt.dateError(common["lastChecked"]).takeIf { showErrors })
                    com.zeusvault.ui.components.DateField("Next review", common["nextReview"] ?: "", { common["nextReview"] = it }, error = Fmt.dateError(common["nextReview"]).takeIf { showErrors })
                    ClayField("Notes", common["notes"] ?: "", { common["notes"] = it }, singleLine = false)
                    ClayField("Tags (comma separated)", common["tags"] ?: "", { common["tags"] = it })
                    ClayField("Reference code", common["refCode"] ?: "", { common["refCode"] = it }, hint = "Made for you, like ${type.code} 01")
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClayButton("Save", Modifier.fillMaxWidth().testTag("save"), busy = busy.active) {
                    busy.run { save()?.let { newId -> snacks.show("Saved"); nav.popBackStack(); if (id == 0L) nav.navigate("record/$newId") } }
                }
                if (id == 0L && !type.single) ClayButton("Save and add another", Modifier.fillMaxWidth(), secondary = true, enabled = !busy.active) {
                    busy.run { if (save() != null) { snacks.show("Saved"); values.clear(); secretValues.clear(); showErrors = false } }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldEditor(
    f: FieldDef,
    values: MutableMap<String, String>,
    secrets: MutableMap<String, String>,
    stored: Set<String>,
    people: Map<String, String>,
    all: List<VaultRecord>,
    errorFor: (FieldDef) -> String?,
    storeFullCard: Boolean,
) {
    val c = Clay.colors
    val label = f.label + if (f.required) " *" else ""
    val v = values[f.key] ?: ""
    when {
        f.secret -> {
            var show by remember { mutableStateOf(false) }
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    ClayField(label, secrets[f.key] ?: "", { secrets[f.key] = it }, Modifier.weight(1f), error = errorFor(f), secret = !show,
                        hint = if (f.key in stored) "Saved. Type to replace" else f.hint, singleLine = f.type != FieldType.LONG_TEXT,
                        keyboard = if (f.check == com.zeusvault.core.schema.Check.CARD) KeyboardType.Number else KeyboardType.Password, testTag = "field_${f.key}")
                    Spacer(Modifier.width(8.dp))
                    IconAction(if (show) ZIcons.EyeOff else ZIcons.Eye, if (show) "Hide" else "Show") { show = !show }
                }
                if (f.check == com.zeusvault.core.schema.Check.CARD) Text(
                    if (storeFullCard) "Store the full number: On" else "Off: only the last 4 digits are kept",
                    style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                if (f.key == "password") {
                    val pw = secrets[f.key] ?: ""
                    if (pw.isNotEmpty()) {
                        val st = com.zeusvault.core.crypto.PasswordStrength.estimate(pw)
                        Spacer(Modifier.height(6.dp))
                        ProgressTrack((st.score + 1) / 5f, peach = st.score < 2)
                        Text(st.label, style = MaterialTheme.typography.bodySmall, color = if (st.score < 2) c.peachInk else c.violet5)
                    }
                    val words = LocalApp.current.phrases.wordList
                    val gen = remember { com.zeusvault.core.crypto.PasswordGenerator(words) }
                    Pill("Generate a strong one", onClick = { secrets[f.key] = gen.generate(com.zeusvault.core.crypto.GeneratorOptions()) })
                }
            }
        }
        f.type == FieldType.CHOICE -> Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                f.choices.forEach { o -> Pill(o, selected = v == o, onClick = { values[f.key] = if (v == o) "" else o }) }
            }
            errorFor(f)?.let { Text(it, color = c.peachInk, style = MaterialTheme.typography.bodySmall) }
        }
        f.type == FieldType.YES_NO -> SwitchRow(f.label, null, v == "true") { values[f.key] = it.toString() }
        f.type == FieldType.PERSON -> Column {
            PersonPicker(label, v.ifBlank { null }, people) { values[f.key] = it ?: "" }
            errorFor(f)?.let { Text(it, color = c.peachInk, style = MaterialTheme.typography.bodySmall) }
        }
        f.type == FieldType.PEOPLE -> Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            val sel = People.list(v).toSet()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                people.forEach { (link, name) -> Pill(name, selected = link in sel, onClick = { values[f.key] = (if (link in sel) sel - link else sel + link).joinToString(",") }) }
                if (people.isEmpty()) Text("Add family members first", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        f.type == FieldType.LINK -> Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            val cands = all.filter { it.type.id in f.linkTypes }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cands.forEach { r -> val link = People.link(r.id); Pill(r.title + (r["last4"]?.let { " $it" } ?: r["account_no"]?.let { " ${it.takeLast(4)}" } ?: ""), selected = v == link, onClick = { values[f.key] = if (v == link) "" else link }) }
                if (cands.isEmpty()) Text("Nothing to link yet", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            errorFor(f)?.let { Text(it, color = c.peachInk, style = MaterialTheme.typography.bodySmall) }
        }
        f.type == FieldType.BRAND -> Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) {
                    if (v.isBlank()) IconBlob(ZIcons.Bank, size = 44.dp, iconSize = 20.dp) else BrandTile(v, 44.dp, v)
                }
                Spacer(Modifier.width(10.dp))
                ClayField(label, v, { values[f.key] = it }, Modifier.weight(1f), error = errorFor(f), hint = f.hint, testTag = "field_${f.key}", showLabel = false)
            }
            if (v.length >= 2 && Brands.match(v)?.name != v) {
                val sugg = Brands.search(v).take(4)
                if (sugg.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { sugg.forEach { b -> Pill(b.name, onClick = { values[f.key] = b.name }) } }
            }
        }
        f.type == FieldType.DAY_OF_MONTH -> com.zeusvault.ui.components.DayField(label, v, { values[f.key] = it }, error = errorFor(f), testTag = "field_${f.key}")
        f.type == FieldType.DATE -> com.zeusvault.ui.components.DateField(label, v, { values[f.key] = it }, error = errorFor(f), testTag = "field_${f.key}", pickerTitle = f.label)
        f.type == FieldType.REPAYMENTS -> {
            val reps = Repayments.parse(v)
            Column {
                Text("Repayments: ${reps.size}", style = MaterialTheme.typography.labelMedium, color = c.muted)
                reps.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${Fmt.full(p.date)} · ${Fmt.money(p.amount)}", Modifier.weight(1f), color = c.text)
                        IconAction(ZIcons.Trash, "Remove repayment") { values[f.key] = Repayments.encode(reps.filterIndexed { k, _ -> k != i }) }
                    }
                }
            }
        }
        else -> ClayField(
            label, v, { values[f.key] = if (f.type == FieldType.MONTH_YEAR) Fmt.expiryInput(v, it) else it }, error = errorFor(f),
            hint = f.hint ?: if (f.type == FieldType.MONTH_YEAR) "MM/YY" else null,
            keyboard = when (f.type) {
                FieldType.MONTH_YEAR -> KeyboardType.Number
                FieldType.PHONE -> KeyboardType.Phone; FieldType.EMAIL -> KeyboardType.Email; FieldType.URL -> KeyboardType.Uri
                FieldType.MONEY, FieldType.PERCENT, FieldType.NUMBER -> KeyboardType.Decimal; FieldType.DAY_OF_MONTH -> KeyboardType.Number
                else -> if (f.check == com.zeusvault.core.schema.Check.AADHAAR || f.check == com.zeusvault.core.schema.Check.DIGITS || f.check == com.zeusvault.core.schema.Check.MICR) KeyboardType.Number else KeyboardType.Text
            },
            prefix = when (f.type) { FieldType.MONEY -> "₹"; FieldType.PHONE -> "+91"; else -> null },
            singleLine = f.type != FieldType.LONG_TEXT,
            testTag = "field_${f.key}",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonPicker(label: String, value: String?, people: Map<String, String>, onChange: (String?) -> Unit) {
    val c = Clay.colors
    var typed by remember(value) { mutableStateOf(if (value != null && !People.isLink(value)) value else "") }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        if (people.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            people.forEach { (link, name) -> Pill(name, selected = value == link, onClick = { onChange(if (value == link) null else link); typed = "" }) }
        }
        Spacer(Modifier.height(6.dp))
        ClayField("Or type a name", typed, { typed = it; onChange(it.ifBlank { null }) })
    }
}

// ---------------------------------------------------------------- Search

/** One box across every record and field except secret ones; results grouped by category. */
@Composable
fun SearchScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.zeusvault.core.data.SearchHit>>(emptyList()) }
    var filter by remember { mutableStateOf("All") }
    var person by remember { mutableStateOf<String?>(null) }
    val recentFlow by remember(s) { s.prefs.observe("recent_searches") }.collectAsStateWithLifecycle(null)
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    val dues by remember(s) { s.reminders.dues(LocalDate.now()) }.collectAsStateWithLifecycle(emptyList())
    val review by remember(s) { s.expenses.needsReview() }.collectAsStateWithLifecycle(emptyList())
    val recent = recentFlow?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
    val people = remember(records) { s.records.peopleOf(records) }
    LaunchedEffect(q) {
        delay(150)
        results = if (q.isBlank()) emptyList() else s.records.search(q, SearchPicks.forQuery(s.prefs.get(com.zeusvault.core.smart.Smart.SEARCH_STORE), q))
    }
    val byId = remember(records) { records.associateBy { it.id } }
    val withDue = remember(dues) { dues.filter { it.source == "record" }.map { it.sourceId }.toSet() }
    val reviewIds = remember(review) { review.map { it.id }.toSet() }
    fun idOf(h: com.zeusvault.core.data.SearchHit) = h.ref.substringAfter(':').toLongOrNull()
    fun belongs(h: com.zeusvault.core.data.SearchHit, p: String): Boolean {
        val r = idOf(h)?.let { byId[it] } ?: return false
        return r.belongsTo == p || r.type.fields.any { f -> (f.type == FieldType.PERSON || f.type == FieldType.PEOPLE) && People.list(r[f.key]).contains(p) }
    }
    val filtered = results.filter { h ->
        when (filter) {
            "Has a due date" -> h.kind == "record" && idOf(h) in withDue
            "Needs review" -> h.kind == "expense" && idOf(h) in reviewIds
            else -> true
        } && (person == null || belongs(h, person!!))
    }
    fun catLabel(code: String) = if (code == "EXPENSES") "Expenses" else runCatching { Category.valueOf(code).title }.getOrDefault(code)
    val groups = filtered.groupBy { catLabel(it.category) }
    val terms = q.lowercase().split(Regex("[^\\p{L}\\p{N}@.]+")).filter { it.isNotBlank() }
    fun highlight(text: String) = androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        terms.forEach { t ->
            var i = text.lowercase().indexOf(t)
            while (i >= 0) {
                addStyle(androidx.compose.ui.text.SpanStyle(color = c.violet5, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), i, i + t.length)
                i = text.lowercase().indexOf(t, i + t.length)
            }
        }
    }
    Screen("Search", "Secret fields are never searched") {
        item { ClayField("Search", q, { q = it }, hint = "hdfc, LIC, Meera, IFSC…", testTag = "search_box") }
        item { ChipRow(listOf("All", "Has a due date", "Needs review"), filter) { filter = it } }
        if (people.isNotEmpty()) item {
            ChipRow(listOf("Anyone") + people.values.toList(), person?.let { people[it] } ?: "Anyone") { sel -> person = people.entries.firstOrNull { it.value == sel }?.key }
        }
        if (q.isBlank()) {
            if (recent.isNotEmpty()) {
                item { SectionHeader("Recent searches", action = "Clear") { scope.launch(Dispatchers.Main) { s.prefs.remove("recent_searches") } } }
                item { ChipRow(recent, null) { q = it } }
            }
            item { EmptyState(ZIcons.Search, "Search everything", "Banks, policies, people, account endings, IFSC codes and expenses. Passwords and other secret fields are never searched.") }
            return@Screen
        }
        if (filtered.isEmpty()) item { EmptyState(ZIcons.Search, "Nothing found", if (results.isNotEmpty()) "Nothing matches these filters. Try All or Anyone." else "Try a bank, a person or part of a number.") }
        groups.forEach { (g, hits) ->
            item { SectionHeader(g, hits.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    hits.forEach { h ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(18.dp)).clickable {
                                scope.launch(Dispatchers.Main) {
                                    s.prefs.put("recent_searches", (listOf(q) + recent.filter { it != q }).take(6).joinToString("\n"))
                                    // Remember what was opened for this search, so it comes first next time.
                                    s.prefs.put(com.zeusvault.core.smart.Smart.SEARCH_STORE, SearchPicks.add(s.prefs.get(com.zeusvault.core.smart.Smart.SEARCH_STORE), q, h.ref))
                                    when {
                                        h.kind == "expense" -> nav.navigate("expense/${idOf(h)}")
                                        h.kind == "attachment" -> s.db.attachments().group(h.ref.removePrefix("a:")).firstOrNull()?.let { a ->
                                            nav.navigate(a.recordId?.let { "record/$it" } ?: "viewer/${a.id}")
                                        }
                                        else -> nav.navigate("record/${idOf(h)}")
                                    }
                                }
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BrandTile(h.title, 40.dp, h.title)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(highlight(h.title), style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (h.snippet.isNotBlank()) Text(highlight("…${h.snippet.trim()}…"), style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}


/** The Vault grid order, kept per vault; unknown or missing sections fall back to the booklet order. */
/** Which results were opened for which search words: word → (ref → count), kept small. */
object SearchPicks {
    private fun words(q: String) = q.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }

    fun forQuery(json: String?, q: String): Map<String, Int> {
        val o = runCatching { org.json.JSONObject(json ?: "{}") }.getOrDefault(org.json.JSONObject())
        val out = mutableMapOf<String, Int>()
        words(q).forEach { w -> o.optJSONObject(w)?.let { refs -> refs.keys().forEach { r -> out[r] = (out[r] ?: 0) + refs.optInt(r) } } }
        return out
    }

    fun add(json: String?, q: String, ref: String): String {
        val o = runCatching { org.json.JSONObject(json ?: "{}") }.getOrDefault(org.json.JSONObject())
        words(q).forEach { w -> val refs = o.optJSONObject(w) ?: org.json.JSONObject().also { o.put(w, it) }; refs.put(ref, refs.optInt(ref) + 1) }
        while (o.length() > 300) o.remove(o.keys().next())
        return o.toString()
    }
}

object VaultOrder {
    fun apply(pref: String?, default: List<Category>): List<Category> {
        val saved = pref?.split(',')?.mapNotNull { n -> default.firstOrNull { it.name == n } } ?: emptyList()
        return saved + default.filter { it !in saved }
    }

    fun move(list: List<Category>, from: Int, to: Int): List<Category> =
        list.toMutableList().apply { add(to.coerceIn(0, size - 1), removeAt(from)) }

    fun encode(list: List<Category>) = list.joinToString(",") { it.name }

    /** Sections switched off in the Vault (category names, or [MEDICLAIM]). */
    const val HIDDEN = "vault_hidden"
    /** The day the "hide unused sections" suggestion was last dismissed. */
    const val NUDGE = "vault_hide_nudge"
    const val MEDICLAIM = "MEDICLAIM"

    fun hidden(pref: String?): Set<String> = pref?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    fun encodeHidden(set: Set<String>) = set.sorted().joinToString(",")

    /**
     * Sections worth suggesting to hide: still empty once the vault is in real use (10 or more records),
     * at least two of them, and not within 60 days of the person saying "Not now".
     */
    fun unused(counts: Map<String, Int>, total: Int, dismissed: String?, today: LocalDate): List<String> {
        if (total < 10) return emptyList()
        val last = dismissed?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (last != null && last.plusDays(60).isAfter(today)) return emptyList()
        val empty = counts.filter { it.value == 0 }.keys.toList()
        return if (empty.size >= 2) empty else emptyList()
    }
}


/** A custom field on a login, PIN or note: plain values live in the record, secret ones in the secrets table. */
data class CustomField(val key: String, val label: String, val secret: Boolean)

object CustomFields {
    fun parse(json: String?): List<CustomField> = runCatching {
        val a = org.json.JSONArray(json ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it).let { o -> CustomField(o.getString("k"), o.getString("l"), o.optBoolean("s")) } }
    }.getOrDefault(emptyList())

    fun encode(list: List<CustomField>) = org.json.JSONArray().apply { list.forEach { put(org.json.JSONObject().put("k", it.key).put("l", it.label).put("s", it.secret)) } }.toString()

    fun keyFor(label: String, existing: List<CustomField>): String {
        val base = "cf_" + label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "field" }
        var k = base; var n = 2
        while (existing.any { it.key == k }) k = base + "_" + n++
        return k
    }
}

@Composable
private fun CustomFieldsEditor(values: MutableMap<String, String>, secrets: MutableMap<String, String>, removed: MutableList<String>, stored: Set<String>) {
    val c = Clay.colors
    val defs = CustomFields.parse(values["custom"])
    var label by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf(true) }
    ClayCard(Modifier.fillMaxWidth().testTag("custom_fields")) {
        Text("Custom fields", style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("Anything else this entry needs: security answers, a profile PIN, a recovery email.", style = MaterialTheme.typography.bodySmall, color = c.muted)
        defs.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                if (d.secret) ClayField(d.label + " (secret)", secrets[d.key] ?: "", { secrets[d.key] = it }, Modifier.weight(1f), secret = true, hint = if (d.key in stored) "Saved. Type to replace" else null)
                else ClayField(d.label, values[d.key] ?: "", { values[d.key] = it }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                IconAction(ZIcons.Trash, "Remove ${d.label}") {
                    values["custom"] = CustomFields.encode(defs - d)
                    values.remove(d.key); secrets.remove(d.key)
                    if (d.secret) removed += d.key
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ClayField("New field name", label, { label = it }, hint = "Security question 1")
        Spacer(Modifier.height(8.dp))
        ClayField("Value", value, { value = it }, secret = secret)
        SwitchRow("Secret", "Hidden, needs your fingerprint or PIN to see, never searched", secret) { secret = it }
        ClayButton("Add field", secondary = true, enabled = label.isNotBlank() && value.isNotEmpty()) {
            val key = CustomFields.keyFor(label, defs)
            values["custom"] = CustomFields.encode(defs + CustomField(key, label.trim(), secret))
            if (secret) secrets[key] = value else values[key] = value
            label = ""; value = ""
        }
    }
}
