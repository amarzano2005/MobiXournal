package com.mobixournal.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mobixournal.design.ChromeGlyph

/**
 * Where the Image tool takes the picture from. Gallery is listed first and is the page-tap
 * default; Camera is listed second and is the only choice that requests the camera permission,
 * doing so when it is tapped from the menu.
 */
enum class ImageInsertSource(val label: String, val glyph: ChromeGlyph, val needsCameraPermission: Boolean) {
    GALLERY("Gallery", ChromeGlyph.GALLERY, false),
    CAMERA("Camera", ChromeGlyph.CAMERA, true),
}

val DEFAULT_IMAGE_INSERT_SOURCE = ImageInsertSource.GALLERY

/**
 * Returns the source-selection action shared by the rail and the focus bar: gallery opens the
 * system picker at once; camera asks for the camera permission only now, when Camera is tapped,
 * and opens the camera as soon as permission is granted.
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

/**
 * The Image slot: a panel-style pop-up button like Layers and Pages, not a tool. A tap opens the
 * source menu at once — no tool is selected — and picking Gallery or Camera opens that source
 * immediately; the return path inserts the centred image and hands the canvas to Select.
 */
@Composable
internal fun ImagePopupButton(onSource: (ImageInsertSource) -> Unit) {
    val pickSource = rememberImageSourcePicker(onSource)
    ToolbarPopupButton(
        icon = EditorTool.IMAGE.icon,
        contentDescription = EditorTool.IMAGE.label,
    ) { dismiss ->
        ImageSourceMenu { source -> pickSource(source); dismiss() }
    }
}

/** The Image slot's source menu: the same two-cell picker grid as the Select and Text pickers. */
@Composable
internal fun ImageSourceMenu(onSource: (ImageInsertSource) -> Unit) {
    MenuHeading("Image")
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
        Row {
            for (option in ImageInsertSource.entries) {
                PickerGridCell(
                    icon = option.glyph.imageVector(),
                    label = option.label,
                    selected = null,
                    width = 104.dp,
                    onClick = { onSource(option) },
                )
            }
        }
    }
}
