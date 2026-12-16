package com.zeusvault.ui

import android.graphics.Bitmap
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.FieldCrypto
import com.zeusvault.core.crypto.KdfParams
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.crypto.SoftwareHardwareKeys
import com.zeusvault.core.data.FileStore
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.Session
import com.zeusvault.ui.components.ClaySnackHost
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Snacks
import com.zeusvault.ui.theme.AppearanceSettings
import com.zeusvault.ui.theme.ThemeMode
import com.zeusvault.ui.theme.ZeusTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Design review on the PC: renders every screen with the sample family from the designs, in light
 * and dark, into app/build/screenshots. Off by default; run with -Pscreenshots (see build.gradle).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun tour() {
        assumeTrue(System.getProperty("zv.screenshots") == "true")
        val ctx = rule.activity.applicationContext
        val app = AppContainer(ctx, SoftwareHardwareKeys(), KdfParams.TEST)
        val key = Crypto.randomBytes(32)
        val db = VaultDatabase.inMemory(ctx)
        val session = Session(Slot.MAIN, db, key, FieldCrypto.newKeyPair().publicKeyset, FileStore(File(ctx.filesDir, "att_test"), key), app.settings)
        runBlocking { SampleFamily.seed(session, app) }
        val out = File(System.getProperty("zv.shotDir") ?: "build/screenshots").apply { mkdirs() }
        var mode by mutableStateOf(ThemeMode.LIGHT)
        var palette by mutableStateOf("violet")
        var fontScale by mutableStateOf(1f)
        var lite by mutableStateOf(false)
        var style by mutableStateOf(com.zeusvault.ui.theme.SurfaceStyle.CLAY)
        val auth = FreshAuth(rule.activity, app)
        rule.setContent {
            val host = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val d = androidx.compose.ui.platform.LocalDensity.current
            ZeusTheme(AppearanceSettings(mode = mode, palette = palette, lite = lite, style = style)) {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fontScale), LocalApp provides app, LocalAuth provides auth, LocalSnacks provides remember { Snacks(host, scope) }, LocalSession provides session) {
                    androidx.compose.foundation.layout.Box {
                        MainNav()
                        ClaySnackHost(host)
                    }
                }
            }
        }
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            mode = m
            for ((route, name) in SampleFamily.routes) {
                app.pendingRoute.value = route
                rule.waitUntil(5_000) { app.pendingRoute.value == null }
                rule.mainClock.advanceTimeBy(2_000)
                rule.waitForIdle()
                val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
                File(out, "${name}_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (name == "03_expenses" || name == "38_mediclaim") for (k in 1..2) {
                    runCatching { rule.onNodeWithTag("screen_list").performScrollToIndex(k * 4) }
                    rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
                    val more = rule.onRoot().captureToImage().asAndroidBitmap()
                    File(out, "${name}${"bc"[k - 1]}_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { more.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
        // Expenses by account, and the Vault's arrange-and-hide list.
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            mode = m
            app.pendingRoute.value = "expenses"; rule.waitUntil(5_000) { app.pendingRoute.value == null }; rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
            runCatching { rule.onNodeWithText("Accounts").performClick() }
            rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
            File(out, "03d_expenses_accounts_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            app.pendingRoute.value = "vault"; rule.waitUntil(5_000) { app.pendingRoute.value == null }; rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
            runCatching { rule.onNodeWithContentDescription("Arrange and hide sections").performClick() }
            rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
            File(out, "02b_vault_hide_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            runCatching { rule.onNodeWithContentDescription("Done").performClick() }
            rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
        }
        // Every colour theme, on the screens that show the most colour.
        for (p in com.zeusvault.ui.theme.Palettes.all) {
            palette = p.id
            for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                mode = m
                for ((route, name) in listOf("home" to "01_home", "expenses" to "03_expenses", "settings/appearance" to "60_appearance")) {
                    app.pendingRoute.value = route
                    rule.waitUntil(5_000) { app.pendingRoute.value == null }
                    rule.mainClock.advanceTimeBy(2_000)
                    rule.waitForIdle()
                    val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
                    File(out, "theme_${p.id}_${name}_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
        // The import review list, from a sample Keep note.
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            palette = "violet"; mode = m; fontScale = 1f
            app.pendingRoute.value = "home"; rule.waitUntil(5_000) { app.pendingRoute.value == null }; rule.mainClock.advanceTimeBy(1_000)
            app.pendingImportText.value = listOf("HDFC Regalia credit card", "4111 1111 1111 1111", "Valid thru 11/31", "CVV 123", "Name: RAVI SHAH", "", "Netflix", "Email: ravi@gmail.com", "Password: Popcorn#2024", "PAN ABCDE1234F").joinToString(System.lineSeparator())
            app.pendingRoute.value = "import"
            rule.waitUntil(5_000) { app.pendingRoute.value == null }
            rule.mainClock.advanceTimeBy(3_000)
            rule.waitForIdle()
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(out, "29c_import_review_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // Lite mode: flat cards, no shadows.
        palette = "violet"; fontScale = 1f; lite = true
        for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            mode = m
            for ((route, name) in listOf("home" to "01_home", "expenses" to "03_expenses", "vault" to "02_vault", "edit/credit_card/0" to "26_add_card")) {
                app.pendingRoute.value = route
                rule.waitUntil(5_000) { app.pendingRoute.value == null }
                rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
                val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
                File(out, "lite_${name}_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        lite = false
        // Every card style (Appearance > Style) on the screens with the most surfaces.
        for (st in com.zeusvault.ui.theme.SurfaceStyle.entries) {
            style = st
            for (m in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                mode = m
                for ((route, name) in listOf("home" to "01_home", "vault" to "02_vault", "edit/credit_card/0" to "26_add_card", "settings/appearance" to "60_appearance")) {
                    app.pendingRoute.value = route
                    rule.waitUntil(5_000) { app.pendingRoute.value == null }
                    rule.mainClock.advanceTimeBy(1_500); rule.waitForIdle()
                    val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
                    File(out, "style_${st.name.lowercase()}_${name}_${if (m == ThemeMode.LIGHT) "L" else "D"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
        style = com.zeusvault.ui.theme.SurfaceStyle.CLAY
        // Large text (Accessibility > Font size at 150%): nothing may clip or overlap.
        palette = "violet"; mode = ThemeMode.LIGHT; fontScale = 1.5f
        for ((route, name) in listOf("home" to "01_home", "expenses" to "03_expenses", "edit/credit_card/0" to "26_add_card", "reminders" to "20_reminders", "me" to "05_me", "import" to "29b_import")) {
            app.pendingRoute.value = route
            rule.waitUntil(5_000) { app.pendingRoute.value == null }
            rule.mainClock.advanceTimeBy(2_000)
            rule.waitForIdle()
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(out, "font150_${name}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        db.close()
    }
}
