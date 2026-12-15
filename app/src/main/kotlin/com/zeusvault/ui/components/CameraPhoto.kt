package com.zeusvault.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.zeusvault.ui.LocalApp

/**
 * Take a quick photo with the phone's camera app (profile and wishlist photos).
 *
 * Zeus Vault declares the CAMERA permission for its own scanner, and Android then refuses to open
 * another camera app for an app that declares it but hasn't been granted it (SecurityException).
 * So: ask for the permission first, open the camera only once it's granted, and turn any failure
 * into a plain message instead of a crash.
 */
@Composable
fun rememberCameraPhoto(onError: (String) -> Unit, onPhoto: (Bitmap) -> Unit): () -> Unit {
    val app = LocalApp.current
    val context = LocalContext.current
    val photo = rememberUpdatedState(onPhoto)
    val error = rememberUpdatedState(onError)
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b ->
        app.autoLock.suspended = false
        b?.let { photo.value(it) }
    }
    fun open() {
        app.autoLock.suspended = true
        try {
            take.launch(null)
        } catch (e: Exception) {
            app.autoLock.suspended = false
            error.value(if (e is android.content.ActivityNotFoundException) "No camera app was found on this phone." else "The camera couldn't be opened. Try again.")
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        app.autoLock.suspended = false
        if (granted) open() else error.value("Camera permission is off. Allow it in Settings > Apps > Zeus Vault > Permissions, or pick a photo from your gallery.")
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open()
        else { app.autoLock.suspended = true; ask.launch(Manifest.permission.CAMERA) }
    }
}
