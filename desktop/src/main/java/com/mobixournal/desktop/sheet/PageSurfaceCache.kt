package com.mobixournal.desktop.sheet

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ElementRef
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.Native
import java.lang.reflect.Method

/**
 * Resolved Skia [DirectContext] alongside its native pointer and ownership flag.
 * Borrowed contexts must never be closed by callers.
 */
internal data class ResolvedContext(
    val ctx: DirectContext?,
    val ptr: Long,
    val owned: Boolean,
)

/**
 * Viewport-sized offscreen Skia [Surface] cache owned by [PagePicture].
 *
 * Steady-state frames (live ink, hover ring, selection chrome) blit one pre-rasterised image instead
 * of replaying every vector [Picture] command on every frame. When the page receives an appended
 * stroke tail, only that new tail is stamped onto the existing surface and snapshotted again.
 *
 * Uses a GPU render target when the destination canvas belongs to a live [DirectContext] (via
 * Skiko's `get_owner$skiko` owner surface), and falls back to a raster surface only for software
 * [Surface] canvases (such as `ImageComposeScene` in tests). Deferred [PictureRecorder] canvases
 * (as used by Skiko's `SkiaLayer.update$skiko` on Windows D3D12) bypass offscreen caching so
 * [PagePicture] replays vectors directly on Skiko's GPU render thread — never touching the borrowed
 * `DirectContext` from the EDT and never falling back to CPU software rasterisation.
 */
internal class PageSurfaceCache(
    private val resolveContext: (Canvas) -> ResolvedContext = { canvas ->
        val ctx = liveDirectContext(canvas)
        ResolvedContext(ctx, nativePtr(ctx), owned = true)
    },
) {

    private var surface: Surface? = null
    private var snapshot: Image? = null
    private var surfaceCtxPtr: Long = 0L
    private var surfaceW = 0
    private var surfaceH = 0
    private var surfaceOx = Float.NaN
    private var surfaceOy = Float.NaN
    private var surfaceZoom = Float.NaN
    private var surfaceRecords = -1
    private var surfaceChunkRecords = -1
    private var surfaceUnderlayVersion = Int.MIN_VALUE
    private var cachedTailCount = 0
    private var cachedLastTail: Picture? = null
    private var surfaceValid = false

    private var lastW = 0
    private var lastH = 0
    private var lastOx = Float.NaN
    private var lastOy = Float.NaN
    private var lastZoom = Float.NaN
    private var lastRecords = -1
    private var lastChunkRecords = -1
    private var lastUnderlayVersion = Int.MIN_VALUE
    private var stableFrames = 0

    var blits: Int = 0
        private set

    var builds: Int = 0
        private set

    fun drawOrReplay(
        native: Canvas,
        viewW: Int,
        viewH: Int,
        offsetX: Float,
        offsetY: Float,
        zoom: Float,
        records: Int,
        chunkRecords: Int,
        tails: List<Picture>,
        allowOffscreen: Boolean,
        underlayVersion: Int = 0,
        replayAll: (Canvas) -> Unit,
    ) {
        if (!canCache(native, viewW, viewH, allowOffscreen)) {
            replayAll(native)
            return
        }

        val resolved = resolveContext(native)
        try {
            trackStability(viewW, viewH, offsetX, offsetY, zoom, records, chunkRecords, underlayVersion)
            if (tryServeCached(native, resolved.ptr, viewW, viewH, offsetX, offsetY, zoom, records, chunkRecords, underlayVersion, tails)) {
                return
            }

            // Wait for 2 identical frames before allocating/rebuilding so wheel/zoom bursts replay directly.
            if (stableFrames < SETTLE_FRAMES) {
                replayAll(native)
                return
            }

            val target = ensureSurface(resolved.ctx, resolved.ptr, viewW, viewH)
            if (target == null) {
                invalidate()
                replayAll(native)
                return
            }
            val sc = target.canvas
            sc.save()
            sc.resetMatrix()
            sc.clear(0x00000000)
            replayAll(sc)
            sc.restore()

            surfaceOx = offsetX
            surfaceOy = offsetY
            surfaceZoom = zoom
            surfaceRecords = records
            surfaceChunkRecords = chunkRecords
            surfaceUnderlayVersion = underlayVersion
            surfaceValid = true
            builds++
            refreshSnapshot(target, tails)
            val img = snapshot
            if (img != null) {
                native.drawImage(img, 0f, 0f)
                blits++
            } else {
                replayAll(native)
            }
        } finally {
            if (resolved.owned) resolved.ctx?.close()
        }
    }

    private fun trackStability(
        viewW: Int, viewH: Int, offsetX: Float, offsetY: Float, zoom: Float,
        records: Int, chunkRecords: Int, underlayVersion: Int,
    ) {
        val sameRequest = viewW == lastW && viewH == lastH &&
            offsetX == lastOx && offsetY == lastOy && zoom == lastZoom &&
            records == lastRecords && chunkRecords == lastChunkRecords &&
            underlayVersion == lastUnderlayVersion
        if (sameRequest) {
            stableFrames++
        } else {
            lastW = viewW; lastH = viewH
            lastOx = offsetX; lastOy = offsetY; lastZoom = zoom
            lastRecords = records; lastChunkRecords = chunkRecords
            lastUnderlayVersion = underlayVersion
            stableFrames = 1
        }
    }

    private fun tryServeCached(
        native: Canvas, ctxPtr: Long, viewW: Int, viewH: Int,
        offsetX: Float, offsetY: Float, zoom: Float,
        records: Int, chunkRecords: Int, underlayVersion: Int,
        tails: List<Picture>,
    ): Boolean {
        val matchesBase = surfaceValid && surface != null && surfaceCtxPtr == ctxPtr &&
            surfaceW == viewW && surfaceH == viewH &&
            surfaceOx == offsetX && surfaceOy == offsetY && surfaceZoom == zoom &&
            surfaceRecords == records && surfaceChunkRecords == chunkRecords &&
            surfaceUnderlayVersion == underlayVersion
        if (!matchesBase) return false
        val target = surface!!
        val sameTail = tails.size == cachedTailCount && tails.lastOrNull() === cachedLastTail
        if (sameTail && snapshot != null) {
            native.drawImage(snapshot!!, 0f, 0f)
            blits++
            return true
        }
        val tailPrefixOk = tails.size > cachedTailCount &&
            (cachedTailCount == 0 || tails[cachedTailCount - 1] === cachedLastTail)
        if (!tailPrefixOk) return false
        stampTails(target.canvas, tails, cachedTailCount, offsetX, offsetY, zoom)
        refreshSnapshot(target, tails)
        native.drawImage(snapshot!!, 0f, 0f)
        blits++
        return true
    }

    fun invalidate() {
        surfaceValid = false
        surfaceUnderlayVersion = Int.MIN_VALUE
        cachedTailCount = 0
        cachedLastTail = null
        snapshot?.close()
        snapshot = null
    }

    fun close() {
        invalidate()
        surface?.close()
        surface = null
        surfaceCtxPtr = 0L
        surfaceW = 0
        surfaceH = 0
        stableFrames = 0
        lastW = 0
        lastH = 0
        lastUnderlayVersion = Int.MIN_VALUE
    }

    private fun stampTails(
        canvas: Canvas,
        tails: List<Picture>,
        fromIndex: Int,
        offsetX: Float,
        offsetY: Float,
        zoom: Float,
    ) {
        canvas.save()
        canvas.resetMatrix()
        canvas.translate(offsetX, offsetY)
        canvas.scale(zoom, zoom)
        for (i in fromIndex until tails.size) {
            canvas.drawPicture(tails[i])
        }
        canvas.restore()
    }

    private fun refreshSnapshot(target: Surface, tails: List<Picture>) {
        snapshot?.close()
        snapshot = runCatching { target.makeImageSnapshot() }.getOrNull()
        cachedTailCount = tails.size
        cachedLastTail = tails.lastOrNull()
    }

    private fun ensureSurface(ctx: DirectContext?, ctxPtr: Long, width: Int, height: Int): Surface? {
        val current = surface
        if (current != null && surfaceCtxPtr == ctxPtr && surfaceW == width && surfaceH == height) {
            return current
        }
        snapshot?.close()
        snapshot = null
        current?.close()
        surface = null
        surfaceCtxPtr = 0L
        val created = runCatching {
            val info = ImageInfo.makeN32Premul(width, height)
            if (ctx != null) {
                Surface.makeRenderTarget(ctx, true, info)
            } else {
                Surface.makeRasterN32Premul(width, height)
            }
        }.getOrNull() ?: return null
        surface = created
        surfaceCtxPtr = ctxPtr
        surfaceW = width
        surfaceH = height
        return created
    }

    private fun canCache(native: Canvas, viewW: Int, viewH: Int, allowOffscreen: Boolean): Boolean {
        if (!allowOffscreen) return false
        if (viewW <= 0 || viewH <= 0) return false
        if (viewW.toLong() * viewH.toLong() > MAX_SURFACE_PIXELS) return false
        if (isDeferredPictureCanvas(native)) return false
        val mat = native.localToDeviceAsMatrix33.mat
        return mat[0] == 1f && mat[4] == 1f && mat[1] == 0f && mat[3] == 0f
    }

    private companion object {
        const val SETTLE_FRAMES = 2
        const val MAX_SURFACE_PIXELS = 4096L * 4096L

        val ownerGetter: Method? = runCatching {
            Canvas::class.java.getMethod("get_owner\$skiko")
        }.getOrNull()

        val ptrGetter: Method? = runCatching {
            Native::class.java.getMethod("get_ptr\$skiko")
        }.getOrNull()

        fun isDeferredPictureCanvas(native: Canvas): Boolean {
            val getter = ownerGetter ?: return false
            val owner = runCatching { getter.invoke(native) }.getOrNull() ?: return false
            return owner is PictureRecorder
        }

        fun liveDirectContext(native: Canvas): DirectContext? {
            val getter = ownerGetter ?: return null
            val owner = runCatching { getter.invoke(native) }.getOrNull() ?: return null
            val ownerSurface = owner as? Surface ?: return null
            if (ownerSurface.isClosed) return null
            val ctx = runCatching { ownerSurface.recordingContext }.getOrNull() ?: return null
            if (ctx.isClosed) {
                ctx.close()
                return null
            }
            return ctx
        }

        fun nativePtr(ctx: DirectContext?): Long {
            if (ctx == null) return 0L
            return runCatching { ptrGetter?.invoke(ctx) as? Long }.getOrNull() ?: 0L
        }
    }
}

/**
 * Returns `true` when any visible, non-skipped element on [page] uses `BlendMode.Multiply`
 * (highlighter strokes), so an offscreen surface over an external PDF underlay must bypass caching
 * rather than multiplying against transparent pixels.
 */
internal fun pageHasMultiplyInk(
    page: Page,
    hiddenLayers: Set<Int>,
    skip: Element?,
    skipRefs: Set<ElementRef>,
): Boolean {
    for ((li, layer) in page.layers.withIndex()) {
        if (li in hiddenLayers) continue
        val els = layer.elements
        for (ei in els.indices) {
            val el = els[ei]
            if (el === skip) continue
            if (skipRefs.isNotEmpty() && ElementRef(li, ei) in skipRefs) continue
            if (el is Stroke && el.tool == Tool.HIGHLIGHTER) return true
        }
    }
    return false
}
