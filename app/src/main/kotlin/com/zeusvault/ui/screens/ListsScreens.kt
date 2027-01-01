package com.zeusvault.ui.screens

import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.data.ExpenseEntity
import com.zeusvault.core.data.WishItemEntity
import com.zeusvault.core.data.fromPaise
import com.zeusvault.core.data.sourceLabel
import com.zeusvault.core.data.toPaise
import com.zeusvault.core.domain.MoneyLent
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.Subscriptions
import com.zeusvault.core.domain.Wishlist
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.Fmt
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.BigNumber
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.ConfirmDialog
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.Fab
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.RadioRow
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun ListsScreen() {
    val app = LocalApp.current
    val snacks = LocalSnacks.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val wishes by remember(s) { s.lists.wishes() }.collectAsStateWithLifecycle(null)
    val shop by remember(s) { s.lists.shop() }.collectAsStateWithLifecycle(emptyList())
    var tab by remember { mutableStateOf("Wishlist") }
    var newItem by remember { mutableStateOf("") }
    val w = wishes
    Box(Modifier.fillMaxSize()) {
        Screen("Wishlist", "Paste a link, type a name, or share from a shopping app", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }) {
            item { ChipRow(listOf("Wishlist ${w?.count { it.status == "WAITING" } ?: 0}", "Shopping list ${shop.count { !it.done }}"), if (tab == "Wishlist") "Wishlist ${w?.count { it.status == "WAITING" } ?: 0}" else "Shopping list ${shop.count { !it.done }}") { tab = it.substringBeforeLast(' ') } }
            if (tab == "Wishlist") {
                if (w == null) { item { SkeletonRows() }; return@Screen }
                val waiting = w.filter { it.status == "WAITING" }
                item {
                    ClayCard(Modifier.fillMaxWidth(), tone = Tone.HERO) {
                        Text("Planned spend at target prices", style = MaterialTheme.typography.titleSmall, color = c.onHero)
                        BigNumber(Fmt.money(Wishlist.plannedSpend(w).fromPaise()).substringBefore('.'), c.onHero, 30)
                        Text("${waiting.count { Wishlist.atTarget(it) }} at target", style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.85f))
                    }
                }
                if (waiting.isEmpty()) item { EmptyState(ZIcons.Heart, "Nothing on your wishlist", "Add something you're waiting to buy, like a soundbar until a sale.", "Add an item") { nav.navigate("wish_new") } }
                else {
                    item { SectionHeader("Waiting", waiting.size) }
                    item {
                        ClayCard(Modifier.fillMaxWidth()) {
                            waiting.forEach { i ->
                                RecordRow(i.name, listOfNotNull(i.priceSeenPaise?.let { "Seen ${Fmt.money(it.fromPaise()).substringBefore('.')}" }, i.targetPaise?.let { "target ${Fmt.money(it.fromPaise()).substringBefore('.')}" }, i.plannedFor).joinToString(" · "),
                                    icon = ZIcons.Heart, peachIcon = i.priority == "High", chip = if (Wishlist.atTarget(i)) "At target" else if (i.priority == "High") "High" else null, onClick = { nav.navigate("wish/${i.id}") })
                            }
                        }
                    }
                }
                val bought = w.filter { it.status == "BOUGHT" }
                if (bought.isNotEmpty()) {
                    item { SectionHeader("Bought", bought.size) }
                    item {
                        ClayCard(Modifier.fillMaxWidth()) {
                            bought.forEach { i ->
                                RecordRow("${i.name}, ${i.pricePaidPaise?.let { Fmt.money(it.fromPaise()).substringBefore('.') } ?: ""}", listOfNotNull(i.boughtDate?.let { Fmt.dayMonth(it) }, i.boughtVia?.let { "linked to $it" }, Wishlist.saving(i)?.takeIf { it > 0 }?.let { "saved ${Fmt.money(it.fromPaise()).substringBefore('.')}" }).joinToString(" · "), icon = ZIcons.Check, onClick = { nav.navigate("wish/${i.id}") })
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.Bottom) {
                        ClayField("Add to the list", newItem, { newItem = it }, Modifier.weight(1f), hint = "Milk, bulbs…", testTag = "shop_new")
                        Spacer(Modifier.width(8.dp))
                        IconAction(ZIcons.Plus, "Add") { if (newItem.isNotBlank()) scope.launch(Dispatchers.Main) { s.lists.addShop(newItem); newItem = "" } }
                    }
                }
                if (shop.isEmpty()) item { EmptyState(ZIcons.Cart, "Shopping list is empty", "Groceries and errands go here.") }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        val open = shop.filter { !it.done }
                        shop.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { RadioRow(item.text, null, item.done) { scope.launch(Dispatchers.Main) { s.lists.putShop(item.copy(done = !item.done)) } } }
                                if (!item.done) {
                                    val idx = open.indexOf(item)
                                    if (idx > 0) IconAction(ZIcons.Back, "Move up") { scope.launch(Dispatchers.Main) { val other = open[idx - 1]; s.lists.putShop(item.copy(position = other.position)); s.lists.putShop(other.copy(position = item.position)) } }
                                }
                            }
                        }
                    }
                }
                if (shop.any { it.done }) item { ClayButton("Clear ticked", secondary = true) { scope.launch(Dispatchers.Main) {
                    val ticked = shop.filter { it.done }
                    s.lists.clearTicked()
                    snacks.undo("${com.zeusvault.ui.components.plural(ticked.size, "item")} cleared", onUndo = { ticked.forEach { s.lists.putShop(it) } })
                } } }
            }
        }
        if (tab == "Wishlist") Fab("Add a wishlist item", { nav.navigate("wish_new") }, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 30.dp))
    }
}

@Composable
fun WishEdit(id: Long, sharedName: String?, sharedLink: String?) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var item by remember { mutableStateOf<WishItemEntity?>(null) }
    var name by remember { mutableStateOf(sharedName?.takeIf { it.isNotBlank() } ?: "") }
    val links = remember { mutableStateListOf<String>().apply { sharedLink?.takeIf { it.isNotBlank() }?.let { add(it) } } }
    var newLink by remember { mutableStateOf("") }
    var seen by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("Medium") }
    var plannedFor by remember { mutableStateOf("") }
    var plannedDate by remember { mutableStateOf("") }
    var saveTried by remember { mutableStateOf(false) }
    var remindDays by remember { mutableStateOf("3") }
    var notes by remember { mutableStateOf("") }
    var buying by remember { mutableStateOf(false) }
    var paid by remember { mutableStateOf("") }
    var match by remember { mutableStateOf<ExpenseEntity?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var photoId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(id) {
        if (id != 0L) s.lists.wish(id)?.let { w ->
            item = w; name = w.name; links.clear(); JSONArray(w.linksJson).let { a -> for (i in 0 until a.length()) links += a.getString(i) }
            seen = w.priceSeenPaise?.fromPaise()?.let { com.zeusvault.core.schema.Fmt.editable(it) } ?: ""; target = w.targetPaise?.fromPaise()?.let { com.zeusvault.core.schema.Fmt.editable(it) } ?: ""
            photoId = w.photoAttachmentId
            priority = w.priority; plannedFor = w.plannedFor ?: ""; plannedDate = w.plannedDate ?: ""; remindDays = (w.remindDaysBefore ?: 3).toString(); notes = w.notes ?: ""
        } else if (name.isBlank() && links.isNotEmpty()) Wishlist.nameFromLink(links.first())?.let { name = it }
    }
    val w = item
    val busy = com.zeusvault.ui.components.rememberBusy()
    val dirty = com.zeusvault.ui.components.rememberDirty(id == 0L || item != null) { listOf(name, links.toList(), newLink, seen, target, priority, plannedFor, plannedDate, remindDays, notes, photoId) }
    Screen(if (id == 0L) "Add to wishlist" else name, if (w?.status == "BOUGHT") "Bought" else "Waiting", onBack = { nav.popBackStack() }, bottomPadding = false, dirty = dirty) {
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WishPhoto(photoId) { photoId = it }
                    ClayField("Name *", name, { name = it }, hint = "Soundbar", testTag = "wish_name")
                    links.forEach { l -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l, Modifier.weight(1f).clickableNoRipple("Open in store") {
                            val parsed = runCatching { l.trim().toUri() }.getOrNull()
                            val scheme = parsed?.scheme?.lowercase()
                            if (parsed != null && (scheme == "https" || scheme == "http")) {
                                app.autoLock.suspended = true
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, parsed)) }
                            }
                        }, color = c.violet5, maxLines = 1)
                        IconAction(ZIcons.Trash, "Remove link") { links.remove(l) }
                    } }
                    Row(verticalAlignment = Alignment.Bottom) {
                        ClayField("Paste a store link", newLink, { newLink = it }, Modifier.weight(1f), keyboard = KeyboardType.Uri)
                        Spacer(Modifier.width(8.dp))
                        IconAction(ZIcons.Link, "Add link") {
                            if (newLink.isNotBlank()) { links += newLink.trim(); if (name.isBlank()) Wishlist.nameFromLink(newLink)?.let { name = it }; newLink = "" }
                        }
                    }
                    Text("Nothing is fetched. Type the price you saw.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ClayField("Price seen", seen, { seen = it.filter { ch -> ch.isDigit() || ch == '.' } }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal)
                        ClayField("Target price", target, { target = it.filter { ch -> ch.isDigit() || ch == '.' } }, Modifier.weight(1f), prefix = "₹", keyboard = KeyboardType.Decimal)
                    }
                    ChipRow(listOf("High", "Medium", "Low"), priority) { priority = it }
                    ClayField("Planned for", plannedFor, { plannedFor = it }, hint = "January sale")
                    com.zeusvault.ui.components.DateField("Sale date", plannedDate, { plannedDate = it }, error = com.zeusvault.core.schema.Fmt.dateError(plannedDate).takeIf { plannedDate.length >= 10 || saveTried })
                    ClayField("Remind days before", remindDays, { remindDays = it.filter(Char::isDigit).take(2) }, keyboard = KeyboardType.Number)
                    ClayField("Notes", notes, { notes = it }, singleLine = false)
                }
            }
        }
        w?.let { x ->
            val history = JSONArray(x.priceHistoryJson)
            if (history.length() > 1) item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Text("Price history", style = MaterialTheme.typography.titleSmall, color = c.muted)
                    for (i in 0 until history.length()) { val o = history.getJSONObject(i); FieldLine(Fmt.full(o.getString("d")), Fmt.money(o.getLong("p").fromPaise())) {} }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClayButton("Save", Modifier.fillMaxWidth().testTag("save_wish"), enabled = name.isNotBlank(), busy = busy.active) {
                    saveTried = true
                    if (Fmt.dateError(plannedDate) != null) { snacks.error("Check the sale date"); return@ClayButton }
                    busy.run {
                        s.lists.putWish((w ?: WishItemEntity(name = name, createdAt = System.currentTimeMillis())).copy(
                            name = name.trim(), linksJson = JSONArray(links.toList()).toString(),
                            priceSeenPaise = Fmt.parseMoney(seen)?.toPaise(), priceSeenDate = if (Fmt.parseMoney(seen)?.toPaise() != w?.priceSeenPaise) LocalDate.now().toString() else w?.priceSeenDate,
                            targetPaise = Fmt.parseMoney(target)?.toPaise(), priority = priority, plannedFor = plannedFor.ifBlank { null }, photoAttachmentId = photoId,
                            plannedDate = plannedDate.takeIf { Fmt.date(it) != null }, remindDaysBefore = remindDays.toIntOrNull(), notes = notes.ifBlank { null },
                        ))
                        app.refreshAll(); snacks.show("Saved")
                        nav.popBackStack()
                        // Coming from the share sheet, land on the wishlist rather than Home.
                        if (nav.currentDestination?.route != "lists") nav.navigate("lists")
                    }
                }
                if (w != null && w.status == "WAITING") {
                    ClayButton("Bought", Modifier.fillMaxWidth(), secondary = true) { buying = true; paid = seen }
                    ClayButton("Drop it", Modifier.fillMaxWidth(), secondary = true) { scope.launch(Dispatchers.Main) { s.lists.putWish(w.copy(status = "DROPPED")); nav.popBackStack() } }
                }
                if (w != null) ClayButton("Delete", Modifier.fillMaxWidth(), peach = true) { confirmDelete = true }
            }
        }
        if (buying && w != null) item {
            ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayField("Price paid", paid, { paid = it.filter { ch -> ch.isDigit() || ch == '.' } }, prefix = "₹", keyboard = KeyboardType.Decimal)
                    val p = Fmt.parseMoney(paid)?.toPaise()
                    LaunchedEffect(p) {
                        match = p?.let { amt -> Wishlist.matchExpense(w, s.expenses.monthOnce(java.time.YearMonth.now()) + s.expenses.monthOnce(java.time.YearMonth.now().minusMonths(1)), System.currentTimeMillis(), amt) }
                    }
                    match?.let { m -> Text("Matching expense: ${m.payee}, ${Fmt.money(m.amountPaise.fromPaise())} on ${Fmt.dayMonth(java.time.Instant.ofEpochMilli(m.timestamp).atZone(ZoneId.systemDefault()).toLocalDate())} · ${m.sourceLabel()}", style = MaterialTheme.typography.bodySmall, color = c.violet5) }
                    ClayButton("Move to Bought", enabled = p != null) {
                        scope.launch(Dispatchers.Main) {
                            s.lists.putWish(w.copy(status = "BOUGHT", boughtDate = LocalDate.now().toString(), pricePaidPaise = p, boughtExpenseId = match?.id, boughtVia = match?.sourceLabel()))
                            snacks.show("Moved to Bought"); nav.popBackStack()
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete && w != null) ConfirmDialog("Delete ${w.name}?", "It leaves your wishlist.", "Delete", onConfirm = { scope.launch(Dispatchers.Main) { s.lists.deleteWish(w.id); confirmDelete = false; nav.popBackStack() } }, onDismiss = { confirmDelete = false })
}

@Composable
fun SubscriptionsScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val records by remember(s) { s.records.byCategory(Category.SUBSCRIPTIONS) }.collectAsStateWithLifecycle(null)
    val expenses by remember(s) { s.expenses.all() }.collectAsStateWithLifecycle(emptyList())
    val list = records
    val today = remember { LocalDate.now() }
    Box(Modifier.fillMaxSize()) {
        Screen("Subscriptions", "What you pay for, and what it really costs", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }) {
            if (list == null) { item { SkeletonRows() }; return@Screen }
            val sum = Subscriptions.summary(list, today)
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("subs_total"), tone = Tone.HERO) {
                    Text("${sum.active} active · per month", style = MaterialTheme.typography.titleSmall, color = c.onHero)
                    BigNumber(Fmt.money(sum.monthly).substringBefore('.'), c.onHero, 30)
                    Text("${Fmt.money(sum.yearly).substringBefore('.')} a year", style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.85f))
                }
            }
            if (sum.trialsEnding.isNotEmpty()) item {
                ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH) {
                    Text("Free trials ending", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                    sum.trialsEnding.forEach { r -> RecordRow(r.title, "Trial ends ${Fmt.dayMonth(r["trial_ends"]!!)}", brand = r["service"], onClick = { nav.navigate("record/${r.id}") }) }
                }
            }
            if (sum.unused.isNotEmpty()) item {
                ClayCard(Modifier.fillMaxWidth(), tone = Tone.PEACH) {
                    Text("Not used in 60 days", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                    sum.unused.forEach { r -> RecordRow(r.title, "Last used ${Fmt.dayMonth(r["last_used"]!!)} · ${Fmt.money(Subscriptions.monthlyCost(r)).substringBefore('.')}/mo", brand = r["service"], onClick = { nav.navigate("record/${r.id}") }) }
                }
            }
            val suggestions = Subscriptions.detect(expenses, list.map { (it["service"] ?: "").lowercase().replace(" ", "") }.toSet())
            if (suggestions.isNotEmpty()) item {
                ClayCard(Modifier.fillMaxWidth(), tone = Tone.VIOLET_TINT) {
                    Text("Spotted in your expenses", style = MaterialTheme.typography.titleSmall, color = c.violet5)
                    suggestions.forEach { sg -> RecordRow(sg.payee, "${Fmt.money(sg.amountPaise.fromPaise())} ${sg.cycle.lowercase()} · ${sg.count} times", brand = sg.payee, chip = "Track", onClick = {
                        nav.navigate("edit/subscription/0?prefill=" + com.zeusvault.ui.NavArgs.prefill(mapOf("service" to sg.payee, "amount" to sg.amountPaise.fromPaise().toPlainString(), "cycle" to sg.cycle, "status" to "Active")))
                    }) }
                }
            }
            if (list.isEmpty()) item { EmptyState(ZIcons.Repeat, "No subscriptions yet", "Netflix, Spotify, cloud storage, gym: add them to see the real monthly cost.", "Add one") { nav.navigate("edit/subscription/0") } }
            list.groupBy { it["status"] ?: "Active" }.toSortedMap(compareBy { listOf("Active", "Paused", "Cancelled").indexOf(it) }).forEach { (st, items) ->
                item { SectionHeader(st, items.size) }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        items.sortedBy { it["next_renewal"] ?: "9" }.forEach { r ->
                            RecordRow(r.title, r.subtitle, brand = r["service"], trailing = "${Fmt.money(Subscriptions.monthlyCost(r)).substringBefore('.')}/mo", onClick = { nav.navigate("record/${r.id}") })
                        }
                    }
                }
            }
        }
        Fab("Add a subscription", { nav.navigate("edit/subscription/0") }, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 30.dp))
    }
}

@Composable
fun MoneyLentScreen() {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val today = remember { LocalDate.now() }
    Box(Modifier.fillMaxSize()) {
        Screen("Money lent", "Who owes you, and what you owe", onBack = { nav.popBackStack() }, onRefresh = { app.refreshAll() }) {
            val all = records ?: run { item { SkeletonRows() }; return@Screen }
            val people = s.records.peopleOf(all)
            val list = all.filter { it.type.id == "money_lent" }
            val sum = MoneyLent.summary(all, today, people)
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ClayCard(Modifier.weight(1f).testTag("owed_to_you"), tone = Tone.HERO) {
                        Text("Owed to you", style = MaterialTheme.typography.titleSmall, color = c.onHero)
                        BigNumber(Fmt.compact(sum.owedToYou), c.onHero, 26)
                    }
                    ClayCard(Modifier.weight(1f), tone = Tone.PEACH) {
                        Text("You owe", style = MaterialTheme.typography.titleSmall, color = c.peachInk)
                        BigNumber(Fmt.compact(sum.youOwe), c.text, 26)
                    }
                }
            }
            if (sum.overdue > 0) item { Pill("${sum.overdue} past the agreed date", peach = true) }
            if (list.isEmpty()) item { EmptyState(ZIcons.Handshake, "Nothing lent or borrowed", "Keep track of money you lend to friends and family, and part repayments.", "Add an entry") { nav.navigate("edit/money_lent/0") } }
            list.groupBy { MoneyLent.status(it, today).label }.toSortedMap(compareBy { listOf("Overdue", "Outstanding", "Part repaid", "Settled").indexOf(it) }).forEach { (label, items) ->
                item { SectionHeader(label, items.size) }
                item {
                    ClayCard(Modifier.fillMaxWidth()) {
                        items.forEach { r ->
                            val st = MoneyLent.status(r, today)
                            RecordRow(People.display(r["person"] ?: "", people), listOfNotNull(if (st.borrowed) "You borrowed" else "You lent", r["purpose"], r["due"]?.let { "back by ${Fmt.dayMonth(it)}" }).joinToString(" · "),
                                icon = ZIcons.Handshake, peachIcon = st.borrowed, trailing = Fmt.money(st.outstanding).substringBefore('.'), trailingPeach = st.overdue, onClick = { nav.navigate("record/${r.id}") })
                        }
                    }
                }
            }
            if (sum.people.size > 1) item {
                ClayCard(Modifier.fillMaxWidth()) {
                    Text("By person", style = MaterialTheme.typography.titleSmall, color = c.muted)
                    sum.people.forEach { (n, v) -> FieldLine(n, (if (v.signum() < 0) "you owe " else "owes you ") + Fmt.money(v.abs()).substringBefore('.')) {} }
                }
            }
        }
        Fab("Add money lent", { nav.navigate("edit/money_lent/0") }, Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 30.dp))
    }
}


/** Camera, gallery or screenshot; stored encrypted like any attachment, never in the gallery. */
@Composable
private fun WishPhoto(attachmentId: Long?, onChange: (Long?) -> Unit) {
    val app = LocalApp.current
    val s = LocalSession.current
    val context = LocalContext.current
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(attachmentId) {
        bmp = kotlinx.coroutines.withContext(Dispatchers.IO) {
            attachmentId?.let { id ->
                s.db.attachments().get(id)?.let { a ->
                    runCatching {
                        val bytes = s.files.read(a.fileName)
                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        var sample = 1
                        while (bounds.outWidth / (sample * 2) >= 256 && bounds.outHeight / (sample * 2) >= 256) sample *= 2
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                    }.getOrNull()
                }
            }
        }
    }
    fun save(b: android.graphics.Bitmap) = scope.launch(Dispatchers.Main) {
        val name = s.files.newName()
        val size = s.files.write(name, com.zeusvault.scan.ImageOps.jpeg(b, maxSide = 1200))
        onChange(s.db.attachments().insert(com.zeusvault.core.data.AttachmentEntity(recordId = null, name = "Wishlist photo", mime = "image/jpeg", fileName = name, kind = "photo", size = size, createdAt = System.currentTimeMillis())))
    }
    val gallery = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { readBitmap(context, it) }?.let(::save) }
    val camSnacks = com.zeusvault.ui.components.LocalSnacks.current
    val takePhoto = com.zeusvault.ui.components.rememberCameraPhoto(onError = { camSnacks.error(it) }) { save(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val b = bmp
        if (b != null) androidx.compose.foundation.Image(b.asImageBitmap(), "Item photo", Modifier.size(72.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else com.zeusvault.ui.components.IconBlob(ZIcons.Image, peach = true, size = 72.dp, iconSize = 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("Take photo", onClick = takePhoto)
            Pill("Gallery or screenshot", onClick = { gallery.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) })
            if (b != null) Pill("Remove photo", peach = true, onClick = { onChange(null) })
        }
    }
}
