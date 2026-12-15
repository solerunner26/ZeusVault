package com.zeusvault.ui

import kotlinx.coroutines.Dispatchers
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavHostController
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.Unwrapped
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.Session
import com.zeusvault.ui.components.Keypad
import com.zeusvault.ui.components.PinDots
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.Haptic
import com.zeusvault.ui.theme.rememberHaptics
import kotlinx.coroutines.launch

val LocalApp = compositionLocalOf<AppContainer> { error("No app") }
val LocalSession = compositionLocalOf<Session> { error("Vault is locked") }
val LocalNav = compositionLocalOf<NavHostController> { error("No nav") }
val LocalAuth = compositionLocalOf<FreshAuth> { error("No auth") }

/**
 * Asks for a fresh fingerprint (BiometricPrompt bound to a Keystore CryptoObject) or the PIN before
 * a reveal, copy, export or security change. The callback gets the unwrapped keys; it must wipe them.
 */
class FreshAuth(private val host: androidx.activity.ComponentActivity, private val app: AppContainer) {
    var pinRequest by mutableStateOf<Pair<String, (Unwrapped?) -> Unit>?>(null)

    fun request(reason: String, onResult: (Unwrapped?) -> Unit) {
        val activity = host as? FragmentActivity
        val cipher = if (activity != null && app.bioAvailable()) app.keys.bioUnlockCipher() else null
        if (cipher == null || activity == null) { pinRequest = reason to onResult; return }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val c = result.cryptoObject?.cipher
                onResult(c?.let { runCatching { app.freshWithBio(it) }.getOrNull() })
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) pinRequest = reason to onResult else onResult(null)
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(reason).setNegativeButtonText("Use PIN")
                .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG).build(),
            BiometricPrompt.CryptoObject(cipher),
        )
    }

    private val scope = kotlinx.coroutines.MainScope()

    /**
     * Run [block] with the secret-field private key. The key is wiped only after the block has
     * finished, including any database read it suspends on.
     */
    fun withFieldKey(reason: String, block: suspend (ByteArray?) -> Unit) = request(reason) { u ->
        scope.launch {
            if (u == null) { block(null); return@launch }
            val priv = app.fieldPrivate(u)
            Crypto.wipe(u.vaultKey); u.wipeFieldKey()
            try { block(priv) } finally { Crypto.wipe(priv) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreshAuthSheet(auth: FreshAuth, app: AppContainer) {
    val req = auth.pinRequest ?: return
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val len = remember { app.settings.blocking().pinLength }
    val haptics = rememberHaptics()
    ModalBottomSheet(onDismissRequest = { auth.pinRequest = null; req.second(null) }, containerColor = Clay.colors.background) {
        Column(Modifier.fillMaxWidth().padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(req.first, style = MaterialTheme.typography.titleLarge, color = Clay.colors.text)
            Text(error ?: "Enter your PIN", style = MaterialTheme.typography.bodyMedium, color = if (error != null) Clay.colors.peachInk else Clay.colors.muted)
            PinDots(pin.length, len, error != null)
            Keypad(onDigit = { d ->
                if (pin.length < len) pin += d
                if (pin.length == len) {
                    val attempt = pin
                    scope.launch(Dispatchers.Main) {
                        val u = app.freshWithPin(attempt)
                        if (u != null) {
                            haptics(Haptic.SUCCESS)
                            auth.pinRequest = null
                            req.second(u)
                        } else {
                            haptics(Haptic.ERROR)
                            error = if (app.limiter.remainingLockMillis() > 0) "Too many tries. Wait ${app.limiter.remainingLockMillis() / 1000} s" else "Wrong PIN"
                            pin = ""
                        }
                    }
                }
            }, onBack = { pin = pin.dropLast(1); error = null })
        }
    }
}
