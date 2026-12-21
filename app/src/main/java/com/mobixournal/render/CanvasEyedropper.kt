package com.mobixournal.render

import android.graphics.Bitmap
import java.io.Closeable

/** One sampled colour and its magnified smooth optical patch from the active canvas page. */
data class EyedropperSample(
    val argb: Int,
    val patch: Bitmap,
)

/**
 * Samples page pixels under a pointer on [DrawingSurfaceView] using [PageRegionRenderer] and a
 * per-page cached background bitmap so live drags stay responsive on both solid and PDF sheets.
 */
class CanvasEyedropperSampler(private val view: DrawingSurfaceView) : Closeable {
    private val bgCache = HashMap<Int, Bitmap?>()
    private var latestPatch: Bitmap? = null
    private var previousPatch: Bitmap? = null

    fun sample(viewX: Float, viewY: Float, patchSizePx: Int = 29): EyedropperSample? {
        val box = view.gestureBoxAt(viewX, viewY) ?: return null
        val xPt = box.toPtX(viewX, view.scrollX)
        val yPt = box.toPtY(viewY, view.scrollY)
        val magnifyScale = (box.scale * 2f).coerceAtLeast(0.5f)
        val halfSpanPt = patchSizePx / (2.0 * magnifyScale)
        val region = Bounds(
            left = xPt - halfSpanPt,
            top = yPt - halfSpanPt,
            right = xPt + halfSpanPt,
            bottom = yPt + halfSpanPt,
        )
        val bg = bgCache.getOrPut(box.index) { view.pageBitmapFor(box) }
        val bitmap = PageRegionRenderer.render(
            page = box.page,
            region = region,
            scale = magnifyScale,
            pageImage = bg,
            hiddenLayers = view.hiddenLayersFor(box),
        ) ?: return null
        val cx = (bitmap.width / 2).coerceIn(0, bitmap.width - 1)
        val cy = (bitmap.height / 2).coerceIn(0, bitmap.height - 1)
        val argb = bitmap.getPixel(cx, cy) or 0xFF000000.toInt()
        previousPatch?.let { if (!it.isRecycled) it.recycle() }
        previousPatch = latestPatch
        latestPatch = bitmap
        return EyedropperSample(argb = argb, patch = bitmap)
    }

    override fun close() {
        bgCache.clear()
        latestPatch?.let { if (!it.isRecycled) it.recycle() }
        previousPatch?.let { if (!it.isRecycled) it.recycle() }
        latestPatch = null
        previousPatch = null
    }
}
