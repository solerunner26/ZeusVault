package com.zeusvault.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The extra card styles, drawn with the same shapes as clay so every screen works in each:
 *  - Neumorphism: cards share the page colour and are raised by a dark shadow (bottom right) and a
 *    light one (top left); pressed-in boxes are the same light, reversed.
 *  - Aurora: a soft wash of colour behind every page; cards are milky, with a glowing gradient edge.
 *  - Minimal: plain cards with a fine outline and the faintest shadow.
 * All of it is plain canvas drawing (no blur effects), so it is quick on any phone.
 */

private fun DrawScope.rr(radius: Float, inset: Float = 0f) = Path().apply {
    addRoundRect(RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius(radius, radius)))
}

private fun Path.native(): android.graphics.Path = (this as androidx.compose.ui.graphics.AndroidPath).internalPath

/** Neumorphism's shade (bottom right) and light (top left) for the page colour. */
fun neuShades(c: ClayColors): Pair<Color, Color> =
    if (c.isDark) Color.Black.copy(alpha = 0.55f) to lerp(c.background, Color.White, 0.09f)
    else lerp(c.background, Color(0xFF1E1840), 0.26f).copy(alpha = 0.9f) to Color.White

internal fun Modifier.neuSurface(c: ClayColors, radius: Dp, fill: Color, brush: Brush?, elevation: Float): Modifier = drawBehind {
    val r = radius.toPx()
    val path = rr(r)
    val (shade, light) = neuShades(c)
    val d = 9.dp.toPx() * elevation
    drawIntoCanvas { canvas ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = fill.toArgb() }
        p.setShadowLayer(18.dp.toPx() * elevation, d, d, shade.toArgb())
        canvas.nativeCanvas.drawPath(path.native(), p)
        p.setShadowLayer(18.dp.toPx() * elevation, -d, -d, light.toArgb())
        canvas.nativeCanvas.drawPath(path.native(), p)
    }
    if (brush != null) drawPath(path, brush) else drawPath(path, fill)
    // A soft rim catching the light on the top-left edge.
    drawPath(
        rr(r, 0.5.dp.toPx()),
        Brush.linearGradient(listOf(Color.White.copy(alpha = if (c.isDark) 0.10f else 0.75f), Color.Transparent, shade.copy(alpha = 0.10f)), Offset.Zero, Offset(size.width, size.height)),
        style = Stroke(1.dp.toPx()),
    )
}

internal fun Modifier.neuInset(c: ClayColors, radius: Dp, fill: Color): Modifier = this
    .clip(RoundedCornerShape(radius))
    .drawBehind { drawPath(rr(radius.toPx()), lerp(c.background, fill, 0.35f)) }
    .drawWithContent {
        drawContent()
        val (shade, light) = neuShades(c)
        clipPath(rr(radius.toPx())) {
            drawIntoCanvas { canvas ->
                val outer = Path().apply { addRect(androidx.compose.ui.geometry.Rect(-100f, -100f, size.width + 100f, size.height + 100f)) }
                val ring = Path().apply { op(outer, rr(radius.toPx()), PathOperation.Difference) }
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                p.color = shade.toArgb(); p.setShadowLayer(5.dp.toPx(), 3.dp.toPx(), 3.dp.toPx(), shade.toArgb())
                canvas.nativeCanvas.drawPath(ring.native(), p)
                p.color = light.toArgb(); p.setShadowLayer(5.dp.toPx(), -3.dp.toPx(), -3.dp.toPx(), light.toArgb())
                canvas.nativeCanvas.drawPath(ring.native(), p)
            }
        }
    }

internal fun Modifier.auroraSurface(c: ClayColors, radius: Dp, fill: Color, brush: Brush?, elevation: Float): Modifier = drawBehind {
    val r = radius.toPx()
    val path = rr(r)
    drawIntoCanvas { canvas ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.TRANSPARENT
            setShadowLayer(22.dp.toPx() * elevation, 0f, 8.dp.toPx() * elevation, c.violet5.copy(alpha = if (c.isDark) 0.45f else 0.26f).toArgb())
        }
        p.color = fill.copy(alpha = 0.01f).toArgb()
        canvas.nativeCanvas.drawPath(path.native(), p)
    }
    if (brush != null) drawPath(path, brush) else drawPath(path, fill.copy(alpha = if (c.isDark) 0.80f else 0.84f))
    // Milky sheen on the upper part.
    drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (c.isDark) 0.08f else 0.40f), Color.Transparent), 0f, size.height * 0.55f))
    // The glowing edge: violet to peach and back.
    drawPath(
        rr(r, 0.7.dp.toPx()),
        Brush.linearGradient(listOf(c.violet3, c.peach3, c.violet5.copy(alpha = 0.6f), c.violet3), Offset.Zero, Offset(size.width, size.height)),
        style = Stroke(1.4.dp.toPx()),
    )
}

internal fun Modifier.auroraInset(c: ClayColors, radius: Dp, fill: Color): Modifier = this
    .clip(RoundedCornerShape(radius))
    .drawBehind {
        val path = rr(radius.toPx())
        drawPath(path, fill.copy(alpha = fill.alpha * 0.75f))
        drawPath(path, Brush.linearGradient(listOf(c.violet3.copy(alpha = 0.7f), c.peach3.copy(alpha = 0.7f)), Offset.Zero, Offset(size.width, size.height)), style = Stroke(1.2.dp.toPx()))
    }

internal fun Modifier.minimalSurface(c: ClayColors, radius: Dp, fill: Color, brush: Brush?): Modifier = drawBehind {
    val path = rr(radius.toPx())
    drawIntoCanvas { canvas ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = fill.toArgb()
            setShadowLayer(8.dp.toPx(), 0f, 2.dp.toPx(), Color.Black.copy(alpha = if (c.isDark) 0.35f else 0.06f).toArgb())
        }
        canvas.nativeCanvas.drawPath(path.native(), p)
    }
    if (brush != null) drawPath(path, brush) else drawPath(path, fill)
    drawPath(rr(radius.toPx(), 0.5.dp.toPx()), (if (c.isDark) c.violet2 else c.violet2.copy(alpha = 0.8f)), style = Stroke(1.dp.toPx()))
}

internal fun Modifier.minimalInset(c: ClayColors, radius: Dp, fill: Color): Modifier = this
    .clip(RoundedCornerShape(radius))
    .drawBehind {
        val path = rr(radius.toPx())
        drawPath(path, fill)
        drawPath(path, c.muted.copy(alpha = if (c.isDark) 0.45f else 0.30f), style = Stroke(1.2.dp.toPx()))
    }

/** Aurora's page: the background colour with three soft glows of the palette. */
fun DrawScope.auroraWash(c: ClayColors) {
    drawRect(c.background)
    val w = size.width; val h = size.height
    val a = if (c.isDark) 0.38f else 0.55f
    drawCircle(Brush.radialGradient(listOf(c.violet3.copy(alpha = a), Color.Transparent), Offset(w * 0.1f, h * 0.08f), w * 0.9f), w * 0.9f, Offset(w * 0.1f, h * 0.08f))
    drawCircle(Brush.radialGradient(listOf(c.peach3.copy(alpha = a * 0.8f), Color.Transparent), Offset(w * 1.0f, h * 0.45f), w * 0.8f), w * 0.8f, Offset(w * 1.0f, h * 0.45f))
    drawCircle(Brush.radialGradient(listOf(c.violet2.copy(alpha = a), Color.Transparent), Offset(w * 0.2f, h * 0.92f), w * 0.9f), w * 0.9f, Offset(w * 0.2f, h * 0.92f))
}

/** Backgrounds for the style previews in Appearance. */
object StylesPreview {
    fun DrawScope.aurora(c: ClayColors) = auroraWash(c)
    fun DrawScope.scene(c: ClayColors) = liquidScene(c, size)
}


/*
 * Bento Expressive (Material 3 Expressive): no shadows at all. Each card is a solid tonal tile a
 * step deeper than the page, with corners drawn larger than the card's own, so screens read as a
 * bento grid of bold blocks. Coloured cards (hero, peach) keep their own fill.
 */
internal fun Modifier.bentoSurface(c: ClayColors, radius: Dp, fill: Color, brush: Brush?): Modifier = this
    .clip(RoundedCornerShape(radius * 1.25f))
    .drawBehind {
        val path = rr(radius.toPx() * 1.25f)
        if (brush != null) drawPath(path, brush)
        else drawPath(path, if (fill == c.surface) lerp(c.surface, c.violet1, if (c.isDark) 0.75f else 0.55f) else fill)
    }

internal fun Modifier.bentoInset(c: ClayColors, radius: Dp, fill: Color): Modifier = this
    .clip(RoundedCornerShape(radius * 1.25f))
    .drawBehind { drawPath(rr(radius.toPx() * 1.25f), lerp(fill, c.violet2, if (c.isDark) 0.35f else 0.45f)) }

/**
 * Wallet: the clean payments-app look. White cards float on a cool grey page with one wide, very
 * soft shadow and no outline; at night cards are deep navy with a hairline edge and a faint top glow.
 */
internal fun Modifier.walletSurface(c: ClayColors, radius: Dp, fill: Color, brush: Brush?, elevation: Float): Modifier = drawBehind {
    val path = rr(radius.toPx())
    drawIntoCanvas { canvas ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = fill.toArgb()
            setShadowLayer(24.dp.toPx() * elevation, 0f, 10.dp.toPx() * elevation, (if (c.isDark) Color.Black.copy(alpha = 0.45f) else Color(0xFF1B2A6B).copy(alpha = 0.08f)).toArgb())
        }
        canvas.nativeCanvas.drawPath(path.native(), p)
    }
    if (brush != null) drawPath(path, brush) else drawPath(path, fill)
    if (c.isDark) {
        drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.Transparent), 0f, size.height * 0.4f))
        drawPath(rr(radius.toPx(), 0.5.dp.toPx()), Color.White.copy(alpha = 0.07f), style = Stroke(1.dp.toPx()))
    }
}
