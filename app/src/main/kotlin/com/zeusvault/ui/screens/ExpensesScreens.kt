package com.zeusvault.ui.screens

import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.Dispatchers
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.data.BudgetEntity
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.fromPaise
import com.zeusvault.core.data.sourceLabel
import com.zeusvault.core.data.toLocalDate
import com.zeusvault.core.data.toPaise
import com.zeusvault.core.domain.Budgets
import com.zeusvault.core.domain.Subscriptions
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.sms.ExpenseCategories
import com.zeusvault.sms.SmsImporter
import com.zeusvault.sms.SmsIntake
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.ChartPalette
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.ConfirmDialog
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.Donut
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.Fab
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.LegendRow
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ProgressCard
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
import com.zeusvault.ui.theme.tabular
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Composable
fun ExpensesScreen() {
    val s = LocalSession.current
    val app = LocalApp.current
    val snacks = LocalSnacks.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val nav = LocalNav.current
    val c = Clay.colors
    var ym by remember { mutableStateOf(YearMonth.now()) }
    val month by remember(s, ym) { s.expenses.month(ym) }.collectAsStateWithLifecycle(null)
    val prev by remember(s, ym) { s.expenses.month(ym.minusMonths(1)) }.collectAsStateWithLifecycle(emptyList())
    val all by remember(s) { s.expenses.all() }.collectAsStateWithLifecycle(emptyList())
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    var source by remember { mutableStateOf("All") }
    var category by remember { mutableStateOf("All") }
    var reviewOnly by remember { mutableStateOf(false) }
    var day by remember(ym) { mutableStateOf<Int?>(null) }
    var payee by remember(ym) { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf("Overview") }
    var shownDays by remember(ym, source, category) { mutableIntStateOf(10) }
    // Settle credit card bills paid from a bank account, once per new entry.
    LaunchedEffect(all.size) {
        val after = s.prefs.get("card_bill_checked")?.toLongOrNull() ?: 0L
        val upto = s.expenses.settleCardBills(after)
        if (upto != after) s.prefs.put("card_bill_checked", upto.toString())
    }
    val list = month
    Box(Modifier.fillMaxSize()) {
        // Pull down: read the last 3 days of bank SMS again, in case the phone missed one while asleep.
        Screen("Expenses", "Logged from your bank SMS", actions = {
            IconAction(ZIcons.Plus, "Add an expense") { nav.navigate("expense/0") }
        }, onRefresh = {
            val readSms = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!readSms) snacks.show("Turn on SMS reading in SMS and import to check for new spends")
            else runCatching { com.zeusvault.sms.SmsImporter.import(app, days = 3) { } }
                .onSuccess { n -> snacks.show(if (n > 0) "${com.zeusvault.ui.components.plural(n, "new spend")} found" else "Up to date") }
                .onFailure { snacks.error("Couldn't read your SMS just now") }
        }) {
            item { com.zeusvault.ui.components.MonthSwitcher(Fmt.monthYear(ym), { ym = ym.minusMonths(1) }, if (ym < YearMonth.now()) ({ ym = ym.plusMonths(1) }) else null) }
            if (list == null) { item { SkeletonRows() }; return@Screen }
            val (_, received) = s.expenses.totals(list)
            val review = list.count { it.needsReview }
            val story = com.zeusvault.core.domain.SpendStory.build(ym, list, prev, LocalDate.now())
            val byCat = story.categories
            val accounts = com.zeusvault.core.domain.MoneyFlow.accounts(list)
            item { SpendHero(story, ym == YearMonth.now()) { nav.navigate("budgets") } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClayCard(Modifier.weight(1f).height(92.dp)) {
                        Text("Received", style = MaterialTheme.typography.titleSmall, color = c.muted)
                        Text(Fmt.money(received).substringBefore('.'), style = MaterialTheme.typography.headlineSmall.tabular, color = c.text)
                    }
                    ClayCard(Modifier.weight(1f).height(92.dp), tone = Tone.PEACH, onClick = { reviewOnly = !reviewOnly; if (reviewOnly) view = "All spends" }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBlob(ZIcons.Warning, peach = true, size = 30.dp, iconSize = 15.dp); Spacer(Modifier.width(8.dp))
                            Text("$review", style = MaterialTheme.typography.headlineSmall, color = c.text)
                        }
                        Text(if (reviewOnly) "Showing to review" else "To review", style = MaterialTheme.typography.titleSmall, color = c.muted)
                    }
                }
            }
            val settled = list.filter { it.isTransfer && it.direction == "DEBIT" && it.method != "CASH" }.sumOf { it.amountPaise }.fromPaise()
            if (settled.signum() > 0) item {
                Text("Card bills and transfers of ${Fmt.money(settled).substringBefore(".00")} are left out, so nothing is counted twice.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            item { Box(Modifier.testTag("expense_view")) { ChipRow(listOf("Overview", "Accounts", "All spends"), view) { view = it } } }
            when (view) {
                "Overview" -> {
                    if (story.insights.isNotEmpty()) item { SpendInsights(story) }
                    if (story.spent.signum() > 0) {
                        item { CategoryTiles(story, category) { picked -> category = picked; view = "All spends" } }
                        item { SpendCalendar(story, LocalDate.now(), day) { day = it; if (it != null) view = "All spends" } }
                        item { MethodsBar(story) }
                        if (story.payees.size >= 2) item { TopPayees(story) { picked -> payee = picked; view = "All spends" } }
                    }
                    item {
                        val wallet = s.expenses.cashWallet(all)
                        ClayCard(Modifier.fillMaxWidth().testTag("cash_wallet"), tone = Tone.PEACH) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBlob(ZIcons.Rupee, peach = true, size = 40.dp, iconSize = 20.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Cash in hand", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                                    Text(Fmt.money(wallet.inHand).substringBefore(".00"), style = MaterialTheme.typography.headlineSmall.tabular, color = c.text)
                                }
                            }
                            Text("Withdrawn ${Fmt.money(wallet.withdrawn).substringBefore(".00")} · received ${Fmt.money(wallet.received).substringBefore(".00")} · spent ${Fmt.money(wallet.spent).substringBefore(".00")}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill("+ Cash spend", peach = true, onClick = { nav.navigate("expense/0?mode=cash") })
                                Pill("+ Cash received", onClick = { nav.navigate("expense/0?mode=cash_in") })
                            }
                        }
                    }
                    val suggestions = Subscriptions.detect(all, records.filter { it.type.id == "subscription" }.map { (it["service"] ?: "").lowercase().replace(" ", "") }.toSet())
                    if (suggestions.isNotEmpty()) item {
                        ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                            Text("Looks like a subscription", style = MaterialTheme.typography.titleMedium, color = c.text)
                            suggestions.take(3).forEach { sg ->
                                RecordRow(sg.payee, "${Fmt.money(sg.amountPaise.fromPaise())} ${sg.cycle.lowercase()} · seen ${sg.count} times", brand = sg.payee, onClick = {
                                    nav.navigate("edit/subscription/0?prefill=" + com.zeusvault.ui.NavArgs.prefill(mapOf("service" to sg.payee, "amount" to sg.amountPaise.fromPaise().toPlainString(), "cycle" to sg.cycle, "status" to "Active")))
                                })
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Budgets", onClick = { nav.navigate("budgets") })
                            Pill("Payee rules", onClick = { nav.navigate("expense_rules") })
                            Pill("SMS and import", onClick = { nav.navigate("sms") })
                        }
                    }
                }
                "Accounts" -> {
                    if (accounts.isEmpty()) item { EmptyState(ZIcons.Bank, "No spends this month", "Spends from your cards, bank accounts and cash show here, one card each.", "Add an expense") { nav.navigate("expense/0") } }
                    accounts.forEach { a -> item { AccountCard(a) { source = a.key; view = "All spends" } } }
                }
                else -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChipRow(listOf("All accounts") + accounts.map { it.label }, accounts.firstOrNull { it.key == source }?.label ?: "All accounts") { sel ->
                                source = accounts.firstOrNull { it.label == sel }?.key ?: "All"
                            }
                            ChipRow(listOf("All") + byCat.map { it.name }, category) { category = it }
                        }
                    }
                    val shown = list.filter {
                        (source == "All" || com.zeusvault.core.domain.MoneyFlow.keyOf(it) == source) && (category == "All" || it.category == category) && (!reviewOnly || it.needsReview) &&
                            (day == null || it.timestamp.toLocalDate().dayOfMonth == day) && (payee == null || it.payee.trim() == payee)
                    }
                    if (day != null || payee != null || reviewOnly) item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            day?.let { d -> Pill("Day $d  ✕", selected = true, onClick = { day = null }) }
                            payee?.let { p -> Pill("$p  ✕", selected = true, onClick = { payee = null }) }
                            if (reviewOnly) Pill("To review  ✕", selected = true, onClick = { reviewOnly = false })
                        }
                    }
                    if (source != "All" || category != "All") item {
                        Text("${plural(shown.count { it.direction == "DEBIT" && !it.isTransfer }, "spend")}: ${Fmt.money(shown.filter { it.direction == "DEBIT" && !it.isTransfer }.sumOf { it.amountPaise }.fromPaise()).substringBefore(".00")}", style = MaterialTheme.typography.titleMedium, color = c.violet5)
                    }
                    if (shown.isEmpty()) item { EmptyState(ZIcons.Rupee, "No expenses here", "Turn on SMS in SMS and import, or add a cash spend.", "Add an expense") { nav.navigate("expense/0") } }
                    val days = shown.groupBy { it.timestamp.toLocalDate() }.toList()
                    days.take(shownDays).forEach { (d, items) ->
                        item { SectionHeader(if (d == LocalDate.now()) "Today" else Fmt.full(d)) }
                        item {
                            ClayCard(Modifier.fillMaxWidth()) {
                                items.forEachIndexed { i, e ->
                                    if (i > 0) Divider()
                                    RecordRow(
                                        e.payee, listOfNotNull(e.category, e.sourceLabel(), if (e.isTransfer) "not counted" else null).joinToString(" · "),
                                        brand = e.bankKey ?: e.payee, trailing = (if (e.direction == "CREDIT") "+" else "") + Fmt.money(e.amountPaise.fromPaise()).substringBefore(".00"),
                                        chip = if (e.needsReview) "Review" else null, onClick = { nav.navigate("expense/${e.id}") },
                                    )
                                }
                            }
                        }
                    }
                    if (days.size > shownDays) item { Pill("Show ${minOf(10, days.size - shownDays)} more days", onClick = { shownDays += 10 }) }
                }
            }
        }
    }
}

/** One account's month: spent, how (UPI, card…), top categories, and for a card, the bill paid. */
@Composable
private fun AccountCard(a: com.zeusvault.core.domain.MoneyFlow.Account, onOpen: () -> Unit) {
    val c = Clay.colors
    ClayCard(Modifier.fillMaxWidth().testTag("account_${a.key}"), tone = if (a.kind == com.zeusvault.core.domain.MoneyFlow.Kind.CARD) Tone.VIOLET_TINT else Tone.PLAIN, onClick = onOpen, clickLabel = "Show ${a.label} spends") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (a.bankKey != null) com.zeusvault.ui.components.BrandTile(a.bankKey, 40.dp)
            else IconBlob(if (a.kind == com.zeusvault.core.domain.MoneyFlow.Kind.CASH) ZIcons.Rupee else ZIcons.Bank, peach = a.kind == com.zeusvault.core.domain.MoneyFlow.Kind.CASH, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.label, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(plural(a.count, "spend"), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            Text(Fmt.money(a.spent).substringBefore(".00"), style = MaterialTheme.typography.titleLarge.tabular, color = c.text)
        }
        if (a.byMethod.size > 1) Text(a.byMethod.joinToString(" · ") { "${it.first} ${Fmt.money(it.second).substringBefore(".00")}" }, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        if (a.topCategories.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            a.topCategories.forEach { (cat, amt) -> Pill("$cat ${Fmt.money(amt).substringBefore(".00")}") }
        }
        if (a.kind == com.zeusvault.core.domain.MoneyFlow.Kind.CARD && a.billPaid.signum() > 0)
            Text("Bill paid ${Fmt.money(a.billPaid).substringBefore(".00")}, matched to these spends", style = MaterialTheme.typography.bodySmall, color = c.violet5, modifier = Modifier.padding(top = 8.dp))
        if (a.received.signum() > 0)
            Text("Received ${Fmt.money(a.received).substringBefore(".00")}", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Edit, recategorise, split, mark as a transfer between own accounts, or delete. Manual entries for cash. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpenseEdit(id: Long, mode: String? = null) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var existing by remember { mutableStateOf<ExpenseEntity?>(null) }
    var amount by remember { mutableStateOf("") }
    var payee by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(if (mode == "cash_in") "Income" else "Other") }
    var method by remember { mutableStateOf("CASH") }
    var direction by remember { mutableStateOf(if (mode == "cash_in") "CREDIT" else "DEBIT") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var note by remember { mutableStateOf("") }
    var transfer by remember { mutableStateOf(false) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    val accounts by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    var splitting by remember { mutableStateOf(false) }
    val parts = remember { mutableStateListOf<Pair<String, String>>() }
    var confirmDelete by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id != 0L) s.expenses.get(id)?.let { e ->
            existing = e; amount = Fmt.editable(e.amountPaise.fromPaise()); payee = e.payee; category = e.category; method = e.method
            direction = e.direction; date = e.timestamp.toLocalDate().toString(); note = e.note ?: ""; transfer = e.isTransfer; accountId = e.accountRecordId
        }
    }
    val e = existing
    val busy = com.zeusvault.ui.components.rememberBusy()
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    val dirty = rememberDirty(id == 0L || existing != null) { listOf(amount, payee, category, method, direction, date, note, transfer, accountId, parts.toList()) }
    Screen(if (id == 0L) when (mode) { "cash" -> "Add a cash spend"; "cash_in" -> "Cash received"; else -> "Add an expense" } else payee.ifBlank { "Expense" }, e?.let { "From ${if (it.source == "SMS") "SMS" else it.source.lowercase()} · ${Brands.byKey(it.bankKey)?.name ?: it.sourceLabel()}" } ?: "Cash or any manual spend", onBack = { nav.popBackStack() }, bottomPadding = false, dirty = dirty) {
        if (e?.needsReview == true) item { Pill("The parser was unsure about this one. Check and save.", peach = true) }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ClayField("Amount *", amount, { amount = it.filter { ch -> ch.isDigit() || ch == '.' } }, keyboard = KeyboardType.Decimal, prefix = "₹",
                        error = if (showErrors && Fmt.parseMoney(amount)?.signum() != 1) "Enter an amount" else null, testTag = "amount")
                    ClayField("Payee *", payee, { payee = it }, hint = "Who you paid", error = if (showErrors && payee.isBlank()) "Payee is needed" else null, testTag = "payee")
                    ChipRow(listOf("Spent", "Received"), if (direction == "DEBIT") "Spent" else "Received") { direction = if (it == "Spent") "DEBIT" else "CREDIT" }
                    Text("Category", style = MaterialTheme.typography.labelMedium, color = c.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpenseCategories.all.forEach { cat -> Pill(cat, selected = category == cat, onClick = { category = cat }) }
                    }
                    Text("Paid by", style = MaterialTheme.typography.labelMedium, color = c.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("CASH" to "Cash", "UPI" to "UPI", "CREDIT_CARD" to "Credit card", "DEBIT_CARD" to "Debit card", "NETBANKING" to "Net banking", "OTHER" to "Other")
                            .forEach { (k, l) -> Pill(l, selected = method == k, onClick = { method = k }) }
                    }
                    com.zeusvault.ui.components.DateField("Date", date, { date = it }, error = Fmt.dateError(date, required = true), testTag = "expense_date")
                    ClayField("Note", note, { note = it })
                    val linkable = accounts.filter { it.type.id in setOf("bank_account", "credit_card", "debit_card") }
                    if (linkable.isNotEmpty() && method != "CASH") {
                        Text(if (accountId == null && e?.source == "SMS") "Link account: this alert didn't match a saved account or card" else "Account or card", style = MaterialTheme.typography.labelMedium, color = if (accountId == null && e?.source == "SMS") c.peachInk else c.muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            linkable.forEach { r ->
                                val label = r.title + ((r["last4"] ?: r["account_no"]?.takeLast(4))?.let { " ··$it" } ?: "")
                                Pill(label, selected = accountId == r.id, onClick = { accountId = if (accountId == r.id) null else r.id })
                            }
                        }
                    }
                    SwitchRow("Transfer between my own accounts", "Not counted as spending", transfer) { transfer = it }
                    if (e != null) Text("Changing the category or payee name teaches the app: every entry from ${e.payee} follows.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
        if (e != null) item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Split into categories", null, splitting) { splitting = it; if (it && parts.isEmpty()) { parts += (amount to category); parts += ("" to "Other") } }
                if (splitting) {
                    parts.forEachIndexed { i, (a, cat) ->
                        Row(verticalAlignment = Alignment.Bottom) {
                            ClayField("Part ${i + 1}", a, { v -> parts[i] = v to cat }, Modifier.weight(1f), keyboard = KeyboardType.Decimal, prefix = "₹")
                            Spacer(Modifier.width(8.dp))
                            Pill(cat, onClick = { parts[i] = a to ExpenseCategories.all[(ExpenseCategories.all.indexOf(cat) + 1) % ExpenseCategories.all.size] })
                        }
                    }
                    Pill("+ Part", onClick = { parts += ("" to "Other") })
                    val total = parts.sumOf { Fmt.parseMoney(it.first)?.toPaise() ?: 0 }
                    Text("Parts add up to ${Fmt.money(total.fromPaise())} of ${Fmt.money(e.amountPaise.fromPaise())}", style = MaterialTheme.typography.bodySmall, color = if (total == e.amountPaise) c.violet5 else c.peachInk)
                    ClayButton("Split", enabled = total == e.amountPaise) {
                        scope.launch(Dispatchers.Main) { s.expenses.split(e, parts.map { (Fmt.parseMoney(it.first) ?: BigDecimal.ZERO) to it.second }); snacks.show("Split saved"); nav.popBackStack() }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClayButton("Save", Modifier.fillMaxWidth().testTag("save_expense"), busy = busy.active) {
                    showErrors = true
                    val amt = Fmt.parseMoney(amount)
                    val d = Fmt.date(date)
                    if (amt == null || amt.signum() <= 0 || payee.isBlank() || d == null) { haptics(com.zeusvault.ui.theme.Haptic.ERROR); return@ClayButton }
                    busy.run {
                        val acct = accountId?.let { id -> accounts.firstOrNull { it.id == id } }
                        val acctBank = acct?.let { com.zeusvault.core.brand.Brands.match(it[it.type.brandKey ?: "bank"])?.key }
                        val acctLast4 = acct?.let { it["last4"] ?: it["account_no"]?.takeLast(4) }
                        if (e == null) s.expenses.addManual(amt, payee, category, method, d, note.ifBlank { null }, direction, accountId)
                        else s.expenses.update(e.copy(amountPaise = amt.toPaise(), payee = payee.trim(), category = category, method = method, direction = direction,
                            timestamp = d.atTime(e.timestamp.toLocalDate().let { java.time.LocalTime.NOON }).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().takeIf { d != e.timestamp.toLocalDate() } ?: e.timestamp,
                            note = note.ifBlank { null }, isTransfer = transfer, accountRecordId = accountId,
                            bankKey = acctBank ?: e.bankKey, last4 = acctLast4 ?: e.last4))
                        app.checkBudgets(s)
                        app.refreshAll()
                        snacks.show("Saved")
                        nav.popBackStack()
                    }
                }
                if (e != null) ClayButton("Delete", Modifier.fillMaxWidth(), peach = true) { confirmDelete = true }
            }
        }
    }
    if (confirmDelete && e != null) ConfirmDialog("Delete this expense?", "${e.payee}, ${Fmt.money(e.amountPaise.fromPaise())}. You can undo for 10 seconds.", "Delete", onConfirm = {
        confirmDelete = false
        scope.launch(Dispatchers.Main) {
            val gone = s.expenses.delete(e.id) ?: return@launch
            nav.popBackStack()
            snacks.undo("Expense deleted", onUndo = { s.expenses.restore(gone) })
        }
    }, onDismiss = { confirmDelete = false })
}

/** Month's total against the overall budget and a bar per category; peach when running ahead of pace. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetsScreen() {
    val snacks = LocalSnacks.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val ym = remember { YearMonth.now() }
    val budgets by remember(s) { s.expenses.budgets() }.collectAsStateWithLifecycle(emptyList())
    val month by remember(s) { s.expenses.month(ym) }.collectAsStateWithLifecycle(emptyList())
    val prev by remember(s) { s.expenses.month(ym.minusMonths(1)) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<String?>(null) }
    var limit by remember { mutableStateOf("") }
    var a1 by remember { mutableStateOf("80") }
    var a2 by remember { mutableStateOf("100") }
    var rollover by remember { mutableStateOf(false) }
    val view = Budgets.view(ym, budgets, month, prev, LocalDate.now())
    Screen("Budgets", "${Fmt.monthYear(ym)} · alerts at 80% and 100%", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.HERO) {
                Text("Spent of ${Fmt.money(view.limit).substringBefore('.')}", style = MaterialTheme.typography.titleSmall, color = c.onHero)
                com.zeusvault.ui.components.BigNumber(Fmt.money(view.spent).substringBefore('.'), c.onHero, 32)
                Text("${Fmt.money(view.left).substringBefore('.')} left · ${view.daysLeft} days to go", style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.85f))
            }
        }
        view.lines.firstOrNull { it.percent >= 80 || it.aheadOfPace }?.let { l ->
            item {
                ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH) {
                    Text("${l.category} is at ${l.percent}% of its budget. A gentle heads-up, no lock-out.", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                }
            }
        }
        if (view.lines.isEmpty()) item { EmptyState(ZIcons.Chart, "No budgets yet", "Pick a category below to set a monthly budget.") }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                view.lines.forEach { l ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row {
                            Text(l.category, Modifier.weight(1f).testTag("budget_${l.category}"), style = MaterialTheme.typography.titleMedium, color = c.text)
                            Text("${Fmt.money(l.spent).substringBefore('.')} of ${Fmt.money(l.limit).substringBefore('.')}", style = MaterialTheme.typography.bodyMedium.tabular, color = c.muted)
                        }
                        ProgressTrack(l.percent / 100f, peach = l.aheadOfPace || l.percent >= 100)
                        if (l.rolloverIn.signum() > 0) Text("Includes ${Fmt.money(l.rolloverIn)} rolled over", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Pill("Edit ${l.category} budget", onClick = {
                            val b = budgets.first { it.category == l.category }
                            editing = l.category; limit = Fmt.editable(b.limitPaise.fromPaise()); a1 = b.alert1.toString(); a2 = b.alert2.toString(); rollover = b.rollover
                        })
                    }
                }
            }
        }
        item { SectionHeader("Set a budget") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpenseCategories.all.filter { it !in setOf("Income", "Transfers") }.forEach { cat ->
                    Pill(cat, selected = editing == cat, onClick = { editing = cat; limit = budgets.firstOrNull { it.category == cat }?.limitPaise?.fromPaise()?.let { Fmt.editable(it) } ?: ""; rollover = false })
                }
            }
        }
        editing?.let { cat ->
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(cat, style = MaterialTheme.typography.titleLarge, color = c.text)
                        ClayField("Monthly budget", limit, { limit = it.filter { ch -> ch.isDigit() || ch == '.' } }, keyboard = KeyboardType.Decimal, prefix = "₹", testTag = "budget_limit")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ClayField("First alert %", a1, { a1 = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                            ClayField("Second alert %", a2, { a2 = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), keyboard = KeyboardType.Number)
                        }
                        SwitchRow("Roll over what's left", "Unspent budget adds to next month", rollover) { rollover = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ClayButton("Save budget", Modifier.testTag("save_budget")) {
                                val l = Fmt.parseMoney(limit) ?: return@ClayButton
                                scope.launch(Dispatchers.Main) { s.expenses.putBudget(BudgetEntity(cat, l.toPaise(), a1.toIntOrNull() ?: 80, a2.toIntOrNull() ?: 100, rollover)); editing = null }
                            }
                            if (budgets.any { it.category == cat }) ClayButton("Remove", peach = true) { scope.launch(Dispatchers.Main) {
                                val old = budgets.firstOrNull { it.category == cat }
                                s.expenses.removeBudget(cat); editing = null
                                if (old != null) snacks.undo("$cat budget removed", onUndo = { s.expenses.putBudget(old) })
                            } }
                        }
                    }
                }
            }
        }
    }
}

/** Rules learned from corrections ("RAJU KIRANA to Groceries"); editable here. */
@Composable
fun PayeeRulesScreen() {
    val snacks = LocalSnacks.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val rules by remember(s) { s.expenses.rules() }.collectAsStateWithLifecycle(emptyList())
    Screen("Payee rules", "Learned from your corrections", onBack = { nav.popBackStack() }) {
        if (rules.isEmpty()) item { EmptyState(ZIcons.Wand, "No rules yet", "Change an expense's category or payee and the app remembers it for that payee.") }
        if (rules.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                rules.forEach { r ->
                    RecordRow(r.displayName ?: r.payeeKey, listOfNotNull(r.category?.let { "→ $it" }, if (r.isTransfer) "transfer" else null).joinToString(" · "), brand = r.displayName ?: r.payeeKey) {
                        IconAction(ZIcons.Trash, "Delete rule for ${r.displayName ?: r.payeeKey}") { scope.launch(Dispatchers.Main) {
                            s.expenses.deleteRule(r.payeeKey)
                            snacks.undo("Rule for ${r.displayName ?: r.payeeKey} removed", onUndo = { s.db.payeeRules().put(r) })
                        } }
                    }
                }
            }
        }
    }
}

/** SMS access, a one-time 90-day import, the notification listener backup route and statement CSV import. */
@Composable
fun SmsSetupScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    var progress by remember { mutableStateOf<SmsImporter.Progress?>(null) }
    var importing by remember { mutableStateOf(false) }
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var smsGranted by remember { mutableStateOf(granted(Manifest.permission.RECEIVE_SMS) && granted(Manifest.permission.READ_SMS)) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        smsGranted = r.values.all { it }
        if (smsGranted) scope.launch(Dispatchers.Main) { app.settings.update { it.copy(smsEnabled = true) } }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.Main) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: return@launch
            val n = s.expenses.importCsv(text, s.records.allOnce())
            app.refreshAll()
            snacks.show("Imported $n entries from the statement")
        }
    }
    Screen("SMS and import", "Parsed on this phone. OTPs are skipped and never saved.", onBack = { nav.popBackStack() }) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Read bank SMS", "New bank and UPI alerts become expenses", settings?.smsEnabled == true && smsGranted) { on ->
                    if (on && !smsGranted) perms.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                    else scope.launch(Dispatchers.Main) { app.settings.update { it.copy(smsEnabled = on) } }
                }
                Text("Only messages from about 200 bank, card and UPI senders. Only the parsed fields are saved, encrypted; the SMS text is not kept.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        item {
            if (importing) ProgressCard("Importing bank SMS", progress?.done ?: 0, progress?.total ?: 0, "OTPs are skipped and never saved")
            else ClayButton("Import the last 90 days", Modifier.fillMaxWidth(), enabled = smsGranted) {
                importing = true
                scope.launch(Dispatchers.Main) {
                    val n = SmsImporter.import(app) { p -> progress = p }
                    importing = false
                    snacks.show("Imported $n expenses")
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Bank app notifications", "Backup route: reads payment notifications from bank and UPI apps", settings?.notificationListenerEnabled == true) { on ->
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(notificationListenerEnabled = on) } }
                    if (on) { app.autoLock.suspended = true; context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                }
            }
        }
        item { ClayButton("Import a statement CSV", Modifier.fillMaxWidth(), secondary = true) { csv.launch(arrayOf("text/*", "text/csv", "*/*")) } }
        item { Text("Messages the parser could not read: ${SmsIntake.missed(context)} (counted, never stored)", style = MaterialTheme.typography.bodySmall, color = c.muted) }
        item {
            var sender by remember { mutableStateOf("") }
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Missing a bank?", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Add the sender ID shown on its SMS, like AD-MYBANK.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                ClayField("Sender ID", sender, { sender = it.uppercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' } })
                Spacer(Modifier.height(8.dp))
                ClayButton("Add sender", enabled = sender.length >= 4) {
                    val core = SmsIntake.core(sender)
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(extraSenders = it.extraSenders + core) }; sender = ""; snacks.show("$core added") }
                }
                settings?.extraSenders?.forEach { x -> RecordRow(x, "Added by you", icon = ZIcons.Mail) { IconAction(ZIcons.Trash, "Remove $x") { scope.launch(Dispatchers.Main) {
                    app.settings.update { it.copy(extraSenders = it.extraSenders - x) }
                    snacks.undo("$x removed", onUndo = { app.settings.update { it.copy(extraSenders = it.extraSenders + x) } })
                } } } }
            }
        }
    }
}
