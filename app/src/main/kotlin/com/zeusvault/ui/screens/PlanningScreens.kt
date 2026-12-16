package com.zeusvault.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.data.AnnualReviewEntity
import com.zeusvault.core.data.CashFlowLine
import com.zeusvault.core.data.CashFlowLines
import com.zeusvault.core.data.ChangeLogEntity
import com.zeusvault.core.data.fromPaise
import com.zeusvault.core.domain.NetWorthCalc
import com.zeusvault.core.domain.NomineeCheck
import com.zeusvault.core.domain.NomineeIssueKind
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.reports.PdfWriter
import com.zeusvault.core.reports.ReportBuilder
import com.zeusvault.core.schema.AssetClass
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.LiabilityClass
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalAuth
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.BigNumber
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ProgressTrack
import com.zeusvault.ui.components.RadioRow
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Ring
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.TrendLine
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Composable
fun EmergencyScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val context = LocalContext.current
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    var pw by remember { mutableStateOf<String?>(null) }
    val list = records
    val sheet = remember(list) { list?.let { ReportBuilder.emergencySheet(it, s.records.peopleOf(it)) } }
    Screen("Emergency sheet", "Filled from your vault", onBack = { nav.popBackStack() }) {
        if (sheet == null) { item { SkeletonRows() }; return@Screen }
        item { SectionHeader("People to contact first") }
        item { ClayCard(Modifier.fillMaxWidth()) { sheet.people.forEach { r -> RecordRow(r.label, r.value, icon = ZIcons.Phone, subtitlePeach = r.value == "Not added yet") } } }
        item { SectionHeader("Where the essentials are kept") }
        item { ClayCard(Modifier.fillMaxWidth()) { sheet.places.forEach { r -> RecordRow(r.label, r.value, icon = ZIcons.Document, peachIcon = true, subtitlePeach = r.value == "Not added yet") } } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Edit contacts", onClick = { nav.navigate("edit/vault_control/${list?.firstOrNull { it.type.id == "vault_control" }?.id ?: 0}") })
                Pill("Trusted people", onClick = { nav.navigate("add/PLANNING") })
            }
        }
        item { ClayButton("Export as a locked PDF", Modifier.fillMaxWidth(), icon = ZIcons.Pdf) { pw = "" } }
    }
    pw?.let { v ->
        PdfPasswordDialog(v, { pw = it }, { pw = null }) { password ->
            pw = null
            auth.request("Export the emergency sheet") { u ->
                u ?: return@request
                com.zeusvault.core.crypto.Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                scope.launch(Dispatchers.Main) {
                    val bytes = withContext(Dispatchers.Default) { PdfWriter.write(context, ReportBuilder.emergencyDoc(sheet!!), password) }
                    sharePdf(context, app, bytes, "Emergency sheet")
                }
            }
        }
    }
}

/** Filled automatically from every record that has a nominee, plus the nominee check. */
@Composable
fun NominationsScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val list = records ?: run { Screen("Nominations", onBack = { nav.popBackStack() }) { item { SkeletonRows() } }; return }
    val people = remember(list) { s.records.peopleOf(list) }
    val report = remember(list) { NomineeCheck.run(list, LocalDate.now(), people) }
    Screen("Nominations", "Filled from every record with a nominee", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("nominee_check"), tone = if (report.severeCount > 0) Tone.PEACH else Tone.VIOLET_TINT) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(if (report.checked == 0) 1f else report.ok / report.checked.toFloat(), 56.dp, 8.dp, if (report.severeCount > 0) c.peach5 else c.violet5, "Nominee check score")
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Nominee check", style = MaterialTheme.typography.titleLarge, color = c.text)
                        Text("${report.ok} of ${report.checked} records fully in order", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                        if (report.severeCount > 0) Text("${report.severeCount} need a fix", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                    }
                }
            }
        }
        if (report.issues.isNotEmpty()) {
            NomineeIssueKind.entries.forEach { kind ->
                val group = report.issues.filter { it.kind == kind }
                if (group.isEmpty()) return@forEach
                item { SectionHeader(kind.label, group.size) }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        group.forEach { i -> RecordRow(i.record.title, i.record.type.title, brand = i.record.type.brandKey?.let { i.record[it] }, subtitlePeach = kind.severe, chip = if (kind == NomineeIssueKind.MISSING) "Add" else null, onClick = { nav.navigate("edit/${i.record.type.id}/${i.record.id}") }) }
                    }
                }
            }
        }
        if (report.byNominee.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Who is named", style = MaterialTheme.typography.titleSmall, color = c.muted)
                report.byNominee.entries.sortedByDescending { it.value }.forEach { (name, n) -> RecordRow(name, com.zeusvault.ui.components.plural(n, "record"), icon = ZIcons.Person) }
            }
        }
        val withNominee = list.filter { it.type.nomineeKey != null && it[it.type.nomineeKey] != null }
        if (withNominee.isNotEmpty()) {
            item { SectionHeader("All nominations", withNominee.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    withNominee.forEach { r ->
                        val nom = People.display(r[r.type.nomineeKey!!]!!, people)
                        val rel = People.id(r[r.type.nomineeKey]!!)?.let { id -> list.firstOrNull { it.id == id }?.get("relation")?.lowercase() }
                        RecordRow(r.title, listOfNotNull(listOfNotNull(nom, rel).joinToString(", "), r.docLocation).joinToString(" · "), brand = r.type.brandKey?.let { r[it] },
                            trailing = (r.lastChecked)?.let { Fmt.dayMonth(it) }, onClick = { nav.navigate("record/${r.id}") })
                    }
                }
            }
        }
        val will = list.firstOrNull { it.type.id == "will_succession" }
        item { SectionHeader("Will and succession") }
        item {
            ClayCard(Modifier.fillMaxWidth(), onClick = { nav.navigate(if (will != null) "record/${will.id}" else "edit/will_succession/0") }) {
                if (will == null) Text("Add where the will is kept and who the executor is", color = c.muted)
                else {
                    RecordRow("Will", listOfNotNull(will["will_location"], will["executor"]?.let { "executor ${People.display(it, people)}" }).joinToString(" · "), icon = ZIcons.Document)
                    will["adviser"]?.let { RecordRow("Adviser", it, icon = ZIcons.Person) }
                }
            }
        }
        if (list.none { it.type.nomineeKey != null }) item { EmptyState(ZIcons.Shield, "No accounts or policies yet", "Nominations fill in from bank accounts, policies, deposits and funds.") }
    }
}

/** Totals per asset and loan type from the records, editable values, net worth and its trend. */
@Composable
fun AssetsScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val snaps by remember(s) { s.planning.snapshots() }.collectAsStateWithLifecycle(emptyList())
    var open by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Pair<VaultRecord, String>?>(null) }
    LaunchedEffect(records) { if (records != null) s.planning.snapshotNow() }
    val list = records ?: run { Screen("Assets and liabilities", onBack = { nav.popBackStack() }) { item { SkeletonRows() } }; return }
    val nw = remember(list) { NetWorthCalc.compute(list) }
    val trend = remember(snaps) { NetWorthCalc.trend(snaps) }
    Screen("Assets and liabilities", "Snapshot", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.HERO) {
                Text("Assets less liabilities · as of ${Fmt.dayMonth(LocalDate.now())}", style = MaterialTheme.typography.titleSmall, color = c.onHero)
                BigNumber(Fmt.compact(nw.net), c.onHero)
                Text("Totals come from your records; tap a value to update it", style = MaterialTheme.typography.bodySmall, color = c.onHero.copy(alpha = 0.85f))
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("trend")) {
                Text("Net worth trend", style = MaterialTheme.typography.titleMedium, color = c.text)
                if (trend.points.size < 2) Text("Your trend builds month by month. Each month's value is saved when you open the vault.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                else {
                    TrendLine(trend.points.map { (it.assetsPaise - it.liabilitiesPaise).toFloat() }, Modifier.padding(vertical = 8.dp), "Net worth over ${trend.points.size} months")
                    Row { trend.points.forEach { Text(YearMonth.parse(it.month).month.name.take(1), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = c.muted) } }
                    trend.changeFromLast?.let { Text("${if (it.signum() >= 0) "Up" else "Down"} ${Fmt.compact(it.abs())} since last month", style = MaterialTheme.typography.titleSmall, color = if (it.signum() >= 0) c.violet5 else c.peachInk) }
                    trend.changeFromFirst?.let { Text("${if (it.signum() >= 0) "+" else "-"}${Fmt.compact(it.abs())} over ${trend.points.size} months", style = MaterialTheme.typography.bodySmall, color = c.muted) }
                }
            }
        }
        item { SectionHeader("Assets ${Fmt.compact(nw.totalAssets)}") }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                val max = (nw.assets.values.maxOrNull() ?: BigDecimal.ONE).toFloat().coerceAtLeast(1f)
                AssetClass.entries.forEach { a ->
                    val v = nw.assets[a] ?: BigDecimal.ZERO
                    Column(Modifier.padding(vertical = 6.dp).clickableNoRipple("Show ${a.label}") { open = if (open == a.name) null else a.name }) {
                        Row { Text(a.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.text); Text(Fmt.compact(v), style = MaterialTheme.typography.bodyMedium.tabular, color = c.text) }
                        ProgressTrack(v.toFloat() / max)
                    }
                    if (open == a.name) list.filter { (it.type.asset == a) || (a == AssetClass.RECEIVABLE && it.type.id == "money_lent" && it["direction"] != "I borrowed") }.forEach { r ->
                        val key = r.type.valueKeys.firstOrNull() ?: return@forEach
                        RecordRow(r.title, r.type.title, brand = r.type.brandKey?.let { r[it] }, trailing = r.type.valueKeys.firstNotNullOfOrNull { r.money(it) }?.let { Fmt.compact(it) } ?: "Add value",
                            onClick = { if (r.type.id == "money_lent") nav.navigate("record/${r.id}") else editing = r to key })
                    }
                }
            }
        }
        item { SectionHeader("Liabilities ${Fmt.compact(nw.totalLiabilities)}") }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                LiabilityClass.entries.forEach { l ->
                    val v = nw.liabilities[l] ?: BigDecimal.ZERO
                    Column(Modifier.padding(vertical = 6.dp).clickableNoRipple("Show ${l.label}") { open = if (open == l.name) null else l.name }) {
                        Row { Text(l.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.text); Text(Fmt.compact(v), style = MaterialTheme.typography.bodyMedium.tabular, color = c.text) }
                        ProgressTrack(if (nw.totalLiabilities.signum() == 0) 0f else v.toFloat() / nw.totalLiabilities.toFloat(), peach = true)
                    }
                    if (open == l.name) list.filter { it.type.liability == l || (l == LiabilityClass.OWED && it.type.id == "money_lent" && it["direction"] == "I borrowed") }.forEach { r ->
                        RecordRow(r.title, r.type.title, brand = r.type.brandKey?.let { r[it] }, trailing = r.type.valueKeys.firstNotNullOfOrNull { r.money(it) }?.let { Fmt.compact(it) },
                            onClick = { if (r.type.id == "money_lent") nav.navigate("record/${r.id}") else editing = r to "outstanding" })
                    }
                }
            }
        }
    }
    editing?.let { (r, key) ->
        var v by remember(r) { mutableStateOf(r[key] ?: "") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null }, containerColor = c.surface,
            title = { Text("Update ${r.title}", color = c.text) },
            text = { ClayField(r.type.field(key)?.label ?: "Current value", v, { v = it.filter { ch -> ch.isDigit() || ch == '.' } }, prefix = "₹", keyboard = KeyboardType.Decimal) },
            confirmButton = { ClayButton("Save", enabled = Fmt.parseMoney(v) != null) { scope.launch(Dispatchers.Main) { s.records.setField(r.id, key, v); s.planning.snapshotNow(); editing = null; snacks.show("Updated") } } },
            dismissButton = { ClayButton("Cancel", secondary = true) { editing = null } },
        )
    }
}

val ReviewChecklist = listOf(
    "Update family addresses, phones and emergency contacts",
    "Check policy, bank and investment records are current",
    "Review nominations and their documents",
    "Record new assets and loans; mark closed accounts",
    "Update jewellery photos, bills and storage",
    "Refresh document locations; check copies are readable",
    "Review recurring payments, renewals and reminders",
    "Check digital recovery contacts and instructions",
    "Update cash flow and the assets snapshot",
    "Tell a trusted family member where the vault is",
)

/** The booklet's 10-item checklist, actions with owner and target date, and the next review date. */
@Composable
fun AnnualReviewScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val year = remember { LocalDate.now().year }
    val review by remember(s) { s.planning.review(year) }.collectAsStateWithLifecycle(null)
    val checks = remember(review) { review?.checksJson?.let { j -> JSONArray(j).let { a -> List(10) { a.optBoolean(it) } } } ?: List(10) { false } }
    val actions = remember(review) { review?.actionsJson?.let { j -> JSONArray(j).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } } ?: emptyList() }
    var withWhom by remember(review) { mutableStateOf(review?.reviewedWith ?: "") }
    var next by remember(review) { mutableStateOf(review?.nextReview ?: LocalDate.now().plusYears(1).withDayOfMonth(1).toString()) }
    var action by remember { mutableStateOf("") }
    var owner by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    fun save(newChecks: List<Boolean> = checks, newActions: List<JSONObject> = actions) = scope.launch(Dispatchers.Main) {
        s.planning.putReview(AnnualReviewEntity(year, JSONArray(newChecks).toString(), JSONArray(newActions).toString(), next.takeIf { Fmt.date(it) != null } ?: review?.nextReview ?: LocalDate.now().plusYears(1).withDayOfMonth(1).toString(), withWhom.ifBlank { null }))
    }
    Screen("Annual review", listOfNotNull(withWhom.takeIf { it.isNotBlank() }?.let { "With $it" }, "Next review ${Fmt.monthYear(next)}").joinToString(" · "), onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(checks.count { it } / 10f, 56.dp, 8.dp, description = "Review progress")
                    Spacer(Modifier.width(14.dp))
                    Text("${checks.count { it }} of 10", style = MaterialTheme.typography.headlineMedium, color = c.text)
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                ReviewChecklist.forEachIndexed { i, t -> RadioRow(t, null, checks[i]) { save(checks.toMutableList().also { it[i] = !it[i] }) } }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayField("Reviewed with", withWhom, { withWhom = it }, hint = "Meera")
                    com.zeusvault.ui.components.DateField("Next review", next, { next = it })
                    ClayButton("Save review", secondary = true) { save() }
                }
            }
        }
        item { SectionHeader("Actions", actions.size) }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                actions.forEachIndexed { i, a -> RecordRow(a.optString("text"), listOfNotNull(a.optString("owner").ifBlank { null }, a.optString("target").ifBlank { null }?.let { "by ${Fmt.dayMonth(it)}" }).joinToString(" · "), icon = ZIcons.Check, onClick = { save(newActions = actions.filterIndexed { k, _ -> k != i }) }) }
                ClayField("New action", action, { action = it })
                ClayField("Owner", owner, { owner = it })
                com.zeusvault.ui.components.DateField("Target date (optional)", target, { target = it }, error = Fmt.dateError(target).takeIf { target.length >= 10 })
                Spacer(Modifier.height(8.dp))
                ClayButton("Add action", enabled = action.isNotBlank() && Fmt.dateError(target) == null) {
                    save(newActions = actions + JSONObject().put("text", action).put("owner", owner).put("target", target)); action = ""; owner = ""; target = ""
                }
            }
        }
    }
}

/** Date, record, what changed and who; you can add an action owner and next step. */
@Composable
fun ChangeLogScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val log by remember(s) { s.planning.changeLog() }.collectAsStateWithLifecycle(null)
    var editing by remember { mutableStateOf<ChangeLogEntity?>(null) }
    Screen("Change log", "Every add, edit and delete", onBack = { nav.popBackStack() }) {
        val list = log ?: run { item { SkeletonRows() }; return@Screen }
        if (list.isEmpty()) item { EmptyState(ZIcons.List, "No changes yet", "Changes to records show here.") }
        list.groupBy { Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate() }.forEach { (d, items) ->
            item { SectionHeader(if (d == LocalDate.now()) "Today" else Fmt.full(d)) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    items.forEach { e ->
                        val what = when (e.action) {
                            "CREATED" -> "Added"
                            "UPDATED" -> "Edited: ${e.summary}"
                            "DELETED" -> "Deleted"
                            "RESTORED" -> "Delete undone"
                            "CHECKED" -> "Marked checked"
                            else -> e.summary
                        }
                        val time = java.time.Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).toLocalTime().let { "%d:%02d %s".format((it.hour + 11) % 12 + 1, it.minute, if (it.hour < 12) "AM" else "PM") }
                        RecordRow(e.recordTitle, listOfNotNull(what, time, e.actionOwner?.let { "owner $it" }, e.nextStep).joinToString(" · "),
                            icon = when (e.action) { "DELETED" -> ZIcons.Trash; "CREATED" -> ZIcons.Plus; else -> ZIcons.Edit }, peachIcon = e.action == "DELETED", onClick = { editing = e })
                    }
                }
            }
        }
    }
    editing?.let { e ->
        var owner by remember(e) { mutableStateOf(e.actionOwner ?: "") }
        var step by remember(e) { mutableStateOf(e.nextStep ?: "") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editing = null }, containerColor = c.surface,
            title = { Text(e.recordTitle, color = c.text) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ClayField("Action owner", owner, { owner = it }); ClayField("Next step", step, { step = it }) } },
            confirmButton = { ClayButton("Save") { scope.launch(Dispatchers.Main) { s.planning.updateChange(e.copy(actionOwner = owner.ifBlank { null }, nextStep = step.ifBlank { null })); editing = null } } },
            dismissButton = { ClayButton("Cancel", secondary = true) { editing = null } },
        )
    }
}

/** 10 income and expense lines with planned and actual amounts; totals and balance calculated. */
@Composable
fun CashFlowScreen() {
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var ym by remember { mutableStateOf(YearMonth.now()) }
    val stored by remember(s, ym) { s.planning.cashFlow(ym) }.collectAsStateWithLifecycle(null)
    val budgets by remember(s) { s.expenses.budgets() }.collectAsStateWithLifecycle(emptyList())
    val lines = remember { mutableStateListOf<CashFlowLine>() }
    LaunchedEffect(stored) { stored?.let { lines.clear(); lines.addAll(it) } }
    Screen("Cash flow", "Monthly cash flow · ${Fmt.monthYear(ym)}", onBack = { nav.popBackStack() }, actions = {
        com.zeusvault.ui.components.IconAction(ZIcons.Back, "Previous month") { ym = ym.minusMonths(1) }; Spacer(Modifier.width(6.dp))
        com.zeusvault.ui.components.IconAction(ZIcons.Chevron, "Next month") { ym = ym.plusMonths(1) }
    }) {
        if (lines.isEmpty()) { item { SkeletonRows() }; return@Screen }
        item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.HERO) {
                val planned = CashFlowLines.balance(lines, true)
                val actual = CashFlowLines.balance(lines, false)
                Text("Balance", style = MaterialTheme.typography.titleSmall, color = c.onHero)
                BigNumber(Fmt.money(actual).substringBefore('.'), c.onHero, 30)
                Text("Planned ${Fmt.money(planned).substringBefore('.')}", style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.85f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Fill actuals from expenses", onClick = { scope.launch(Dispatchers.Main) {
                    val filled = CashFlowLines.fromExpenses(lines.toList(), s.expenses.monthOnce(ym))
                    lines.clear(); lines.addAll(filled); snacks.show("Filled from this month's expenses")
                } })
                if (budgets.isNotEmpty()) Pill("Planned from budgets", onClick = {
                    val total = budgets.sumOf { it.limitPaise }.fromPaise()
                    val idx = lines.indexOfFirst { it.label == "Household and groceries" }
                    if (idx >= 0) lines[idx] = lines[idx].copy(planned = total)
                })
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                lines.forEachIndexed { i, l ->
                    if (i > 0) Divider()
                    Text((if (l.income) "Income · " else "") + l.label, style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        AmountBox("Planned", l.planned, { v -> lines[i] = lines[i].copy(planned = v) }, Modifier.weight(1f))
                        AmountBox("Actual", l.actual, { v -> lines[i] = lines[i].copy(actual = v) }, Modifier.weight(1f))
                    }
                }
            }
        }
        item { ClayButton("Save", Modifier.fillMaxWidth()) { scope.launch(Dispatchers.Main) { s.planning.putCashFlow(ym, lines.toList()); snacks.show("Saved") } } }
    }
}


/**
 * An amount field that keeps what you type ("12.", "12.05") as text, and only takes a new value from
 * outside (e.g. "Fill actuals from expenses") when it's a different number.
 */
@Composable
private fun AmountBox(label: String, value: java.math.BigDecimal?, onChange: (java.math.BigDecimal?) -> Unit, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(value?.let { com.zeusvault.core.schema.Fmt.editable(it) } ?: "") }
    androidx.compose.runtime.LaunchedEffect(value) {
        val typed = text.toBigDecimalOrNull()
        val same = if (value == null) typed == null else typed != null && typed.compareTo(value) == 0
        if (!same) text = value?.let { com.zeusvault.core.schema.Fmt.editable(it) } ?: ""
    }
    ClayField(label, text, { v ->
        val clean = com.zeusvault.core.schema.Fmt.amountInput(v)
        text = clean; onChange(clean.toBigDecimalOrNull())
    }, modifier, keyboard = KeyboardType.Decimal, prefix = "₹")
}
