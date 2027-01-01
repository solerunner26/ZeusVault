package com.zeusvault.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.FillResponse
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.zeusvault.ZeusApp
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.Unwrapped
import com.zeusvault.core.data.RecordsRepo
import com.zeusvault.core.data.VaultDatabase
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.Keypad
import com.zeusvault.ui.components.PinDots
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.screens.bioPrompt
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.ZeusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Autofill offers a saved login only after a fingerprint check (or the PIN). Matching is by app
 * package or website domain, so a look-alike app gets nothing.
 */
class AutofillAuthActivity : FragmentActivity() {
    companion object {
        const val EXTRA_PACKAGE = "pkg"
        const val EXTRA_DOMAIN = "domain"
        const val EXTRA_USER_IDS = "users"
        const val EXTRA_PASS_IDS = "passes"
    }

    @Suppress("DEPRECATION")
    private fun ids(key: String): List<AutofillId> =
        (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayExtra(key, AutofillId::class.java) else intent.getParcelableArrayExtra(key)?.map { it as AutofillId }?.toTypedArray())?.toList() ?: emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val app = (application as ZeusApp).container
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return finish()
        val domain = intent.getStringExtra(EXTRA_DOMAIN)
        val userIds = ids(EXTRA_USER_IDS)
        val passIds = ids(EXTRA_PASS_IDS)
        setResult(Activity.RESULT_CANCELED)

        setContent {
            val settings by app.settings.flow.collectAsState(initial = app.settings.cachedOrDefault())
            ZeusTheme(settings.appearance) {
                val c = Clay.colors
                val scope = rememberCoroutineScope()
                val len = settings.pinLength
                var pin by remember { mutableStateOf("") }
                var message by remember { mutableStateOf("Unlock to fill ${domain ?: pkg}") }
                var choices by remember { mutableStateOf<List<Pair<VaultRecord, Pair<String?, String?>>>?>(null) }

                fun reply(values: List<Pair<VaultRecord, Pair<String?, String?>>>) {
                    val resp = FillResponse.Builder()
                    values.forEach { (r, v) -> resp.addDataset(ZeusAutofillService.dataset(userIds, passIds, r.title + (v.first?.let { " · $it" } ?: ""), v.first, v.second, packageName)) }
                    setResult(Activity.RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, resp.build()))
                    finish()
                }

                fun withKeys(u: Unwrapped) = scope.launch(Dispatchers.Main) {
                    val out = withContext(Dispatchers.Default) {
                        val live = app.session.value?.takeIf { it.slot == u.slot }
                        val db = live?.db ?: VaultDatabase.open(applicationContext, u.slot.id, u.vaultKey)
                        try {
                            val priv = app.keys.fieldPrivate(u.slot, u.fieldWrapKey) ?: return@withContext emptyList()
                            try {
                                val repo = live?.records ?: RecordsRepo(db, app.keys.fieldPublic(u.slot))
                                val logins = repo.allOnce().filter { it.type.id == "login" && LoginMatcher.matches(it, pkg, domain) }
                                logins.map { r ->
                                    val pw = repo.secretCipher(r.id, "password")?.let { runCatching { repo.decryptSecret(r.id, "password", it, priv) }.getOrNull() }
                                    r to (r["username"] to pw)
                                }
                            } finally {
                                Crypto.wipe(priv)
                            }
                        } finally {
                            if (live == null) db.close()
                            Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                        }
                    }
                    when {
                        out.isEmpty() -> { message = "No saved login for ${domain ?: pkg}"; }
                        out.size == 1 -> reply(out)
                        else -> choices = out
                    }
                }

                androidx.compose.runtime.LaunchedEffect(Unit) {
                    val cipher = if (app.keys.hasBiometric() && app.hw.hasStrongBiometric()) app.keys.bioUnlockCipher() else null
                    if (cipher != null) bioPrompt(this@AutofillAuthActivity, "Fill with Zeus Vault", cipher) { authed ->
                        authed?.let { runCatching { app.keys.unlockWithBio(it) }.getOrNull() }?.let { withKeys(it) }
                    }
                }

                Column(Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    com.zeusvault.ui.components.ZeusMark(size = 64.dp)
                    Text("Zeus Vault", style = MaterialTheme.typography.headlineLarge, color = c.text)
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    val list = choices
                    if (list != null) {
                        list.forEach { (r, v) -> RecordRow(r.title, v.first, brand = r["name"], onClick = { reply(listOf(r to v)) }) }
                    } else {
                        PinDots(pin.length, len)
                        Keypad(onDigit = { d ->
                            if (pin.length < len) pin += d
                            if (pin.length == len) {
                                val attempt = pin; pin = ""
                                scope.launch(Dispatchers.Main) {
                                    if (app.limiter.remainingLockMillis() > 0) { message = "Too many tries. Wait a little."; return@launch }
                                    val u = withContext(Dispatchers.Default) { app.keys.unlockWithPin(attempt) }
                                    if (u == null) { app.limiter.recordFailure(false); message = "Wrong PIN" } else { app.limiter.recordSuccess(); withKeys(u) }
                                }
                            }
                        }, onBack = { pin = pin.dropLast(1) })
                    }
                    ClayButton("Cancel", secondary = true) { finish() }
                }
            }
        }
    }
}
