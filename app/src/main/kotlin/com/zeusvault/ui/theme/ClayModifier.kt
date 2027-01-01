package com.zeusvault.ui.theme

import androidx.core.graphics.withSave
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Haptic vocabulary from "Feedback on every action". */
enum class Haptic { TICK, SUCCESS, ERROR }

fun View.haptic(kind: Haptic, enabled: Boolean) {
    if (!enabled) return
    val c = when (kind) {
        Haptic.TICK -> HapticFeedbackConstants.CLOCK_TICK
        Haptic.SUCCESS -> if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.ERROR -> if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(c)
}

@Composable
fun rememberHaptics(): (Haptic) -> Unit {
    val view = LocalView.current
    val enabled = LocalHapticsEnabled.current
    return remember(view, enabled) { { k: Haptic -> view.haptic(k, enabled) } }
}

private fun DrawScope.roundRectPath(radius: Float, inset: Float = 0f) = Path().apply {
    addRoundRect(
        RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius(radius, radius))
    )
}

/**
 * The clay recipe: an outer coloured shadow (10, 12 offset, 26 blur), a faint light shadow on the
 * top-left, a fill, and two inner shadows (white highlight top-left, tinted shade bottom-right).
 */
fun Modifier.clay(
    colors: ClayColors,
    radius: Dp = 26.dp,
    fill: Color = colors.surface,
    brush: Brush? = null,
    elevation: Float = 1f,
    /** Glass style only: off when the surface shows the live screen behind it instead of the scene (the tab bar). */
    sceneBackdrop: Boolean = true,
): Modifier = if (colors.flat) flatClay(colors, radius, fill, brush)
else if (colors.glass) liquid(colors, radius, fill, brush, elevation, sceneBackdrop)
else if (colors.style == SurfaceStyle.NEUMORPHIC) neuSurface(colors, radius, fill, brush, elevation)
else if (colors.style == SurfaceStyle.AURORA) auroraSurface(colors, radius, fill, brush, elevation)
else if (colors.style == SurfaceStyle.MINIMAL) minimalSurface(colors, radius, fill, brush)
else if (colors.style == SurfaceStyle.BENTO) bentoSurface(colors, radius, fill, brush)
else if (colors.style == SurfaceStyle.WALLET) walletSurface(colors, radius, fill, brush, elevation)
else this
    .drawBehind {
        val r = radius.toPx()
        val path = roundRectPath(r)
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = fill.toArgb()
                setShadowLayer(26.dp.toPx() * elevation, 10.dp.toPx() * elevation, 12.dp.toPx() * elevation, colors.shadow.toArgb())
            }
            canvas.nativeCanvas.drawPath(path.asAndroid(), paint)
            paint.setShadowLayer(14.dp.toPx() * elevation, -6.dp.toPx() * elevation, -6.dp.toPx() * elevation, colors.shadowLight.toArgb())
            canvas.nativeCanvas.drawPath(path.asAndroid(), paint)
        }
        if (brush != null) drawPath(path, brush) else drawPath(path, fill)
    }
    .drawWithContent {
        drawContent()
        drawInnerShadows(radius.toPx(), colors)
    }

private fun Path.asAndroid(): android.graphics.Path =
    (this as androidx.compose.ui.graphics.AndroidPath).internalPath

private fun DrawScope.drawInnerShadows(r: Float, colors: ClayColors) {
    val inner = roundRectPath(r)
    val outer = Path().apply { addRect(androidx.compose.ui.geometry.Rect(-200f, -200f, size.width + 200f, size.height + 200f)) }
    val ring = Path().apply { op(outer, inner, PathOperation.Difference) }
    clipPath(inner) {
        drawIntoCanvas { canvas ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.color = colors.highlight.toArgb()
            p.setShadowLayer(6.dp.toPx(), 3.dp.toPx(), 3.dp.toPx(), colors.highlight.toArgb())
            canvas.nativeCanvas.withSave {
                canvas.nativeCanvas.drawPath(ring.asAndroid(), p)
                p.color = colors.innerShade.toArgb()
                p.setShadowLayer(12.dp.toPx(), -4.dp.toPx(), -6.dp.toPx(), colors.innerShade.toArgb())
                canvas.nativeCanvas.drawPath(ring.asAndroid(), p)
            }
        }
    }
}

/** Lite mode's card: the same shape and fill with a hairline edge, and no shadow work at all. */
private fun Modifier.flatClay(colors: ClayColors, radius: Dp, fill: Color, brush: Brush?): Modifier = this
    .drawBehind {
        val path = roundRectPath(radius.toPx())
        if (brush != null) drawPath(path, brush) else drawPath(path, fill)
        drawPath(path, colors.shadow.copy(alpha = if (colors.isDark) 0.55f else 0.35f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }

/** Pressed-in clay used for progress tracks and the active tab. */
fun Modifier.clayInset(colors: ClayColors, radius: Dp, fill: Color): Modifier = if (!colors.flat && colors.style == SurfaceStyle.NEUMORPHIC) neuInset(colors, radius, fill)
else if (!colors.flat && colors.style == SurfaceStyle.AURORA) auroraInset(colors, radius, fill)
else if (!colors.flat && colors.style == SurfaceStyle.MINIMAL) minimalInset(colors, radius, fill)
else if (!colors.flat && colors.style == SurfaceStyle.BENTO) bentoInset(colors, radius, fill)
else if (!colors.flat && colors.style == SurfaceStyle.WALLET) minimalInset(colors, radius, fill)
else if (colors.glass) this
    .clip(RoundedCornerShape(radius))
    .drawBehind { drawPath(roundRectPath(radius.toPx()), fill.copy(alpha = fill.alpha * 0.6f)) }
else if (colors.flat) this
    .clip(RoundedCornerShape(radius))
    .drawBehind {
        val path = roundRectPath(radius.toPx())
        drawPath(path, fill)
        // Input boxes often sit on a card of the same colour: the edge is what shows where to type.
        drawPath(path, colors.muted.copy(alpha = if (colors.isDark) 0.45f else 0.35f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
    }
else this
    .clip(RoundedCornerShape(radius))
    .drawBehind { drawPath(roundRectPath(radius.toPx()), fill) }
    .drawWithContent {
        drawContent()
        clipPath(roundRectPath(radius.toPx())) {
            drawIntoCanvas { canvas ->
                val outer = Path().apply { addRect(androidx.compose.ui.geometry.Rect(-100f, -100f, size.width + 100f, size.height + 100f)) }
                val ring = Path().apply { op(outer, roundRectPath(radius.toPx()), PathOperation.Difference) }
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                p.color = colors.innerShade.toArgb()
                p.setShadowLayer(3.dp.toPx(), 1.dp.toPx(), 1.dp.toPx(), colors.innerShade.toArgb())
                canvas.nativeCanvas.drawPath(ring.asAndroid(), p)
            }
        }
    }

/**
 * Press feedback: the card squishes to 96% and springs back, with a light haptic tick.
 * Motion is skipped when the user has asked the system to reduce animations.
 */
fun Modifier.clayPress(
    enabled: Boolean = true,
    role: Role = Role.Button,
    label: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = !LocalMotion.current.animate
    val scale by animateFloatAsState(
        if (pressed && !reduceMotion) 0.96f else 1f,
        spring(dampingRatio = 0.5f, stiffness = 600f),
        label = "squish",
    )
    val haptics = rememberHaptics()
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = label,
        ) {
            haptics(Haptic.TICK)
            onClick()
        }
}
