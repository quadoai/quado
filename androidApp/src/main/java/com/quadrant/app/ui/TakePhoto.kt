package com.quadrant.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Takes a photo with the phone's camera app into [uri]. Quado declares CAMERA (for Scan a code), and Android then
 * refuses ACTION_IMAGE_CAPTURE with a SecurityException until that permission is granted (7.18.0 on the Pixel:
 * "No camera app on this phone"), so this asks for the camera first, on the tap, and only then opens it.
 * [onFail] gets a sentence for the person: no camera app, or the camera refused.
 */
@Composable
fun rememberTakePhoto(onFail: (String) -> Unit, onTaken: (Boolean) -> Unit): (Uri) -> Unit {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { onTaken(it) }
    fun open(uri: Uri) { runCatching { camera.launch(uri) }.onFailure { onFail("No camera app on this phone. Choose photos instead.") } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val uri = pending; pending = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (granted) open(uri) else onFail("Quado needs the camera to take a photo. Choose photos instead.")
    }
    return { uri ->
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(uri)
        else { pending = uri; ask.launch(Manifest.permission.CAMERA) }
    }
}
