package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Stroke
import java.io.File
import java.util.concurrent.Executors

/** Snapshot key identifying a PDF text selection range on a page. */
internal data class PdfSelectionKey(
    val page: Int,
    val anchor: Int,
    val focus: Int,
    val anchorChar: Int,
    val focusChar: Int,
)

/** Snapshot of a tapped existing PDF annotation exported from canvas to Compose chrome. */
data class PdfAnnotationOverlay(
    val pageIndex: Int,
    val layerIndex: Int,
    val elementIndex: Int,
    val kind: PdfAnnotationKind,
    val colorArgb: Int,
    val screenRect: android.graphics.RectF,
)

/**
 * Owns all PDF text selection, quick-colour override, multi-tap tracking, toast feedback,
 * tapped annotation editing, and asynchronous `.mobix` PDF resolution state for a [DrawingSurfaceView].
 *
 * Kept in its own file (outside `DrawingSurface*.kt` and without mutable `var`s on the view itself)
 * so [PackageStructureTest] file and mutable-member ceilings stay respected.
 */
internal class CanvasPdfText {
    var selecting: Boolean = false
    var page: Int = -1
    var anchor: Int = -1
    var focus: Int = -1
    var anchorChar: Int = -1
    var focusChar: Int = -1

    /** Currently selected existing annotation for Tap-to-Edit, or null. */
    var activeAnnotation: PdfAnnotationMatch? = null
    var activeAnnotationPage: Int = -1
    var onAnnotationEditChanged: ((PdfAnnotationOverlay?) -> Unit)? = null

    /** Quick-pick swatch colour ARGB override, or null to use the user's pen/highlighter colour. */
    var quickColor: Int? = null

    /** Strokes applied per style during the current PDF text selection session for toggle/recolour. */
    var appliedSelectionKey: PdfSelectionKey? = null
    val appliedSelectionStrokes = LinkedHashMap<PdfAnnotationKind, List<Stroke>>()

    /** Callback used to show in-app glass toasts instead of system Toast popups. */
    var onToast: ((String) -> Unit)? = null

    /** Called on the main thread when a `.mobix` bundled PDF finishes resolving on a worker thread. */
    var onResolvedPdfFile: ((File) -> Unit)? = null

    /** Per-view listener registered with the shared [PdfPageCache] so Split View panes stay independent. */
    var pdfPageReadyListener: (() -> Unit)? = null

    /** Listener registered with [MlKitInkEngine], removed on surface teardown to prevent leaks. */
    var modelReadyListener: (() -> Unit)? = null

    /** Bundled/external asset keys known missing so frames don't retry resolving endlessly. */
    val unavailableAssets = HashSet<String>()

    /** Assets currently being extracted asynchronously off the UI thread. */
    val resolvingAssets = HashSet<String>()

    /** Multi-tap tracker for Hand mode double-tap (word) and triple-tap (line) selection. */
    private var lastTapMs = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private var tapStreak = 0

    fun recordHandTap(nowMs: Long, xPx: Float, yPx: Float, windowMs: Long, slopPx: Float): Int {
        val consecutive = lastTapMs != 0L &&
            nowMs - lastTapMs in 0..windowMs &&
            kotlin.math.hypot((xPx - lastTapX).toDouble(), (yPx - lastTapY).toDouble()) <= slopPx
        tapStreak = if (consecutive) (tapStreak % 3) + 1 else 1
        lastTapMs = nowMs
        lastTapX = xPx
        lastTapY = yPx
        return tapStreak
    }

    fun clearSelection() {
        selecting = false
        page = -1
        anchor = -1
        focus = -1
        anchorChar = -1
        focusChar = -1
        quickColor = null
        appliedSelectionKey = null
        appliedSelectionStrokes.clear()
    }

    fun clearAnnotation() {
        activeAnnotation = null
        activeAnnotationPage = -1
    }

    fun clearResolution() {
        unavailableAssets.clear()
        resolvingAssets.clear()
    }

    internal companion object {
        val resolveWorker = Executors.newSingleThreadExecutor { r ->
            Thread(r, "mobix-pdf-resolve").apply { isDaemon = true }
        }
    }
}

internal fun DrawingSurfaceView.registerSurfaceListeners() {
    val listener = { search.invalidate() }
    pdfTextState.modelReadyListener = listener
    MlKitInkEngine.addOnModelReadyListener(listener)
}

internal fun DrawingSurfaceView.abortLiveInteractions(
    resetSplineDraft: Boolean,
    stopMomentum: Boolean,
    dismissHud: Boolean = true,
) {
    if (dismissHud && hud != null) dismissRadialHud(commit = false)
    if (stopMomentum) {
        momentum.stop()
        cancelZoomAnimation()
    }
    scroll.stopAutoScroll()
    holdSnap.reset()
    lowLatency.clearPrediction()
    cancelPdfTextPress()
    cancelSelectionDrag()
    taps.cancelHand()
    taps.clearPendingLiving()
    multiTap.reset()
    session.abort()
    ink.drop()
    shapeDraft.finish()
    if (resetSplineDraft) splineDraft.reset() else splineDraft.cancelDrag()
    gestures.reset()
    vspace.reset()
    guideDrag.end(null)
    scroll.active = false
    erasing = false
    placing = false
    backgroundSelecting = false
    textSelecting = false
    textHandleDrag.grab = null
}

internal fun DrawingSurfaceView.clearPageIndexedState() {
    gestures.clearSelection()
    reportSelectionRect()
    clearBackgroundRegion()
    clearTextSelection()
    clearActivePdfAnnotation()
    if (splineDraft.active) splineDraft.reset()
    guideDrag.end(null)
    if (guideDrag.pose != null && pageSource.pageCount > 0 && guideDrag.page >= pageSource.pageCount) {
        guideDrag.page = pageSource.pageCount - 1
    }
}

internal fun DrawingSurfaceView.finishHistoryMove() {
    abortLiveInteractions(resetSplineDraft = true, stopMomentum = true)
    gestures.clearSelection()
    reportSelectionRect()
    clearBackgroundRegion()
    clearTextSelection()
    clearActivePdfAnnotation()
    resetPageWindow()
    onPageCountChanged?.invoke(pageSource.pageCount)
    relayout()
    viewport.clamp()
    render()
    onLayersChanged?.invoke()
    notifyHistory()
}

internal fun DrawingSurfaceView.teardownSurface() {
    resetHeldBarrelTool()
    abortLiveInteractions(resetSplineDraft = false, stopMomentum = true, dismissHud = false)
    clearZoomAnimator()
    clearRadialHudAnimator()
    pdfTextState.modelReadyListener?.let(MlKitInkEngine::removeOnModelReadyListener)
    pdfTextState.modelReadyListener = null
    search.close()
    choreographer.removeFrameCallback(paintCallback)
    paintPosted = false
    setPdfSource(null)
    closeImageSourceIfInitialized()
    inkCache.close()
    lowLatency.clearPrediction()
    elementRenderer.close()
}

internal fun DrawingSurfaceView.bindPdfSource(source: PdfPageCache?) {
    // A view holds exactly one claim on its cache ([PdfPageCache.shared] is refcounted), so being
    // handed the one it already has means giving the surplus claim straight back.
    if (source === pdfSource) {
        if (source != null && source.isShared) source.close()
        return
    }
    pdfSource?.let { old ->
        pdfTextState.pdfPageReadyListener?.let { old.removeOnPageReadyListener(it) }
        old.clearHolder(this)
        old.close()
    }
    pdfSource = source
    if (source != null) {
        val listener = pdfTextState.pdfPageReadyListener
            ?: { requestRender() }.also { pdfTextState.pdfPageReadyListener = it }
        source.addOnPageReadyListener(listener)
    }
}

/**
 * Return the already-open [PdfPageCache] for [background] without blocking `paint()`. When a paged
 * `.mobix` archive hasn't resolved the PDF file yet, kicks off a background read on [CanvasPdfText.resolveWorker]
 * and notifies [CanvasPdfText.onResolvedPdfFile] + triggers `requestRender()` once ready.
 */
internal fun DrawingSurfaceView.resolvePdfSourceAsync(background: Background.Pdf): PdfPageCache? {
    pdfSource?.let { return it }
    val resolver = backgroundResolver ?: return null
    val cacheKey = background.bundledAsset ?: background.filename ?: return null
    if (cacheKey in pdfTextState.unavailableAssets) return null
    if (pdfTextState.resolvingAssets.add(cacheKey)) {
        CanvasPdfText.resolveWorker.execute {
            val file = runCatching { resolver.file(background) }.getOrNull()
            post {
                pdfTextState.resolvingAssets.remove(cacheKey)
                if (backgroundResolver !== resolver) return@post
                if (file != null && file.isFile) {
                    setPdfSource(PdfPageCache.shared(file))
                    pdfTextState.onResolvedPdfFile?.invoke(file)
                } else {
                    pdfTextState.unavailableAssets += cacheKey
                    reportMissingBackgrounds()
                }
                requestRender()
            }
        }
    }
    return null
}

/** Whether [box]'s PDF background is known unavailable (either missing in archive or unresolved with no resolver). */
internal fun DrawingSurfaceView.isPdfUnavailableFor(box: PageBox): Boolean {
    val bg = box.page.background as? Background.Pdf ?: return false
    if (pdfSource != null) return false
    val key = bg.bundledAsset ?: bg.filename
    if (key != null && key in pdfTextState.unavailableAssets) return true
    return backgroundResolver == null
}

/** Screen-space box around the active selection's focus handle dot, used by `TextSelectionAnchor` to avoid covering it. */
internal var DrawingSurfaceView.textSelecting: Boolean
    get() = pdfTextState.selecting
    set(value) { pdfTextState.selecting = value }

internal var DrawingSurfaceView.textSelPage: Int
    get() = pdfTextState.page
    set(value) { pdfTextState.page = value }

internal var DrawingSurfaceView.textSelAnchor: Int
    get() = pdfTextState.anchor
    set(value) { pdfTextState.anchor = value }

internal var DrawingSurfaceView.textSelFocus: Int
    get() = pdfTextState.focus
    set(value) { pdfTextState.focus = value }

internal fun DrawingSurfaceView.textSelectionFocusHandleBox(): PdfBarBox? {
    val index = pdfTextIndex ?: return null
    if (!hasTextSelection()) return null
    val box = layout.boxes.getOrNull(textSelPage) ?: return null
    val sheet = textSelectionSheet() ?: return null
    val point = PdfTextHandles.points(index, currentTextRange(sheet))
        .lastOrNull { it.word == pdfTextState.focus } ?: return null
    val dot = PdfTextHandles.screen(
        point,
        box.scale.toDouble(),
        (box.leftPx - scrollX).toDouble(),
        (box.topPx - scrollY).toDouble(),
    )
    val r = PdfTextHandles.drawnRadiusPx(resources.displayMetrics.density)
    return PdfBarBox(dot.x - r, dot.topY.coerceAtMost(dot.y - r), dot.x + r, dot.y + r * 1.65f)
}
