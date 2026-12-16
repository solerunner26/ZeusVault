package com.zeusvault.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeusvault.core.domain.SpendStory
import com.zeusvault.core.schema.Fmt
import com.zeusvault.ui.components.AnimatedMoney
import com.zeusvault.ui.components.BrandTile
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.drawIn
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.tabular
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Each spending category's icon and colour, the same everywhere on the Expenses page. */
object CategoryLook {
    private val looks = mapOf(
        "Groceries" to (ZIcons.Cart to 0xFF2FA36B), "Food" to (ZIcons.Food to 0xFFF08A4B), "Bills" to (ZIcons.Bolt to 0xFFE0A100),
        "Travel" to (ZIcons.Plane to 0xFF3D8BFD), "Shopping" to (ZIcons.Cart to 0xFFD6457A), "Fuel" to (ZIcons.Fuel to 0xFF8A6D3B),
        "Health" to (ZIcons.Heart to 0xFFE0504A), "Entertainment" to (ZIcons.Film to 0xFF8E5CF6), "Education" to (ZIcons.Book to 0xFF2E86AB),
        "Rent" to (ZIcons.Home to 0xFF6F5CE8), "Insurance" to (ZIcons.Shield to 0xFF3A9E9E), "EMI" to (ZIcons.Loan to 0xFF5B6B8C),
        "Investments" to (ZIcons.Trend to 0xFF1F9E89), "Cash" to (ZIcons.Rupee to 0xFF7A8A3A), "Personal care" to (ZIcons.Sparkle to 0xFFC86BC8),
        "Gifts and donations" to (ZIcons.Gift to 0xFFE06B8B), "Transfers" to (ZIcons.Repeat to 0xFF8C8C9E), "Income" to (ZIcons.Rupee to 0xFF2FA36B),
    )
    fun icon(category: String): ImageVector = looks[category]?.first ?: ZIcons.List
    fun color(category: String): Color = Color(looks[category]?.second ?: 0xFF8C8C9E)
}

private fun rupees(v: BigDecimal) = Fmt.money(v.setScale(0, java.math.RoundingMode.HALF_UP)).substringBefore(".00")

/** The month at a glance: the total counting up, against this time last month, and the month's shape so far. */
@Composable
fun SpendHero(s: SpendStory.Story, current: Boolean, onClick: () -> Unit) {
    val c = Clay.colors
    ClayCard(Modifier.fillMaxWidth().testTag("spent_card"), tone = Tone.HERO, onClick = onClick, clickLabel = "Open budgets") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (current) "Spent this month" else "Spent in ${s.month.month.name.lowercase().replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.titleSmall, color = c.onHero.copy(alpha = 0.9f), modifier = Modifier.weight(1f))
            s.changePct?.let { pct ->
                val up = pct > 0
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text((if (up) "▲ " else if (pct < 0) "▼ " else "") + "${kotlin.math.abs(pct)}%", style = MaterialTheme.typography.labelLarge, color = c.onHero)
                    Spacer(Modifier.width(4.dp))
                    Text(if (current) "vs this time last month" else "vs last month", style = MaterialTheme.typography.labelSmall, color = c.onHero.copy(alpha = 0.85f))
                }
            }
        }
        AnimatedMoney(s.spent, { rupees(it) }, c.onHero, 34)
        if (s.cumulative.isNotEmpty() || s.lastCumulative.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            MonthShape(s, Modifier.fillMaxWidth().height(86.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 14.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(c.onHero))
                Text(" this month", style = MaterialTheme.typography.labelSmall, color = c.onHero.copy(alpha = 0.85f))
                if ((s.lastCumulative.lastOrNull()?.signum() ?: 0) > 0) {
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(width = 14.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(c.onHero.copy(alpha = 0.45f)))
                    Text(" last month", style = MaterialTheme.typography.labelSmall, color = c.onHero.copy(alpha = 0.85f))
                }
                Spacer(Modifier.weight(1f))
                s.projected?.let { Text("Heading for ${rupees(it)}", style = MaterialTheme.typography.labelMedium, color = c.onHero) }
            }
        }
    }
}

/** Running total through the month: this month solid with a soft fill, last month dashed behind it. */
@Composable
private fun MonthShape(s: SpendStory.Story, modifier: Modifier) {
    val c = Clay.colors
    val reveal = drawIn(1f, 1100)
    val days = s.month.lengthOfMonth()
    val max = (listOfNotNull(s.cumulative.lastOrNull(), s.lastCumulative.lastOrNull(), s.projected).maxOrNull() ?: BigDecimal.ONE).toFloat().coerceAtLeast(1f)
    Canvas(modifier.semantics { contentDescription = "Spending through the month: ${rupees(s.spent)} so far, ${rupees(s.lastSamePoint)} at the same point last month" }) {
        fun x(dayIndex: Int, of: Int) = size.width * dayIndex / (of - 1).coerceAtLeast(1)
        fun y(v: Float) = size.height - 4f - v / max * (size.height - 8f)
        if (s.lastCumulative.size > 1 && (s.lastCumulative.lastOrNull()?.signum() ?: 0) > 0) {
            val p = Path()
            s.lastCumulative.forEachIndexed { i, v -> val px = x(i, s.lastCumulative.size); val py = y(v.toFloat()); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
            drawPath(p, c.onHero.copy(alpha = 0.45f), style = Stroke(3f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
        }
        if (s.cumulative.size > 1) clipRect(right = size.width * reveal + 6f) {
            val line = Path(); val area = Path()
            s.cumulative.forEachIndexed { i, v ->
                val px = x(i, days); val py = y(v.toFloat())
                if (i == 0) { line.moveTo(px, py); area.moveTo(px, size.height); area.lineTo(px, py) } else { line.lineTo(px, py); area.lineTo(px, py) }
            }
            area.lineTo(x(s.cumulative.lastIndex, days), size.height); area.close()
            drawPath(area, Brush.verticalGradient(listOf(c.onHero.copy(alpha = 0.32f), Color.Transparent)))
            drawPath(line, c.onHero, style = Stroke(5f, cap = StrokeCap.Round))
            drawCircle(c.onHero, 7f, Offset(x(s.cumulative.lastIndex, days), y(s.cumulative.last().toFloat())))
            // The projection: a faint line from today to the end of the month.
            s.projected?.let { pr ->
                drawLine(c.onHero.copy(alpha = 0.5f), Offset(x(s.cumulative.lastIndex, days), y(s.cumulative.last().toFloat())), Offset(size.width, y(pr.toFloat())), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
            }
        }
    }
}

/** A calendar of the month, each day tinted by how much was spent; tap a day to see just that day. */
@Composable
fun SpendCalendar(s: SpendStory.Story, today: LocalDate, selectedDay: Int?, onDay: (Int?) -> Unit) {
    val c = Clay.colors
    val max = s.daily.maxOrNull()?.toFloat()?.takeIf { it > 0f } ?: 1f
    val first = s.month.atDay(1).dayOfWeek.value - 1   // Monday first
    ClayCard(Modifier.fillMaxWidth().testTag("spend_calendar")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Day by day", style = MaterialTheme.typography.titleSmall, color = c.muted, modifier = Modifier.weight(1f))
            selectedDay?.let { d ->
                Text("${d} ${s.month.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)}: ${rupees(s.daily[d - 1])}  ✕", style = MaterialTheme.typography.labelLarge, color = c.violet5,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Show the whole month") { onDay(null) }.padding(4.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) { listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = c.muted, textAlign = TextAlign.Center) } }
        val cells = first + s.month.lengthOfMonth()
        (0 until (cells + 6) / 7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { col ->
                    val day = week * 7 + col - first + 1
                    Box(Modifier.weight(1f).aspectRatio(1f)) {
                        if (day in 1..s.month.lengthOfMonth()) {
                            val v = s.daily[day - 1]
                            val future = YearMonth.from(today) == s.month && day > today.dayOfMonth
                            val share = (v.toFloat() / max).coerceIn(0f, 1f)
                            val fill = if (v.signum() > 0) c.violet5.copy(alpha = 0.18f + 0.72f * share) else c.violet1.copy(alpha = if (future) 0.35f else 0.8f)
                            val isToday = YearMonth.from(today) == s.month && day == today.dayOfMonth
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(fill)
                                    .then(if (selectedDay == day) Modifier.border(2.dp, c.peach5, RoundedCornerShape(10.dp)) else if (isToday) Modifier.border(1.5.dp, c.violet5, RoundedCornerShape(10.dp)) else Modifier)
                                    .clickable(enabled = !future, role = Role.Button, onClickLabel = "Show $day") { onDay(if (selectedDay == day) null else day) }
                                    .semantics { contentDescription = "$day: ${if (v.signum() > 0) rupees(v) else "nothing spent"}"; selected = selectedDay == day },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("$day", fontSize = 11.sp, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium, color = if (share > 0.55f) Color.White else if (future) c.faint else c.text)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Less", style = MaterialTheme.typography.labelSmall, color = c.muted)
            listOf(0.18f, 0.4f, 0.65f, 0.9f).forEach { a -> Box(Modifier.padding(horizontal = 2.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(c.violet5.copy(alpha = a))) }
            Text("More", style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
    }
}

/** Where the money went: tiles sized by share, biggest first. Tap one to see only that category. */
@Composable
fun CategoryTiles(s: SpendStory.Story, selected: String, onPick: (String) -> Unit) {
    val c = Clay.colors
    if (s.categories.isEmpty()) return
    ClayCard(Modifier.fillMaxWidth().testTag("category_tiles")) {
        Text("Where it went", style = MaterialTheme.typography.titleSmall, color = c.muted)
        Spacer(Modifier.height(8.dp))
        val cats = s.categories
        // 1 big, then rows of 2 and 3; the rest as a line of small entries.
        val rows = listOf(cats.take(1), cats.drop(1).take(2), cats.drop(3).take(3)).filter { it.isNotEmpty() }
        rows.forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cat -> CategoryTile(cat, big = r == 0, selected = selected == cat.name, modifier = Modifier.weight(if (r == 0) 1f else cat.share.coerceAtLeast(0.08f))) { onPick(cat.name) } }
            }
        }
        val rest = cats.drop(6)
        if (rest.isNotEmpty()) Text("Also: " + rest.joinToString(" · ") { "${it.name} ${rupees(it.amount)}" }, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

@Composable
private fun CategoryTile(cat: SpendStory.Category, big: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Clay.colors
    val tint = CategoryLook.color(cat.name)
    val grow = drawIn(cat.share, 900)
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = if (c.isDark) 0.22f else 0.13f))
            .then(if (selected) Modifier.border(2.dp, tint, RoundedCornerShape(18.dp)) else Modifier)
            .clickable(role = Role.Button, onClickLabel = "Show ${cat.name}") { onClick() }
            .semantics(mergeDescendants = true) { this.selected = selected }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (big) 38.dp else 30.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                Icon(CategoryLook.icon(cat.name), null, Modifier.size(if (big) 20.dp else 16.dp), tint = Color.White)
            }
            if (big) {
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(cat.name, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1)
                    Text("${(cat.share * 100).toInt()}% of spending · ${cat.count} ${if (cat.count == 1) "payment" else "payments"}", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1)
                }
                Text(rupees(cat.amount), style = MaterialTheme.typography.titleLarge.tabular, color = c.text)
            }
        }
        if (!big) {
            Spacer(Modifier.height(8.dp))
            Text(cat.name, style = MaterialTheme.typography.labelLarge, color = c.text, maxLines = 1)
            Text(rupees(cat.amount), style = MaterialTheme.typography.titleSmall.tabular, color = c.text, maxLines = 1)
        }
        if (cat.before.signum() > 0) {
            val pct = cat.amount.subtract(cat.before).multiply(BigDecimal(100)).divide(cat.before, 0, java.math.RoundingMode.HALF_UP).toInt()
            Text((if (pct > 0) "▲ " else if (pct < 0) "▼ " else "") + "${kotlin.math.abs(pct)}%", style = MaterialTheme.typography.labelSmall, color = if (pct > 0) c.peachInk else c.success, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(tint.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(grow.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(tint))
        }
    }
}

/** How it was paid: one bar split by method, with a legend. */
@Composable
fun MethodsBar(s: SpendStory.Story) {
    val c = Clay.colors
    if (s.methods.isEmpty()) return
    val colors = mapOf("UPI" to c.violet5, "Cards" to c.peach5, "Cash" to Color(0xFF2FA36B), "Net banking" to Color(0xFF3D8BFD), "Other" to Color(0xFF8C8C9E))
    val reveal = drawIn(1f, 900)
    ClayCard(Modifier.fillMaxWidth().testTag("methods_bar")) {
        Text("How you paid", style = MaterialTheme.typography.titleSmall, color = c.muted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).semantics { contentDescription = s.methods.joinToString { "${it.label} ${(it.share * 100).toInt()}%" } }) {
            s.methods.forEach { m -> Box(Modifier.weight((m.share * reveal).coerceAtLeast(0.001f)).fillMaxSize().background(colors[m.label] ?: c.violet3)) }
            if (reveal < 1f) Box(Modifier.weight((1f - reveal).coerceAtLeast(0.001f)).fillMaxSize().background(c.violet1))
        }
        Spacer(Modifier.height(10.dp))
        s.methods.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(colors[m.label] ?: c.violet3))
                Spacer(Modifier.width(8.dp))
                Text(m.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.text)
                Text("${(m.share * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.width(10.dp))
                Text(rupees(m.amount), style = MaterialTheme.typography.bodyMedium.tabular, color = c.text)
            }
        }
    }
}

/** The payees that took the most, with their logos. */
@Composable
fun TopPayees(s: SpendStory.Story, onPick: (String) -> Unit) {
    val c = Clay.colors
    if (s.payees.size < 2) return
    Column {
        Text("Top payees", style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("top_payees")) {
            items(s.payees, key = { it.name }) { p ->
                ClayCard(Modifier.width(132.dp), onClick = { onPick(p.name) }, clickLabel = "Show ${p.name}") {
                    BrandTile(p.name, 40.dp, p.name)
                    Spacer(Modifier.height(8.dp))
                    Text(p.name, style = MaterialTheme.typography.labelLarge, color = c.text, maxLines = 1)
                    Text(rupees(p.amount), style = MaterialTheme.typography.titleMedium.tabular, color = c.text, maxLines = 1)
                    Text("${p.count} ${if (p.count == 1) "payment" else "payments"}", style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
            }
        }
    }
}

/** A few things worth knowing about the month, in plain words. */
@Composable
fun SpendInsights(s: SpendStory.Story) {
    val c = Clay.colors
    if (s.insights.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("insights")) {
        items(s.insights, key = { it.text }) { i ->
            val (icon, peach) = when (i.kind) {
                SpendStory.Insight.Kind.UP -> ZIcons.Trend to true
                SpendStory.Insight.Kind.DOWN -> ZIcons.Check to false
                SpendStory.Insight.Kind.BIG -> ZIcons.Star to true
                SpendStory.Insight.Kind.WEEKEND -> ZIcons.Calendar to false
                SpendStory.Insight.Kind.QUIET -> ZIcons.Sparkle to false
                SpendStory.Insight.Kind.PACE -> ZIcons.Chart to false
            }
            ClayCard(Modifier.width(220.dp), tone = if (peach) Tone.PEACH else Tone.VIOLET_TINT) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(if (peach) c.peach5 else c.violet5), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(16.dp), tint = Color.White)
                }
                Spacer(Modifier.height(8.dp))
                Text(i.text, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 4)
            }
        }
    }
}
