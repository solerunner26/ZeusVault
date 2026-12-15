package com.zeusvault.ui.screens

import kotlinx.coroutines.Dispatchers
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.clay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Feature(val icon: ImageVector, val title: String, val line: String, val points: List<String>, val peach: Boolean = false)

/** Every feature the app has, shown on the splash showcase. */
val Showcase = listOf(
    Feature(ZIcons.Vault, "Your family vault", "The Family Vault booklet, locked and searchable. 10 sections, every booklet form.", listOf("Banking", "Insurance", "Investments", "Family", "Documents", "Digital", "Loans", "Property and gold", "Contacts", "Planning")),
    Feature(ZIcons.Key, "Password manager", "Logins, PINs and secure notes, offline and only on this phone.", listOf("Generator", "Strength check", "Autofill in other apps", "Clears copies in 30 s"), peach = true),
    Feature(ZIcons.Rupee, "Expenses from SMS", "Bank and UPI alerts become expenses by themselves. OTPs are never saved.", listOf("Card, UPI, net banking", "Learns your categories", "Needs review chip")),
    Feature(ZIcons.Bell, "Reminders for every due", "Premiums, EMIs, card bills, maturities and renewals, 7 days ahead.", listOf("Mark paid from the notice", "Auto-paid from bank SMS", "Pay on CRED or UPI"), peach = true),
    Feature(ZIcons.Chart, "Budgets and widgets", "Monthly budgets with gentle heads-ups, and home screen widgets.", listOf("Alerts at 80% and 100%", "Dues widget", "Spending widget", "Amounts hidden by default")),
    Feature(ZIcons.Repeat, "Subscriptions tracker", "Streaming, apps and memberships with their real monthly cost.", listOf("Renewal reminders", "Trials ending", "Unused ones flagged", "Spotted from your SMS"), peach = true),
    Feature(ZIcons.Handshake, "Money lent tracker", "Who owes you, what you owe, and part repayments.", listOf("Due-back reminders", "Interest if agreed", "Counts in net worth")),
    Feature(ZIcons.Trend, "Net worth trend", "Assets less loans from your records, month by month.", listOf("Assets and liabilities", "12-month trend", "Tap a value to update"), peach = true),
    Feature(ZIcons.Shield, "Nominee check", "Finds accounts and policies with no nominee or a stale one.", listOf("Missing nominees", "Minor without guardian", "Reviewed over a year ago")),
    Feature(ZIcons.Camera, "Scan documents and cards", "Edges found, CVV covered, text read on the phone.", listOf("Front and back", "Expiry reminders", "Never in your gallery"), peach = true),
    Feature(ZIcons.Pdf, "Reports, backup and family", "Locked PDFs, encrypted backups, emergency sheet and annual review.", listOf("AES-256 PDFs", ".uvault backup", "Emergency sheet", "Wishlist and shopping")),
    Feature(ZIcons.Lock, "Private by default", "Encrypted on the phone. No account, no server, no internet permission.", listOf("Fingerprint unlock", "Auto-lock", "No screenshots", "Decoy PIN"), peach = true),
)

@Composable
private fun Logo(size: Int = 104) = com.zeusvault.ui.components.ZeusMark(size.dp)

/**
 * The splash. First launch: an auto-advancing showcase of every feature, ending on Get started.
 * Every later launch: the logo and a quick feature ticker, tap anywhere to skip.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SplashShowcase(firstRun: Boolean, onDone: () -> Unit) {
    val c = Clay.colors
    val logoScale = remember { Animatable(0.6f) }
    val logoAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(450)) }
        logoScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    if (!firstRun) {
        var i by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            repeat(6) { delay(260); i = (i + 1) % Showcase.size }
            onDone()
        }
        Column(
            Modifier.fillMaxSize().background(c.background).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Skip") { onDone() }.testTag("splash"),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.scale(logoScale.value).graphicsLayer { alpha = logoAlpha.value }) { com.zeusvault.ui.components.ZeusLogo(200.dp) }
            Spacer(Modifier.height(10.dp))
            AnimatedContent(Showcase[i], transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) }, label = "ticker") { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(f.icon, null, Modifier.size(18.dp), tint = if (f.peach) c.peach5 else c.violet5)
                    Spacer(Modifier.width(6.dp))
                    Text(f.title, style = MaterialTheme.typography.bodyLarge, color = c.muted)
                }
            }
        }
        return
    }

    val pager = rememberPagerState { Showcase.size + 1 }
    val scope = rememberCoroutineScope()
    // Auto-advance through the features; a swipe or tap takes over.
    LaunchedEffect(pager.currentPage, pager.isScrollInProgress) {
        if (pager.isScrollInProgress || pager.currentPage >= Showcase.size) return@LaunchedEffect
        delay(2600)
        pager.animateScrollToPage(pager.currentPage + 1, animationSpec = tween(500, easing = FastOutSlowInEasing))
    }
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding().testTag("showcase")) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.scale(logoScale.value).graphicsLayer { alpha = logoAlpha.value }.size(44.dp)) { Logo(44) }
            Spacer(Modifier.width(10.dp))
            Text("Zeus Vault", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
            if (pager.currentPage < Showcase.size) Pill("Skip", onClick = onDone)
        }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            if (page == 0 || page <= Showcase.lastIndex) {
                val f = Showcase[page]
                Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    IconBlob(f.icon, peach = f.peach, size = 120.dp, iconSize = 56.dp)
                    Spacer(Modifier.height(28.dp))
                    Text(f.title, style = MaterialTheme.typography.displaySmall, color = c.text, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(f.line, style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(20.dp))
                    FlowChips(f.points, f.peach)
                }
            } else {
                Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    com.zeusvault.ui.components.ZeusLogo(200.dp)
                    Spacer(Modifier.height(24.dp))
                    Text("All of this, on your phone only", style = MaterialTheme.typography.displaySmall, color = c.text, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text("Nothing leaves this phone. No account, no OTP.", style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(28.dp))
                    ClayButton("Get started", onClick = onDone)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.Center) {
            repeat(Showcase.size + 1) { i ->
                val sel = pager.currentPage == i
                Box(
                    Modifier.padding(3.dp).height(8.dp).width(if (sel) 22.dp else 8.dp).clip(RoundedCornerShape(4.dp))
                        .background(if (sel) c.violet5 else c.violet2).clickable(onClickLabel = "Feature ${i + 1}") { scope.launch(Dispatchers.Main) { pager.animateScrollToPage(i) } },
                )
            }
        }
    }
}

@Composable
private fun FlowChips(points: List<String>, peach: Boolean) {
    // Simple wrapping rows of up to 2 chips so they stay readable at phone width.
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        points.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { Pill(it, peach = peach) } }
        }
    }
}
