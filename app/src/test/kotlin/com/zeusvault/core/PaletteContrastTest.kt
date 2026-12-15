package com.zeusvault.core

import androidx.compose.ui.graphics.Color
import com.zeusvault.ui.theme.ClayColors
import com.zeusvault.ui.theme.Palettes
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Every colour theme keeps text readable in day and night (WCAG contrast). */
class PaletteContrastTest {
    private fun lum(c: Color): Double {
        fun ch(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun ratio(a: Color, b: Color): Double {
        val l1 = lum(a); val l2 = lum(b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun check(name: String, c: ClayColors): List<String> {
        val fails = mutableListOf<String>()
        fun need(label: String, fg: Color, bg: Color, min: Double) {
            val r = ratio(fg, bg)
            if (r < min) fails += "$name ${if (c.isDark) "night" else "day"}: $label %.2f < $min".format(r)
        }
        need("text on background", c.text, c.background, 7.0)
        need("text on cards", c.text, c.surface, 7.0)
        need("muted on cards", c.muted, c.surface, 4.5)
        need("muted on background", c.muted, c.background, 4.5)
        need("accent labels on cards", c.violet5, c.surface, if (c.isDark) 4.5 else 4.5)
        need("chip and badge text", c.violetInk, c.violet1, 4.5)
        need("warning ink on peach chips", c.peachInk, if (c.isDark) c.peach2 else c.peach1, 4.5)
        need("white on hero", c.onHero, if (c.isDark) c.violet2 else c.violet5, 4.5)
        return fails
    }

    @Test fun allThemesReadable() {
        val fails = Palettes.all.flatMap { check(it.name, it.light) + check(it.name, it.dark) }
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }
}
