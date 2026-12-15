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
import com.mobixournal.ui.DEFAULT_IMAGE_INSERT_SOURCE
import com.mobixournal.ui.ImageInsertSource
import java.io.File

/**
 * Image insertion for one pane: the slot menu opens the gallery or camera immediately and holds
 * the normalized result for the next page tap, while a page tap with nothing held opens the
 * default gallery at that point. The camera writes one temporary JPEG under `cache/camera/`,
 * handed out through the app's FileProvider and deleted after the read or cancel.
 */
internal class ImageInsertController(private val activity: MainActivity) {
    private data class ActiveRequest(
        val owner: EditorPane,
        val tabId: String?,
        val placement: Placement?,
    )

    private var activeRequest: ActiveRequest? = null
    private var pendingCameraFile: File? = null
    private var heldImage: ByteArray? = null
    private var heldOwner: EditorPane? = null
    private var heldTabId: String? = null

    private val galleryLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> finishGallery(uri) }

    private val cameraLauncher = activity.registerForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success -> finishCamera(success) }

    /** A source was picked in the Image slot menu: open it now; its result waits for a page tap. */
    fun start(source: ImageInsertSource) {
        clearHeld()
        begin(source, placement = null)
    }

    /** A page was tapped with the Image tool: place a held image, or open the gallery at the tap. */
    fun pickAt(placement: Placement) {
        val held = heldImage
        if (held != null) {
            val owner = heldOwner ?: activity.pane
            val tabId = heldTabId
            clearHeld()
            activity.insertImageIfAdmitted(owner, tabId, placement, held)
            return
        }
        begin(DEFAULT_IMAGE_INSERT_SOURCE, placement)
    }

    private fun begin(source: ImageInsertSource, placement: Placement?) {
        val owner = activity.pane
        activeRequest = ActiveRequest(owner, owner.tabs.active?.id, placement)
        when (source) {
            ImageInsertSource.GALLERY -> galleryLauncher.launch(arrayOf("image/*"))
            ImageInsertSource.CAMERA -> launchCamera()
        }
    }

    private fun clearHeld() {
        heldImage = null
        heldOwner = null
        heldTabId = null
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
        val placement = request.placement
        if (placement != null) {
            activity.insertImageIfAdmitted(request.owner, request.tabId, placement, bytes)
            return
        }
        val surface = request.owner.surface
        when (EditAdmission.finishImageDrop(request.tabId, request.owner.tabs.active?.id, surface?.isReadOnly == true)) {
            EditAdmission.ImageDropCompletion.CANCELLED -> activity.toast(CANCELLED_TOAST)
            EditAdmission.ImageDropCompletion.READ_ONLY -> surface?.notifyReadOnlyBlocked()
            EditAdmission.ImageDropCompletion.INSERT -> {
                heldImage = bytes
                heldOwner = request.owner
                heldTabId = request.tabId
                activity.toast("Tap the page to place the image")
            }
        }
    }

    private companion object {
        const val CAMERA_DIR = "camera"
        const val CANCELLED_TOAST = "Image insert cancelled: the original tab is no longer selected"
    }
}

/** A dropped image follows the picker and camera path: background read, EXIF normalise, then place. */
internal fun MainActivity.insertDroppedImage(owner: EditorPane, placement: Placement, uri: Uri) {
    val tabId = owner.tabs.active?.id
    readImageInBackground({ staging.readBytes(uri) }) { bytes ->
        insertImageIfAdmitted(owner, tabId, placement, bytes)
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

private fun MainActivity.insertImageIfAdmitted(
    owner: EditorPane,
    tabId: String?,
    placement: Placement,
    bytes: ByteArray,
) {
    val surface = owner.surface
    when (EditAdmission.finishImageDrop(tabId, owner.tabs.active?.id, surface?.isReadOnly == true)) {
        EditAdmission.ImageDropCompletion.CANCELLED ->
            toast("Image insert cancelled: the original tab is no longer selected")
        EditAdmission.ImageDropCompletion.READ_ONLY -> surface?.notifyReadOnlyBlocked()
        EditAdmission.ImageDropCompletion.INSERT -> surface?.insertImage(placement, bytes)
    }
}
