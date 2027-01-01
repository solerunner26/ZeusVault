package com.zeusvault.ui.screens

import androidx.compose.runtime.mutableLongStateOf
import androidx.core.graphics.scale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.ui.theme.screenBackground
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.zeusvault.core.backup.BackupFormat
import com.zeusvault.core.backup.BackupOps
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.crypto.PinPolicy
import com.zeusvault.core.crypto.Unwrapped
import com.zeusvault.core.schema.Check
import com.zeusvault.core.schema.Validators
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.UnlockResult
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.Keypad
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.PinDots
import com.zeusvault.ui.components.ProgressTrack
import com.zeusvault.ui.components.RadioRow
import com.zeusvault.ui.components.SwitchRow
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.Haptic
import com.zeusvault.ui.theme.clay
import com.zeusvault.ui.theme.rememberHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Square-crop and compress a photo; nothing is written to the gallery. */
fun squareJpeg(bmp: Bitmap, size: Int = 512): ByteArray {
    val s = minOf(bmp.width, bmp.height)
    val cropped = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s)
    val scaled = cropped.scale(size, size, true)
    return ByteArrayOutputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
}

fun readBitmap(context: android.content.Context, uri: Uri): Bitmap? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
}.getOrNull()

@Composable
fun Avatar(photo: ByteArray?, name: String, size: Int = 92) {
    val c = Clay.colors
    val bmp = remember(photo) { photo?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    Box(Modifier.size(size.dp).clay(c, (size * 0.37f).dp, c.peach2, androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.peach3, c.peach5))), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, "Your photo", Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.37f).dp)), contentScale = ContentScale.Crop)
        else Text(name.take(1).uppercase().ifEmpty { "Hi" }, style = MaterialTheme.typography.displaySmall, color = androidx.compose.ui.graphics.Color.White)
    }
}

@Composable
private fun StepHeader(step: Int, title: String, line: String) {
    val c = Clay.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Step $step of 4", style = MaterialTheme.typography.labelMedium, color = c.violet5)
            Spacer(Modifier.width(8.dp))
            repeat(4) { i -> Box(Modifier.height(6.dp).width(if (i < step) 26.dp else 14.dp).clip(RoundedCornerShape(3.dp)).background(if (i < step) c.violet5 else c.violet1)) }
        }
        Text(title, style = MaterialTheme.typography.headlineLarge, color = c.text)
        Text(line, style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

/** Biometric prompt bound to a cipher; [onCipher] receives the authorised cipher, or null. */
fun bioPrompt(activity: FragmentActivity, title: String, cipher: javax.crypto.Cipher, negative: String = "Use PIN", onCipher: (javax.crypto.Cipher?) -> Unit) {
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onCipher(result.cryptoObject?.cipher)
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onCipher(null)
    }).authenticate(
        BiometricPrompt.PromptInfo.Builder().setTitle(title).setNegativeButtonText(negative)
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG).build(),
        BiometricPrompt.CryptoObject(cipher),
    )
}

/**
 * First open: welcome, then profile and photo, PIN with fingerprint, confirm PIN, and the 24-word
 * recovery kit (confirm 3 words). About 90 seconds.
 */
@Composable
fun Onboarding(app: AppContainer, onDone: () -> Unit) {
    val c = Clay.colors
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var step by remember { mutableIntStateOf(0) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var sixDigits by remember { mutableStateOf(false) }
    var bio by remember { mutableStateOf(app.hw.hasStrongBiometric()) }
    var error by remember { mutableStateOf<String?>(null) }
    var showErrors by remember { mutableStateOf(false) }
    var phrase by remember { mutableStateOf<List<String>>(emptyList()) }
    var unwrapped by remember { mutableStateOf<Unwrapped?>(null) }
    var restoring by remember { mutableStateOf(false) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { readBitmap(context, it) }?.let { photo = squareJpeg(it) } }
    val camSnacks = com.zeusvault.ui.components.LocalSnacks.current
    val takePhoto = com.zeusvault.ui.components.rememberCameraPhoto(onError = { camSnacks.error(it) }) { photo = squareJpeg(it) }

    if (restoring) { RestoreFlow(app, onCancel = { restoring = false }, onDone = onDone); return }

    Column(
        Modifier.fillMaxSize().screenBackground(c).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        when (step) {
            0 -> {
                Spacer(Modifier.height(40.dp))
                com.zeusvault.ui.components.ZeusLogo(size = 180.dp)
                Text("Your family's records in one locked place. Everything stays on this phone, encrypted. No account, no server.", style = MaterialTheme.typography.bodyLarge, color = c.muted)
                Spacer(Modifier.height(20.dp))
                ClayButton("Get started", Modifier.fillMaxWidth().testTag("get_started")) { step = 1 }
                ClayButton("Restore a backup", Modifier.fillMaxWidth(), secondary = true) { restoring = true }
            }
            1 -> {
                StepHeader(1, "Make it yours", "Stays on this phone. No account, no OTP.")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Avatar(photo, first)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Take photo", onClick = takePhoto)
                        Pill("From gallery", onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        if (photo != null) Pill("Remove", peach = true, onClick = { photo = null })
                    }
                }
                val mobileErr = if (mobile.isBlank()) "Mobile number is needed" else Validators.validate(Check.PHONE, mobile)
                ClayField("First name", first, { first = it }, hint = "Your name", error = if (showErrors && first.isBlank()) "First name is needed" else null, testTag = "first_name")
                ClayField("Last name", last, { last = it }, hint = "Surname", error = if (showErrors && last.isBlank()) "Last name is needed" else null, testTag = "last_name")
                ClayField("Mobile number", mobile, { mobile = it.filter(Char::isDigit).take(10) }, prefix = "+91", keyboard = KeyboardType.Phone, hint = "98250 12345", error = if (showErrors || mobile.length == 10) mobileErr else null, testTag = "mobile")
                ClayField("Email (optional)", email, { email = it }, keyboard = KeyboardType.Email, hint = "you@example.com", error = Validators.validate(Check.EMAIL, email))
                com.zeusvault.ui.components.DateField("Date of birth (optional)", dob, { dob = it }, error = if (showErrors) com.zeusvault.core.schema.Fmt.dateError(dob) else null, testTag = "dob")
                ClayButton("Continue", Modifier.fillMaxWidth().testTag("continue")) {
                    showErrors = true
                    val ok = first.isNotBlank() && last.isNotBlank() && mobileErr == null && Validators.validate(Check.EMAIL, email) == null && com.zeusvault.core.schema.Fmt.dateError(dob) == null
                    if (ok) step = 2 else haptics(Haptic.ERROR)
                }
            }
            2, 3 -> {
                val len = if (sixDigits) 6 else 4
                val confirming = step == 3
                StepHeader(if (confirming) 3 else 2, if (confirming) "Confirm your PIN" else "Set a $len-digit PIN", if (confirming) "Enter it again." else "Avoid 1234, repeats and your birth year")
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PinDots(if (confirming) confirm.length else pin.length, len, error != null)
                    error?.let { Text(it, color = c.peachInk, style = MaterialTheme.typography.bodyMedium) }
                    Keypad(onDigit = { d ->
                        error = null
                        if (!confirming) {
                            if (pin.length < len) pin += d
                            if (pin.length == len) {
                                val problem = PinPolicy.problem(pin, runCatching { LocalDate.parse(dob).year }.getOrNull())
                                if (problem != null) { error = problem; haptics(Haptic.ERROR); pin = "" } else step = 3
                            }
                        } else {
                            if (confirm.length < len) confirm += d
                            if (confirm.length == len) {
                                if (confirm != pin) { error = "PINs don't match. Try again."; haptics(Haptic.ERROR); confirm = "" }
                                else {
                                    step = 4
                                    scope.launch(Dispatchers.Main) {
                                        val profile = buildMap {
                                            put("first_name", first.trim()); put("last_name", last.trim()); put("mobile1", mobile)
                                            if (email.isNotBlank()) put("email1", email.trim())
                                            if (dob.isNotBlank()) put("dob", dob)
                                        }
                                        app.settings.update { it.copy(pinLength = len) }
                                        val (words, u) = app.setUp(profile, pin, photo)
                                        phrase = words
                                        unwrapped = u
                                        haptics(Haptic.SUCCESS)
                                        step = 5
                                    }
                                }
                            }
                        }
                    }, onBack = { if (confirming) confirm = confirm.dropLast(1) else pin = pin.dropLast(1) })
                    if (!confirming) {
                        SwitchRow("Use a 6-digit PIN", null, sixDigits) { sixDigits = it; pin = "" }
                        if (app.hw.hasStrongBiometric()) SwitchRow("Unlock with fingerprint", "PIN still works as a backup", bio) { bio = it }
                    }
                }
            }
            4 -> {
                StepHeader(4, "Locking your vault", "Encrypting on this phone…")
                ProgressTrack(0.6f)
                Text("This takes a second or two. The key never leaves this phone.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
            5 -> RecoveryKit(app, phrase) {
                val u = unwrapped
                val finish = {
                    u?.let { Crypto.wipe(it.vaultKey); it.wipeFieldKey() }
                    unwrapped = null
                    scope.launch(Dispatchers.Main) { app.settings.update { it.copy(showcaseSeen = true) } }
                    onDone()
                }
                if (bio && u != null && activity != null) {
                    val cipher = runCatching { app.keys.bioEnrollCipher() }.getOrNull()
                    if (cipher == null) finish() else bioPrompt(activity, "Turn on fingerprint unlock", cipher, "Not now") { authorised ->
                        authorised?.let { runCatching { app.keys.completeBioEnroll(it, u) } }
                        finish()
                    }
                } else finish()
            }
        }
    }
}

/** Shows the 24 words once, then asks for 3 of them. */
@Composable
fun RecoveryKit(app: AppContainer, words: List<String>, onDone: () -> Unit) {
    val c = Clay.colors
    var checking by remember { mutableStateOf(false) }
    val picks = remember(words) { (0 until 24).shuffled().take(3).sorted() }
    val answers = remember { mutableStateOf(List(3) { "" }) }
    var error by remember { mutableStateOf<String?>(null) }
    StepHeader(4, "Your recovery kit", if (!checking) "Write these 24 words down and keep them safe. They are the only way back in if you forget your PIN. Nobody, not even the developer, can open your vault without the PIN or these words." else "Type the words to show you saved them.")
    if (!checking) {
        ClayCard {
            words.chunked(2).forEachIndexed { r, pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    pair.forEachIndexed { k, w ->
                        Text("${r * 2 + k + 1}. $w", style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f).testTag("word_${r * 2 + k + 1}"))
                    }
                }
            }
        }
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var pdf by remember { mutableStateOf<ByteArray?>(null) }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            val bytes = pdf; pdf = null
            if (uri != null && bytes != null) runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }
        }
        ClayButton("Save a printable copy (PDF)", Modifier.fillMaxWidth(), secondary = true, icon = ZIcons.Pdf) {
            scope.launch(Dispatchers.Main) {
                pdf = withContext(Dispatchers.Default) { com.zeusvault.core.reports.PdfWriter.write(context, RecoveryKitDoc.doc(words), null) }
                app.autoLock.suspended = true
                save.launch("Zeus Vault recovery kit.pdf")
            }
        }
        Text("Print it, keep the paper with your important documents, then delete the file.", style = MaterialTheme.typography.bodySmall, color = c.muted)
        ClayButton("I wrote them down", Modifier.fillMaxWidth().testTag("wrote_down")) { checking = true }
    } else {
        picks.forEachIndexed { i, idx ->
            ClayField("Word ${idx + 1}", answers.value[i], { v -> answers.value = answers.value.toMutableList().also { it[i] = v.trim().lowercase() } }, testTag = "check_${idx + 1}")
        }
        error?.let { Text(it, color = c.peachInk) }
        ClayButton("Confirm", Modifier.fillMaxWidth().testTag("confirm_words")) {
            if (picks.indices.all { answers.value[it] == words[picks[it]] }) onDone() else error = "One of the words doesn't match. Check your list."
        }
        Text("Show the words again", color = c.violet5, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable { checking = false }.padding(8.dp))
    }
}

/** Every later open: photo and first name, fingerprint at once, Use PIN below. */
@Composable
fun LockScreen(app: AppContainer, onUnlocked: () -> Unit, onForgot: () -> Unit) {
    val c = Clay.colors
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val ambient = remember { app.ambient.read() }
    val lockSettings by app.settings.flow.collectAsStateWithLifecycle(app.settings.cachedOrDefault())
    val len = lockSettings.pinLength
    val autoLockSecs = lockSettings.autoLockSeconds
    var usePin by remember { mutableStateOf(!app.keys.hasBiometric() || !app.hw.hasStrongBiometric()) }
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var wait by remember { mutableLongStateOf(app.limiter.remainingLockMillis()) }

    LaunchedEffect(wait) {
        if (wait > 0) { delay(1000); wait = app.limiter.remainingLockMillis() }
    }

    fun tryBio() {
        val cipher = app.keys.bioUnlockCipher()
        if (cipher == null) {
            usePin = true
            if (app.hw.hasStrongBiometric()) message = "Your fingerprints changed. Enter your PIN once, then turn fingerprint back on in Security."
            return
        }
        activity ?: return
        bioPrompt(activity, "Unlock Zeus Vault", cipher) { authorised ->
            if (authorised == null) { usePin = true; return@bioPrompt }
            scope.launch(Dispatchers.Main) {
                busy = true
                runCatching { app.unlockWithBio(authorised) }.onSuccess { haptics(Haptic.SUCCESS); onUnlocked() }.onFailure { usePin = true }
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { if (!usePin) tryBio() }

    Column(
        Modifier.fillMaxSize().screenBackground(c).statusBarsPadding().navigationBarsPadding().testTag("lock"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Avatar(ambient.photo, ambient.firstName)
        Spacer(Modifier.height(14.dp))
        Text(if (ambient.firstName.isNotBlank()) "Welcome back, ${ambient.firstName}" else "Welcome back", style = MaterialTheme.typography.bodyLarge, color = c.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.zeusvault.ui.components.ZeusMark(size = 40.dp)
            Spacer(Modifier.width(10.dp))
            Text("Zeus Vault", style = MaterialTheme.typography.displayMedium, color = c.text)
        }
        Spacer(Modifier.height(20.dp))
        if (!usePin) {
            Box(
                Modifier.size(120.dp).clickable(onClickLabel = "Unlock with fingerprint") { tryBio() }
                    .clay(c, 44.dp, c.violet5, androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.violet3, c.violet5))).semantics { contentDescription = "Unlock with fingerprint" },
                contentAlignment = Alignment.Center,
            ) { Icon(ZIcons.Fingerprint, null, Modifier.size(56.dp), tint = androidx.compose.ui.graphics.Color.White) }
            Spacer(Modifier.height(12.dp))
            Text("Touch the sensor to open", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Spacer(Modifier.height(12.dp))
            Pill("Use PIN", onClick = { usePin = true })
        } else {
            PinDots(pin.length, len, message != null)
            Spacer(Modifier.height(10.dp))
            val waitText = if (wait > 0) "Too many tries. Wait ${(wait + 999) / 1000} s" else null
            Text(waitText ?: message ?: if (busy) "Opening…" else "Enter your PIN", color = if (waitText != null || message != null) c.peachInk else c.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(16.dp))
            Keypad(
                onDigit = { d ->
                    if (busy || wait > 0) return@Keypad
                    message = null
                    if (pin.length < len) pin += d
                    if (pin.length == len) {
                        val attempt = pin
                        busy = true
                        scope.launch(Dispatchers.Main) {
                            when (val r = app.unlockWithPin(attempt)) {
                                UnlockResult.Ok -> { haptics(Haptic.SUCCESS); onUnlocked() }
                                is UnlockResult.Wrong -> { haptics(Haptic.ERROR); message = "Wrong PIN"; wait = r.waitMillis }
                                is UnlockResult.Wait -> wait = r.millis
                                UnlockResult.Wiped -> message = "The vault was erased after too many wrong PINs."
                            }
                            pin = ""
                            busy = false
                        }
                    }
                },
                onBack = { pin = pin.dropLast(1) },
                onBio = if (app.keys.hasBiometric() && app.hw.hasStrongBiometric()) ({ tryBio() }) else null,
            )
            Spacer(Modifier.height(10.dp))
            Text("Forgot PIN", color = c.violet5, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable(onClick = onForgot).padding(10.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ZIcons.Lock, null, Modifier.size(14.dp), tint = c.faint)
            Spacer(Modifier.width(6.dp))
            Text(if (autoLockSecs <= 0) "Locks as soon as you leave" else "Locked after ${if (autoLockSecs < 60) "$autoLockSecs seconds" else "${autoLockSecs / 60} minute${if (autoLockSecs >= 120) "s" else ""}"} away", style = MaterialTheme.typography.bodySmall, color = c.faint)
        }
    }
}

/** Forgot PIN: enter the 24-word recovery phrase and set a new PIN. */
@Composable
fun ForgotPin(app: AppContainer, onBack: () -> Unit, onDone: () -> Unit) {
    val c = Clay.colors
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val forgotSettings by app.settings.flow.collectAsStateWithLifecycle(app.settings.cachedOrDefault())
    val len = forgotSettings.pinLength
    val words = app.phrases.normalise(text)
    val last = words.lastOrNull() ?: ""
    Column(Modifier.fillMaxSize().screenBackground(c).statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Forgot PIN", style = MaterialTheme.typography.headlineLarge, color = c.text)
        Text("Type your 24 recovery words, separated by spaces.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
        ClayField("Recovery words (${words.size} of 24)", text, { text = it }, singleLine = false, error = words.firstOrNull { !app.phrases.isWord(it) }?.let { "\"$it\" is not on the word list" })
        if (last.isNotEmpty() && !app.phrases.isWord(last)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            app.phrases.suggestions(last).forEach { s -> Pill(s, onClick = { text = text.dropLast(last.length) + s + " " }) }
        }
        ClayField("New ${len}-digit PIN", newPin, { newPin = it.filter(Char::isDigit).take(len) }, keyboard = KeyboardType.NumberPassword, secret = true, error = PinPolicy.problem(newPin).takeIf { newPin.length == len })
        error?.let { Text(it, color = c.peachInk) }
        ClayButton(if (busy) "Checking…" else "Open my vault", Modifier.fillMaxWidth(), enabled = !busy && words.size == 24 && newPin.length == len && PinPolicy.problem(newPin) == null) {
            busy = true
            scope.launch(Dispatchers.Main) {
                val u = withContext(Dispatchers.Default) { app.keys.recover(words, app.phrases, newPin) }
                if (u == null) { error = "Those words don't open this vault. Check each word."; busy = false; return@launch }
                Crypto.wipe(u.vaultKey); u.wipeFieldKey()
                app.limiter.recordSuccess()
                when (app.unlockWithPin(newPin)) { UnlockResult.Ok -> onDone(); else -> { error = "Could not open the vault"; busy = false } }
            }
        }
        ClayButton("Back", Modifier.fillMaxWidth(), secondary = true, onClick = onBack)
    }
}

/** Restore on a new phone: pick the .uvault file, enter the phrase or password, set a PIN. */
@Composable
fun RestoreFlow(app: AppContainer, onCancel: () -> Unit, onDone: () -> Unit) {
    val c = Clay.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<ByteArray?>(null) }
    var method by remember { mutableStateOf(BackupFormat.Method.PHRASE) }
    var secret by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var newWords by remember { mutableStateOf<List<String>>(emptyList()) }
    var inside by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u ->
            scope.launch(Dispatchers.Main) {
                val bytes = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
                bytes?.let {
                    runCatching { BackupFormat.header(it) }.onSuccess { h ->
                        file = it; error = null
                        inside = com.zeusvault.core.backup.BackupSummary.describe(h)
                        method = runCatching { BackupFormat.Method.valueOf(h.getString("method")) }.getOrDefault(BackupFormat.Method.PHRASE)
                    }.onFailure { err -> error = err.message }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().screenBackground(c).statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (newWords.isNotEmpty()) {
            RecoveryKit(app, newWords) {
                scope.launch(Dispatchers.Main) { app.settings.update { it.copy(showcaseSeen = true) }; if (app.unlockWithPin(pin) == UnlockResult.Ok) onDone() }
            }
            return@Column
        }
        Text("Restore a backup", style = MaterialTheme.typography.headlineLarge, color = c.text)
        Text("Pick your .uvault file. The file is checked before anything is replaced.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
        ClayButton(if (file == null) "Choose backup file" else "Choose a different file", Modifier.fillMaxWidth(), secondary = file != null) { picker.launch(arrayOf("*/*")) }
        inside?.let { ClayCard(Modifier.fillMaxWidth().testTag("backup_summary"), tone = com.zeusvault.ui.components.Tone.VIOLET_TINT) { Text("In this backup", style = MaterialTheme.typography.titleSmall, color = c.muted); Text(it, style = MaterialTheme.typography.bodyMedium, color = c.text) } }
        if (file != null) {
            RadioRow("Recovery words", "The 24 words from when you made the backup", method == BackupFormat.Method.PHRASE) { method = BackupFormat.Method.PHRASE }
            RadioRow("Backup password", null, method == BackupFormat.Method.PASSWORD) { method = BackupFormat.Method.PASSWORD }
            ClayField(if (method == BackupFormat.Method.PHRASE) "Recovery words" else "Backup password", secret, { secret = it }, singleLine = method == BackupFormat.Method.PASSWORD, secret = method == BackupFormat.Method.PASSWORD)
            ClayField("New PIN (4 or 6 digits)", pin, { pin = it.filter(Char::isDigit).take(6) }, keyboard = KeyboardType.NumberPassword, secret = true, error = PinPolicy.problem(pin).takeIf { pin.length == 4 || pin.length == 6 })
        }
        error?.let { Text(it, color = c.peachInk) }
        if (busy) ProgressTrack(0.5f)
        ClayButton(if (busy) "Restoring…" else "Restore", Modifier.fillMaxWidth(), enabled = !busy && file != null && secret.isNotBlank() && (pin.length == 4 || pin.length == 6) && PinPolicy.problem(pin) == null) {
            val bytes = file ?: return@ClayButton
            val secretBytes = if (method == BackupFormat.Method.PHRASE) app.phrases.toEntropy(app.phrases.normalise(secret)) else secret.toByteArray()
            if (secretBytes == null) { error = "Those words aren't a valid recovery phrase"; return@ClayButton }
            val chosenPin = pin
            busy = true
            scope.launch(Dispatchers.Main) {
                try {
                    runCatching { BackupOps.restore(app, bytes, secretBytes, chosenPin) }
                        .onSuccess { newWords = it; app.settings.update { s -> s.copy(pinLength = chosenPin.length) } }
                        .onFailure { error = it.message ?: "Restore failed" }
                } finally {
                    Crypto.wipe(secretBytes)
                    busy = false
                }
            }
        }
        ClayButton("Cancel", Modifier.fillMaxWidth(), secondary = true, onClick = onCancel)
    }
}


/** The printable recovery kit: the 24 words, numbered, and what they are for. */
object RecoveryKitDoc {
    fun doc(words: List<String>) = com.zeusvault.core.reports.ReportDoc(
        "Zeus Vault recovery kit",
        "Keep this paper somewhere safe. Anyone with these words and this phone can open the vault.",
        listOf(
            com.zeusvault.core.reports.ReportSection("Your 24 recovery words", listOf(
                com.zeusvault.core.reports.ReportBlock("Words", "In this exact order", words.mapIndexed { i, w -> com.zeusvault.core.reports.ReportRow("${i + 1}.", w) }),
            )),
            com.zeusvault.core.reports.ReportSection("When you need them", listOf(
                com.zeusvault.core.reports.ReportBlock("Forgot your PIN", null, listOf(com.zeusvault.core.reports.ReportRow("On the lock screen", "Tap Forgot PIN, type the 24 words and choose a new PIN."))),
                com.zeusvault.core.reports.ReportBlock("Restoring a backup", null, listOf(com.zeusvault.core.reports.ReportRow("On a new phone", "Choose Restore a backup and type these words if the backup was locked with them."))),
            )),
        ),
    )
}
