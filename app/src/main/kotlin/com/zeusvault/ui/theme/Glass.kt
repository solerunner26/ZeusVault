package com.zeusvault.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * Glass style: frosted, see-through cards over a soft field of colour, inspired by Android's native
 * window blur. Each screen paints its own colour field (so screens still cover each other cleanly when
 * they slide), and clay surfaces turn to glass. Off in Lite mode, or with the Glass style switch.
 */
fun Modifier.screenBackground(c: ClayColors): Modifier = if (!c.flat && c.style == SurfaceStyle.AURORA) drawBehind { auroraWash(c) }
else if (!c.glass) background(c.background) else composed {
    // Drawn in window coordinates, so each glass card can redraw exactly the part behind it.
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    var pos by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    onGloballyPositioned { pos = it.positionInWindow() }.drawBehind {
        translate(-pos.x, -pos.y) { liquidScene(c, androidx.compose.ui.geometry.Size(window.width.toFloat(), window.height.toFloat())) }
    }
}

/** The live screen content, recorded each frame so glass bars can blur what scrolls behind them. */
class GlassBackdrop(val layer: GraphicsLayer) { var origin: Offset = Offset.Zero }

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop { val l = rememberGraphicsLayer(); return remember(l) { GlassBackdrop(l) } }

/** Records this content into [b] while still drawing it as usual. */
fun Modifier.glassBackdropSource(b: GlassBackdrop): Modifier = this
    .onGloballyPositioned { b.origin = it.positionInWindow() }
    .drawWithContent {
        b.layer.record { this@drawWithContent.drawContent() }
        drawLayer(b.layer)
    }

/**
 * Live frosted glass: blurs the screen content that sits behind this element (Android 12 and later;
 * older phones keep the plain see-through fill). Uses Android's own RenderEffect blur.
 */
@Composable
fun Modifier.liveBlurBehind(radius: Dp, blur: Dp = 12.dp): Modifier {
    val source = LocalGlassBackdrop.current ?: return this
    if (android.os.Build.VERSION.SDK_INT < 31) return this
    val blurred = rememberGraphicsLayer()
    val here = remember { floatArrayOf(0f, 0f) }
    val cachedKey = remember { floatArrayOf(-1f, -1f, -1f, -1f) }
    return this
        .onGloballyPositioned { val p = it.positionInWindow(); here[0] = p.x; here[1] = p.y }
        .drawBehind {
            val b = blur.toPx()
            val r = radius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
            if (cachedKey[0] != size.width || cachedKey[1] != size.height || cachedKey[2] != r || cachedKey[3] != b) {
                cachedKey[0] = size.width; cachedKey[1] = size.height; cachedKey[2] = r; cachedKey[3] = b
                blurred.renderEffect = liquidEffect(size, r, b, 26.dp.toPx(), 30.dp.toPx())?.asComposeRenderEffect() ?: BlurEffect(b, b, TileMode.Clamp)
            }
            blurred.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection, androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) { translate(source.origin.x - here[0], source.origin.y - here[1]) { drawLayer(source.layer) } }
            clipPath(glassPath(radius.toPx())) { drawLayer(blurred) }
        }
}

private fun Path.internalPath(): android.graphics.Path = (this as androidx.compose.ui.graphics.AndroidPath).internalPath

private fun DrawScope.glassPath(r: Float) = Path().apply {
    addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r.coerceAtMost(minOf(size.width, size.height) / 2f), r.coerceAtMost(minOf(size.width, size.height) / 2f))))
}
