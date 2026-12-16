package com.zeusvault.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.schema.Fmt
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.DayField
import com.zeusvault.ui.theme.AppearanceSettings
import com.zeusvault.ui.theme.ZeusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Card expiry (MM/YY) and the day-of-month picker, as typed and tapped by a person. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class InputsTest {
    @get:Rule val rule = createComposeRule()

    private var value by mutableStateOf("")
    private fun shows(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))

    /** Regression: typing 0932 gave 09/23, because the cursor stayed before the added slash. */
    @Test fun expiryDigitsKeepTheirOrder() {
        rule.setContent { ZeusTheme(AppearanceSettings()) { ClayField("Valid till", value, { value = Fmt.expiryInput(value, it) }, testTag = "e") } }
        "0932".forEach { ch -> rule.onNodeWithTag("e").performTextInput(ch.toString()); rule.waitForIdle() }
        rule.onNodeWithTag("e").assert(shows("09/32"))
        assertEquals("09/32", value)
    }

    @Test fun aDayIsPickedByTappingIt() {
        rule.setContent { ZeusTheme(AppearanceSettings()) { DayField("Bill due day", value, { value = it }, testTag = "day") } }
        rule.onNodeWithTag("day").performClick()
        rule.onNodeWithTag("day_5").performClick()
        assertEquals("5", value)
    }
}
