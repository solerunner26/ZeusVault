package com.zeusvault.core

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.core.schema.Check
import com.zeusvault.core.schema.Documents
import com.zeusvault.core.schema.Education
import com.zeusvault.core.schema.Validators
import com.zeusvault.core.smart.Smart
import com.zeusvault.core.smart.SmartFiling
import com.zeusvault.core.smart.TextModel
import com.zeusvault.scan.ShareDoc
import com.zeusvault.ui.screens.Profiles
import com.zeusvault.ui.screens.SearchPicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The on-phone model, typo-tolerant search, certificate years, ID masking and profiles (1.4). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class SmartFeaturesTest {
    private val aadhaarText = "Government of India Unique Identification Authority of India Meera Shah DOB: 12/03/1990 Female 2345 6789 0124 Mera Aadhaar, Meri Pehchaan"
    private val panText = "INCOME TAX DEPARTMENT GOVT. OF INDIA Permanent Account Number Card ABCDE4141F Meera Shah Father's Name"

    @Test fun theModelKnowsCommonDocumentsFromItsHints() {
        val m = TextModel.load(null, Smart.documentHints)
        assertEquals("Aadhaar", m.predict(aadhaarText)?.first)
        assertEquals("PAN card", m.predict(panText)?.first)
        assertNull(m.predict("1234 5678"))
    }

    @Test fun aCorrectionIsLearnedAndTheWrongGuessFades() {
        val hints = Smart.documentHints
        val text = "Gujarat state board school leaving certificate conduct good leaving date"
        var m = TextModel.load(null, hints)
        m.learn("Other certificate", text, "r:1")
        assertEquals("Other certificate", m.predict(text)?.first)
        // The person changes the label: the model unlearns the first one and learns the fix harder.
        m.learn("Birth certificate", text, "r:1")
        assertEquals("Birth certificate", m.predict(text)?.first)
        // Saving and loading keeps what was learned, without doubling the built-in hints.
        val saved = TextModel.learnedOnly(m, hints)
        m = TextModel.load(saved, hints)
        assertEquals("Birth certificate", m.predict(text)?.first)
        assertEquals("Aadhaar", m.predict(aadhaarText)?.first)
    }

    @Test fun learningTheSameRecordTwiceChangesNothing() {
        val m = TextModel.load(null, emptyMap())
        m.learn("A", "alpha beta", "r:9"); val once = m.toJson()
        m.learn("A", "alpha beta", "r:9")
        assertEquals(once, m.toJson())
    }

    @Test fun numbersNeverEnterTheModel() {
        assertEquals(listOf("aadhaar"), Smart.tokens("Aadhaar 2345 6789 0124"))
    }

    @Test fun searchForgivesSmallTypos() {
        assertTrue(Smart.fuzzyMatch("adhar", "Aadhaar Meera Shah"))
        assertTrue(Smart.fuzzyMatch("pasport", "Passport K1234567"))
        assertTrue(Smart.fuzzyMatch("meer", "Aadhaar Meera Shah"))
        assertFalse(Smart.fuzzyMatch("insurance", "Aadhaar Meera Shah"))
    }

    @Test fun peopleAreFoundByNameInAScan() {
        val people = mapOf("rec:1" to "Ravi Shah", "rec:2" to "Meera", "rec:3" to "Aarav")
        assertEquals("rec:2", Smart.personIn(aadhaarText, people))
        assertNull(Smart.personIn("Nobody here", people))
    }

    @Test fun certificateYearsAndStages() {
        assertEquals(2014, Education.yearIn("Secondary School Certificate Examination March 2014, seat no 1234567", now = 2026))
        assertNull(Education.yearIn("Roll 1234", now = 2026))
        assertNull(Education.yearIn("Valid till 2031", now = 2026))
        assertEquals(2019, Education.yearOf(mapOf("issued" to "2019-04-02")))
        assertEquals(2020, Education.yearOf(mapOf("year" to "2020", "issued" to "2019-04-02")))
        val m = TextModel.load(null, Smart.educationHints)
        assertEquals("Secondary (class 9 and 10)", m.predict("Secondary School Certificate Examination CBSE Class X marks statement")?.first)
        assertEquals("Graduation", m.predict("Gujarat University Bachelor of Commerce degree convocation")?.first)
    }

    @Test fun aScanFillsTheDocumentNumberForItsKind() {
        assertEquals("234567890124", SmartFiling.numberFor("Aadhaar", aadhaarText))
        assertEquals("ABCDE4141F", SmartFiling.numberFor("PAN card", panText))
        assertEquals("Class x marksheet", SmartFiling.certificateTitle("CBSE\nClass X Marksheet\nRoll 22", null))
        assertTrue(Documents.hasTwoSides("Aadhaar"))
        assertTrue(Documents.hasTwoSides("Passport"))
        assertFalse(Documents.hasTwoSides("Birth certificate"))
    }

    @Test fun aadhaarIsMaskedExceptItsLastFourDigits() {
        fun w(t: String, l: Int) = t to Rect(l, 100, l + 40, 120)
        val lines = listOf(
            listOf(w("Meera", 0), w("Shah", 50)),
            listOf(w("2345", 0), w("6789", 50), w("0124", 100)),
            listOf(w("VID", 0), w("9100", 40), w("2345", 90), w("6789", 140), w("0124", 190)),
            listOf(w("Pin", 0), w("380009", 40)),
        )
        val boxes = ShareDoc.idBoxes(lines)
        // Aadhaar: first two groups; VID: first three groups; never the last group or other numbers.
        assertEquals(5, boxes.size)
        assertTrue(boxes.none { it.left == 100f && it.top == 100f && it.right == 140f })
        val single = ShareDoc.idBoxes(listOf(listOf("234567890124" to Rect(0, 0, 120, 20))))
        assertEquals(1, single.size); assertEquals(80f, single[0].right, 0.01f)
    }

    @Test fun profilesCycleLikeAccounts() {
        val members = listOf("rec:1", "rec:2", "rec:3")
        assertEquals("rec:1", Profiles.next(members, null))
        assertEquals("rec:3", Profiles.next(members, "rec:2"))
        assertNull(Profiles.next(members, "rec:3"))
    }

    @Test fun searchRemembersWhatWasOpened() {
        var j: String? = null
        j = SearchPicks.add(j, "lic policy", "r:5")
        j = SearchPicks.add(j, "lic", "r:5")
        j = SearchPicks.add(j, "lic", "r:7")
        val picks = SearchPicks.forQuery(j, "LIC")
        assertEquals(2, picks["r:5"]); assertEquals(1, picks["r:7"])
    }

    @Test fun aDayWithALeadingZeroIsAccepted() {
        assertNull(Validators.validate(Check.DAY_OF_MONTH, "05"))
        assertNull(Validators.validate(Check.DAY_OF_MONTH, "5"))
        assertNull(Validators.validate(Check.DAY_OF_MONTH, "5th"))
        assertTrue(Validators.validate(Check.DAY_OF_MONTH, "32") != null)
    }
}
