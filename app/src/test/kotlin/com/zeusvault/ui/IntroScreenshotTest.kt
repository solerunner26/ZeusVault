package com.zeusvault.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.ui.screens.SplashShowcase
import com.zeusvault.ui.theme.AppearanceSettings
import com.zeusvault.ui.theme.ThemeMode
import com.zeusvault.ui.theme.ZeusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The first-run intro: three pages, Next moves on, Get started finishes. Renders pages with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi", application = android.app.Application::class)
class IntroScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun threePagesThenGetStarted() {
        val shots = System.getProperty("zv.screenshots") == "true"
        val out = File(System.getProperty("zv.shotDir") ?: "build/screenshots").apply { mkdirs() }
        var done = false
        var key by mutableStateOf(0)
        var mode by mutableStateOf(ThemeMode.LIGHT)
        var lite by mutableStateOf(false)
        rule.setContent { androidx.compose.runtime.key(key) { ZeusTheme(AppearanceSettings(mode = mode, lite = lite)) { SplashShowcase(firstRun = true) { done = true } } } }
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) for (l in listOf(false, true)) {
            mode = m; lite = l; done = false; key++
            for (page in 0 until 3) {
                rule.mainClock.advanceTimeBy(1_600); rule.waitForIdle()
                if (shots) {
                    val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
                    File(out, "intro_${page + 1}_${if (mode == ThemeMode.LIGHT) "L" else "D"}${if (lite) "_lite" else ""}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                rule.onNodeWithTag("intro_next").performClick()
            }
            rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
            assertTrue("Get started on the last page finishes the intro", done)
        }
    }
}
