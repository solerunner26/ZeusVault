package com.zeusvault.ui.screens

import com.zeusvault.ui.selectTab
import com.zeusvault.ui.theme.screenBackground
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.data.fromPaise
import com.zeusvault.core.domain.Budgets
import com.zeusvault.core.domain.DueStatus
import com.zeusvault.core.domain.MoneyLent
import com.zeusvault.core.domain.NomineeCheck
import com.zeusvault.core.domain.Subscriptions
import com.zeusvault.core.schema.Fmt
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.BigNumber
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Ring
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.appear
import com.zeusvault.ui.components.BrandTile
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.ThemeMode
import com.zeusvault.ui.theme.tabular
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

fun money(v: BigDecimal, hide: Boolean) = if (hide) "₹ ••••" else Fmt.money(v).substringBefore('.')
fun compact(v: BigDecimal, hide: Boolean) = if (hide) "₹ ••••" else Fmt.compact(v)

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var refreshing by remember { mutableStateOf(false) }
    val snacks = com.zeusvault.ui.components.LocalSnacks.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = remember { LocalDate.now() }
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val dues by remember(s) { s.reminders.dues(today) }.collectAsStateWithLifecycle(emptyList())
    val ym = remember { YearMonth.now() }
    val month by remember(s) { s.expenses.month(ym) }.collectAsStateWithLifecycle(emptyList())
    val budgets by remember(s) { s.expenses.budgets() }.collectAsStateWithLifecycle(emptyList())
    val review by remember(s) { s.expenses.needsReview().map { it.size } }.collectAsStateWithLifecycle(0)
    val hideFlow by remember(s) { s.prefs.observe("hide_amounts") }.collectAsStateWithLifecycle(null)
    val snapshots by remember(s) { s.planning.snapshots() }.collectAsStateWithLifecycle(emptyList())
    val trendPoints = snapshots.takeLast(12).map { (it.assetsPaise - it.liabilitiesPaise).toFloat() }
    val hide = hideFlow == "1"
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    var notifAllowed by remember { mutableStateOf(android.os.Build.VERSION.SDK_INT < 33 || androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val notifPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        notifAllowed = ok
        if (ok) snacks.show("Reminders are on")
    }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(records) { photo = app.ambient.read().photo }

    val list = records
    val profile = list?.firstOrNull { it.type.id == "my_profile" }
    val nw = remember(list) { list?.let { com.zeusvault.core.domain.NetWorthCalc.compute(it) } }
    val open = dues.filter { it.status == DueStatus.OPEN || it.status == DueStatus.OVERDUE }
    val overdue = dues.filter { it.status == DueStatus.OVERDUE }
    val (spent, _) = s.expenses.totals(month)
    val budgetTotal = budgets.sumOf { it.limitPaise }.fromPaise()
    val dueMonth = open.filter { YearMonth.from(it.date) == ym }.mapNotNull { it.amount }.fold(BigDecimal.ZERO, BigDecimal::add)
    val people = remember(list) { list?.let { s.records.peopleOf(it) } ?: emptyMap() }
    val nominee = remember(list) { list?.let { NomineeCheck.run(it, today, people) } }
    val subs = remember(list) { list?.let { Subscriptions.summary(it, today) } }
    val lent = remember(list) { list?.let { MoneyLent.summary(it, today, people) } }
    val greeting = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            if (!refreshing) {
                refreshing = true
                haptics(com.zeusvault.ui.theme.Haptic.TICK)
                scope.launch(Dispatchers.Main) { try { app.refreshAll() } finally { refreshing = false } }
            }
        },
        modifier = Modifier.fillMaxSize().screenBackground(c),
    ) {
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().testTag("screen_list"),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(Modifier.testTag("home"), verticalAlignment = Alignment.CenterVertically) {
                ProfileSwitcher(list ?: emptyList(), photo)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("$greeting${profile?.get("first_name")?.let { ", $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    Text(open.count { it.date <= today.plusDays(7) }.let { n -> if (n == 0) "Your vault is up to date" else "$n due this week" }, style = MaterialTheme.typography.headlineMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconAction(if (c.isDark) ZIcons.Moon else ZIcons.Sun, "Switch theme", tint = c.peach5) {
                    haptics(com.zeusvault.ui.theme.Haptic.TICK)
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(appearance = it.appearance.copy(mode = if (c.isDark) ThemeMode.LIGHT else ThemeMode.DARK)) } }
                }
            }
        }
        if (list == null) { item { SkeletonRows(5) }; return@LazyColumn }
        item { ActiveProfileCard(list) }
        item {
            ClayCard(Modifier.fillMaxWidth().appear(0).testTag("net_worth"), tone = Tone.HERO, onClick = { nav.navigate("planning/assets") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Net worth", style = MaterialTheme.typography.titleSmall, color = c.onHero.copy(alpha = 0.9f), modifier = Modifier.weight(1f))
                    Box(Modifier.size(32.dp)) {
                        Icon(if (hide) ZIcons.EyeOff else ZIcons.Eye, if (hide) "Show amounts" else "Hide amounts", Modifier.size(20.dp).align(Alignment.Center)
                            .then(Modifier.clickableNoRipple { haptics(com.zeusvault.ui.theme.Haptic.TICK); scope.launch(Dispatchers.Main) { s.prefs.put("hide_amounts", if (hide) "0" else "1") } }), tint = c.onHero)
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) {
                        if (hide) BigNumber(compact(BigDecimal.ZERO, true), c.onHero)
                        else com.zeusvault.ui.components.AnimatedMoney(nw?.net ?: BigDecimal.ZERO, { Fmt.compact(it) }, c.onHero)
                    }
                    if (trendPoints.size >= 2) com.zeusvault.ui.components.Sparkline(trendPoints, c.onHero, Modifier.width(90.dp).height(36.dp))
                }
                Text("Assets ${compact(nw?.totalAssets ?: BigDecimal.ZERO, hide)}  ·  Loans ${compact(nw?.totalLiabilities ?: BigDecimal.ZERO, hide)}", style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.85f))
            }
        }
        if (overdue.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH, onClick = { nav.navigate("reminders") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBlob(ZIcons.Warning, peach = true, size = 36.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Overdue: ${overdue.joinToString { it.title }}", style = MaterialTheme.typography.titleSmall, color = c.peachInk, maxLines = 2)
                }
            }
        }
        item {
            // Tiles grow with large text (Accessibility font size) instead of clipping; both columns stay level.
            Row(Modifier.appear(1).height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ClayCard(Modifier.weight(1f).heightIn(min = 244.dp).fillMaxHeight().testTag("dues_tile"), tone = Tone.PEACH, onClick = { nav.navigate("reminders") }) {
                    Text("Upcoming dues", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                    Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (open.isEmpty()) Text("All dues paid", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                        open.take(3).forEach { d ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BrandTile(d.brandKey, 32.dp, d.title)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(d.title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(Fmt.relative(d.date, today), style = MaterialTheme.typography.bodySmall, color = if (d.status == DueStatus.OVERDUE) c.peachInk else c.muted)
                                }
                            }
                        }
                    }
                    Text(money(dueMonth, hide), style = MaterialTheme.typography.titleLarge.tabular, color = c.text)
                    Text("due this month", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ClayCard(Modifier.fillMaxWidth().weight(1f).heightIn(min = 115.dp), onClick = { nav.selectTab("expenses") }) {
                        Text("Spent in ${ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.titleSmall, color = c.muted)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(money(spent, hide), style = MaterialTheme.typography.headlineSmall.tabular, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
                            if (budgetTotal.signum() > 0) Ring((spent.toFloat() / budgetTotal.toFloat()), description = "Share of budget used")
                        }
                        if (budgetTotal.signum() > 0) Text("${(spent.toFloat() * 100 / budgetTotal.toFloat()).toInt()}% of budget", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    ClayCard(Modifier.fillMaxWidth().weight(1f).heightIn(min = 115.dp), onClick = { nav.selectTab("expenses") }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBlob(ZIcons.Warning, peach = true, size = 36.dp, iconSize = 18.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("$review", style = MaterialTheme.typography.headlineMedium, color = c.text)
                        }
                        Text("To review", style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text("Bank SMS to check", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 2)
                    }
                }
            }
        }
        item {
            ClayCard(Modifier.fillMaxWidth().appear(2), padding = PaddingValues(vertical = 14.dp, horizontal = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    QuickAdd(ZIcons.Card, "Card", false) { nav.navigate("edit/credit_card/0") }
                    QuickAdd(ZIcons.Shield, "Policy", true) { nav.navigate("add/INSURANCE") }
                    QuickAdd(ZIcons.Document, "Document", false) { nav.navigate("scan/0/newdoc") }
                    QuickAdd(ZIcons.Rupee, "Cash spend", true) { nav.navigate("expense/0?mode=cash") }
                }
            }
        }
        com.zeusvault.update.UpdateState.latest(context)?.let { v ->
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("update_ready"), tone = Tone.VIOLET_TINT, onClick = { nav.navigate("update") }, clickLabel = "Open updates") {
                    RecordRow("Zeus Vault $v is ready", "Tap to update. Your vault and settings stay.", icon = ZIcons.Refresh, onClick = { nav.navigate("update") })
                }
            }
        }
        if (open.isNotEmpty()) {
            item { SectionHeader("Coming up", open.size.coerceAtMost(5), "All") { nav.navigate("reminders") } }
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("coming_up")) {
                    open.take(5).forEachIndexed { i, d ->
                        if (i > 0) com.zeusvault.ui.components.Divider()
                        DueRow(d, today, onPaid = {
                            scope.launch(Dispatchers.Main) {
                                s.reminders.markPaid(d.key); app.refreshAll()
                                snacks.undo("${d.title} marked paid", onUndo = { s.reminders.undo(d.key); app.refreshAll() })
                            }
                        }, onSnooze = null, onPay = null, onOpen = { if (d.source == "record") nav.navigate("record/${d.sourceId}") else nav.navigate("reminders") })
                    }
                }
            }
        }
        settings?.let { st -> if (!st.notifPromptShown && !notifAllowed) item {
            // Explain first, in our own words; Android's permission prompt comes only after "Turn on".
            ClayCard(Modifier.fillMaxWidth().testTag("notif_card"), tone = Tone.VIOLET_TINT) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBlob(ZIcons.Bell, size = 40.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Get a nudge before things are due", style = MaterialTheme.typography.titleMedium, color = c.text)
                }
                Text("Zeus Vault tells you 7 days before a premium, EMI, card bill or renewal, and again on the day. Notices never show account or card numbers.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClayButton("Turn on") {
                        scope.launch(Dispatchers.Main) { app.settings.update { it.copy(notifPromptShown = true) } }
                        if (android.os.Build.VERSION.SDK_INT >= 33) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    ClayButton("Not now", secondary = true) { scope.launch(Dispatchers.Main) { app.settings.update { it.copy(notifPromptShown = true) } } }
                }
            }
        } }
        settings?.let { st -> if ((st.notifPromptShown || notifAllowed) && !st.batteryPromptShown && !ReliableReminders.ignoring(context)) item {
            ClayCard(Modifier.fillMaxWidth().testTag("battery_card"), tone = Tone.VIOLET_TINT) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBlob(ZIcons.Bell, size = 40.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Keep reminders on time", style = MaterialTheme.typography.titleMedium, color = c.text)
                }
                Text(ReliableReminders.advice(), style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClayButton("Battery settings") {
                        scope.launch(Dispatchers.Main) { app.settings.update { it.copy(batteryPromptShown = true) } }
                        ReliableReminders.open(context, app)
                    }
                    ClayButton("Not now", secondary = true) { scope.launch(Dispatchers.Main) { app.settings.update { it.copy(batteryPromptShown = true) } } }
                }
            }
        } }
        if (list.size <= 1) item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                Text("Start with your bank accounts and insurance", style = MaterialTheme.typography.titleLarge, color = c.text)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton("Bank account") { nav.navigate("edit/bank_account/0") }
                    ClayButton("Insurance", secondary = true) { nav.navigate("add/INSURANCE") }
                }
            }
        }
        item {
            Row(Modifier.appear(3), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MiniTile(Modifier.weight(1f), ZIcons.Shield, "Nominees", nominee?.let { if (it.severeCount == 0) "All set" else "${it.severeCount} to fix" } ?: "", (nominee?.severeCount ?: 0) > 0) { nav.navigate("planning/nominations") }
                MiniTile(Modifier.weight(1f), ZIcons.Repeat, "Subscriptions", subs?.let { money(it.monthly, hide) + "/mo" } ?: "", false) { nav.navigate("subscriptions") }
                MiniTile(Modifier.weight(1f), ZIcons.Handshake, "Lent", lent?.let { money(it.owedToYou, hide) } ?: "", (lent?.overdue ?: 0) > 0) { nav.navigate("lent") }
            }
        }
        val pinned = list.filter { it.pinned }
        if (pinned.isNotEmpty()) {
            item { SectionHeader("Pinned", pinned.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    pinned.forEach { r -> RecordRow(r.title, r.subtitle, brand = r.type.brandKey?.let { r[it] }, onClick = { nav.navigate("record/${r.id}") }) }
                }
            }
        }
        val budgetAlert = Budgets.view(ym, budgets, month, emptyList(), today).lines.firstOrNull { it.percent >= 80 }
        budgetAlert?.let { l ->
            item {
                ClayCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("budgets") }) {
                    Text("${l.category} is at ${l.percent}% of its budget", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("A gentle heads-up, nothing is blocked.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
        settings?.let { st ->
            if (!st.smsEnabled && st.lastBackupAt == 0L && list.size > 3) item {
                ClayCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("settings/backup") }) {
                    Text("Take your first backup", style = MaterialTheme.typography.titleMedium, color = c.text)
                    Text("An encrypted .uvault file you keep safe.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
    }
    }
}

@Composable
private fun QuickAdd(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, peach: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickableNoRipple(label, onClick)) {
        IconBlob(icon, peach = peach)
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Clay.colors.text)
    }
}

@Composable
private fun MiniTile(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, alert: Boolean, onClick: () -> Unit) {
    val c = Clay.colors
    ClayCard(modifier.height(118.dp), tone = if (alert) Tone.PEACH else Tone.PLAIN, padding = PaddingValues(12.dp), onClick = onClick) {
        IconBlob(icon, peach = alert, size = 34.dp, iconSize = 18.dp)
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodySmall.tabular, color = if (alert) c.peachInk else c.muted, maxLines = 1)
    }
}

fun Modifier.clickableNoRipple(label: String? = null, onClick: () -> Unit): Modifier =
    this.clickable(onClickLabel = label, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)


/**
 * Some phones stop background alarms unless the app is excluded from battery optimisation; Xiaomi,
 * Oppo, Vivo, Realme and OnePlus also need an extra autostart setting.
 */
object ReliableReminders {
    private val strictBrands = setOf("xiaomi", "redmi", "poco", "oppo", "vivo", "realme", "oneplus", "iqoo")

    fun ignoring(context: android.content.Context): Boolean =
        context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    fun advice(brand: String = android.os.Build.MANUFACTURER): String {
        val base = "For timely reminders, open Battery settings, choose All apps, then Zeus Vault. Select Don’t optimise."
        return if (brand.lowercase() in strictBrands) "$base On ${brand.replaceFirstChar { it.uppercase() }} phones, also turn on Autostart for Zeus Vault in the phone's app settings." else base
    }

    fun batterySettings() = android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun open(context: android.content.Context, app: com.zeusvault.core.session.AppContainer) {
        app.autoLock.suspended = true
        runCatching {
            context.startActivity(batterySettings())
        }.onFailure { app.autoLock.suspended = false }
    }
}
