package com.zeusvault

import androidx.core.net.toUri
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.domain.Wishlist
import com.zeusvault.core.session.Settings
import com.zeusvault.ui.FreshAuth
import com.zeusvault.ui.FreshAuthSheet
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalAuth
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.MainNav
import com.zeusvault.ui.components.ClaySnackHost
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Snacks
import com.zeusvault.ui.screens.ForgotPin
import com.zeusvault.ui.screens.LockScreen
import com.zeusvault.ui.screens.Onboarding
import com.zeusvault.ui.screens.SplashShowcase
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.ZeusTheme

class MainActivity : FragmentActivity() {
    companion object {
        const val EXTRA_ROUTE = com.zeusvault.core.session.RouteGate.EXTRA_ROUTE
    }

    private val app get() = (application as ZeusApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no screen recording, blank thumbnail in recent apps.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        handleIntent(intent)
        val auth = FreshAuth(this, app)
        setContent {
            val settings by app.settings.flow.collectAsStateWithLifecycle(Settings())
            ZeusTheme(settings.appearance) {
                CompositionLocalProvider(LocalApp provides app, LocalAuth provides auth) {
                    com.zeusvault.ui.PrivateKeyboard {
                        Root(settings)
                        FreshAuthSheet(auth, app)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        app.autoLock.touch()
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        com.zeusvault.core.session.RouteGate.accept(this, intent)?.let { app.pendingRoute.value = it }
        // A screenshot, PDF or Word file shared in: read and filed after unlock.
        if (intent.action == Intent.ACTION_SEND && intent.type != null && intent.type != "text/plain") {
            val uri = runCatching { androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java) }.getOrNull() ?: return
            // Only accept content:// URIs from other apps; reject file:// or unexpected schemes.
            if (uri.scheme?.lowercase() != "content") return
            app.pendingImport.value = uri
            app.pendingRoute.value = "import"
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            // Sharing unlocks the app first, as any entry into the vault does.
            val raw = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val text = raw.take(64_000)
            // A note with a card, account, login or ID (shared from Google Keep, say) is filed; a product link goes to the wishlist.
            if (com.zeusvault.core.importer.DocumentReader.read(text).found.isNotEmpty()) {
                app.pendingImportText.value = text
                app.pendingRoute.value = "import"
                return
            }
            val (name, rawLink) = Wishlist.parseShared(text)
            val safeLink = rawLink?.takeIf {
                val scheme = runCatching { it.toUri().scheme?.lowercase() }.getOrNull()
                scheme == "http" || scheme == "https"
            }
            app.pendingRoute.value = "wish_new?name=${com.zeusvault.ui.NavArgs.arg((name ?: "").take(200))}&link=${com.zeusvault.ui.NavArgs.arg(safeLink ?: "")}"
        }
    }

    @Composable
    private fun Root(settings: Settings) {
        val session by app.session.collectAsStateWithLifecycle()
        var splashDone by remember { mutableStateOf(false) }
        var forgot by remember { mutableStateOf(false) }
        var setUp by remember { mutableStateOf(app.isSetUp) }
        val host = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val snacks = remember { Snacks(host, scope) }
        val firstRun = remember { !app.isSetUp && !settings.showcaseSeen }

        Box(Modifier.fillMaxSize().background(Clay.colors.background)) {
            CompositionLocalProvider(LocalSnacks provides snacks) {
                val s = session
                when {
                    !splashDone -> SplashShowcase(firstRun) { splashDone = true }
                    !setUp -> Onboarding(app) { setUp = true }
                    s == null && forgot -> ForgotPin(app, onBack = { forgot = false }, onDone = { forgot = false })
                    s == null -> LockScreen(app, onUnlocked = {}, onForgot = { forgot = true })
                    // Once, after setup or after updating: the permissions the app needs to work on its own.
                    !settings.permissionsAsked && s.slot == com.zeusvault.core.crypto.Slot.MAIN -> com.zeusvault.ui.screens.PermissionsScreen(app) {}
                    else -> CompositionLocalProvider(LocalSession provides s) { MainNav() }
                }
            }
            ClaySnackHost(host, Modifier.align(Alignment.BottomCenter))
        }
        LaunchedEffect(session) { if (session == null) setUp = app.isSetUp }
    }
}
