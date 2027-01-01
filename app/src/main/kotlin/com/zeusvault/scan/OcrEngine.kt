package com.zeusvault.scan

import androidx.core.graphics.createBitmap
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The on-phone text reader (ML Kit text recognition, the bundled build: its model ships inside the
 * APK, so nothing is ever downloaded and it works offline from the first launch).
 *
 * The model is loaded once in the background as soon as the app starts ([warmUp]), so the person
 * never has to set anything up. A scan started before loading finishes simply waits for it ([read]),
 * and screens can show [ready] while it does.
 */
object OcrEngine {
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready
    @Volatile private var client: TextRecognizer? = null
    @Volatile private var warm: Deferred<Unit>? = null

    private fun recognizer(): TextRecognizer = client ?: synchronized(this) {
        client ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { client = it }
    }

    private suspend fun process(b: Bitmap): Text? = suspendCancellableCoroutine { cont ->
        runCatching {
            recognizer().process(InputImage.fromBitmap(b, 0))
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                .addOnCanceledListener { if (cont.isActive) cont.resume(null) }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }

    /** Starts loading the model in the background; safe to call any number of times. */
    fun warmUp(scope: CoroutineScope): Deferred<Unit> = warm ?: synchronized(this) {
        warm ?: scope.async(Dispatchers.Default) {
            val probe = createBitmap(64, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
            try {
                val ok = runCatching { process(probe) != null }.getOrDefault(false)
                if (ok) _ready.value = true
            } finally {
                probe.recycle()
            }
        }.also { warm = it }
    }

    /** Reads the text in [b], waiting first if the model is still loading. */
    suspend fun read(b: Bitmap): Text? {
        warm?.await()
        return process(b)
    }
}
