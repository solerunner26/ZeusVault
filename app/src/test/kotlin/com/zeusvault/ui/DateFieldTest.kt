package com.zeusvault.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.ui.components.DateField
import com.zeusvault.ui.theme.AppearanceSettings
import com.zeusvault.ui.theme.ZeusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The shared date field: digits in, DD-MM-YYYY shown with dashes added for you, ISO stored. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class DateFieldTest {
    @get:Rule val rule = createComposeRule()

    private var stored by mutableStateOf("")

    private fun shows(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))

    private fun show(initial: String = "") {
        stored = initial
        rule.setContent { ZeusTheme(AppearanceSettings()) { DateField("Date of birth", stored, { stored = it }, testTag = "d") } }
    }

    @Test fun typingDigitsShowsDashesAndStoresIso() {
        show()
        rule.onNodeWithTag("d").performTextInput("07091985")
        rule.onNodeWithTag("d").assert(shows("07-09-1985"))
        assertEquals("1985-09-07", stored)
    }

    @Test fun typedSeparatorsAreIgnored() {
        show()
        rule.onNodeWithTag("d").performTextInput("7/9/1985")
        rule.onNodeWithTag("d").assert(shows("07-09-1985"))
        assertEquals("1985-09-07", stored)
    }

    @Test fun anUnfinishedDateIsNeverStoredAsADate() {
        show()
        rule.onNodeWithTag("d").performTextInput("070919")
        rule.onNodeWithTag("d").assert(shows("07-09-19"))
        assertEquals("07-09-19", stored)
        assertEquals(null, com.zeusvault.core.schema.Fmt.date(stored))
    }

    @Test fun aStoredDateIsShownDayFirst() {
        show("2026-12-20")
        rule.onNodeWithTag("d").assert(shows("20-12-2026"))
    }

    @Test fun aWrongMonthIsExplainedRightAway() {
        show()
        rule.onNodeWithTag("d").performTextInput("0713")
        assertTrue(rule.onAllNodesWithText("Month must be 01 to 12").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun clearingTheFieldStoresNothing() {
        show("2026-12-20")
        rule.onNodeWithTag("d").performTextClearance()
        assertEquals("", stored)
    }
}
