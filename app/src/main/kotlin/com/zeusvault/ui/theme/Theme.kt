package com.zeusvault.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import java.time.LocalTime

enum class ThemeMode { AUTOMATIC, LIGHT, DARK }

data class AppearanceSettings(
    val mode: ThemeMode = ThemeMode.AUTOMATIC,
    val lightFrom: LocalTime = LocalTime.of(6, 30),
    val darkFrom: LocalTime = LocalTime.of(18, 30),
    val followSystem: Boolean = false,
    val haptics: Boolean = true,
    val palette: String = "violet",
    /** Lite mode: no animation and flat surfaces instead of soft clay shadows, for slower phones. */
    val lite: Boolean = false,
    /** Glass style: frosted see-through cards over soft colour. Lite mode turns it off. */
    val glass: Boolean = true,
)

/** Light by day, dark at night: pure function so it is unit-testable. */
fun isDarkAt(now: LocalTime, s: AppearanceSettings, systemDark: Boolean): Boolean = when (s.mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.AUTOMATIC -> if (s.followSystem) systemDark else {
        if (s.lightFrom <= s.darkFrom) !(now >= s.lightFrom && now < s.darkFrom)
        else now >= s.darkFrom && now < s.lightFrom
    }
}

val LocalClay = staticCompositionLocalOf { LightClay }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

/**
 * How much movement the app shows. [animate] is off in Lite mode and when Android's own
 * "Remove animations" is on (animator duration scale 0); [lite] also flattens the clay surfaces.
 */
data class Motion(val animate: Boolean = true, val lite: Boolean = false)
val LocalMotion = staticCompositionLocalOf { Motion() }

/** Android's "Remove animations" accessibility setting. */
fun systemReducesMotion(context: android.content.Context): Boolean =
    android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

object Clay {
    val colors: ClayColors @Composable get() = LocalClay.current
}

@Composable
fun ZeusTheme(settings: AppearanceSettings = AppearanceSettings(), content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    var now by remember { mutableStateOf(LocalTime.now()) }
    // Re-check the clock every 30 s so the switch happens even while the app is open.
    LaunchedEffect(settings) {
        while (true) {
            now = LocalTime.now()
            delay(30_000)
        }
    }
    val dark = isDarkAt(now, settings, systemDark)
    val pal = Palettes.byId(settings.palette)
    val target = if (dark) pal.dark else pal.light
    val context = androidx.compose.ui.platform.LocalContext.current
    val motion = remember(settings.lite) { Motion(animate = !settings.lite && !systemReducesMotion(context), lite = settings.lite) }
    val fade: androidx.compose.animation.core.AnimationSpec<Color> = if (motion.animate) tween(300) else androidx.compose.animation.core.snap()
    val bg by animateColorAsState(target.background, fade, label = "bg")
    val surface by animateColorAsState(target.surface, fade, label = "surface")
    val text by animateColorAsState(target.text, fade, label = "text")
    val muted by animateColorAsState(target.muted, fade, label = "muted")
    val colors = target.copy(background = bg, surface = surface, text = text, muted = muted, flat = settings.lite, glass = settings.glass && !settings.lite)

    val scheme = if (dark) darkColorScheme(
        primary = target.violet5, onPrimary = Color.White, background = bg, surface = surface,
        onBackground = text, onSurface = text, error = target.peach5, secondary = target.peach5,
        surfaceVariant = target.violet1, onSurfaceVariant = muted,
    ) else lightColorScheme(
        primary = target.violet5, onPrimary = Color.White, background = bg, surface = surface,
        onBackground = text, onSurface = text, error = target.peachInk, secondary = target.peach5,
        surfaceVariant = target.violet1, onSurfaceVariant = muted,
    )
    CompositionLocalProvider(LocalClay provides colors, LocalHapticsEnabled provides settings.haptics, LocalMotion provides motion) {
        MaterialTheme(colorScheme = scheme, typography = ZeusTypography, content = content)
    }
}
