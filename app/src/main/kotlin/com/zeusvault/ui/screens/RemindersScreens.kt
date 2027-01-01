package com.zeusvault.ui.screens

import kotlinx.coroutines.Dispatchers
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.brand.Brands
import com.zeusvault.core.crypto.SecureClipboard
import com.zeusvault.core.data.CustomReminderEntity
import com.zeusvault.core.data.toPaise
import com.zeusvault.core.domain.DueEngine
import com.zeusvault.core.domain.DueItem
import com.zeusvault.core.domain.DueStatus
import com.zeusvault.core.domain.PayKind
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.session.AppContainer
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SuccessState
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.Haptic
import com.zeusvault.ui.theme.rememberHaptics
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Zeus Vault never moves money: a due bill shows a pay button that hands you to the app you pay with.
 * CRED has no link to a specific card, so the amount is copied and a hint names the card first.
 */
object PayHandoff {
    const val CRED = "com.dreamplug.androidapp"

    fun cred(context: Context, app: AppContainer, d: DueItem): String? {
        d.amount?.let { SecureClipboard.copy(context, "zv:amount", it.toPlainString(), sensitive = false) }
        val launch = context.packageManager.getLaunchIntentForPackage(CRED) ?: return "CRED is not installed"
        app.autoLock.suspended = true
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val bank = Brands.match(d.brandKey)?.short ?: d.title.substringBefore(' ')
        return "Pick $bank card ending ${d.cardLast4 ?: "····"}" + if (d.amount != null) ". Amount copied." else ""
    }

    fun bankApp(context: Context, app: AppContainer, brandKey: String?): String? {
        val pkg = (Brands.match(brandKey) ?: Brands.byKey(brandKey))?.packageName ?: return "No app known for this bank"
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "The bank's app is not installed"
        app.autoLock.suspended = true
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return null
    }

    /** Standard UPI payment link: your UPI app opens with payee and amount filled; you confirm with your UPI PIN. */
    fun upiUri(payee: String, name: String, amount: BigDecimal?, note: String): Uri = Uri.Builder().scheme("upi").authority("pay")
        .appendQueryParameter("pa", payee).appendQueryParameter("pn", name)
        .apply { amount?.let { appendQueryParameter("am", it.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()) } }
        .appendQueryParameter("cu", "INR").appendQueryParameter("tn", note).build()

    fun upi(context: Context, app: AppContainer, d: DueItem, upiId: String): String? {
        val i = Intent(Intent.ACTION_VIEW, upiUri(upiId, d.title, d.amount, d.title))
        return runCatching { app.autoLock.suspended = true; context.startActivity(Intent.createChooser(i, "Pay with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); null }.getOrElse { "No UPI app found" }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DueRow(d: DueItem, today: LocalDate, onPaid: () -> Unit, onSnooze: (() -> Unit)?, onPay: (() -> Unit)?, onOpen: () -> Unit, onLead: (() -> Unit)? = null) {
    val c = Clay.colors
    Column {
        RecordRow(
            d.title,
            listOfNotNull(Fmt.dayMonth(d.date), d.amount?.let { Fmt.money(it) }, Fmt.relative(d.date, today).lowercase()).joinToString(" · "),
            brand = d.brandKey ?: d.title, subtitlePeach = d.status == DueStatus.OVERDUE, onClick = onOpen,
        )
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(start = 52.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Mark paid", onClick = onPaid)
            onSnooze?.let { Pill("Snooze", onClick = it) }
            onPay?.let { Pill(if (d.payKind == PayKind.CARD_BILL) "Pay on CRED" else "Pay", peach = true, onClick = it) }
            onLead?.let { Pill("Remind ${d.leadDays}d before", onClick = it) }
        }
    }
}

@Composable
fun RemindersScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val haptics = rememberHaptics()
    val today = remember { LocalDate.now() }
    val dues by remember(s) { s.reminders.dues(today) }.collectAsStateWithLifecycle(null)
    val paidRecently by remember(s) { s.reminders.recentlyPaid(today) }.collectAsStateWithLifecycle(emptyList())
    val settings by app.settings.flow.collectAsStateWithLifecycle(null)
    val minute = settings?.reminderMinuteOfDay ?: 540
    var leadFor by remember { mutableStateOf<DueItem?>(null) }

    fun paid(d: DueItem) = scope.launch(Dispatchers.Main) {
        s.reminders.markPaid(d.key)
        haptics(Haptic.SUCCESS)
        app.refreshAll()
        snacks.undo("${d.title} marked paid", onUndo = { s.reminders.undo(d.key); app.refreshAll() })
    }
    fun snooze(d: DueItem) = scope.launch(Dispatchers.Main) {
        s.reminders.snooze(d.key, today.plusDays(1).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        app.refreshAll(); snacks.show("Snoozed until tomorrow")
    }
    fun pay(d: DueItem): (() -> Unit)? = when {
        d.payKind == PayKind.CARD_BILL -> { { PayHandoff.cred(context, app, d)?.let { snacks.show(it) } } }
        d.upiId != null -> { { PayHandoff.upi(context, app, d, d.upiId)?.let { snacks.show(it) } } }
        d.payKind in setOf(PayKind.PREMIUM, PayKind.EMI, PayKind.RENT) -> { { PayHandoff.bankApp(context, app, d.brandKey)?.let { snacks.show(it) } } }
        else -> null
    }

    val timeText = "%d:%02d %s".format(((minute / 60) + 11) % 12 + 1, minute % 60, if (minute < 720) "AM" else "PM")
    Screen("Reminders", "7 days ahead, then daily at $timeText", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }, actions = {
        IconAction(ZIcons.Calendar, "Month view") { nav.navigate("calendar") }
        Spacer(Modifier.width(8.dp))
        IconAction(ZIcons.Plus, "Add your own reminder") { nav.navigate("reminder_new") }
    }) {
        val list = dues ?: run { item { com.zeusvault.ui.components.SkeletonRows() }; return@Screen }
        val open = list.filter { it.status != DueStatus.PAID }
        if (open.isEmpty()) item { SuccessState("All dues paid", "Nothing is due in the next while. New premiums, EMIs and bills appear here by themselves.") }
        if (paidRecently.isNotEmpty()) {
            item { SectionHeader("Paid recently", paidRecently.size) }
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("paid_recently")) {
                    paidRecently.take(10).forEach { (d, st) ->
                        RecordRow(d.title, "${Fmt.dayMonth(d.date)} · ${if (st.auto) "marked paid from your bank SMS" else "marked paid"}", brand = d.brandKey ?: d.title) {
                            Pill("Undo", onClick = { scope.launch(Dispatchers.Main) { s.reminders.undo(d.key); app.refreshAll(); snacks.show("${d.title} is due again") } })
                        }
                    }
                }
            }
        }
        if (open.isEmpty()) return@Screen
        val overdue = open.filter { it.status == DueStatus.OVERDUE }
        val week = open.filter { it.status != DueStatus.OVERDUE && it.date <= today.plusDays(7) }
        val later = open.filter { it.date > today.plusDays(7) }.take(30)
        listOf(Triple("Overdue", overdue, true), Triple("This week", week, false), Triple("Later", later, false)).forEach { (title, items, peach) ->
            if (items.isEmpty()) return@forEach
            item { SectionHeader(title, items.size) }
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("due_$title"), tone = if (peach) Tone.PEACH else Tone.PLAIN) {
                    items.forEachIndexed { i, d ->
                        if (i > 0) Divider()
                        DueRow(d, today, onPaid = { paid(d) }, onSnooze = { snooze(d) }, onPay = pay(d), onOpen = {
                            when (d.source) { "record" -> nav.navigate("record/${d.sourceId}"); "attachment" -> nav.navigate("viewer/${d.sourceId}"); "wish" -> nav.navigate("wish/${d.sourceId}"); else -> leadFor = d }
                        }, onLead = if (d.source == "record") ({ leadFor = d }) else null)
                    }
                }
            }
        }
        item { Text("Lock-screen notices show the item and days left; amounts appear only after unlock unless you turn that on in Notifications.", style = MaterialTheme.typography.bodySmall, color = c.muted) }
    }
    leadFor?.let { d ->
        var days by remember(d) { mutableStateOf(d.leadDays.toString()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { leadFor = null }, containerColor = c.surface,
            title = { Text("Remind before ${d.title}", color = c.text) },
            text = { ClayField("Days before the due date", days, { days = it.filter(Char::isDigit).take(3) }, keyboard = KeyboardType.Number) },
            confirmButton = { ClayButton("Save") {
                val ruleKey = d.key.substringBeforeLast(':')
                scope.launch(Dispatchers.Main) { s.reminders.setLead(ruleKey, days.toIntOrNull()?.coerceIn(0, 120) ?: 7); app.refreshAll(); leadFor = null }
            } },
            dismissButton = { ClayButton("Cancel", secondary = true) { leadFor = null } },
        )
    }
}

/** The booklet's payments and renewal calendar: the same list in month view. */
@Composable
fun CalendarScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    var ym by remember { mutableStateOf(YearMonth.now()) }
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(emptyList())
    val custom by remember(s) { s.reminders.custom() }.collectAsStateWithLifecycle(emptyList())
    val states by remember(s) { s.reminders.states() }.collectAsStateWithLifecycle(emptyList())
    val items = remember(records, custom, states, ym) { DueEngine.month(records, custom, ym, states) }
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    Screen("Payments", "Payments and renewals · ${Fmt.monthYear(ym)} · ${com.zeusvault.ui.components.plural(items.size, "due")}", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }, actions = {
        IconAction(ZIcons.Back, "Previous month") { ym = ym.minusMonths(1) }; Spacer(Modifier.width(6.dp))
        IconAction(ZIcons.Chevron, "Next month") { ym = ym.plusMonths(1) }
    }) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) { listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = c.muted, style = MaterialTheme.typography.labelMedium) } }
                val offset = ym.atDay(1).dayOfWeek.value - 1
                val cells = (0 until offset).map { null } + (1..ym.lengthOfMonth()).map { ym.atDay(it) }
                cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { d ->
                            Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                                if (d != null) {
                                    val has = items.filter { it.date == d }
                                    val isToday = d == LocalDate.now()
                                    Box(
                                        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                                            .background(when { selected == d -> c.violet5; isToday -> c.violet1; has.isNotEmpty() -> if (has.any { it.status == DueStatus.PAID }) c.violet2 else c.peach2; else -> androidx.compose.ui.graphics.Color.Transparent })
                                            .clickableNoRipple("${Fmt.dayMonth(d)}, ${has.size} dues") { selected = d },
                                        contentAlignment = Alignment.Center,
                                    ) { Text("${d.dayOfMonth}", color = if (selected == d) androidx.compose.ui.graphics.Color.White else c.text, style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        val shown = items.filter { selected == null || it.date == selected }
        if (shown.isEmpty()) item { EmptyState(ZIcons.Calendar, "No dues", "Nothing falls on this day.") }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                shown.forEach { d ->
                    RecordRow(d.title, listOfNotNull(Fmt.dayMonth(d.date), d.payFrom?.let { "from linked account" }, if (d.status == DueStatus.PAID) "paid" else null).joinToString(" · "),
                        brand = d.brandKey ?: d.title, trailing = d.amount?.let { Fmt.money(it).substringBefore('.') }, onClick = { if (d.source == "record") nav.navigate("record/${d.sourceId}") })
                }
            }
        }
    }
}

/** Any reminder you add: title, date, amount, repeat, and an optional UPI ID to pay. */
@Composable
fun CustomReminderScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().plusDays(7).toString()) }
    var amount by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("None") }
    var every by remember { mutableStateOf("30") }
    var lead by remember { mutableStateOf("7") }
    var upi by remember { mutableStateOf("") }
    val custom by remember(s) { s.reminders.custom() }.collectAsStateWithLifecycle(emptyList())
    val busy = com.zeusvault.ui.components.rememberBusy()
    val dirty = com.zeusvault.ui.components.rememberDirty { listOf(title, date, amount, repeat, every, lead, upi) }
    Screen("Your own reminder", "Shows with your other dues", onBack = { nav.popBackStack() }, bottomPadding = false, dirty = dirty) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClayField("Title *", title, { title = it }, hint = "Society maintenance")
                    com.zeusvault.ui.components.DateField("Date", date, { date = it }, error = Fmt.dateError(date, required = true).takeIf { date.isNotEmpty() }, testTag = "reminder_date")
                    ClayField("Amount", amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, prefix = "₹", keyboard = KeyboardType.Decimal)
                    ChipRow(listOf("None", "Monthly", "Yearly", "Custom"), repeat) { repeat = it }
                    if (repeat == "Custom") ClayField("Every how many days", every, { every = it.filter(Char::isDigit) }, keyboard = KeyboardType.Number)
                    ClayField("Remind days before", lead, { lead = it.filter(Char::isDigit).take(3) }, keyboard = KeyboardType.Number)
                    ClayField("Payee UPI ID (optional)", upi, { upi = it.trim() }, hint = "society@icici", error = com.zeusvault.core.schema.Validators.validate(com.zeusvault.core.schema.Check.UPI, upi))
                    ClayButton("Save", Modifier.fillMaxWidth(), enabled = title.isNotBlank() && Fmt.date(date) != null, busy = busy.active) {
                        busy.run {
                            s.reminders.putCustom(CustomReminderEntity(title = title.trim(), date = date, amountPaise = Fmt.parseMoney(amount)?.toPaise(), repeat = repeat.uppercase(),
                                everyDays = every.toIntOrNull(), leadDays = lead.toIntOrNull() ?: 7, upiId = upi.ifBlank { null }))
                            app.refreshAll(); snacks.show("Reminder saved"); nav.popBackStack()
                        }
                    }
                }
            }
        }
        if (custom.isNotEmpty()) {
            item { SectionHeader("Your reminders", custom.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    custom.forEach { r -> RecordRow(r.title, "${Fmt.full(r.date)} · ${r.repeat.lowercase()}", icon = ZIcons.Bell) { IconAction(ZIcons.Trash, "Delete ${r.title}") { scope.launch(Dispatchers.Main) {
                        s.reminders.deleteCustom(r.id); app.refreshAll()
                        snacks.undo("${r.title} deleted", onUndo = { s.reminders.putCustom(r); app.refreshAll() })
                    } } } }
                }
            }
        }
    }
}
