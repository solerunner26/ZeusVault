package com.zeusvault

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.session.AppContainer
import com.zeusvault.ui.SampleFamily
import com.zeusvault.ui.theme.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens every screen on the phone with the sample family, in day, night and other colour themes,
 * and checks each one renders its content without crashing. No screenshots are taken.
 */
@RunWith(AndroidJUnit4::class)
class ScreenWalkTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app: AppContainer get() = ApplicationProvider.getApplicationContext<ZeusApp>().container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun setUp() = runBlocking {
        app.wipeEverything()
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300, batteryPromptShown = true) }
        app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", null)
        SampleFamily.seed(app.session.value!!, app)
        app.refreshAll()
    }

    @After fun tearDown() {
        scenario?.close()
        runBlocking { app.wipeEverything() }
    }

    @Test fun everyScreenRendersInEveryLook() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("home").fetchSemanticsNodes().isNotEmpty() }
        val looks = listOf(ThemeMode.LIGHT to "violet", ThemeMode.DARK to "violet", ThemeMode.LIGHT to "ocean", ThemeMode.DARK to "midnight")
        val failures = mutableListOf<String>()
        for ((mode, palette) in looks) {
            runBlocking { app.settings.update { it.copy(appearance = it.appearance.copy(mode = mode, palette = palette)) } }
            for ((route, name) in SampleFamily.routes) {
                app.pendingRoute.value = route
                rule.waitUntil(10_000) { app.pendingRoute.value == null }
                val ok = runCatching {
                    rule.waitUntil(10_000) { listOf("screen_list", "permissions").any { t -> rule.onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty() } }
                }.isSuccess
                if (!ok) failures += "$name ($mode, $palette)"
            }
        }
        assertTrue("Screens that didn't render: $failures", failures.isEmpty())
        assertTrue(app.session.value != null)
    }
}
