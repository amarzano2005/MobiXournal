package com.mobixournal.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/**
 * Where the Image tool takes the picture from. The gallery is the session default, so an existing
 * reader still reaches the system picker without opening the menu; the camera is entered only
 * through "Take photo", which is also the one place the runtime camera permission is requested.
 */
enum class ImageInsertSource(val label: String, val needsCameraPermission: Boolean) {
    CAMERA("Take photo", true),
    GALLERY("Choose from gallery", false),
}

val DEFAULT_IMAGE_INSERT_SOURCE = ImageInsertSource.GALLERY

/**
 * Returns the source-selection action shared by the rail and the focus bar: gallery starts at once,
 * camera asks for the camera permission only now (when "Take photo" is tapped), then arms the camera
 * so the next placement tap on the page opens it.
 */
@Composable
internal fun rememberImageSourcePicker(onSource: (ImageInsertSource) -> Unit): (ImageInsertSource) -> Unit {
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    val latestOnSource = rememberUpdatedState(onSource)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            latestOnSource.value(ImageInsertSource.CAMERA)
        } else {
            showToast("Camera permission is needed to take a photo")
        }
    }
    return { source ->
        val allowed = !source.needsCameraPermission || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (allowed) {
            latestOnSource.value(source)
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
}

/** The Image slot's source menu: the chosen row is tinted and checked, like every other picker. */
@Composable
internal fun ImageSourceMenu(source: ImageInsertSource, onSource: (ImageInsertSource) -> Unit) {
    Column(modifier = Modifier.width(236.dp)) {
        MenuHeading("Image", horizontalInset = 16.dp)
        for (option in ImageInsertSource.entries) {
            OptionMenuItem(option.label, icon = null, chosen = option == source) { onSource(option) }
        }
    }
}
