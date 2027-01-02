package com.mobixournal.desktop.sheet

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ElementRef
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.Drawable
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.Managed
import org.jetbrains.skia.impl.Native
import org.jetbrains.skiko.SkiaLayer
import java.awt.Component
import java.awt.Container
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Resolved Skia [DirectContext] alongside its native pointer and ownership flag.
 * Borrowed contexts (from Skiko's `ContextHandler.context`) must NEVER be closed by callers.
 */
internal data class ResolvedContext(
    val ctx: DirectContext?,
    val ptr: Long,
    val owned: Boolean,
)

/**
 * Immutable snapshot of one frame's recorded pictures for deferred GPU playback via [Drawable].
 */
internal class DeferredFrame(
    val viewW: Int,
    val viewH: Int,
    val offsetX: Float,
    val offsetY: Float,
    val zoom: Float,
    val records: Int,
    val chunkRecords: Int,
    val underlayVersion: Int,
    val allowOffscreen: Boolean,
    val externalUnderlay: Picture?,
    val underlay: Picture?,
    val chunks: List<Picture>,
    val tails: List<Picture>,
) {
    fun replayInto(dest: Canvas) {
        externalUnderlay?.let { dest.drawPicture(it) }
        dest.save()
        dest.translate(offsetX, offsetY)
        dest.scale(zoom, zoom)
        underlay?.let { dest.drawPicture(it) }
        for (chunk in chunks) dest.drawPicture(chunk)
        for (tail in tails) dest.drawPicture(tail)
        dest.restore()
    }
}

/**
 * Bridge to the window's live [SkiaLayer] GPU [DirectContext] and a GPU-thread disposal queue.
 *
 * Skiko's `SkiaLayer.update$skiko` records Compose frames into a [PictureRecorder] and replays the
 * resulting picture onto the real Direct3D/OpenGL surface later on the GPU thread. This host hands
 * [PageSurfaceCache]'s deferred [Drawable] the borrowed [DirectContext] during playback and drains
 * retired GPU resources on that same thread.
 */
internal class SkiaGpuHost(private val findLayer: () -> SkiaLayer?) {

    @Volatile
    private var cachedLayer: SkiaLayer? = null

    private val pendingClose = ConcurrentLinkedQueue<Managed>()

    fun liveDirectContext(): Pair<DirectContext, Long>? {
        val layer = cachedLayer?.takeIf { it.isDisplayable } ?: findLayer()?.also { cachedLayer = it } ?: return null
        val redrawer = runCatching { redrawerGetter?.invoke(layer) }.getOrNull() ?: return null
        val handlerField = contextHandlerField(redrawer.javaClass) ?: return null
        val handler = runCatching { handlerField.get(redrawer) }.getOrNull() ?: return null
        val ctxField = handlerContextField ?: return null
        val ctx = runCatching { ctxField.get(handler) as? DirectContext }.getOrNull() ?: return null
        if (ctx.isClosed) return null
        val ptr = nativePtrOf(ctx)
        if (ptr == 0L) return null
        return ctx to ptr
    }

    fun enqueueClose(resource: Managed) {
        pendingClose.add(resource)
    }

    fun drainPendingCloses() {
        while (true) {
            val item = pendingClose.poll() ?: break
            runCatching { item.close() }
        }
    }

    private companion object {
        val redrawerGetter: Method? = runCatching {
            SkiaLayer::class.java.getMethod("getRedrawer\$skiko")
        }.getOrNull()

        val handlerContextField: Field? = runCatching {
            Class.forName("org.jetbrains.skiko.context.ContextHandler")
                .getDeclaredField("context")
                .apply { isAccessible = true }
        }.getOrNull()

        val handlerFields = ConcurrentHashMap<Class<*>, Field>()

        fun contextHandlerField(redrawerClass: Class<*>): Field? {
            handlerFields[redrawerClass]?.let { return it }
            val field = runCatching {
                var cls: Class<*>? = redrawerClass
                var found: Field? = null
                while (cls != null && found == null) {
                    found = runCatching { cls!!.getDeclaredField("contextHandler") }.getOrNull()
                    cls = cls.superclass
                }
                found?.apply { isAccessible = true }
            }.getOrNull() ?: return null
            handlerFields[redrawerClass] = field
            return field
        }
    }
}

/**
 * Caches the optional external PDF underlay as a Skia [Picture] on the EDT so deferred GPU
 * playback never invokes Compose/PDF drawing code on the GPU thread.
 */
internal class ExternalUnderlayCache(private val renderLock: Any) {
    private var pic: Picture? = null
    private var w = -1
    private var h = -1
    private var ox = Float.NaN
    private var oy = Float.NaN
    private var zoom = Float.NaN
    private var ver = Int.MIN_VALUE

    fun ensure(
        viewW: Int, viewH: Int, offsetX: Float, offsetY: Float, scale: Float, version: Int,
        density: Float, layoutDirection: LayoutDirection, draw: DrawScope.() -> Unit,
    ): Picture {
        val current = pic
        if (current != null && w == viewW && h == viewH && ox == offsetX && oy == offsetY && zoom == scale && ver == version) {
            return current
        }
        val rec = PictureRecorder()
        val c = rec.beginRecording(Rect.makeWH(viewW.toFloat(), viewH.toFloat()))
        CanvasDrawScope().draw(Density(density), layoutDirection, c.asComposeCanvas(), Size(viewW.toFloat(), viewH.toFloat()), draw)
        val fresh = rec.finishRecordingAsPicture()
        synchronized(renderLock) {
            pic?.close()
            pic = fresh
            w = viewW; h = viewH; ox = offsetX; oy = offsetY; zoom = scale; ver = version
        }
        return fresh
    }

    fun clear() {
        if (pic == null) return
        synchronized(renderLock) {
            pic?.close()
            pic = null
            w = -1; h = -1; ver = Int.MIN_VALUE
        }
    }
}

/**
 * Provides the window's [SkiaGpuHost] to [PagePicture] instances inside the desktop shell. */
internal val LocalSkiaGpuHost = staticCompositionLocalOf<SkiaGpuHost?> { null }

/** Finds the first [SkiaLayer] inside an AWT component subtree (breadth-first). */
internal fun findSkiaLayer(root: Component): SkiaLayer? {
    val queue = ArrayDeque<Component>()
    queue.add(root)
    while (queue.isNotEmpty()) {
        val current = queue.poll()
        if (current is SkiaLayer) return current
        if (current is Container) {
            for (child in current.components) queue.add(child)
        }
    }
    return null
}

/**
 * Viewport-sized offscreen Skia [Surface] cache owned by [PagePicture].
 *
 * Steady-state frames (live ink, hover ring, selection chrome) blit one pre-rasterised image instead
 * of replaying every vector [Picture] command on every frame. When the page receives an appended
 * stroke tail, only that new tail is stamped onto the existing surface and snapshotted again.
 *
 * On direct [Surface] canvases (e.g. unit tests) it caches synchronously. On deferred
 * [PictureRecorder] canvases (as used by Skiko's `SkiaLayer.update$skiko` on Windows D3D12/OpenGL),
 * when a [SkiaGpuHost] (or [deferredResolver]) is attached, it records a reusable Skia [Drawable]
 * that executes on the real GPU canvas during playback — backing the cache with a genuine GPU
 * render target and never falling back to CPU software rasterisation. Without a host, deferred
 * canvases replay vectors directly.
 */
internal class PageSurfaceCache(
    private val gpuHost: SkiaGpuHost? = null,
    private val renderLock: Any = Any(),
    private val deferredResolver: ((Canvas) -> ResolvedContext)? = null,
    private val resolveContext: (Canvas) -> ResolvedContext = { canvas ->
        val ctx = liveDirectContext(canvas)
        ResolvedContext(ctx, nativePtrOf(ctx), owned = true)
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

    private var deferredDrawable: CacheDrawable? = null
    private var pendingFrame: DeferredFrame? = null
    private var closed = false

    @Volatile
    var blits: Int = 0
        private set

    @Volatile
    var builds: Int = 0
        private set

    private inner class CacheDrawable(var boundsW: Int, var boundsH: Int) : Drawable() {
        override fun onGetBounds(): Rect = Rect.makeWH(boundsW.toFloat(), boundsH.toFloat())

        override fun onDraw(canvas: Canvas?) {
            val targetCanvas = canvas ?: return
            gpuHost?.drainPendingCloses()
            synchronized(renderLock) {
                if (closed) return
                val frame = pendingFrame ?: return
                if (!hasUnitMatrix(targetCanvas)) {
                    frame.replayInto(targetCanvas)
                    return
                }
                val resolved = resolveDeferredContext(targetCanvas)
                if (resolved == null || resolved.ctx == null) {
                    frame.replayInto(targetCanvas)
                    return
                }
                try {
                    drawWithContext(
                        native = targetCanvas,
                        ctx = resolved.ctx,
                        ctxPtr = resolved.ptr,
                        viewW = frame.viewW,
                        viewH = frame.viewH,
                        offsetX = frame.offsetX,
                        offsetY = frame.offsetY,
                        zoom = frame.zoom,
                        records = frame.records,
                        chunkRecords = frame.chunkRecords,
                        tails = frame.tails,
                        underlayVersion = frame.underlayVersion,
                        replayAll = { dest -> frame.replayInto(dest) },
                    )
                } finally {
                    if (resolved.owned) resolved.ctx.close()
                }
            }
        }
    }

    /**
     * Draw [frame] into [native]. Direct surfaces use the synchronous cache; deferred
     * [PictureRecorder] canvases emit a [Drawable] when a GPU host/resolver is present, or replay
     * directly otherwise so CPU software raster fallback never occurs.
     */
    fun drawDeferred(native: Canvas, frame: DeferredFrame) {
        if (!isDeferredPictureCanvas(native)) {
            drawOrReplay(
                native = native,
                viewW = frame.viewW,
                viewH = frame.viewH,
                offsetX = frame.offsetX,
                offsetY = frame.offsetY,
                zoom = frame.zoom,
                records = frame.records,
                chunkRecords = frame.chunkRecords,
                tails = frame.tails,
                allowOffscreen = frame.allowOffscreen,
                underlayVersion = frame.underlayVersion,
                replayAll = { dest -> frame.replayInto(dest) },
            )
            return
        }
        if (gpuHost == null && deferredResolver == null) {
            frame.replayInto(native)
            return
        }
        if (!frame.allowOffscreen || frame.viewW <= 0 || frame.viewH <= 0 ||
            frame.viewW.toLong() * frame.viewH.toLong() > MAX_SURFACE_PIXELS ||
            !hasUnitMatrix(native)
        ) {
            frame.replayInto(native)
            return
        }
        synchronized(renderLock) {
            if (closed) return
            pendingFrame = frame
            val drawable = deferredDrawable ?: CacheDrawable(frame.viewW, frame.viewH).also {
                deferredDrawable = it
            }
            if (drawable.boundsW != frame.viewW || drawable.boundsH != frame.viewH) {
                drawable.boundsW = frame.viewW
                drawable.boundsH = frame.viewH
                drawable.notifyDrawingChanged()
            }
            native.drawDrawable(drawable)
        }
    }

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
            drawWithContext(
                native = native,
                ctx = resolved.ctx,
                ctxPtr = resolved.ptr,
                viewW = viewW,
                viewH = viewH,
                offsetX = offsetX,
                offsetY = offsetY,
                zoom = zoom,
                records = records,
                chunkRecords = chunkRecords,
                tails = tails,
                underlayVersion = underlayVersion,
                replayAll = replayAll,
            )
        } finally {
            if (resolved.owned) resolved.ctx?.close()
        }
    }

    private fun resolveDeferredContext(canvas: Canvas): ResolvedContext? {
        deferredResolver?.let { return it(canvas) }
        val (ctx, ptr) = gpuHost?.liveDirectContext() ?: return null
        return ResolvedContext(ctx, ptr, owned = false)
    }

    private fun drawWithContext(
        native: Canvas,
        ctx: DirectContext?,
        ctxPtr: Long,
        viewW: Int,
        viewH: Int,
        offsetX: Float,
        offsetY: Float,
        zoom: Float,
        records: Int,
        chunkRecords: Int,
        tails: List<Picture>,
        underlayVersion: Int,
        replayAll: (Canvas) -> Unit,
    ) {
        trackStability(viewW, viewH, offsetX, offsetY, zoom, records, chunkRecords, underlayVersion)
        if (tryServeCached(native, ctxPtr, viewW, viewH, offsetX, offsetY, zoom, records, chunkRecords, underlayVersion, tails)) {
            return
        }
        // Wait for 2 identical frames before allocating/rebuilding so wheel/zoom bursts replay directly.
        if (stableFrames < SETTLE_FRAMES) {
            replayAll(native)
            return
        }
        val target = ensureSurface(ctx, ctxPtr, viewW, viewH)
        if (target == null) {
            invalidateLocked()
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
        synchronized(renderLock) { invalidateLocked() }
    }

    private fun invalidateLocked() {
        surfaceValid = false
        surfaceUnderlayVersion = Int.MIN_VALUE
        cachedTailCount = 0
        cachedLastTail = null
        retireResource(snapshot)
        snapshot = null
    }

    fun close() {
        synchronized(renderLock) {
            closed = true
            pendingFrame = null
            invalidateLocked()
            retireResource(surface)
            surface = null
            deferredDrawable?.let { d ->
                if (gpuHost != null) gpuHost.enqueueClose(d) else runCatching { d.close() }
            }
            deferredDrawable = null
            surfaceCtxPtr = 0L
            surfaceW = 0
            surfaceH = 0
            stableFrames = 0
            lastW = 0
            lastH = 0
            lastUnderlayVersion = Int.MIN_VALUE
        }
    }

    private fun retireResource(res: Managed?) {
        if (res == null) return
        if (surfaceCtxPtr != 0L && gpuHost != null) {
            gpuHost.enqueueClose(res)
        } else {
            runCatching { res.close() }
        }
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
        retireResource(snapshot)
        snapshot = runCatching { target.makeImageSnapshot() }.getOrNull()
        cachedTailCount = tails.size
        cachedLastTail = tails.lastOrNull()
    }

    private fun ensureSurface(ctx: DirectContext?, ctxPtr: Long, width: Int, height: Int): Surface? {
        val current = surface
        if (current != null && surfaceCtxPtr == ctxPtr && surfaceW == width && surfaceH == height) {
            return current
        }
        retireResource(snapshot)
        snapshot = null
        retireResource(current)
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
        return hasUnitMatrix(native)
    }

    private companion object {
        const val SETTLE_FRAMES = 2
        const val MAX_SURFACE_PIXELS = 4096L * 4096L

        val ownerGetter: Method? = runCatching {
            Canvas::class.java.getMethod("get_owner\$skiko")
        }.getOrNull()

        fun hasUnitMatrix(native: Canvas): Boolean {
            val mat = native.localToDeviceAsMatrix33.mat
            return mat[0] == 1f && mat[4] == 1f && mat[1] == 0f && mat[3] == 0f
        }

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
    }
}

private val nativePtrGetter: Method? = runCatching {
    Native::class.java.getMethod("get_ptr\$skiko")
}.getOrNull()

private fun nativePtrOf(ctx: DirectContext?): Long {
    if (ctx == null) return 0L
    return runCatching { nativePtrGetter?.invoke(ctx) as? Long }.getOrNull() ?: 0L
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
