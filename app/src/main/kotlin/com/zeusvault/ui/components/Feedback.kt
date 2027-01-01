package com.zeusvault.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.zeusvault.ui.theme.Clay

/** Directional shimmer brush for loading placeholders. Static when [reduceMotion] is true. */
@Composable
fun shimmerBrush(): Brush {
    val c = Clay.colors
    if (reduceMotion()) return SolidColor(c.violet1)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX",
    )
    val highlight = if (c.isDark) c.violet2.copy(alpha = 0.7f) else c.surface.copy(alpha = 0.9f)
    return Brush.linearGradient(
        colors = listOf(c.violet1, highlight, c.violet1),
        start = Offset(x, 0f),
        end = Offset(x + 320f, 120f),
    )
}

/** Card-shaped skeleton placeholder with directional shimmer. */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier) {
    val brush = shimmerBrush()
    ClayCard(modifier.fillMaxWidth().semantics { contentDescription = "Loading" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(brush))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth(0.65f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(brush))
                Box(Modifier.fillMaxWidth(0.45f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(brush))
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth(0.9f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(brush))
    }
}

/** In-screen error card with icon, clear message, and optional Retry action. */
@Composable
fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = ZIcons.Warning,
    retryLabel: String = "Retry",
    onRetry: (() -> Unit)? = null,
) {
    val c = Clay.colors
    ClayCard(
        modifier.fillMaxWidth().testTag("error_state").semantics { liveRegion = LiveRegionMode.Polite },
        tone = Tone.PEACH,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconBlob(icon, peach = true, size = 56.dp, iconSize = 26.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.peachInk, textAlign = TextAlign.Center)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
            if (onRetry != null) {
                ClayButton(retryLabel, peach = true, icon = ZIcons.Refresh, onClick = onRetry)
            }
        }
    }
}

private fun hasValidatedInternet(cm: ConnectivityManager): Boolean = runCatching {
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}.getOrDefault(true)

/** Tracks device internet connectivity safely for offline banners. */
@Composable
fun rememberIsOnline(): State<Boolean> {
    val context = LocalContext.current
    val cm = remember(context) {
        runCatching { context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager }.getOrNull()
    }
    val online = remember(cm) { mutableStateOf(cm?.let(::hasValidatedInternet) ?: true) }
    DisposableEffect(cm) {
        if (cm == null) return@DisposableEffect onDispose {}
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online.value = hasValidatedInternet(cm) }
            override fun onLost(network: Network) { online.value = hasValidatedInternet(cm) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                online.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        }
        val registered = runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, callback)
            true
        }.getOrDefault(false)
        online.value = hasValidatedInternet(cm)
        onDispose {
            if (registered) runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }
    return online
}

/** Non-intrusive banner shown when the device has no validated internet connection. */
@Composable
fun OfflineBanner(
    online: Boolean,
    modifier: Modifier = Modifier,
    message: String = "You're offline — your vault works locally; update checks wait for internet.",
) {
    val c = Clay.colors
    AnimatedVisibility(
        visible = !online,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.peach1)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("offline_banner")
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(ZIcons.Warning, null, Modifier.size(18.dp), tint = c.peachInk)
            Text(message, style = MaterialTheme.typography.bodySmall, color = c.peachInk, modifier = Modifier.weight(1f))
        }
    }
}

/** Shared bottom sheet styled with Zeus Vault's Clay surface and safe bottom inset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClayBottomSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Clay.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!title.isNullOrBlank()) Text(title, style = MaterialTheme.typography.titleLarge, color = c.text)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.muted)
            content()
        }
    }
}
