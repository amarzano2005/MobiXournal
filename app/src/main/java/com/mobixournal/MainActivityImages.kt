package com.mobixournal

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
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
        val paneIndex: Int,
        val tabId: String?,
        val pageIndex: Int?,
        val centerXPt: Double? = null,
        val centerYPt: Double? = null,
    ) {
        val centerPt: Pair<Double, Double>?
            get() = if (centerXPt != null && centerYPt != null) centerXPt to centerYPt else null
    }

    private var activeRequest: ActiveRequest? = null
    private var pendingCameraFile: File? = null
    private var pendingDelivery: Pair<ActiveRequest, ByteArray>? = null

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

    fun saveState(outState: Bundle) {
        val req = activeRequest ?: return
        outState.putBoolean(KEY_HAS_REQUEST, true)
        outState.putInt(KEY_PANE_INDEX, req.paneIndex)
        outState.putString(KEY_TAB_ID, req.tabId)
        outState.putBoolean(KEY_HAS_PAGE, req.pageIndex != null)
        req.pageIndex?.let { outState.putInt(KEY_PAGE_INDEX, it) }
        outState.putBoolean(KEY_HAS_CENTER, req.centerXPt != null && req.centerYPt != null)
        if (req.centerXPt != null && req.centerYPt != null) {
            outState.putDouble(KEY_CENTER_X, req.centerXPt)
            outState.putDouble(KEY_CENTER_Y, req.centerYPt)
        }
        pendingCameraFile?.absolutePath?.let { outState.putString(KEY_CAMERA_PATH, it) }
    }

    fun restoreState(savedInstanceState: Bundle?) {
        if (savedInstanceState?.getBoolean(KEY_HAS_REQUEST) != true) return
        val pageIndex = if (savedInstanceState.getBoolean(KEY_HAS_PAGE)) {
            savedInstanceState.getInt(KEY_PAGE_INDEX)
        } else null
        val hasCenter = savedInstanceState.getBoolean(KEY_HAS_CENTER)
        activeRequest = ActiveRequest(
            paneIndex = savedInstanceState.getInt(KEY_PANE_INDEX, 0),
            tabId = savedInstanceState.getString(KEY_TAB_ID),
            pageIndex = pageIndex,
            centerXPt = if (hasCenter) savedInstanceState.getDouble(KEY_CENTER_X) else null,
            centerYPt = if (hasCenter) savedInstanceState.getDouble(KEY_CENTER_Y) else null,
        )
        pendingCameraFile = savedInstanceState.getString(KEY_CAMERA_PATH)?.let(::File)
    }

    fun flushPending() {
        val (request, bytes) = pendingDelivery ?: return
        val owner = resolveOwner(request) ?: run {
            pendingDelivery = null
            activity.toast(CANCELLED_TOAST)
            return
        }
        val tab = request.tabId?.let { id -> owner.tabs.tabs.firstOrNull { it.id == id } } ?: owner.tabs.active
        if (owner.surface == null || (tab != null && (!tab.hydrated || tab.opening))) return
        pendingDelivery = null
        deliverNow(owner, request, bytes)
    }

    private fun begin(source: ImageInsertSource, pageIndex: Int?, centerPt: Pair<Double, Double>?) {
        val owner = activity.pane
        val paneIndex = activity.panes.indexOf(owner).coerceAtLeast(0)
        activeRequest = ActiveRequest(paneIndex, owner.tabs.active?.id, pageIndex, centerPt?.first, centerPt?.second)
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

    private fun resolveOwner(request: ActiveRequest): EditorPane? =
        activity.ownerPaneForTab(request.tabId) ?: activity.panes.getOrNull(request.paneIndex)

    private fun deliver(request: ActiveRequest, bytes: ByteArray) {
        val owner = resolveOwner(request)
        if (owner == null) {
            activity.toast(CANCELLED_TOAST)
            return
        }
        val tab = request.tabId?.let { id -> owner.tabs.tabs.firstOrNull { it.id == id } } ?: owner.tabs.active
        if (owner.surface == null || (tab != null && (!tab.hydrated || tab.opening))) {
            pendingDelivery = request to bytes
            return
        }
        deliverNow(owner, request, bytes)
    }

    private fun deliverNow(owner: EditorPane, request: ActiveRequest, bytes: ByteArray) {
        activity.admitImage(owner, request.tabId) { surface ->
            surface.insertImageCentered(bytes, request.pageIndex, request.centerPt)
        }
    }

    private companion object {
        const val CAMERA_DIR = "camera"
        const val KEY_HAS_REQUEST = "imageInsert.hasRequest"
        const val KEY_PANE_INDEX = "imageInsert.paneIndex"
        const val KEY_TAB_ID = "imageInsert.tabId"
        const val KEY_HAS_PAGE = "imageInsert.hasPage"
        const val KEY_PAGE_INDEX = "imageInsert.pageIndex"
        const val KEY_HAS_CENTER = "imageInsert.hasCenter"
        const val KEY_CENTER_X = "imageInsert.centerX"
        const val KEY_CENTER_Y = "imageInsert.centerY"
        const val KEY_CAMERA_PATH = "imageInsert.cameraPath"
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
