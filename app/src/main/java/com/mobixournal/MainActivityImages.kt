package com.mobixournal

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mobixournal.panes.EditorPane
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.EditAdmission
import com.mobixournal.render.ImageNormalize
import com.mobixournal.render.Placement
import com.mobixournal.render.insertImageCentered
import com.mobixournal.ui.DEFAULT_IMAGE_INSERT_SOURCE
import com.mobixournal.ui.ImageInsertSource
import java.io.File

private const val CANCELLED_TOAST = "Image insert cancelled: the original tab is no longer selected"

/**
 * Image insertion for one pane: the slot menu opens the gallery or camera immediately, while a
 * page tap with the Image tool opens the default gallery on that page. The normalized result is
 * inserted centred on the target page and selected with the Select tool. The camera writes one
 * temporary JPEG under `cache/camera/`, handed out through the app's FileProvider and deleted
 * after the read or cancel.
 */
internal class ImageInsertController(private val activity: MainActivity) {
    private data class ActiveRequest(
        val owner: EditorPane,
        val tabId: String?,
        val pageIndex: Int?,
        val centerPt: Pair<Double, Double>? = null,
    )

    private var activeRequest: ActiveRequest? = null
    private var pendingCameraFile: File? = null

    private val galleryLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> finishGallery(uri) }

    private val cameraLauncher = activity.registerForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success -> finishCamera(success) }

    /** A source was picked in the Image slot menu: open it now and insert its result at the viewport centre. */
    fun start(source: ImageInsertSource) {
        begin(source, pageIndex = null, centerPt = null)
    }

    /** A page was tapped with the Image tool: open the gallery and insert centred at [placement]. */
    fun pickAt(placement: Placement) {
        begin(DEFAULT_IMAGE_INSERT_SOURCE, placement.pageIndex, placement.xPt to placement.yPt)
    }

    private fun begin(source: ImageInsertSource, pageIndex: Int?, centerPt: Pair<Double, Double>?) {
        val owner = activity.pane
        activeRequest = ActiveRequest(owner, owner.tabs.active?.id, pageIndex, centerPt)
        when (source) {
            ImageInsertSource.GALLERY -> galleryLauncher.launch(arrayOf("image/*"))
            ImageInsertSource.CAMERA -> launchCamera()
        }
    }

    private fun launchCamera() {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            activeRequest = null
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
            activeRequest = null
            file.delete()
            activity.toast("The camera is not available")
            return
        }
        pendingCameraFile = file
    }

    private fun finishGallery(uri: Uri?) {
        val request = activeRequest
        activeRequest = null
        if (request == null || uri == null) return
        activity.readImageInBackground(
            readBytes = { activity.staging.readBytes(uri) },
            onReady = { bytes -> deliver(request, bytes) },
        )
    }

    private fun finishCamera(success: Boolean) {
        val file = pendingCameraFile
        val request = activeRequest
        pendingCameraFile = null
        activeRequest = null
        if (file == null || request == null || !success) {
            file?.delete()
            return
        }
        activity.readImageInBackground(
            readBytes = { file.readBytes() },
            cleanup = { file.delete() },
            onReady = { bytes -> deliver(request, bytes) },
        )
    }

    private fun deliver(request: ActiveRequest, bytes: ByteArray) {
        activity.admitImage(request.owner, request.tabId) { surface ->
            surface.insertImageCentered(bytes, request.pageIndex, request.centerPt)
        }
    }

    private companion object {
        const val CAMERA_DIR = "camera"
    }
}

/** A dropped image follows the picker and camera path: background read, EXIF normalise, then place. */
internal fun MainActivity.insertDroppedImage(owner: EditorPane, placement: Placement, uri: Uri) {
    val tabId = owner.tabs.active?.id
    readImageInBackground({ staging.readBytes(uri) }) { bytes ->
        admitImage(owner, tabId) { surface -> surface.insertImage(placement, bytes) }
    }
}

private inline fun MainActivity.admitImage(
    owner: EditorPane,
    tabId: String?,
    insert: (DrawingSurfaceView) -> Unit,
) {
    val surface = owner.surface
    when (EditAdmission.finishImageDrop(tabId, owner.tabs.active?.id, surface?.isReadOnly == true)) {
        EditAdmission.ImageDropCompletion.CANCELLED -> toast(CANCELLED_TOAST)
        EditAdmission.ImageDropCompletion.READ_ONLY -> surface?.notifyReadOnlyBlocked()
        EditAdmission.ImageDropCompletion.INSERT -> surface?.let(insert)
    }
}

private fun MainActivity.readImageInBackground(
    readBytes: () -> ByteArray,
    cleanup: () -> Unit = {},
    onReady: (ByteArray) -> Unit,
) {
    inBackground("Reading image.", {
        try {
            ImageNormalize.normalize(readBytes())
        } finally {
            cleanup()
        }
    }) { result ->
        result.onFailure { toast("Image insert failed: ${it.message}") }.onSuccess(onReady)
    }
}
