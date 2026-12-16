package com.zeusvault.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.zeusvault.core.brand.Brands
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.clay
import com.zeusvault.ui.theme.clayInset
import com.zeusvault.ui.theme.clayPress
import com.zeusvault.ui.theme.tabular

enum class Tone { PLAIN, HERO, PEACH, VIOLET_TINT }

@Composable
fun toneBrush(tone: Tone): Brush? {
    val c = Clay.colors
    return when (tone) {
        Tone.HERO -> Brush.linearGradient(listOf(c.violet3, if (c.isDark) c.violet2 else c.violet5), Offset.Zero, Offset(900f, 900f))
        Tone.PEACH -> if (c.isDark) null else Brush.linearGradient(listOf(c.peach1, c.peach2), Offset.Zero, Offset(600f, 600f))
        Tone.VIOLET_TINT -> Brush.linearGradient(listOf(c.violet1, c.violet2), Offset.Zero, Offset(600f, 600f))
        Tone.PLAIN -> null
    }
}

/** A pressable piece of clay. */
@Composable
fun ClayCard(
    modifier: Modifier = Modifier,
    tone: Tone = Tone.PLAIN,
    radius: Dp = 26.dp,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Clay.colors
    val fill = when (tone) {
        Tone.PEACH -> if (c.isDark) c.surface else c.peach1
        else -> c.surface
    }
    Column(
        modifier
            .then(if (onClick != null) Modifier.clayPress(label = clickLabel, onClick = onClick) else Modifier)
            .clay(c, radius, fill, toneBrush(tone))
            .decor(tone, radius, c.isDark)
            .padding(padding),
        content = content,
    )
}

@Composable
fun onTone(tone: Tone): Color = if (tone == Tone.HERO) Clay.colors.onHero else Clay.colors.text

/** Icon blobs use a 145° gradient from tint 1 to tint 2. */
@Composable
fun IconBlob(icon: ImageVector, peach: Boolean = false, size: Dp = 48.dp, iconSize: Dp = 24.dp, description: String? = null) {
    val c = Clay.colors
    val brush = if (peach) Brush.linearGradient(listOf(c.peach1.takeIf { !c.isDark } ?: c.peach2, c.peach2.takeIf { !c.isDark } ?: c.peach3))
    else Brush.linearGradient(listOf(c.violet1.takeIf { !c.isDark } ?: c.violet2, c.violet2.takeIf { !c.isDark } ?: c.violet3))
    Box(Modifier.size(size).clay(c, size * 0.37f, c.violet1, brush, elevation = 0.45f), contentAlignment = Alignment.Center) {
        Icon(icon, description, Modifier.size(iconSize), tint = if (c.isDark) Color.White else if (peach) c.peachInk else c.violetInk)
    }
}

/** Brand tile: the bank or brand's own colour with its short mark; a round monogram when unknown. */
@Composable
fun BrandTile(nameOrKey: String?, size: Dp = 40.dp, fallback: String = "") {
    val b = Brands.match(nameOrKey) ?: Brands.byKey(nameOrKey)
    val label = nameOrKey ?: fallback
    val context = LocalContext.current
    val logo = remember(b?.key) { b?.let { com.zeusvault.core.brand.BrandArt.resId(context, it.key) } ?: 0 }
    if (b != null && logo != 0) {
        // The brand's own symbol, from the bundled pack. Vector marks sit on white with some room.
        val vector = remember(logo) { com.zeusvault.core.brand.BrandArt.isVector(context, logo) }
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Color.White)
                .then(if (Clay.colors.isDark) Modifier else Modifier.border(1.dp, Color(0x14000000), RoundedCornerShape(size * 0.28f)))
                .semantics { contentDescription = "${b.name} logo" },
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(logo), null,
                Modifier.fillMaxSize().padding(if (vector) size * 0.2f else 0.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            )
        }
    } else if (b != null) {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.36f)).background(Color(b.bg)).semantics { contentDescription = "${b.name} logo" },
            contentAlignment = Alignment.Center,
        ) {
            Text(b.short, color = Color(b.fg), fontWeight = FontWeight.Bold, fontSize = (size.value * if (b.short.length > 3) 0.24f else 0.32f).sp, maxLines = 1)
        }
    } else {
        val m = Brands.monogram(label.ifBlank { "?" })
        Box(Modifier.size(size).clip(CircleShape).background(Color(m.bg)).semantics { contentDescription = "$label" }, contentAlignment = Alignment.Center) {
            Text(m.text, color = Color(m.fg), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
        }
    }
}

/** Card look: a small card face in the bank's brand colour, network bottom right, last 4 digits only. */
@Composable
fun CardFace(bank: String?, network: String?, last4: String?, holder: String?, validTill: String?, modifier: Modifier = Modifier) {
    val b = Brands.match(bank)
    val base = Color(b?.bg ?: 0xFF6F5CE8)
    Box(
        modifier.fillMaxWidth().aspectRatio(1.586f).clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.75f), Color(0xFF2B2550)), Offset.Zero, Offset(1000f, 700f)))
            .padding(18.dp),
    ) {
        // Soft sheen and rings, an EMV chip and the contactless mark, so it reads as a real card.
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = 0.10f), size.width * 0.55f, Offset(size.width * 1.05f, -size.height * 0.1f))
            drawCircle(Color.White.copy(alpha = 0.06f), size.width * 0.38f, Offset(size.width * 0.95f, size.height * 1.1f))
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, size.height * 0.9f), Offset(size.width, size.height * 0.2f), strokeWidth = 40f)
            val chipTl = Offset(4f, size.height * 0.26f)
            val cw = size.width * 0.13f
            val ch = size.height * 0.17f
            drawRoundRect(Brush.linearGradient(listOf(Color(0xFFF6DFA0), Color(0xFFC9A45C))), chipTl, Size(cw, ch), androidx.compose.ui.geometry.CornerRadius(10f, 10f))
            listOf(0.33f, 0.66f).forEach { f -> drawLine(Color(0x66503A10), Offset(chipTl.x, chipTl.y + ch * f), Offset(chipTl.x + cw, chipTl.y + ch * f), 2f) }
            drawLine(Color(0x66503A10), Offset(chipTl.x + cw / 2, chipTl.y), Offset(chipTl.x + cw / 2, chipTl.y + ch), 2f)
            val cx = size.width * 0.24f
            val cy = chipTl.y + ch / 2
            listOf(10f, 18f, 26f).forEach { r -> drawArc(Color.White.copy(alpha = 0.8f), -40f, 80f, false, Offset(cx - r, cy - r), Size(r * 2, r * 2), style = Stroke(3f, cap = StrokeCap.Round)) }
        }
        Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
            if (b != null && com.zeusvault.core.brand.BrandArt.resId(LocalContext.current, b.key) != 0) { BrandTile(b.key, 30.dp); Spacer(Modifier.width(8.dp)) }
            Text(b?.name ?: bank ?: "Card", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Text("•••• •••• •••• ${last4 ?: "····"}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge.tabular, modifier = Modifier.align(Alignment.CenterStart).padding(top = 34.dp))
        Column(Modifier.align(Alignment.BottomStart)) {
            Text((holder ?: "YOUR NAME").uppercase(), color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(validTill ?: "MM / YY", color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        // The network's own mark on a small white plate when the pack has it (Visa, Mastercard, Amex, Diners).
        val net = Brands.match(network)?.key?.let { k -> listOf(k, k + "_bank").firstOrNull { com.zeusvault.core.brand.BrandArt.resId(LocalContext.current, it) != 0 } }
        if (net != null) Box(Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal = 8.dp, vertical = 4.dp)) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.zeusvault.core.brand.BrandArt.resId(LocalContext.current, net)), "${network} logo", Modifier.size(width = 40.dp, height = 22.dp))
        } else Text(network?.uppercase() ?: "", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, modifier = Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
fun SectionHeader(title: String, count: Int? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Clay.colors.text, modifier = Modifier.semantics { heading() })
        count?.let {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Clay.colors.violet1).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("$it", style = MaterialTheme.typography.labelMedium, color = Clay.colors.violetInk)
            }
        }
        Spacer(Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, style = MaterialTheme.typography.labelLarge, color = Clay.colors.violet5, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onAction).padding(8.dp))
        }
    }
}

/** A record as a row: brand tile or icon, title, one key line, a trailing value. */
@Composable
fun RecordRow(
    title: String,
    subtitle: String?,
    brand: String? = null,
    icon: ImageVector? = null,
    peachIcon: Boolean = false,
    trailing: String? = null,
    trailingPeach: Boolean = false,
    subtitlePeach: Boolean = false,
    chip: String? = null,
    onClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val c = Clay.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            icon != null -> IconBlob(icon, peach = peachIcon, size = 40.dp, iconSize = 20.dp)
            else -> BrandTile(brand, 40.dp, title)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = if (subtitlePeach) c.peachInk else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        chip?.let { Pill(it, peach = true); Spacer(Modifier.width(6.dp)) }
        trailing?.let { Text(it, style = MaterialTheme.typography.titleMedium.tabular, color = if (trailingPeach) c.peachInk else c.text) }
        trailingContent?.invoke()
    }
}

@Composable
fun Pill(text: String, peach: Boolean = false, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val c = Clay.colors
    val bg = when {
        selected -> c.violet5
        peach -> if (c.isDark) c.peach2 else c.peach2
        else -> c.violet1
    }
    val fg = when {
        selected -> Color.White
        peach -> if (c.isDark) Color.White else c.peachInk
        else -> c.violetInk
    }
    Box(
        Modifier.then(if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier).clip(RoundedCornerShape(14.dp)).background(bg)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 36.dp) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = fg) }
}

@Composable
fun ChipRow(options: List<String>, selected: String?, onSelect: (String) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options.size) { i -> Pill(options[i], selected = options[i] == selected, onClick = { onSelect(options[i]) }) }
    }
}

/** Progress tracks are pressed in, fills are raised. */
/**
 * Charts draw themselves in: from 0 to [target] when they first appear, then ease to new values.
 * In Lite mode, or with Android's "Remove animations", the value is shown at once.
 */
@Composable
fun drawIn(target: Float, durationMs: Int = 700): Float {
    val reduce = reduceMotion()
    val anim = remember { Animatable(if (reduce) target else 0f) }
    LaunchedEffect(target, reduce) { if (reduce) anim.snapTo(target) else anim.animateTo(target, tween(durationMs, easing = FastOutSlowInEasing)) }
    return anim.value
}

@Composable
fun ProgressTrack(fraction: Float, modifier: Modifier = Modifier, peach: Boolean = false, height: Dp = 10.dp) {
    val c = Clay.colors
    @Suppress("NAME_SHADOWING") val fraction = drawIn(fraction.coerceIn(0f, 1f))
    Box(modifier.fillMaxWidth().height(height).clayInset(c, height / 2, c.violet1)) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).clip(RoundedCornerShape(height / 2))
                .background(if (peach) c.peach5 else c.violet5),
        )
    }
}

@Composable
fun Ring(fraction: Float, size: Dp = 46.dp, stroke: Dp = 7.dp, color: Color = Clay.colors.violet5, description: String? = null) {
    val track = color.copy(alpha = if (Clay.colors.isDark) 0.28f else 0.18f)
    @Suppress("NAME_SHADOWING") val fraction = drawIn(fraction.coerceIn(0f, 1f), 900)
    Canvas(Modifier.size(size).semantics { description?.let { contentDescription = it } }) {
        val s = stroke.toPx()
        drawArc(track, 0f, 360f, false, style = Stroke(s), topLeft = Offset(s / 2, s / 2), size = Size(this.size.width - s, this.size.height - s))
        drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, style = Stroke(s, cap = StrokeCap.Round), topLeft = Offset(s / 2, s / 2), size = Size(this.size.width - s, this.size.height - s))
    }
}

val ChartPalette @Composable get() = listOf(Clay.colors.violet5, Clay.colors.peach5, Clay.colors.violet3, Clay.colors.peach3, Color(0xFFABA5CF), Clay.colors.violet2)

@Composable
fun Donut(values: List<Float>, size: Dp = 88.dp, stroke: Dp = 12.dp, description: String) {
    val palette = ChartPalette
    val track = Clay.colors.violet1
    val reveal = drawIn(1f, 900)
    Canvas(Modifier.size(size).semantics { contentDescription = description }) {
        val s = stroke.toPx()
        val tl = Offset(s / 2, s / 2)
        val sz = Size(this.size.width - s, this.size.height - s)
        drawArc(track, 0f, 360f, false, style = Stroke(s), topLeft = tl, size = sz)
        val total = values.sum()
        if (total <= 0f) return@Canvas
        var start = -90f
        values.forEachIndexed { i, v ->
            val sweep = 360f * v / total * reveal
            drawArc(palette[i % palette.size], start, (sweep - 3f * reveal).coerceAtLeast(0.5f), false, style = Stroke(s, cap = StrokeCap.Round), topLeft = tl, size = sz)
            start += sweep
        }
    }
}

/** Net worth trend: a soft line with a filled area, last point highlighted. */
@Composable
fun TrendLine(points: List<Float>, modifier: Modifier = Modifier, description: String) {
    val c = Clay.colors
    val reveal = drawIn(1f, 1000)
    Canvas(modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = description }) {
        if (points.size < 2) return@Canvas
        // Drawn left to right as it appears.
        clipRect(right = size.width * reveal + 12f) {
        val min = points.min()
        val max = points.max()
        val span = (max - min).takeIf { it > 0f } ?: 1f
        val stepX = size.width / (points.size - 1)
        fun pt(i: Int) = Offset(i * stepX, size.height - 10f - (points[i] - min) / span * (size.height - 20f))
        val line = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until points.size) lineTo(pt(i).x, pt(i).y) }
        val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(c.violet3.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, c.violet5, style = Stroke(5f, cap = StrokeCap.Round))
        if (reveal > 0.98f) drawCircle(c.peach5, 9f, pt(points.lastIndex))
        }
    }
}

@Composable
fun BarChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, description: String) {
    val c = Clay.colors
    val grow = drawIn(1f, 800)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(80.dp).semantics { contentDescription = description }) {
            val max = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
            val bw = size.width / (values.size * 2f)
            values.forEachIndexed { i, v ->
                val h = (size.height - 4f) * v / max * grow
                drawRoundRect(if (i == values.lastIndex) c.violet5 else c.violet3, Offset(i * 2 * bw + bw / 2, size.height - h), Size(bw, h), androidx.compose.ui.geometry.CornerRadius(10f, 10f))
            }
        }
        Row(Modifier.fillMaxWidth()) { labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = c.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
    }
}

@Composable
fun LegendRow(color: Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Clay.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.bodySmall.tabular, color = Clay.colors.text)
    }
}

/** Soft violet placeholder shapes in the layout of the real rows, never a spinner alone. */
@Composable
fun SkeletonRows(n: Int = 4) {
    val t = rememberInfiniteTransition(label = "skeleton")
    val a by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    val c = Clay.colors
    Column(Modifier.semantics { contentDescription = "Loading" }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(n) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(a)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(c.violet1))
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.width(160.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c.violet1))
                    Box(Modifier.width(100.dp).height(10.dp).clip(RoundedCornerShape(6.dp)).background(c.violet1))
                }
            }
        }
    }
}

/** A clay icon, one line on what goes here and one button to add the first item. */
@Composable
fun EmptyState(icon: ImageVector, title: String, line: String, button: String? = null, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IconBlob(icon, peach = true, size = 72.dp, iconSize = 34.dp)
        Text(title, style = MaterialTheme.typography.titleLarge, color = Clay.colors.text)
        Text(line, style = MaterialTheme.typography.bodyMedium, color = Clay.colors.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (button != null && onClick != null) ClayButton(button, onClick = onClick)
    }
}

/** A raised violet check, one line and the next step. */
@Composable
fun SuccessState(title: String, line: String, button: String? = null, onClick: (() -> Unit)? = null) {
    val c = Clay.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(76.dp).clay(c, 28.dp, c.violet5, Brush.linearGradient(listOf(c.violet3, c.violet5))), contentAlignment = Alignment.Center) {
            Icon(ZIcons.Check, null, Modifier.size(38.dp), tint = Color.White)
        }
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.text)
        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (button != null && onClick != null) ClayButton(button, onClick = onClick)
    }
}

/** A dark bubble pointing at the control, shown once, dismissed by a tap. */
@Composable
fun HintBubble(text: String, onDismiss: () -> Unit) {
    Column(horizontalAlignment = Alignment.Start) {
        Box(Modifier.padding(start = 24.dp).size(14.dp).background(Color(0xFF2B2550), GenericTriangle))
        Box(
            Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF2B2550)).clickable(onClickLabel = "Dismiss hint", onClick = onDismiss).padding(horizontal = 14.dp, vertical = 10.dp),
        ) { Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium) }
    }
}

private val GenericTriangle = androidx.compose.foundation.shape.GenericShape { size, _ ->
    moveTo(size.width / 2f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
}

@Composable
fun ClayButton(
    text: String,
    modifier: Modifier = Modifier,
    peach: Boolean = false,
    secondary: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val c = Clay.colors
    val brush = when {
        secondary -> null
        peach -> Brush.linearGradient(listOf(c.peach3, c.peach5))
        else -> Brush.linearGradient(listOf(c.violet3, c.violet5))
    }
    Row(
        modifier.heightIn(min = 52.dp).widthIn(min = 120.dp).alpha(if (enabled) 1f else 0.5f)
            .clayPress(enabled = enabled && !busy, onClick = onClick)
            .semantics { if (busy) stateDescription = "Working" }
            .clay(c, 18.dp, if (secondary) c.surface else c.violet5, brush, elevation = 0.7f)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = if (secondary) c.violet5 else Color.White, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else icon?.let { Icon(it, null, Modifier.size(20.dp), tint = if (secondary) c.violet5 else Color.White); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (secondary) c.violet5 else Color.White, maxLines = 1)
    }
}

@Composable
fun IconAction(icon: ImageVector, description: String, modifier: Modifier = Modifier, tint: Color = Clay.colors.violet5, onClick: () -> Unit) {
    val c = Clay.colors
    Box(
        modifier.size(48.dp).clayPress(label = description, onClick = onClick).clay(c, 16.dp, c.surface, elevation = 0.6f).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(22.dp), tint = tint) }
}

@Composable
fun BoxScope.CornerBadge(text: String) {
    Box(Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(10.dp)).background(Clay.colors.peach5).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun BigNumber(text: String, color: Color = Clay.colors.text, size: Int = 34) {
    Text(text, color = color, fontSize = size.sp, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.displayLarge.tabular.copy(fontSize = size.sp), maxLines = 1)
}

@Composable
fun RowScope.Weight(content: @Composable () -> Unit) = Box(Modifier.weight(1f)) { content() }

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Clay.colors.violet1))

@Composable
fun FocusRing(isError: Boolean, content: @Composable () -> Unit) {
    val c = Clay.colors
    Box(Modifier.then(if (isError) Modifier.border(2.dp, c.peach5, RoundedCornerShape(18.dp)) else Modifier)) { content() }
}


/**
 * Soft decorative light on hero and peach cards: translucent circles in the corners and a faint
 * diagonal glow, clipped to the card. Pure decoration, invisible to TalkBack.
 */
fun Modifier.decor(tone: Tone, radius: Dp, dark: Boolean = false): Modifier = if (tone != Tone.HERO && tone != Tone.PEACH) this else this.drawBehind {
    val r = radius.toPx()
    val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, androidx.compose.ui.geometry.CornerRadius(r, r))) }
    clipPath(shape) {
        val a = when {
            dark && tone == Tone.HERO -> 0.10f
            dark -> 0.05f
            tone == Tone.HERO -> 0.16f
            else -> 0.35f
        }
        drawCircle(Color.White.copy(alpha = a), size.minDimension * 0.62f, Offset(size.width * 0.98f, size.height * 0.02f))
        drawCircle(Color.White.copy(alpha = a * 0.6f), size.minDimension * 0.30f, Offset(size.width * 0.80f, size.height * 0.30f))
        drawCircle(Color.White.copy(alpha = a * 0.5f), size.minDimension * 0.42f, Offset(-size.width * 0.05f, size.height * 1.05f))
        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = a * 0.5f), Color.Transparent), Offset.Zero, Offset(size.width * 0.6f, size.height)))
    }
}

/** True in Lite mode or when Android's "Remove animations" is on. */
@Composable
fun reduceMotion(): Boolean = !com.zeusvault.ui.theme.LocalMotion.current.animate

/** Amounts count up when they first appear or change; tabular figures keep them from jumping. */
@Composable
fun AnimatedMoney(value: java.math.BigDecimal, format: (java.math.BigDecimal) -> String, color: Color = Clay.colors.text, size: Int = 34) {
    val reduce = reduceMotion()
    val anim = remember { Animatable(if (reduce) value.toFloat() else 0f) }
    LaunchedEffect(value) { if (reduce) anim.snapTo(value.toFloat()) else anim.animateTo(value.toFloat(), tween(900, easing = FastOutSlowInEasing)) }
    val shown = if (anim.isRunning) java.math.BigDecimal(anim.value.toDouble()).setScale(0, java.math.RoundingMode.HALF_UP) else value
    Text(
        format(shown), color = color, fontSize = size.sp, fontWeight = FontWeight.ExtraBold,
        style = MaterialTheme.typography.displayLarge.tabular.copy(fontSize = size.sp), maxLines = 1,
        modifier = Modifier.semantics { contentDescription = format(value) },
    )
}

/** A small trend line for hero cards. */
@Composable
fun Sparkline(points: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = "Trend" }) {
        if (points.size < 2) return@Canvas
        val min = points.min()
        val span = (points.max() - min).takeIf { it > 0f } ?: 1f
        val step = size.width / (points.size - 1)
        val p = Path()
        points.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height - (v - min) / span * size.height
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, color, style = Stroke(4f, cap = StrokeCap.Round))
        drawCircle(color, 6f, Offset(size.width, size.height - (points.last() - min) / span * size.height))
    }
}

/** Staggered entrance: each block fades and rises in a beat after the one before. */
fun Modifier.appear(index: Int): Modifier = composed {
    val reduce = reduceMotion()
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduce) {
            kotlinx.coroutines.delay(60L * index.coerceAtMost(8))
            progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        }
    }
    graphicsLayer { alpha = progress.value; translationY = (1f - progress.value) * 40f }
}


/** "1 record", "3 records". */
fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

/** Previous / month / next, with chevrons; next is disabled past [max]. */
@Composable
fun MonthSwitcher(label: String, onPrev: () -> Unit, onNext: (() -> Unit)?) {
    val c = Clay.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(ZIcons.Back, "Previous month", onClick = onPrev)
        Text(label, style = MaterialTheme.typography.titleSmall, color = c.violet5, modifier = Modifier.padding(horizontal = 10.dp))
        if (onNext != null) IconAction(ZIcons.Chevron, "Next month", onClick = onNext)
        else Box(Modifier.size(48.dp).alpha(0.35f), contentAlignment = Alignment.Center) { Icon(ZIcons.Chevron, null, Modifier.size(22.dp), tint = c.muted) }
    }
}
