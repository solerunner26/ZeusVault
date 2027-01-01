package com.zeusvault.ui.theme

import androidx.core.graphics.withSave
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

/*
 * Liquid glass: each card redraws the part of the background scene that sits behind it, frosts it,
 * and bends it near the edges like a thick lens, with a hint of colour split. Rims catch light on
 * two corners. The bending uses Android's own shader effect (Android 13 and later); Android 12 gets
 * the frost without the bend, and older phones a plain see-through tint.
 */

/** A detailed scene (colour pools, ribbons, glossy orbs, fine rings) so the glass has something to bend. */
internal fun DrawScope.liquidScene(c: ClayColors, scene: Size) {
    val w = scene.width
    val h = scene.height
    val dark = c.isDark
    drawRect(
        Brush.linearGradient(
            if (dark) listOf(Color(0xFF0E0B22), c.violet1, Color(0xFF2A1630)) else listOf(c.violet1, Color(0xFFFFFFFF), c.peach1),
            Offset.Zero, Offset(w, h),
        ),
        size = scene,
    )
    val a = if (dark) 0.85f else 1f
    pool(c.violet3.copy(alpha = a), Offset(w * 0.05f, h * 0.10f), w * 0.95f)
    pool(c.peach3.copy(alpha = a), Offset(w * 1.0f, h * 0.32f), w * 0.90f)
    pool(c.violet5.copy(alpha = a * 0.8f), Offset(w * 0.10f, h * 0.62f), w * 0.95f)
    pool(c.peach5.copy(alpha = a * 0.7f), Offset(w * 0.95f, h * 0.90f), w * 0.90f)

    // Ribbons: wide glossy bands that sweep across the screen.
    ribbon(Offset(-0.1f * w, 0.20f * h), Offset(0.35f * w, 0.05f * h), Offset(0.6f * w, 0.45f * h), Offset(1.1f * w, 0.30f * h),
        w * 0.10f, listOf(c.violet5.copy(alpha = 0.85f), c.peach5.copy(alpha = 0.85f)))
    ribbon(Offset(-0.1f * w, 0.80f * h), Offset(0.3f * w, 0.95f * h), Offset(0.7f * w, 0.50f * h), Offset(1.1f * w, 0.66f * h),
        w * 0.07f, listOf(c.peach3.copy(alpha = 0.9f), c.violet3.copy(alpha = 0.9f)))

    // Fine rings: thin lines show the bend at the edges most clearly.
    val ring = Color.White.copy(alpha = if (dark) 0.16f else 0.55f)
    for (i in 1..6) drawCircle(ring, w * (0.14f + i * 0.11f), Offset(w * 0.5f, h * 0.52f), style = Stroke(1.2.dp.toPx()))

    orb(c.peach5, Offset(0.95f * w, 0.13f * h), 0.13f * w)
    orb(c.violet5, Offset(0.02f * w, 0.44f * h), 0.10f * w)
    orb(c.violet3, Offset(0.97f * w, 0.72f * h), 0.15f * w)
    orb(c.peach3, Offset(0.06f * w, 0.95f * h), 0.09f * w)
}

private fun DrawScope.pool(color: Color, center: Offset, radius: Float) =
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)

private fun DrawScope.ribbon(a: Offset, b: Offset, c: Offset, d: Offset, width: Float, colors: List<Color>) {
    val p = Path().apply { moveTo(a.x, a.y); cubicTo(b.x, b.y, c.x, c.y, d.x, d.y) }
    drawPath(p, Brush.linearGradient(colors, a, d), style = Stroke(width, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    drawPath(p, Color.White.copy(alpha = 0.35f), style = Stroke(width * 0.12f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
}

/** A glossy sphere: lit from the top left, with a crisp highlight. */
private fun DrawScope.orb(color: Color, center: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), color, color.copy(red = color.red * 0.6f, green = color.green * 0.6f, blue = color.blue * 0.7f)),
        Offset(center.x - r * 0.35f, center.y - r * 0.4f), r * 1.5f), r, center)
    drawCircle(Color.White.copy(alpha = 0.75f), r * 0.16f, Offset(center.x - r * 0.38f, center.y - r * 0.42f))
}

/** Lens shader: pulls the picture inward near the rounded edge, splitting red and blue a little. */
private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float band;
uniform float strength;
float sdf(float2 p) {
    float2 h = size * 0.5;
    float2 q = abs(p - h) - (h - radius);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}
half4 main(float2 p) {
    float d = sdf(p);
    float t = clamp(1.0 + d / band, 0.0, 1.0);
    t = t * t;
    float2 n = normalize(float2(sdf(p + float2(1, 0)) - sdf(p - float2(1, 0)), sdf(p + float2(0, 1)) - sdf(p - float2(0, 1))) + 1e-5);
    float2 o = -n * strength * t;
    half r = content.eval(p + o * 1.35).r;
    half4 g = content.eval(p + o);
    half b = content.eval(p + o * 0.65).b;
    return half4(r, g.g, b, 1.0);
}
"""

/** The frost and the lens together, or only what this Android version can do. */
internal fun liquidEffect(size: Size, radius: Float, blur: Float, band: Float, strength: Float): android.graphics.RenderEffect? {
    if (android.os.Build.VERSION.SDK_INT < 31 || size.width <= 0f || size.height <= 0f) return null
    val frost = android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
    if (android.os.Build.VERSION.SDK_INT < 33) return frost
    return runCatching {
        val s = android.graphics.RuntimeShader(LENS)
        s.setFloatUniform("size", size.width, size.height)
        s.setFloatUniform("radius", radius.coerceAtMost(minOf(size.width, size.height) / 2f))
        s.setFloatUniform("band", band)
        s.setFloatUniform("strength", strength)
        android.graphics.RenderEffect.createChainEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(s, "content"), frost)
    }.getOrDefault(frost)
}

private fun rounded(size: Size, r: Float) = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r))) }

/**
 * A liquid glass card. [scene] off: the card shows what is drawn behind it instead (the tab bar,
 * which bends the live screen through [liveBlurBehind]).
 */
internal fun Modifier.liquid(colors: ClayColors, radius: Dp, fill: Color, brush: Brush?, elevation: Float, scene: Boolean): Modifier = composed {
    val window = LocalWindowInfo.current.containerSize.toSize()
    // Keep position in a plain float array so scrolling never invalidates drawWithCache or recompiles the shader.
    val pos = remember { floatArrayOf(0f, 0f) }
    this
        .onGloballyPositioned { val p = it.positionInWindow(); pos[0] = p.x; pos[1] = p.y }
        .drawWithCache {
            val r = radius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
            val path = rounded(size, r)
            val layer = if (scene) obtainGraphicsLayer() else null
            layer?.renderEffect = liquidEffect(size, r, 3.5.dp.toPx(), 26.dp.toPx(), 30.dp.toPx())?.asComposeRenderEffect()
            onDrawBehind {
                // Soft shadow, clipped to the outside so it never clouds the glass.
                drawIntoCanvas { canvas ->
                    val n = canvas.nativeCanvas
                    n.withSave {
                        n.clipOutPath((path as androidx.compose.ui.graphics.AndroidPath).internalPath)
                        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = fill.copy(alpha = 0.01f).toArgb()
                            setShadowLayer(20.dp.toPx() * elevation, 0f, 8.dp.toPx() * elevation, colors.shadow.copy(alpha = colors.shadow.alpha * 0.7f).toArgb())
                        }
                        n.drawPath(path.internalPath, p)
                    }
                }
                if (layer != null) {
                    layer.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection, androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) { translate(-pos[0], -pos[1]) { liquidScene(colors, window) } }
                    clipPath(path) { drawLayer(layer) }
                }
                if (brush != null) drawPath(path, brush, alpha = 0.70f)
                else drawPath(path, fill.copy(alpha = if (colors.isDark) 0.34f else 0.40f))
                // Body light: brighter at the top, the way thick glass gathers light.
                drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (colors.isDark) 0.14f else 0.32f), Color.White.copy(alpha = 0f)), 0f, size.height * 0.6f))
            }
        }
        .drawWithContent {
            drawContent()
            liquidRim(colors, radius)
        }
}

/** Crisp specular rim lit on the top-left and bottom-right corners, with a soft inner glow. */
private fun DrawScope.liquidRim(colors: ClayColors, radius: Dp) {
    val r = radius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
    val hi = if (colors.isDark) 0.75f else 1f
    val lo = if (colors.isDark) 0.06f else 0.18f
    val rimBrush = Brush.linearGradient(
        0f to Color.White.copy(alpha = hi), 0.3f to Color.White.copy(alpha = lo),
        0.7f to Color.White.copy(alpha = lo), 1f to Color.White.copy(alpha = hi * 0.8f),
        start = Offset.Zero, end = Offset(size.width, size.height),
    )
    val glow = 5.dp.toPx()
    drawRoundRect(Color.White.copy(alpha = if (colors.isDark) 0.05f else 0.16f), Offset(glow / 2, glow / 2), Size(size.width - glow, size.height - glow), CornerRadius(r - glow / 2, r - glow / 2), style = Stroke(glow))
    val sw = 1.2.dp.toPx()
    drawRoundRect(rimBrush, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), CornerRadius(r, r), style = Stroke(sw))
}
