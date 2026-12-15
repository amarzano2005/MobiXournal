package com.mobixournal

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mobixournal.panes.EditorPane
import com.mobixournal.render.EditAdmission
import com.mobixournal.render.ImageNormalize
import com.mobixournal.render.Placement
import com.mobixournal.ui.ImageInsertSource
import java.io.File

/**
 * Image insertion for the active pane: opens the gallery or camera for a page-placement tap and
 * reads/normalises the result off the UI thread. The camera writes one temporary JPEG under
 * `cache/camera/`, handed out through the app's FileProvider and deleted after the read or cancel.
 */
internal class ImageInsertController(private val activity: MainActivity) {
    private var pendingPlacement: Placement? = null
    private var pendingCameraFile: File? = null

    private val galleryLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(::insertGalleryUri) }

    private val cameraLauncher = activity.registerForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success -> finishCameraCapture(success) }

    fun pick(placement: Placement, source: ImageInsertSource) {
        pendingPlacement = placement
        when (source) {
            ImageInsertSource.GALLERY -> galleryLauncher.launch(arrayOf("image/*"))
            ImageInsertSource.CAMERA -> launchCamera()
        }
    }

    private fun launchCamera() {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingPlacement = null
            activity.toast("Camera permission is needed to take a photo")
            return
        }
        val dir = File(activity.cacheDir, CAMERA_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "capture-${System.currentTimeMillis()}.jpg")
        val launched = runCatching {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        }.isSuccess
        if (!launched) {
            pendingPlacement = null
            file.delete()
            activity.toast("The camera is not available")
            return
        }
        pendingCameraFile = file
    }

    private fun insertGalleryUri(uri: Uri) {
        val placement = pendingPlacement ?: return
        pendingPlacement = null
        activity.insertImageInBackground(
            owner = activity.pane,
            placement = placement,
            readBytes = { activity.staging.readBytes(uri) },
        )
    }

    private fun finishCameraCapture(success: Boolean) {
        val file = pendingCameraFile
        val placement = pendingPlacement
        pendingCameraFile = null
        pendingPlacement = null
        if (file == null || placement == null) {
            file?.delete()
            return
        }
        if (!success) {
            file.delete()
            return
        }
        activity.insertImageInBackground(
            owner = activity.pane,
            placement = placement,
            readBytes = { file.readBytes() },
            cleanup = { file.delete() },
        )
    }

    private companion object {
        const val CAMERA_DIR = "camera"
    }
}

/** A dropped image follows the picker and camera path: background read, EXIF normalise, then place. */
internal fun MainActivity.insertDroppedImage(owner: EditorPane, placement: Placement, uri: Uri) {
    insertImageInBackground(owner, placement, { staging.readBytes(uri) })
}

internal fun MainActivity.insertImageInBackground(
    owner: EditorPane,
    placement: Placement,
    readBytes: () -> ByteArray,
    cleanup: () -> Unit = {},
) {
    val tabId = owner.tabs.active?.id
    inBackground("Reading image.", {
        try {
            ImageNormalize.normalize(readBytes())
        } finally {
            cleanup()
        }
    }) { result ->
        result.onFailure { toast("Image insert failed: ${it.message}") }.onSuccess { bytes ->
            val surface = owner.surface
            when (EditAdmission.finishImageDrop(tabId, owner.tabs.active?.id, surface?.isReadOnly == true)) {
                EditAdmission.ImageDropCompletion.CANCELLED ->
                    toast("Image insert cancelled: the original tab is no longer selected")
                EditAdmission.ImageDropCompletion.READ_ONLY -> surface?.notifyReadOnlyBlocked()
                EditAdmission.ImageDropCompletion.INSERT -> surface?.insertImage(placement, bytes)
            }
        }
    }
}
