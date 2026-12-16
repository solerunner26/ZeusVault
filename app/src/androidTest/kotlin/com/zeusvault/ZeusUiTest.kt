package com.zeusvault

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.session.AppContainer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end UI tests on an emulator: the real app, real SQLCipher database and real Keystore.
 * Fingerprints are not enrolled on the test emulator, so every unlock goes through the PIN.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ZeusUiTest {
    @get:Rule(order = 1) val rule = createEmptyComposeRule()

    /** On failure, log what was on screen (screenshots are blocked by FLAG_SECURE, on purpose). */
    @get:Rule(order = 0) val dump = object : org.junit.rules.TestWatcher() {
        override fun failed(e: Throwable?, description: org.junit.runner.Description?) {
            runCatching { android.util.Log.e("ZeusUiTest", "SCREEN for ${description?.methodName}: " + rule.onRoot(useUnmergedTree = false).printToString(maxDepth = 30)) }
        }
    }

    private val app: AppContainer get() = (ApplicationProvider.getApplicationContext<ZeusApp>()).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun reset() = runBlocking {
        app.wipeEverything()
    }

    @After fun close() {
        scenario?.close()
        runBlocking { app.wipeEverything() }
    }

    private fun launch(intent: Intent? = null) {
        scenario = if (intent != null) ActivityScenario.launch(intent) else ActivityScenario.launch(MainActivity::class.java)
    }

    /** A ready vault without going through onboarding screens (the onboarding test covers those). */
    private fun readyVault() = runBlocking {
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300) }
        app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", null)
    }

    /** Click through the semantics action, so floating bars over a scrolled item don't steal the tap. */
    private fun SemanticsNodeInteraction.tap(): SemanticsNodeInteraction = performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    private fun ComposeTestRule.logScreen(what: String) {
        runCatching { android.util.Log.e("ZeusUiTest", "SCREEN waiting for $what: " + onRoot(useUnmergedTree = false).printToString(maxDepth = 40).replace('\n', '|')) }
    }

    private fun ComposeTestRule.waitTag(tag: String, ms: Long = 20_000) = try {
        waitUntil(ms) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) { logScreen("tag $tag"); throw e }

    private fun ComposeTestRule.waitText(text: String, ms: Long = 20_000) = try {
        waitUntil(ms) { onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) { logScreen("text $text"); throw e }

    private fun ComposeTestRule.scrollTo(tag: String): SemanticsNodeInteraction {
        onAllNodesWithTag("screen_list").onFirst().performScrollToNode(hasTestTag(tag))
        return onNodeWithTag(tag)
    }

    private fun ComposeTestRule.scrollToText(text: String): SemanticsNodeInteraction {
        onAllNodesWithTag("screen_list").onFirst().performScrollToNode(hasText(text, substring = true))
        return onAllNodesWithText(text, substring = true).onFirst()
    }

    private fun ComposeTestRule.typePin(pin: String) = pin.forEach { d -> onNode(hasContentDescription(d.toString()) and androidx.compose.ui.test.hasClickAction()).tap() }

    private fun ComposeTestRule.goHome() {
        waitTag("home", 30_000)
    }

    @Test fun showcaseOnboardingRecoveryKitAndLock() {
        launch()
        // First launch: the three-page intro. Swipe to page 2, Next to page 3, Get started.
        rule.waitTag("showcase")
        rule.onNodeWithText("Your family's money, papers and passwords").assertExists()
        rule.onNodeWithTag("showcase").performTouchInput { swipeLeft() }
        rule.waitText("Everything, in one vault", 8_000)
        rule.onNodeWithTag("intro_next").tap()
        rule.waitText("Money that keeps track of itself", 8_000)
        rule.onNodeWithText("Get started").tap()

        rule.waitTag("get_started")
        rule.onNodeWithTag("get_started").tap()
        rule.onNodeWithTag("continue").performScrollTo().tap()
        rule.onNodeWithText("First name is needed").assertExists()
        rule.onNodeWithTag("first_name").performTextInput("Ravi")
        rule.onNodeWithTag("last_name").performTextInput("Shah")
        rule.onNodeWithTag("mobile").performTextInput("9825012345")
        rule.onNodeWithTag("continue").performScrollTo().tap()

        rule.waitText("Set a 4-digit PIN")
        // On a phone with a fingerprint enrolled the toggle defaults on; the system prompt can't be answered by a test.
        if (app.hw.hasStrongBiometric()) rule.onNodeWithText("Unlock with fingerprint").performScrollTo().tap()
        rule.typePin("1234")
        rule.waitText("Avoid sequences like 1234")
        rule.typePin("2580")
        rule.waitText("Confirm your PIN")
        rule.typePin("2581")
        rule.waitText("PINs don't match")
        rule.typePin("2580")

        rule.waitTag("word_24", 60_000)
        val words = (1..24).map { i ->
            rule.onNodeWithTag("word_$i").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("").substringAfter(". ")
        }
        assertEquals(24, words.size)
        assertTrue(words.all { it.isNotBlank() })
        rule.onNodeWithTag("wrote_down").performScrollTo().tap()
        (1..24).forEach { i ->
            if (rule.onAllNodesWithTag("check_$i").fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithTag("check_$i").performScrollTo().performTextInput(words[i - 1])
        }
        rule.onNodeWithTag("confirm_words").performScrollTo().tap()
        // Right after setup: the permissions screen, once. A test can't answer Android's dialogs, so skip it.
        rule.waitTag("permissions", 30_000)
        rule.onNodeWithText("Read bank SMS").assertExists()
        rule.onNodeWithText("Notifications").assertExists()
        rule.onNodeWithText("Not now").performScrollTo().tap()
        rule.goHome()
        assertTrue(runBlocking { app.settings.current().permissionsAsked })
        rule.onNodeWithText("Good", substring = true).assertExists()
        assertTrue(app.keys.isSetUp())

        // Lock from Me, then a wrong PIN, then the right one.
        rule.onNodeWithText("Me").tap()
        rule.scrollTo("lock_now").tap()
        rule.waitTag("lock")
        rule.onNodeWithText("Welcome back, Ravi").assertExists()
        rule.typePin("1111")
        rule.waitText("Wrong PIN", 30_000)
        rule.typePin("2580")
        rule.goHome()
    }

    @Test fun addBankAccountWithValidationAndMaskedDetail() {
        readyVault()
        launch()
        rule.goHome()
        rule.onNodeWithText("Vault").tap()
        rule.waitTag("tile_BANKING")
        rule.onNodeWithTag("tile_BANKING").tap()
        rule.waitText("Banking")
        rule.onNodeWithContentDescription("Add to Banking").tap()
        rule.waitText("Bank account")
        rule.onAllNodesWithText("Bank account").onFirst().tap()
        rule.waitTag("field_bank")
        rule.onNodeWithTag("field_bank").performTextInput("State Bank of India")
        rule.onNodeWithTag("field_holders").performTextInput("Ravi and Meera")
        rule.onNodeWithTag("field_account_no").performTextInput("33004821")
        rule.scrollTo("field_ifsc").performTextInput("SBIN000123")
        rule.waitText("IFSC has 11 characters, like SBIN0001234")
        rule.scrollTo("save").tap()
        rule.waitText("Check IFSC")
        rule.scrollTo("field_ifsc").performTextInput("4")
        rule.scrollTo("save").tap()
        rule.waitText("•••• 4821")
        rule.onNodeWithText("BANK 01").assertExists()
        // Private value reveals on tap without leaving the screen.
        rule.onNodeWithContentDescription("Show Account number").tap()
        rule.waitText("33004821")
    }

    @Test fun manualExpenseAndBudget() {
        readyVault()
        launch()
        rule.goHome()
        rule.onNodeWithText("Expenses").tap()
        rule.waitTag("spent_card")
        rule.onNodeWithContentDescription("Add an expense").tap()
        rule.waitTag("amount")
        rule.onNodeWithTag("amount").performTextInput("1505")
        rule.onNodeWithTag("payee").performTextInput("Blinkit")
        rule.onAllNodesWithText("Groceries").onFirst().tap()
        rule.scrollTo("save_expense").tap()
        rule.waitTag("spent_card")
        rule.waitText("₹1,505")
        rule.scrollToText("Blinkit")
        rule.scrollTo("cash_wallet")
        rule.onNodeWithText("-₹1,505", substring = true).assertExists()
        rule.onNodeWithText("Budgets").tap()
        rule.waitText("Set a budget")
        rule.scrollToText("Groceries").tap()
        rule.scrollTo("budget_limit").performTextInput("1000")
        rule.scrollTo("save_budget").tap()
        rule.scrollTo("budget_Groceries")
        rule.waitText("Groceries is at 151% of its budget")
    }

    @Test fun passwordGeneratorAndSecretFieldNeedsFreshAuth() {
        readyVault()
        val id = runBlocking {
            app.session.value!!.records.save(RecordDraft(typeId = "login", fields = mapOf("name" to "HDFC NetBanking", "username" to "50381172", "group" to "Banking"), secrets = mapOf("password" to "t7#Kq2v!Lm9x")))
        }
        launch()
        rule.goHome()
        rule.onNodeWithText("Vault").tap()
        rule.waitTag("tile_PASSWORDS")
        rule.onAllNodesWithTag("screen_list").onFirst().performScrollToNode(hasTestTag("tile_PASSWORDS"))
        rule.onNodeWithTag("tile_PASSWORDS").tap()
        rule.waitText("HDFC NetBanking")
        rule.onNodeWithText("Generate").tap()
        rule.waitTag("generated")
        val pw = rule.onNodeWithTag("generated").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        assertEquals(20, pw.length)
        rule.onNodeWithContentDescription("Back").tap()
        rule.waitText("HDFC NetBanking")
        rule.onNodeWithText("HDFC NetBanking").tap()
        rule.waitText("••••••••")
        rule.onNodeWithContentDescription("Reveal Password").tap()
        // No fingerprint on the emulator: the PIN sheet appears.
        rule.waitText("Enter your PIN")
        rule.typePin("2580")
        rule.waitText("t7#Kq2v!Lm9x")
        assertNotNull(id)
    }

    @Test fun searchNeverShowsSecrets() {
        readyVault()
        runBlocking {
            val s = app.session.value!!
            s.records.save(RecordDraft(typeId = "online_account", fields = mapOf("service" to "Google", "username" to "ravi.shah@gmail.com"), secrets = mapOf("password" to "zebracorn42")))
        }
        launch()
        rule.goHome()
        rule.onNodeWithText("Search").tap()
        rule.waitTag("search_box")
        rule.onNodeWithTag("search_box").performTextInput("ravi.shah")
        rule.waitText("Google")
        rule.onNodeWithTag("search_box").performTextInput("zebracorn")
        rule.waitText("Nothing found")
    }

    @Test fun planningNomineeCheckSubscriptionsAndMoneyLent() {
        readyVault()
        runBlocking {
            val s = app.session.value!!
            s.records.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "HDFC", "holders" to "Ravi", "account_no" to "7730")))
            s.records.save(RecordDraft(typeId = "subscription", fields = mapOf("service" to "Netflix", "amount" to "649", "cycle" to "Monthly", "next_renewal" to "2030-01-01", "status" to "Active")))
            s.records.save(RecordDraft(typeId = "money_lent", fields = mapOf("direction" to "I lent", "person" to "Kiran", "amount" to "20000", "date" to "2026-11-01")))
        }
        launch()
        rule.goHome()
        rule.scrollToText("Nominees").tap()
        rule.waitTag("nominee_check")
        rule.waitText("No nominee")
        rule.onNodeWithContentDescription("Back").tap()
        rule.goHome()
        rule.scrollToText("Subscriptions").tap()
        rule.waitTag("subs_total")
        rule.waitText("₹649")
        rule.onNodeWithContentDescription("Back").tap()
        rule.goHome()
        rule.scrollToText("Lent").tap()
        rule.waitTag("owed_to_you")
        rule.waitText("₹20,000")
        rule.onNodeWithContentDescription("Back").tap()
        rule.goHome()
        rule.onNodeWithTag("net_worth").tap()
        rule.waitTag("trend")
        rule.waitText("Net worth trend")
    }

    @Test fun shareToWishlistAndShoppingList() {
        readyVault()
        launch(Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java).apply {
            action = Intent.ACTION_SEND; type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Check out this Philips Air Fryer HD9200\nhttps://www.flipkart.com/philips-air-fryer/p/itm123")
        })
        rule.waitTag("wish_name", 30_000)
        rule.waitText("Philips Air Fryer HD9200")
        rule.scrollTo("save_wish").tap()
        rule.waitText("Planned spend")
        rule.onNodeWithText("Philips Air Fryer HD9200").assertExists()
        rule.onNodeWithText("Shopping list", substring = true).tap()
        rule.waitTag("shop_new")
        rule.onNodeWithTag("shop_new").performTextInput("Milk")
        rule.onNodeWithContentDescription("Add").tap()
        rule.waitText("Milk")
    }

    @Test fun colourThemeCanBeChanged() {
        readyVault()
        launch()
        rule.goHome()
        rule.onNodeWithText("Me").tap()
        rule.scrollToText("Appearance and haptics").tap()
        rule.waitTag("palettes")
        rule.scrollTo("palette_ocean").tap()
        rule.waitUntil(10_000) { runBlocking { app.settings.current().appearance.palette } == "ocean" }
        rule.scrollTo("palette_violet").tap()
        rule.waitUntil(10_000) { runBlocking { app.settings.current().appearance.palette } == "violet" }
    }

    @Test fun vaultSectionsReorder() {
        readyVault()
        launch()
        rule.goHome()
        rule.onNodeWithText("Vault").tap()
        rule.waitTag("tile_INSURANCE")
        rule.onNodeWithContentDescription("Reorder sections").tap()
        rule.waitTag("reorder_list")
        rule.onNodeWithContentDescription("Move Passwords up").tap()
        rule.waitUntil(10_000) { runBlocking { app.session.value!!.prefs.get("vault_order") }?.split(',')?.indexOf("PASSWORDS") == 8 }
        rule.onNodeWithContentDescription("Done reordering").tap()
        rule.waitTag("tile_PASSWORDS")
    }

    @Test fun customSecretFieldOnALogin() {
        readyVault()
        launch()
        rule.goHome()
        app.pendingRoute.value = "edit/login/0"
        rule.waitTag("field_name")
        rule.onNodeWithTag("field_name").performTextInput("HDFC NetBanking")
        rule.scrollTo("custom_fields")
        rule.onAllNodesWithText("New field name").onFirst().assertExists()
        rule.onNode(hasContentDescription("New field name")).performTextInput("Security answer")
        rule.onNode(hasContentDescription("Value")).performTextInput("Navrangpura")
        rule.onNodeWithText("Add field").tap()
        rule.waitText("Security answer (secret)")
        rule.scrollTo("save").tap()
        rule.waitText("Custom fields", 20_000)
        rule.scrollToText("Security answer")
        rule.onNodeWithContentDescription("Reveal Security answer").tap()
        rule.waitText("Enter your PIN")
        rule.typePin("2580")
        rule.waitText("Navrangpura")
    }

    @Test fun markPaidFromHomeAndUndoFromPaidRecently() {
        readyVault()
        runBlocking {
            app.session.value!!.records.save(RecordDraft(typeId = "life_insurance", fields = mapOf("holder" to "You", "company" to "LIC", "plan" to "LIC Jeevan Anand", "policy_no" to "1",
                "premium" to "24580", "frequency" to "Yearly", "next_due" to java.time.LocalDate.now().plusDays(3).toString())))
        }
        launch()
        rule.goHome()
        rule.scrollTo("coming_up")
        rule.onAllNodesWithText("Mark paid").onFirst().tap()
        rule.waitText("marked paid")
        app.pendingRoute.value = "reminders"
        rule.waitTag("paid_recently")
        rule.onAllNodesWithText("Undo").onFirst().tap()
        rule.waitText("is due again")
        rule.waitTag("due_This week")
    }

    @Test fun searchFilters() {
        readyVault()
        runBlocking {
            val s = app.session.value!!
            s.records.save(RecordDraft(typeId = "credit_card", fields = mapOf("holder" to "You", "bank" to "HDFC Bank", "last4" to "1184", "due_day" to "28")))
            s.records.save(RecordDraft(typeId = "bank_account", fields = mapOf("bank" to "HDFC Bank", "holders" to "You", "account_no" to "7730")))
        }
        launch()
        rule.goHome()
        rule.onNodeWithText("Search").tap()
        rule.waitTag("search_box")
        rule.onNodeWithText("Search everything").assertExists()
        rule.onNodeWithTag("search_box").performTextInput("hdfc")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("HDFC Bank", substring = true).fetchSemanticsNodes().size == 2 }
        // Only the card has a due date (its bill), so the account drops out.
        rule.onNodeWithText("Has a due date").tap()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("HDFC Bank", substring = true).fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("Needs review").tap()
        rule.waitText("Nothing matches these filters")
    }

    @Test fun laterLaunchShowsShortSplashThenLock() {
        readyVault()
        app.lock()
        launch()
        rule.waitTag("lock", 15_000)
        rule.typePin("2580")
        rule.goHome()
        rule.onNodeWithContentDescription("Switch theme").tap()
    }
}
