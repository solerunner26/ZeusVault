package com.zeusvault.ui.screens

import com.zeusvault.ui.theme.screenBackground
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.ZeusLogo
import com.zeusvault.ui.components.ZeusMark
import com.zeusvault.ui.components.reduceMotion
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.clay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

data class Feature(val icon: ImageVector, val title: String, val line: String, val peach: Boolean = false)

/** Page 2 of the intro: what the vault keeps. */
val VaultFeatures = listOf(
    Feature(ZIcons.Vault, "Family vault", "Banks, policies, IDs, property and family, in 10 sections"),
    Feature(ZIcons.Key, "Passwords", "Generator, strength check and autofill in other apps", peach = true),
    Feature(ZIcons.Camera, "Scan and read", "Cards and papers read on the phone; CVVs covered"),
    Feature(ZIcons.Document, "Add from a file", "PDFs, screenshots and Word files filed for you", peach = true),
    Feature(ZIcons.Shield, "Mediclaim", "Policies, claims, health cards and renewal alerts"),
    Feature(ZIcons.Family, "Nominee check", "Finds accounts and policies without a nominee", peach = true),
)

/** Page 3 of the intro: what it does for you. */
val MoneyFeatures = listOf(
    Feature(ZIcons.Rupee, "Expenses from SMS", "Bank and UPI alerts sorted into categories"),
    Feature(ZIcons.Bell, "Every due, on time", "Premiums, EMIs, card bills and renewals", peach = true),
    Feature(ZIcons.Chart, "Budgets and widgets", "Gentle heads-ups at 80% and 100%"),
    Feature(ZIcons.Repeat, "Subscriptions", "What you really pay for, and trials ending", peach = true),
    Feature(ZIcons.Trend, "Net worth", "Assets less loans, month by month"),
    Feature(ZIcons.Backup, "Backups and PDFs", "Encrypted backups and password-locked reports", peach = true),
)

private const val PAGES = 3

/**
 * First launch: a three-page intro (the brand, what the vault keeps, what it does for you), each with
 * its own moving illustration. Swipe, Next or Skip. Every later launch: the logo for a moment, tap to
 * skip. In Lite mode, or with Android's "Remove animations", nothing moves.
 */
@Composable
fun SplashShowcase(firstRun: Boolean, onDone: () -> Unit) {
    if (firstRun) Intro(onDone) else BrandMoment(onDone)
}

@Composable
private fun BrandMoment(onDone: () -> Unit) {
    val c = Clay.colors
    val still = reduceMotion()
    val scale = remember { Animatable(if (still) 1f else 0.82f) }
    val alpha = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!still) {
            launch { alpha.animateTo(1f, tween(280)) }
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
        }
        delay(if (still) 250 else 450)
        onDone()
    }
    Box(
        Modifier.fillMaxSize().screenBackground(c).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Skip") { onDone() }.testTag("splash"),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value }) { ZeusLogo(size = 200.dp) }
    }
}

@Composable
private fun Intro(onDone: () -> Unit) {
    val c = Clay.colors
    val still = reduceMotion()
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == PAGES - 1
    Box(Modifier.fillMaxSize().screenBackground(c).testTag("showcase")) {
        Backdrop(pager)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pager.currentPage > 0) {
                    ZeusMark(size = 36.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Zeus Vault", style = MaterialTheme.typography.titleMedium, color = c.text)
                }
                Spacer(Modifier.weight(1f))
                if (!last) Pill("Skip", onClick = onDone)
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                when (page) {
                    0 -> BrandPage()
                    1 -> FeaturePage("Everything, in one vault", "Your family's records, papers and passwords, locked on this phone.", VaultFeatures) { VaultIllustration() }
                    else -> FeaturePage("Money that keeps track of itself", "Spends, dues and renewals, found and reminded for you.", MoneyFeatures) { MoneyIllustration() }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Dots(pager) { i -> scope.launch(Dispatchers.Main) { if (still) pager.scrollToPage(i) else pager.animateScrollToPage(i) } }
                Spacer(Modifier.weight(1f))
                ClayButton(
                    if (last) "Get started" else "Next", Modifier.testTag("intro_next"),
                    icon = if (last) ZIcons.Check else ZIcons.Chevron,
                ) {
                    if (last) onDone() else scope.launch(Dispatchers.Main) {
                        val next = pager.currentPage + 1
                        if (still) pager.scrollToPage(next)
                        else pager.animateScrollToPage(next, animationSpec = tween(420, easing = FastOutSlowInEasing))
                    }
                }
            }
        }
    }
}

@Composable
private fun Dots(pager: PagerState, onPick: (Int) -> Unit) {
    val c = Clay.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(PAGES) { i ->
            // The active dot stretches as the page settles.
            fun nearness() = (1f - kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - i)).coerceIn(0f, 1f)
            Box(
                Modifier.padding(3.dp).height(8.dp)
                    .layout { measurable, constraints ->
                        val width = (8.dp + 16.dp * nearness()).roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
                        val dot = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(dot.width, dot.height) { dot.placeRelative(0, 0) }
                    }
                    .clip(RoundedCornerShape(4.dp))
                    .drawBehind { drawRect(if (nearness() > 0.5f) c.violet5 else c.violet2) }
                    .clickable(onClickLabel = "Page ${i + 1} of $PAGES") { onPick(i) },
            )
        }
    }
}

/** Soft colour blobs that drift slowly behind the pages and follow the swipe. */
@Composable
private fun BoxScope.Backdrop(pager: PagerState) {
    val c = Clay.colors
    val still = reduceMotion()
    val drift = if (still) null else rememberInfiniteTransition(label = "backdrop")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "drift")
    Canvas(Modifier.matchParentSize()) {
        val phase = drift?.value ?: 0f
        val swipe = pager.currentPage + pager.currentPageOffsetFraction
        val w = size.width; val h = size.height
        fun blob(cx: Float, cy: Float, r: Float, color: Color) = drawCircle(
            Brush.radialGradient(listOf(color, Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy),
        )
        val a = (phase * 2 * PI).toFloat()
        blob(w * (0.15f + 0.08f * sin(a)) - swipe * w * 0.12f, h * 0.18f, w * 0.75f, c.violet3.copy(alpha = if (c.isDark) 0.30f else 0.35f))
        blob(w * (0.95f + 0.06f * sin(a + 2f)) - swipe * w * 0.2f, h * (0.45f + 0.04f * sin(a)), w * 0.65f, c.peach3.copy(alpha = if (c.isDark) 0.22f else 0.30f))
        blob(w * (0.4f + 0.1f * sin(a + 4f)) + swipe * w * 0.1f, h * 0.92f, w * 0.7f, c.violet2.copy(alpha = if (c.isDark) 0.25f else 0.40f))
    }
}

/** Gentle up-and-down float for illustrations; still when motion is off. */
@Composable
private fun floatY(periodMs: Int = 3200, amplitude: Float = 8f, delayPhase: Float = 0f): Float {
    if (reduceMotion()) return 0f
    val t = rememberInfiniteTransition(label = "float")
    val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "y")
    return amplitude * sin(((v + delayPhase) * 2 * PI).toFloat())
}

@Composable
private fun BrandPage() {
    val c = Clay.colors
    val still = reduceMotion()
    val scale = remember { Animatable(if (still) 1f else 0.7f) }
    val alpha = remember { Animatable(if (still) 1f else 0f) }
    val textIn = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        launch { alpha.animateTo(1f, tween(500)) }
        launch { delay(250); textIn.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    val bob = floatY(4000, 6f)
    val glow = if (still) 0.5f else {
        val t = rememberInfiniteTransition(label = "glow")
        val g by t.animateFloat(0.35f, 0.75f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "g"); g
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(Brush.radialGradient(listOf(c.violet3.copy(alpha = glow), Color.Transparent)), size.minDimension / 2)
            }
            Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value; translationY = bob }) { ZeusLogo(size = 220.dp) }
        }
        Column(Modifier.graphicsLayer { this.alpha = textIn.value; translationY = (1f - textIn.value) * 30f }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Your family's money, papers and passwords", style = MaterialTheme.typography.headlineMedium, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            Text("Kept safe on this phone, in one place, for the day someone needs them.", style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Badge(ZIcons.Lock, "Encrypted")
                Badge(ZIcons.Phone, "On this phone")
                Badge(ZIcons.Person, "No account")
            }
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, text: String) {
    val c = Clay.colors
    Row(
        Modifier.clay(c, 14.dp, c.surface, elevation = 0.5f).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = c.violet5)
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 1)
    }
}

@Composable
private fun FeaturePage(title: String, line: String, features: List<Feature>, art: @Composable () -> Unit) {
    val c = Clay.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) { art() }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(6.dp))
        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        features.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { i, f -> FeatureTile(f, row * 2 + i, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FeatureTile(f: Feature, index: Int, modifier: Modifier) {
    val c = Clay.colors
    val still = reduceMotion()
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (!still) { delay(80L * index); shown.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) } }
    Column(
        modifier.graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 24f }
            .clay(c, 20.dp, c.surface, elevation = 0.55f).padding(12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        IconBlob(f.icon, peach = f.peach, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.height(8.dp))
        Text(f.title, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 1)
        Text(f.line, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 3)
    }
}

/** Page 2's picture: a card, a policy and a password, floating in a little stack. */
@Composable
private fun VaultIllustration() {
    val c = Clay.colors
    val y1 = floatY(3400, 7f, 0f); val y2 = floatY(3800, 6f, 0.33f); val y3 = floatY(3000, 8f, 0.66f)
    Box(Modifier.size(300.dp, 180.dp).semantics { contentDescription = "A bank card, an insurance policy and a password, kept together" }) {
        // Policy paper, back left.
        MiniCard(Modifier.offset(x = 18.dp, y = 30.dp + y2.dp).graphicsLayer { rotationZ = -9f }, 110.dp, 130.dp, c.surface) {
            Column(Modifier.padding(12.dp)) {
                IconBlob(ZIcons.Shield, peach = true, size = 30.dp, iconSize = 15.dp)
                Spacer(Modifier.height(10.dp))
                repeat(4) { k -> Box(Modifier.padding(vertical = 3.dp).height(6.dp).width((70 - k * 12).dp).clip(RoundedCornerShape(3.dp)).background(c.violet2)) }
            }
        }
        // Password, back right.
        MiniCard(Modifier.offset(x = 186.dp, y = 22.dp + y3.dp).graphicsLayer { rotationZ = 8f }, 100.dp, 120.dp, c.surface) {
            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                IconBlob(ZIcons.Key, size = 30.dp, iconSize = 15.dp)
                Spacer(Modifier.height(12.dp))
                Text("••••••••", style = MaterialTheme.typography.titleMedium, color = c.violet5)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.height(6.dp).width(64.dp).clip(RoundedCornerShape(3.dp)).background(c.success))
            }
        }
        // Bank card, in front.
        Box(
            Modifier.offset(x = 72.dp, y = 58.dp + y1.dp).size(160.dp, 100.dp).clay(c, 18.dp, c.violet5, Brush.linearGradient(listOf(c.violet3, c.violet5)), elevation = 0.8f),
        ) {
            Box(Modifier.offset(14.dp, 16.dp).size(26.dp, 20.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFF2D27A)))
            Text("•••• 4295", Modifier.offset(14.dp, 52.dp), style = MaterialTheme.typography.titleSmall, color = Color.White)
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) { ZeusMark(size = 24.dp) }
        }
    }
}

/** Page 3's picture: a spending donut drawing itself, and a bell with a due coming up. */
@Composable
private fun MoneyIllustration() {
    val c = Clay.colors
    val still = reduceMotion()
    val sweep = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (!still) { delay(200); sweep.animateTo(1f, tween(1200, easing = FastOutSlowInEasing)) } }
    val yBell = floatY(2600, 6f, 0.2f)
    val ring = if (still) 0f else {
        val t = rememberInfiniteTransition(label = "bell")
        val r by t.animateFloat(-12f, 12f, infiniteRepeatable(tween(260), RepeatMode.Reverse), label = "r"); r
    }
    val wiggle = if (still) 0f else {
        val t = rememberInfiniteTransition(label = "bellGate")
        val g by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "g")
        if (g < 0.18f) ring else 0f
    }
    val shares = listOf(0.38f, 0.24f, 0.18f, 0.12f, 0.08f)
    val palette = listOf(c.violet5, c.peach5, c.violet3, c.peach3, c.violet2)
    Box(Modifier.size(300.dp, 180.dp).semantics { contentDescription = "A spending chart and a reminder bell" }) {
        MiniCard(Modifier.offset(x = 20.dp, y = 14.dp), 170.dp, 150.dp, c.surface) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(84.dp)) {
                    val s = 14.dp.toPx(); val tl = Offset(s / 2, s / 2); val sz = Size(size.width - s, size.height - s)
                    var start = -90f
                    shares.forEachIndexed { i, v ->
                        val a = 360f * v * sweep.value
                        drawArc(palette[i], start, (a - 4f).coerceAtLeast(0.5f), false, style = Stroke(s, cap = StrokeCap.Round), topLeft = tl, size = sz)
                        start += a
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shares.take(4).forEachIndexed { i, v ->
                        Box(Modifier.height(6.dp).width((50 * v / shares[0] * sweep.value).coerceAtLeast(4f).dp).clip(RoundedCornerShape(3.dp)).background(palette[i]))
                    }
                }
            }
        }
        Box(Modifier.offset(x = 200.dp, y = 40.dp + yBell.dp)) {
            MiniCard(Modifier, 84.dp, 96.dp, c.surface) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.graphicsLayer { rotationZ = wiggle }) { IconBlob(ZIcons.Bell, peach = true, size = 52.dp, iconSize = 26.dp) }
                }
            }
            Box(Modifier.offset(x = 66.dp, y = (-6).dp).size(24.dp).clip(RoundedCornerShape(12.dp)).background(c.peach5), contentAlignment = Alignment.Center) {
                Text("3", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }
    }
}

@Composable
private fun MiniCard(modifier: Modifier, w: Dp, h: Dp, fill: Color, content: @Composable BoxScope.() -> Unit) {
    val c = Clay.colors
    Box(modifier.size(w, h).clay(c, 18.dp, fill, elevation = 0.6f), content = content)
}
