package com.zeusvault

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zeusvault.core.session.AppContainer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression for the crash on "New photo": with the camera permission not granted, Zeus Vault must
 * ask for it first and never start the camera app (Android throws SecurityException if it does).
 * The permission prompt and the camera app are intercepted, so no real camera opens.
 */
@RunWith(AndroidJUnit4::class)
class CameraPhotoTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app: AppContainer get() = ApplicationProvider.getApplicationContext<ZeusApp>().container
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val monitors = mutableListOf<Instrumentation.ActivityMonitor>()

    @Before fun ready(): Unit = runBlocking {
        app.wipeEverything()
        app.settings.update { it.copy(showcaseSeen = true, permissionsAsked = true, autoLockSeconds = 300, notifPromptShown = true, batteryPromptShown = true) }
        app.setUp(mapOf("first_name" to "Ravi", "last_name" to "Shah", "mobile1" to "9825012345"), "2580", null)
    }

    @After fun done() {
        monitors.forEach { inst.removeMonitor(it) }
        scenario?.close()
        runBlocking { app.wipeEverything() }
    }

    private fun monitor(action: String, result: Instrumentation.ActivityResult) =
        inst.addMonitor(IntentFilter(action), result, true).also { monitors += it }

    @Test fun askForCameraFirstAndNeverCrash() {
        val pkg = inst.targetContext.packageName
        // Revoking a granted permission kills the app, so start from "not granted" (a fresh install, or revoked from adb).
        org.junit.Assume.assumeTrue(inst.targetContext.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
        val photo = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val camera = monitor("android.media.action.IMAGE_CAPTURE", Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().putExtra("data", photo)))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("home").fetchSemanticsNodes().isNotEmpty() }
        app.pendingRoute.value = "me"
        rule.waitUntil(20_000) { rule.onAllNodesWithText("New photo").fetchSemanticsNodes().isNotEmpty() }

        // Not granted: the permission is asked for, the camera is not started, and a refusal is explained.
        rule.onNodeWithText("New photo").performSemanticsAction(SemanticsActions.OnClick)
        // Wait for Android's own permission prompt (slow to appear the first time after an install);
        // dismissing it is a refusal. Pressing Back before it's up would land on Zeus Vault instead.
        val deadline = System.currentTimeMillis() + 15_000
        while (inst.uiAutomation.rootInActiveWindow?.packageName?.contains("permissioncontroller") != true) {
            check(System.currentTimeMillis() < deadline) { "The camera permission prompt never appeared" }
            Thread.sleep(200)
        }
        Thread.sleep(500)
        inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Camera permission is off", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, camera.hits)

        // Granted: the camera opens and the photo is used.
        inst.uiAutomation.grantRuntimePermission(pkg, Manifest.permission.CAMERA)
        rule.onNodeWithText("New photo").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(10_000) { camera.hits == 1 }
    }
}
