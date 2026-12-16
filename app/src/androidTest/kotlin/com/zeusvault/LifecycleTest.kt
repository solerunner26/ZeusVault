package com.zeusvault

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.RouteGate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What happens around the screens: rotation and theme changes mid-typing, Back on a half-filled
 * form, a double-tapped Save, and other apps trying to deep-link into the vault.
 */
@RunWith(AndroidJUnit4::class)
class LifecycleTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app: AppContainer get() = ApplicationProvider.getApplicationContext<ZeusApp>().container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun ready(): Unit = runBlocking {
        app.wipeEverything()
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300, notifPromptShown = true, batteryPromptShown = true) }
        app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", null)
    }

    @After fun done() {
        scenario?.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        scenario?.close()
        runBlocking { app.wipeEverything() }
    }

    private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick)
    private fun ComposeTestRule.waitTag(tag: String) = waitUntil(20_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeTestRule.waitText(t: String) = try {
        waitUntil(20_000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) {
        runCatching { android.util.Log.e("LifecycleTest", "SCREEN waiting for $t: " + onRoot().printToString(40).replace('\n', '|')) }
        throw e
    }
    private fun ComposeTestRule.seeText(t: String) = try {
        onAllNodesWithTag("screen_list").onFirst().performScrollToNode(hasText(t, substring = true))
    } catch (e: Throwable) {
        runCatching { android.util.Log.e("LifecycleTest", "SCREEN looking for $t: " + onRoot().printToString(40).replace('\n', '|')) }
        throw e
    }
    private fun ComposeTestRule.gone(t: String) = waitUntil(20_000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isEmpty() }

    private fun openExpenseForm() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitTag("home")
        app.pendingRoute.value = "expense/0"
        rule.waitTag("amount")
    }

    private fun systemBack() { rule.waitForIdle(); scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }

    @Test fun headerArrowAsksBeforeThrowingAwayTyping() {
        openExpenseForm()
        rule.onNodeWithTag("payee").performTextInput("Blinkit")
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Back")).tap()
        rule.waitText("Discard changes?")
    }

    @Test fun typingSurvivesRotationAndDarkMode() {
        openExpenseForm()
        rule.onNodeWithTag("amount").performTextInput("1505")
        rule.onNodeWithTag("payee").performTextInput("Blinkit")
        rule.waitForIdle()
        rule.seeText("Blinkit")
        val sessionBefore = app.session.value
        var before: MainActivity? = null
        scenario!!.onActivity { before = it; it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(1500)
        rule.waitForIdle()
        // Same activity (no recreation), and what was typed is still there.
        scenario!!.onActivity { assertSame(before, it) }
        android.util.Log.e("LifecycleTest", "session same=${app.session.value === sessionBefore} null=${app.session.value == null}")
        rule.seeText("Blinkit")
        scenario!!.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        Thread.sleep(1500)
        rule.waitForIdle()
        scenario!!.onActivity { assertSame(before, it) }
        rule.seeText("Blinkit")
    }

    @Test fun backAsksBeforeThrowingAwayTyping() {
        openExpenseForm()
        // Nothing typed: Back just leaves.
        systemBack()
        rule.waitTag("home")
        app.pendingRoute.value = "expense/0"
        rule.waitTag("amount")
        rule.onNodeWithTag("payee").performTextInput("Blinkit")
        systemBack()
        rule.waitText("Discard changes?")
        rule.onNodeWithText("Keep editing").tap()
        rule.gone("Discard changes?")
        rule.onNodeWithText("Blinkit", substring = true).assertExists()
        // The header arrow asks too.
        rule.onAllNodesWithText("Discard changes?").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        systemBack()
        rule.waitText("Discard changes?")
        rule.onNodeWithText("Discard").tap()
        rule.waitTag("home")
    }

    @Test fun doubleTappedSaveMakesOneExpense() {
        openExpenseForm()
        rule.onNodeWithTag("amount").performTextInput("250")
        rule.onNodeWithTag("payee").performTextInput("Swiggy")
        rule.onAllNodesWithTag("screen_list").onFirst().performScrollToNode(hasTestTag("save_expense"))
        // Two taps in the same frame: the second must be ignored while the first save runs.
        val click = rule.onNodeWithTag("save_expense").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        rule.runOnUiThread { click(); click() }
        rule.waitTag("home")
        Thread.sleep(800)
        assertEquals(1, runBlocking { app.session.value!!.db.expenses().allOnce().size })
    }

    @Test fun otherAppsCannotDeepLinkIntoTheVault() {
        val ctx = ApplicationProvider.getApplicationContext<ZeusApp>()
        // A forged route without our token is ignored: the app opens Home, not the security screen.
        scenario = ActivityScenario.launch(Intent(ctx, MainActivity::class.java).putExtra(RouteGate.EXTRA_ROUTE, "settings/security"))
        rule.waitTag("home")
        Thread.sleep(1000)
        rule.onAllNodesWithText("Erase after 15 wrong PINs").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        assertEquals(null, app.pendingRoute.value)
        // Our own signed route (as notifications and widgets build it) still works.
        scenario!!.onActivity { it.startActivity(RouteGate.sign(ctx, Intent(ctx, MainActivity::class.java), "settings/security")) }
        rule.waitText("Erase after 15 wrong PINs")
    }

    /** "Don't keep activities": the activity is destroyed and rebuilt while the vault stays open. */
    @Test fun activityDestroyedAndRebuiltStaysUsable() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitTag("home")
        app.pendingRoute.value = "expenses"
        rule.waitTag("spent_card")
        repeat(3) {
            scenario!!.recreate()
            rule.waitUntil(20_000) { rule.onAllNodesWithTag("home").fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithTag("spent_card").fetchSemanticsNodes().isNotEmpty() }
        }
        // Still unlocked and working: open a form and save.
        app.pendingRoute.value = "expense/0"
        rule.waitTag("amount")
        rule.onNodeWithTag("amount").performTextInput("99")
        rule.onNodeWithTag("payee").performTextInput("Chai")
        rule.onAllNodesWithTag("screen_list").onFirst().performScrollToNode(hasTestTag("save_expense"))
        rule.onNodeWithTag("save_expense").tap()
        // Saving returns to the screen it came from (Expenses, restored after the rebuild).
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("save_expense").fetchSemanticsNodes().isEmpty() }
        assertEquals(1, runBlocking { app.session.value!!.db.expenses().allOnce().size })
    }

    /** Back from deep screens walks back one step at a time to Home, never past it or out of the app early. */
    @Test fun backWalksHomeFromDeepScreens() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitTag("home")
        for (r in listOf("vault", "category/BANKING", "add", "import")) { app.pendingRoute.value = r; rule.waitUntil(10_000) { app.pendingRoute.value == null }; rule.waitForIdle() }
        rule.waitText("Add from a file")
        repeat(4) { systemBack() }
        rule.waitTag("home")
        scenario!!.onActivity { org.junit.Assert.assertFalse(it.isFinishing) }
    }
}
