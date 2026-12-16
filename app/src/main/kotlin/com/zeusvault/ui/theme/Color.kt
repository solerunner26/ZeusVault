package com.zeusvault.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Clay palette tokens from the plan's UI direction table: violet and peach in several intensities. */
@Immutable
data class ClayColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val violet1: Color,
    val violet2: Color,
    val violet3: Color,
    val violet5: Color,
    val violetInk: Color,
    val peach1: Color,
    val peach2: Color,
    val peach3: Color,
    val peach5: Color,
    val peachInk: Color,
    val onHero: Color,
    val shadow: Color,
    val shadowLight: Color,
    val highlight: Color,
    val innerShade: Color,
    val success: Color,
    /** Lite mode: cards are drawn flat (fill and hairline) instead of with soft clay shadows. */
    val flat: Boolean = false,
    /** Glass style: see-through frosted cards (see Glass.kt). */
    val glass: Boolean = false,
    /** Which card style draws the surfaces (clay, glass, neumorphism, aurora, minimal). */
    val style: SurfaceStyle = SurfaceStyle.CLAY,
)

val LightClay = ClayColors(
    isDark = false,
    background = Color(0xFFF3F0FF),
    surface = Color(0xFFFBFAFF),
    text = Color(0xFF2B2550),
    muted = Color(0xFF6A638F), // a touch darker than #7D76A6 so captions keep 4.5:1 on the surface
    faint = Color(0xFF8B85B0),
    violet1 = Color(0xFFE9E3FF),
    violet2 = Color(0xFFD3C8FF),
    violet3 = Color(0xFFA595F8),
    violet5 = Color(0xFF6F5CE8),
    violetInk = Color(0xFF4A3BB5),
    peach1 = Color(0xFFFFEFE6),
    peach2 = Color(0xFFFFD6C2),
    peach3 = Color(0xFFFFB08C),
    peach5 = Color(0xFFFF8656),
    peachInk = Color(0xFFB9481E),
    onHero = Color(0xFFFFFFFF),
    shadow = Color(0x336F5CE8),
    shadowLight = Color(0xF2FFFFFF),
    highlight = Color(0xD9FFFFFF),
    innerShade = Color(0x1A6F5CE8),
    success = Color(0xFF3E9C6B),
)

val DarkClay = ClayColors(
    isDark = true,
    background = Color(0xFF15122A),
    surface = Color(0xFF221E3F),
    text = Color(0xFFF2EFFF),
    muted = Color(0xFFA9A1D4),
    faint = Color(0xFF8A83B8),
    violet1 = Color(0xFF2F2960),
    violet2 = Color(0xFF41397F),
    violet3 = Color(0xFF7C6CF2),
    violet5 = Color(0xFFA797FF),
    violetInk = Color(0xFFFFFFFF),
    peach1 = Color(0xFF3A2433),
    peach2 = Color(0xFF5C3346),
    peach3 = Color(0xFFD07A57),
    peach5 = Color(0xFFFF9F7A),
    peachInk = Color(0xFFFF9F7A),
    onHero = Color(0xFFFFFFFF),
    shadow = Color(0x8C000000),
    shadowLight = Color(0x0F826EFF),
    highlight = Color(0x1AFFFFFF),
    innerShade = Color(0x4D000000),
    success = Color(0xFF6FD3A0),
)
