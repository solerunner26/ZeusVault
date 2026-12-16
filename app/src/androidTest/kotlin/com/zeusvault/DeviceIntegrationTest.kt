package com.zeusvault

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.autofill.AutofillManager
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zeusvault.autofill.AutofillAuthActivity
import com.zeusvault.core.crypto.AndroidHardwareKeys
import com.zeusvault.core.crypto.KdfParams
import com.zeusvault.core.crypto.Slot
import com.zeusvault.core.crypto.VaultKeys
import com.zeusvault.core.data.RecordDraft
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.UnlockResult
import com.zeusvault.scan.OcrFields
import com.zeusvault.sms.SmsIntake
import com.zeusvault.ui.screens.findCvv
import com.zeusvault.ui.screens.ocr
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * The parts that only a real phone can prove: hardware keystore and biometric binding, production
 * Argon2id timing, SQLCipher with the locked-time SMS inbox, on-device text recognition for the
 * scanner, and the autofill unlock screen. Everything stays inside Zeus Vault's own data.
 */
@RunWith(AndroidJUnit4::class)
class DeviceIntegrationTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<ZeusApp>()
    private val app: AppContainer get() = ctx.container

    @Before fun reset() = runBlocking { app.wipeEverything() }
    @After fun clean() = runBlocking { app.wipeEverything() }

    private fun ready() = runBlocking {
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300) }
        app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", null)
    }

    @Test fun hardwareKeystorePepperAndAmbientCache() {
        val hw = AndroidHardwareKeys(ctx)
        val a = hw.pepper("devtest", "x".toByteArray())
        val b = hw.pepper("devtest", "x".toByteArray())
        assertTrue(a.contentEquals(b))
        assertTrue(!a.contentEquals(hw.pepper("devtest", "y".toByteArray())))
        val sealed = hw.ambientSeal("dues".toByteArray())
        assertEquals("dues", String(hw.ambientOpen(sealed)!!))
        sealed[sealed.size - 1] = (sealed.last() + 1).toByte()
        assertEquals(null, hw.ambientOpen(sealed))
    }

    @Test fun fingerprintKeyRefusesToWorkWithoutAFreshFingerprint() {
        val hw = AndroidHardwareKeys(ctx)
        assumeTrue("needs an enrolled fingerprint", hw.hasStrongBiometric())
        val alias = "zv_devtest_bio"
        try {
            val cipher = hw.bioEncryptCipher(alias)
            var refused = false
            try { cipher.doFinal(ByteArray(32)) } catch (e: Exception) { refused = true }
            assertTrue("a biometric-bound key must not encrypt without authentication", refused)
        } finally {
            hw.deleteKey(alias)
        }
    }

    @Test fun productionArgon2UnlockIsFastEnoughOnThisPhone() {
        val dir = File(ctx.cacheDir, "kdf_devtest").apply { deleteRecursively() }
        val keys = VaultKeys(dir, AndroidHardwareKeys(ctx), KdfParams.PRODUCTION)
        keys.create("2580", app.phrases)
        val t0 = System.nanoTime()
        val u = keys.unlockWithPin("2580")
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertNotNull(u)
        assertEquals(null, keys.unlockWithPin("2581"))
        android.util.Log.i("DeviceIntegrationTest", "Argon2id 64 MB x3 unlock took $ms ms")
        assertTrue("unlock took $ms ms", ms < 5_000)
        dir.deleteRecursively()
    }

    @Test fun bankSmsWhileOpenAndWhileLocked() = runBlocking {
        ready()
        val today = LocalDate.now().let { "%02d-%02d-%d".format(it.dayOfMonth, it.monthValue, it.year) }
        val now = System.currentTimeMillis()
        SmsIntake.handle(app, "JD-RBLBNK", "INR 1,505.00 spent at BLINKIT on RBL Bank credit card (4295) on $today. AVL limit- INR 63,182.39", now, "SMS")
        assertEquals(1, app.session.value!!.db.expenses().allOnce().size)
        // OTPs never become anything.
        SmsIntake.handle(app, "AD-HDFCBK", "123456 is your OTP for txn of Rs 500. Do not share.", now, "SMS")
        assertEquals(1, app.session.value!!.db.expenses().allOnce().size)
        // Locked: sealed in the inbox with the vault's public key, applied on the next unlock.
        app.lock()
        SmsIntake.handle(app, "VM-HDFCBK", "Sent Rs.250.00 From HDFC Bank A/C *7730 To SWIGGY On ${LocalDate.now().let { "%02d/%02d/%02d".format(it.dayOfMonth, it.monthValue, it.year % 100) }} Ref 434512345678", now + 60_000, "SMS")
        assertEquals(1, app.inbox.pending(Slot.MAIN.id))
        assertEquals(UnlockResult.Ok, app.unlockWithPin("2580"))
        assertEquals(0, app.inbox.pending(Slot.MAIN.id))
        val all = app.session.value!!.db.expenses().allOnce()
        assertEquals(2, all.size)
        assertTrue(all.any { it.payee == "Swiggy" && it.category == "Food" })
    }

    private fun bitmapWith(lines: List<Pair<String, Float>>, w: Int = 1200, h: Int = 760): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 54f; isFakeBoldText = true }
        lines.forEachIndexed { i, (t, x) -> c.drawText(t, x, 140f + i * 120f, p) }
        return b
    }

    @Test fun scannerFindsAndCoversTheCvvOnTheCardBack() = runBlocking {
        val back = bitmapWith(listOf("CUSTOMER CARE 1800 419 0610" to 60f, "AUTHORISED SIGNATURE" to 60f, "742" to 900f))
        val boxes = findCvv(back)
        assertEquals(1, boxes.size)
        assertTrue("CVV box should sit on the right, found ${boxes[0]}", boxes[0].left > 0.6f)
        val covered = com.zeusvault.scan.ImageOps.cover(back, boxes)
        val text = ocr(covered)?.text ?: ""
        assertTrue("CVV must be gone after covering: $text", !text.contains("742"))
    }

    @Test fun scannerReadsALicenceOnThePhone() = runBlocking {
        val licence = bitmapWith(listOf("DRIVING LICENCE" to 60f, "DL No GJ01 20140000042" to 60f, "DOB 12-03-1988" to 60f, "Valid Till 14-08-2034" to 60f))
        val text = ocr(licence)?.text ?: ""
        val found = OcrFields.extract(text).associateBy { it.fieldKey }
        assertEquals("OCR read: $text", "GJ0120140000042", found["dl"]?.value)
        assertEquals("1988-03-12", found["dob"]?.value)
        assertEquals("2034-08-14", found["expiry"]?.value)
    }

    @Test fun autofillUnlocksAndFillsOnlyTheMatchingApp() {
        ready()
        runBlocking {
            app.session.value!!.records.save(RecordDraft(typeId = "login", fields = mapOf("name" to "Example Bank", "username" to "ravi01", "package" to "com.example.bank"), secrets = mapOf("password" to "t7#Kq2v!")))
        }
        fun launch(pkg: String) = ActivityScenario.launchActivityForResult<AutofillAuthActivity>(Intent(ctx, AutofillAuthActivity::class.java).apply {
            putExtra(AutofillAuthActivity.EXTRA_PACKAGE, pkg)
            putExtra(AutofillAuthActivity.EXTRA_USER_IDS, arrayOf(View(ctx).autofillId))
            putExtra(AutofillAuthActivity.EXTRA_PASS_IDS, arrayOf(View(ctx).autofillId))
        })
        fun pin() = "2580".forEach { d -> rule.onNode(hasContentDescription(d.toString()) and hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }

        val good = launch("com.example.bank")
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Unlock to fill", substring = true).fetchSemanticsNodes().isNotEmpty() }
        pin()
        rule.waitUntil(30_000) { good.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
        assertEquals(Activity.RESULT_OK, good.result.resultCode)
        assertNotNull(good.result.resultData?.getParcelableExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, android.service.autofill.FillResponse::class.java))

        // A look-alike app gets nothing.
        val fake = launch("com.example.bank.fake")
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Unlock to fill", substring = true).fetchSemanticsNodes().isNotEmpty() }
        pin()
        rule.waitUntil(30_000) { rule.onAllNodesWithText("No saved login", substring = true).fetchSemanticsNodes().isNotEmpty() }
        fake.close()
    }
}
