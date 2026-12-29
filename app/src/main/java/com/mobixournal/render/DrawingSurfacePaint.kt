/**
 * [DrawingSurfaceView]'s render loop and every brush stroke it puts on the canvas: the frame pacing
 * (`requestRender`/`render`), the page compositing pass (`paint` and its background/PDF-tile
 * helpers), and the chrome overlays drawn on top — selection, guide, page drag, eraser tip, hover
 * and the marquee band. Kept out of the view class itself so the surface stays a manageable size;
 * these are extensions on the view and read its state directly.
 */
package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Choreographer
import android.view.SurfaceHolder
import com.mobixournal.render.CanvasChrome.Companion.HANDLE_DRAW_PX
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Tool
import kotlin.math.max
import kotlin.math.min

internal fun DrawingSurfaceView.relayout() = relayoutFor(width, height)

/**
 * Ask for one redraw from a background thread, collapsing a burst into a single frame. Several
 * tiles of the same pan often finish within one frame's time; posting a [render] for each would
 * repaint the whole viewport that many times over.
 */
internal fun DrawingSurfaceView.requestRender() {
    if (renderPosted.getAndSet(true)) return
    post {
        renderPosted.set(false)
        render()
    }
}

/**
 * Ask for a repaint at the next display frame, collapsing everything asked for in between into
 * one [paint].
 *
 * Painting is **never** done straight from an input handler. A stylus/touch digitiser reports
 * far faster than the display refreshes (240 Hz against 120 Hz on the large tablets), so a
 * synchronous paint per event posts two or more buffers per vsync. The compositor latches
 * whichever happens to be newest at each vsync, so the position it shows walks back and forth
 * between samples instead of advancing — the flicker seen when zoomed in on a big screen, where
 * a paint is slow enough to keep several buffers in flight. Pacing to the [Choreographer] posts
 * exactly one buffer per vsync, in phase, so every frame shown is the newest state.
 */
internal fun DrawingSurfaceView.render() {
    // A glide already paints once per vsync from [MomentumDriver]; posting a second callback for the
    // same frame would post two buffers per vsync and bring back exactly the buffer-walk flicker
    // above. This is the common case when zoomed in and panning: every PDF tile that lands calls
    // back into [requestRender] mid-fling. Whatever asked for this repaint is shown by the glide's
    // own frame anyway, so dropping the request loses nothing.
    if (paintPosted || momentum.isFlinging) return
    paintPosted = true
    choreographer.postFrameCallback(paintCallback)
}

/**
 * Lock the surface for one frame, preferring the **GPU** canvas.
 *
 * [SurfaceHolder.lockCanvas] hands back a *software* canvas: every pixel of the window is
 * rasterised and blended on the CPU, so a frame costs time proportional to the window's pixel
 * area no matter how little is on the page. On a large tablet that is several million pixels a
 * frame, which is why flicking pages full-screen crawls while the identical gesture in a
 * split-screen (half the pixels) stays smooth. [SurfaceHolder.lockHardwareCanvas] records the
 * same draw calls and replays them on the GPU, where fill rate is essentially free and the
 * cached page bitmaps become plain textured blits.
 *
 * Falls back to the software canvas if the hardware one is unavailable (no GL context, an
 * emulator without a working renderer), so the view still paints rather than going black.
 */
internal fun DrawingSurfaceView.lockCanvasForFrame(): Canvas? =
    try {
        holder.lockHardwareCanvas()
    } catch (_: IllegalStateException) {
        null
    } ?: holder.lockCanvas()

internal fun DrawingSurfaceView.paint() {
    if (paintPosted) { choreographer.removeFrameCallback(paintCallback); paintPosted = false }
    if (!holder.surface.isValid) return
    val canvas = lockCanvasForFrame() ?: return
    val frameStarted = System.nanoTime()
    // Both the page stack and the surface's buffer have to describe the frame being drawn, and a pane
    // resized a frame ago can disagree on either: the stack is rebuilt for the view's extent, and a
    // locked buffer that is not that size makes this a tentative frame — one more is asked for once
    // the surface has settled (`DrawingSurfaceResize.kt`). Without the second half, a divider drag
    // left the pane showing a cropped copy of the frame drawn for the old width.
    // Kept for the diagnostics line: what the frame *started* with, before the correction below — the state
    // in which a frame draws the page fitted to the old extent is exactly the one worth seeing.
    val viewportBefore = viewport.viewWidth.toInt()
    val stackStale = viewport.viewWidth != width.toFloat() || viewport.viewHeight != height.toFloat()
    if (stackStale) relayoutPreservingAnchor(width, height)
    val provisional = stackStale || canvas.width != width || canvas.height != height
    // The pen-diagnostics panel's extent line; nothing at all unless the panel is open.
    reportFrameExtent(
        canvas.width, canvas.height, provisional, viewportBefore, stackStale,
        pageWidth = layout.boxes.firstOrNull()?.widthPx?.toInt() ?: 0,
        scrollX = scrollX.toInt(),
    )
    try {
        canvas.drawColor(chrome.backdropColor)
        val visible = layout.visible(scrollY, height.toFloat())
        if (!deferRaster()) retainPdfPins(visible)
        for (box in visible) {
            val tiles = pdfTilesFor(box)
            BackgroundRenderer.draw(
                canvas, box, scrollX, scrollY, pageBitmapFor(box, tiles), tiles,
                width.toFloat(), height.toFloat(),
                pdfUnavailable = isPdfUnavailableFor(box),
            )
            drawPageElements(canvas, box)
            drawPageOutline(canvas, box)
            drawBookmarkFlag(canvas, box)
        }
        if (!deferRaster()) {
            inkCache.retain(retainedAround(visible, layout.boxes.size), visible.mapTo(HashSet()) { it.index })
            prefetchAround(visible)
        }
        drawSearchHighlights(canvas)
        drawCurrent(canvas); drawSplineDraft(canvas)
        // The pins a shape gesture has caught, lit like a live move's target: what the wire or the placed
        // part will join, visible while the hand is still down.
        if (shapeDraft.active) drawShapeMagnetTargets(canvas)
        // Where a wire or a component can actually land, while a connector is armed.
        drawCircuitPins(canvas)
        drawTextSelection(canvas)
        drawActivePdfAnnotationOutline(canvas)
        selection?.let { drawSelectionBox(canvas, it) }
        if (backgroundSelecting) drawBackgroundSelectBand(canvas) else drawBackgroundRegion(canvas)
        if (gestures.banding) drawBand(canvas)
        if (vspace.active) drawVerticalSpaceGuide(canvas)
        drawGuide(canvas)
        if (erasing) drawEraserTip(canvas, eraseX, eraseY)
        if (hovering && showHover && ink.current == null && !erasing) {
            if (erasesNow()) drawEraserTip(canvas, hoverX, hoverY) else drawHover(canvas)
        }
        // Last, so the ring is never covered by a hover dot or a preview: the pen is pointing *at*
        // it (`DrawingSurfaceHud.kt` owns when it is open).
        drawRadialHud(canvas)
    } finally {
        holder.unlockCanvasAndPost(canvas)
        if (!firstFrameNotified && layout.boxes.isNotEmpty()) { firstFrameNotified = true; onFirstFrameDrawn?.invoke() }
        reportFrame(System.nanoTime() - frameStarted)
    }
    // A frame drawn into a buffer the surface is about to outgrow must not be the last one: once the
    // platform has resized the surface, paint again for the settled size.
    if (provisional) repaintWhenSurfaceSettles()
    if (!viewport.chromeAnimating) {
        reportCurrentPage()
        reportScroll()
        reportSelectionRect()
        reportTextSelectionRect()
    }
    reportMissingBackgrounds()
}

/**
 * One line per second of painting into the pen-diagnostics panel, when that panel is on.
 *
 * The paint's own elapsed time, not the frame interval: the wait for the next vsync is the display's, and a
 * number that included it would never say whether *this* code is the slow part. The panel's own coalescing
 * ([DrawingSurfaceView.postPenLogFlush]) already keeps a burst of events down to one push per UI pass.
 */
private fun DrawingSurfaceView.reportFrame(elapsedNanos: Long) {
    diagnostics.frame(elapsedNanos / 1e6, inkCache.rasters)
}

/**
 * Tell the host about any background a page asked for and could not have, once each.
 *
 * The ask happens here, in the frame that needs the bytes, which for a `.mobix` can be long after the
 * open: a page's bundled picture is adopted when the page is read, and a page the archive does not hold
 * the bytes for draws its bare sheet. Reported **after** the frame is posted rather than inside it, so
 * the message never delays the drawing it is about, and drained so the same reference is said once
 * ([BackgroundResolver.drainMissing]). A document whose backgrounds resolved at open reports them at
 * open instead, which is why this stays silent when there is no resolver.
 */
internal fun DrawingSurfaceView.reportMissingBackgrounds() {
    val missing = backgroundResolver?.drainMissing().orEmpty()
    if (missing.isEmpty()) return
    onMissingBackground?.invoke(missing)
}

/**
 * The picture to blit behind [box] — the rasterised PDF page for a `pdf` background, the decoded
 * image for a `pixmap` one, null for anything else (the renderer then draws sheet and ruling).
 * Both caches fill asynchronously, so this never stalls a frame.
 */
internal fun DrawingSurfaceView.deferRaster(): Boolean = viewport.chromeAnimating || scroll.pinching

internal fun DrawingSurfaceView.hiddenLayersFor(box: PageBox): Set<Int> =
    if (hiddenLayers.isEmpty()) emptySet() else box.page.layers.indices.filterTo(HashSet()) { isLayerHidden(box.index, it) }

internal fun DrawingSurfaceView.pageBitmapFor(box: PageBox, tiles: List<PdfTile> = emptyList()): Bitmap? {
    val width = box.widthPx.toInt()
    val defer = deferRaster()
    return when (val bg = box.page.background) {
        is Background.Pdf -> pdfSourceFor(bg)?.let {
            if (defer || tiles.isNotEmpty()) it.requestCachedOnly(bg.pageNo, width) else it.request(bg.pageNo, width, holder = this)
        }
        is Background.Pixmap -> if (defer) imageSource.requestCachedOnly(bg.filename, width) else imageSource.request(bg.filename, width)
        else -> null
    }
}

/**
 * The rasterised sheet of a `pdf`-backed page at [targetWidthPx], for a picture that stands for the
 * page — the lateral page list's preview.
 *
 * The same cache the canvas draws from answers, so a preview is the sheet the editor shows rather than
 * a blank card. A thumbnail asks for a width nothing else has yet, which is the one case [PdfPageCache.request]
 * rasterises inline; that is a single small page, and it is what makes the preview immediate.
 */
internal fun DrawingSurfaceView.pdfSheetFor(background: Background.Pdf, targetWidthPx: Int): Bitmap? =
    pdfSourceFor(background)?.render(background.pageNo, targetWidthPx)

/**
 * The rasteriser for [background]'s PDF page: the one the document handed over, or the one its own
 * resolved local copy makes the first time a page needs it.
 *
 * A `.mobix` opened page by page has no PDF file at load time — which PDF the document uses is
 * written in the page that names it — so the cache is opened here, on the frame that first draws
 * such a page. Every other document sets its source at load, and this is then the identity.
 */
internal fun DrawingSurfaceView.pdfSourceFor(background: Background.Pdf): PdfPageCache? =
    resolvePdfSourceAsync(background)

/**
 * Open the bytes a `pixmap` background's `filename` points at. The local copy the loader made
 * ([setImageSources]) wins whenever there is one — it is the only form that works for a picture
 * bundled in a ZIP package or living beside the `.xopp`, and it outlives the grant the original
 * was opened under. Otherwise the reference is opened directly: a `content://` URI through the
 * resolver, a plain path off disk (what a desktop-written `.xopp` carries).
 */
internal fun DrawingSurfaceView.openBackgroundImage(reference: String): java.io.InputStream? = runCatching {
    imageBackgrounds[reference]?.takeIf { it.isFile }?.let { return@runCatching it.inputStream() }
    if (reference.contains("://")) {
        context.contentResolver.openInputStream(android.net.Uri.parse(reference))
    } else {
        java.io.File(reference).takeIf { it.isFile }?.inputStream()
    }
}.getOrNull()

/**
 * The full-resolution tiles for the visible part of a `pdf`-backed page, drawn over the
 * (upscaled) whole-page bitmap. Empty until the zoom passes the whole-page raster ceiling, so
 * normal reading costs exactly what it did before. Like [pageBitmapFor] this never blocks: a tile
 * that isn't cached yet is queued and arrives on a later frame.
 */
internal fun DrawingSurfaceView.pdfTilesFor(box: PageBox): List<PdfTile> {
    val bg = box.page.background as? Background.Pdf ?: return emptyList()
    val src = pdfSourceFor(bg) ?: return emptyList()
    if (box.widthPx <= 0f || box.heightPx <= 0f) return emptyList()
    val x = scrollX - box.leftPx
    val y = scrollY - box.topPx
    return src.requestTiles(
        bg.pageNo, box.widthPx.toInt(),
        (x / box.widthPx).coerceIn(0f, 1f),
        (y / box.heightPx).coerceIn(0f, 1f),
        ((x + width) / box.widthPx).coerceIn(0f, 1f),
        ((y + height) / box.heightPx).coerceIn(0f, 1f),
        queueMissing = !deferRaster(), holder = this,
    )
}

/**
 * Tell the PDF cache which pages are still on screen, so it stops protecting the tiles of pages
 * we have scrolled past. Uses the PDF page numbers, the same key [pdfTilesFor] pins under.
 */
internal fun DrawingSurfaceView.retainPdfPins(visible: List<PageBox>) {
    val src = pdfSource ?: return
    src.retain(visible.mapNotNullTo(HashSet()) { (it.page.background as? Background.Pdf)?.pageNo }, holder = this)
}

/** Warm PDF, ink, and lazy `.mobix` page caches outside the viewport without blocking on UI thread. */
internal fun DrawingSurfaceView.prefetchAround(visible: List<PageBox>) {
    if (visible.isEmpty()) return
    val first = visible.first().index
    val last = visible.last().index
    pageSource.prefetch(listOf(first - 2, first - 1, last + 1, last + 2))
    for (i in intArrayOf(first - 1, last + 1)) {
        val box = layout.boxes.getOrNull(i) ?: continue
        val loaded = pageSource.loadedPage(i) ?: continue
        if (pdfSource != null) {
            (loaded.background as? Background.Pdf)?.let { pdfSourceFor(it)?.prefetch(it.pageNo, box.widthPx.toInt()) }
        }
        if (inkCacheUsable && !scroll.pinching) inkCache.prefetch(box, hiddenLayersFor(box))
    }
}

/**
 * Trace a hairline around the sheet, just inside its edge.
 *
 * The surround is painted the same colour as the app's bars (see `rememberChromeColor`), which on a light
 * theme means a near-white desk under a near-white page — the sheet would only be findable by its ruling.
 * The outline is the page's own boundary rather than an added frame, so it is drawn *inset* by half a pixel
 * and never covers the outermost ruling line.
 */
internal fun DrawingSurfaceView.drawPageOutline(canvas: Canvas, box: PageBox) {
    val left = box.toViewX(0.0, scrollX)
    val top = box.toViewY(0.0, scrollY)
    val rect = chrome.pageOutlineRect
    rect.set(left + 0.5f, top + 0.5f, left + box.widthPx - 0.5f, top + box.heightPx - 0.5f)
    canvas.drawRect(rect, chrome.pageOutline)
}

/**
 * The coloured **flag** of a bookmarked page: a small tab lying against the sheet's top-right corner,
 * in the bookmark's own colour, so a bookmarked page is recognisable while you write on it and in
 * while writing on it.
 *
 * It is chrome, not content: the flag is painted from [DrawingSurfaceView.bookmarkedPages], which the
 * editor fills from its own bookmark store, and bookmarks never reach the document (see
 * `PageBookmarks`). The tab is sized in dp-like view pixels, clamped so it stays visible on a small
 * page and doesn't grow into the page on a large one.
 */
internal fun DrawingSurfaceView.drawBookmarkFlag(canvas: Canvas, box: PageBox) {
    val color = bookmarkedPages[box.index] ?: return
    bookmarkFlag.color = color
    val widthPx = minOf(box.widthPx * 0.18f, 40f)
    val heightPx = minOf(box.heightPx * 0.05f, 10f)
    val right = box.toViewX(0.0, scrollX) + box.widthPx
    val top = box.toViewY(0.0, scrollY)
    bookmarkFlagRect.set(right - widthPx - 2f, top + 2f, right - 2f, top + heightPx + 2f)
    canvas.drawRoundRect(bookmarkFlagRect, heightPx / 2f, heightPx / 2f, bookmarkFlag)
}

/** Reused across frames: a fresh [Paint]/[RectF] per page per frame was pure churn for the collector. */
private val bookmarkFlag = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
private val bookmarkFlagRect = RectF()

/**
 * Paint one page's ink. The [InkCache] handles it as a single blit whenever it can; a gesture
 * that rewrites the page every frame (drag/resize/rotate/erase) would only thrash the raster, so
 * those fall through to submitting elements directly — as does any page too large to cache.
 */
internal fun DrawingSurfaceView.drawPageElements(canvas: Canvas, box: PageBox) {
    val hidden = hiddenLayersFor(box)
    // A recording playing back paints its page at the playhead instead of blitting the cache: the cached
    // bitmap holds the recording's strokes as finished, and no blit can un-draw one that is still being
    // written ([DrawingSurfaceKaraoke] — one page drawn directly, and only while a clip sounds).
    val karaoke = karaokeState
    if (karaoke != null && box.page.carriesRecording(karaoke.audioFile)) {
        drawKaraokePage(canvas, box, karaoke, hidden)
        return
    }
    val heldConsumed = heldConsumedStrokes(box)
    if (heldConsumed.isNotEmpty()) {
        drawPageElementsWithDimmedHold(canvas, box, hidden, heldConsumed)
        return
    }
    val scrolling = scroll.active || momentum.isFlinging || viewport.chromeAnimating
    if (elementRenderer.hiddenTextElement == null && inkCacheUsable &&
        inkCache.draw(canvas, box, scrollX, scrollY, hidden, preferStandIn = scrolling, skipRasterize = deferRaster())
    ) return
    PageRenderer.drawElements(
        canvas, box.page, box.scale, box.leftPx - scrollX, box.topPx - scrollY,
        strokePainter, elementRenderer, hidden, visibleBounds(box),
    )
}

/**
 * The viewport in this page's local pt space, so [PageRenderer] can drop elements that can't be
 * on screen. At high zoom a page spans many screens, where almost every stroke is off-screen and
 * submitting it costs thousands of canvas calls Skia would only clip away.
 */
internal fun DrawingSurfaceView.visibleBounds(box: PageBox): Bounds? {
    if (box.scale <= 0f) return null
    val s = box.scale.toDouble()
    val left = box.toPtX(0f, scrollX)
    val top = box.toPtY(0f, scrollY)
    return Bounds(left, top, left + width / s, top + height / s)
}

internal fun DrawingSurfaceView.drawCurrent(canvas: Canvas) {
    val box = gestureBox() ?: return
    ink.currentStrokes?.let { multi ->
        for (pts in multi) {
            draftStrokePainter.draw(
                canvas, pts, tool, strokeColor(), box.scale, box.leftPx - scrollX, box.topPx - scrollY,
                currentLineStyle,
            )
        }
        return
    }
    // A held stroke paints the figure the hold found, in place of the ink — the raw samples stay
    // untouched underneath (`HoldSnap.preview`).
    val preview = ink.current?.let { holdSnap.preview(it.size) }
    val pts = preview?.points ?: ink.current ?: return
    // The magnetic highlighter previews what the lift will commit: while the drag is over text, the
    // flat bands stand in for the freehand path, so the snap is never a surprise at touch-up.
    if (tool == Tool.HIGHLIGHTER && preview == null) {
        val pdfPageNo = (box.page.background as? Background.Pdf)?.pageNo
        val words = if (pdfPageNo != null) pdfTextIndex?.words(pdfPageNo).orEmpty() else emptyList()
        val bands = MagneticHighlighter.strokes(
            pts,
            words,
            strokeColor(),
        )
        if (bands.isNotEmpty()) {
            for (band in bands) {
                draftStrokePainter.draw(
                    canvas, band.points, Tool.HIGHLIGHTER, band.color, box.scale,
                    box.leftPx - scrollX, box.topPx - scrollY, currentLineStyle, capStyle = band.capStyle,
                )
            }
            return
        }
    }
    draftStrokePainter.draw(
        canvas, pts, tool, strokeColor(), box.scale, box.leftPx - scrollX, box.topPx - scrollY,
        currentLineStyle, appendOnly = preview == null,
    )
    ink.current?.let { holdSnap.guide(it.size) }?.let { drawShapeSnapGuide(canvas, box, it) }
}

/**
 * Highlight every search hit with rounded pill highlights, with a focused outline around the current
 * result. The boxes come from [chromeBoxFor], so a hit is highlighted where its page actually is.
 */
internal fun DrawingSurfaceView.drawSearchHighlights(canvas: Canvas) {
    val cornerRadius = 6f
    val pad = 2f
    for ((hitIndex, hit) in search.hits.withIndex()) {
        val box = chromeBoxFor(hit.pageIndex) ?: continue
        for (bounds in hit.boxes) {
            val l = box.toViewX(bounds.left, scrollX) - pad
            val t = box.toViewY(bounds.top, scrollY) - pad
            val r = box.toViewX(bounds.right, scrollX) + pad
            val b = box.toViewY(bounds.bottom, scrollY) + pad
            canvas.drawRoundRect(l, t, r, b, cornerRadius, cornerRadius, chrome.searchHit)
            if (hitIndex == search.current) {
                canvas.drawRoundRect(l, t, r, b, cornerRadius, cornerRadius, chrome.searchCurrent)
            }
        }
    }
}

/** Highlight the selected PDF-text word boxes (the same frame as strokes, so it tracks scroll/zoom). */
internal fun DrawingSurfaceView.drawTextSelection(canvas: Canvas) {
    val index = pdfTextIndex ?: return
    if (textSelPage < 0 || textSelAnchor < 0) return
    val box = layout.boxes.getOrNull(textSelPage) ?: return
    val sheet = textSelectionSheet() ?: return
    // The words come from the sheet this page draws (`Background.Pdf.pageNo`), and keep endpoint char slices.
    val words = PdfTextSelection.boxes(index, currentTextRange(sheet))
    val density = resources.displayMetrics.density
    for (span in PdfSelectionSpans.of(words)) {
        val l = (span.left * box.scale + box.leftPx - scrollX).toFloat()
        val t = (span.top * box.scale + box.topPx - scrollY).toFloat()
        val r = (span.right * box.scale + box.leftPx - scrollX).toFloat()
        val b = (span.bottom * box.scale + box.topPx - scrollY).toFloat()
        val corner = minOf((b - t) * 0.16f, 4f * density).coerceAtLeast(0f)
        canvas.drawRoundRect(l, t, r, b, corner, corner, chrome.textSelect)
    }
    drawTextSelectionHandles(canvas)
}

/**
 * Draw the dashed selection outline — sitting exactly on the elements' ink box — and hand off to
 * [drawSelectionHandleDots] for the handles themselves.
 */
internal fun DrawingSurfaceView.drawSelectionBox(canvas: Canvas, sel: ActiveSelection) {
    val hiddenText = elementRenderer.hiddenTextElement
    if (hiddenText != null && singleSelectedText() === hiddenText) return
    val box = layout.boxes.getOrNull(sel.pageIndex) ?: return
    val page = pageAt(sel.pageIndex) ?: return
    val b = SelectionTester.boundsOf(page, sel.refs) ?: return
    val l = (b.left * box.scale + box.leftPx - scrollX).toFloat() - DrawingSurfaceDefaults.SELECT_PAD_PX
    val t = (b.top * box.scale + box.topPx - scrollY).toFloat() - DrawingSurfaceDefaults.SELECT_PAD_PX
    val r = (b.right * box.scale + box.leftPx - scrollX).toFloat() + DrawingSurfaceDefaults.SELECT_PAD_PX
    val bot = (b.bottom * box.scale + box.topPx - scrollY).toFloat() + DrawingSurfaceDefaults.SELECT_PAD_PX
    // Lock mode shows the bluish box; Unlock shows polygon vertices for shapes.
    val singleShape = singleSelectedShape()
    if (singleShape != null && !gestures.aspectLocked && drawShapePolygonOutline(canvas, box, singleShape)) Unit
    else if (gestures.shaftOfSelection(sel) == null && singleSelectedSpline() == null) {
        canvas.drawRoundRect(l, t, r, bot, 8f, 8f, chrome.selectionFill)
        canvas.drawRoundRect(l, t, r, bot, 8f, 8f, chrome.selectionStroke)
    }
    drawActiveTableCellHighlight(canvas, box)
    drawSelectionHandleDots(canvas, sel, box, l, t, r, bot)
    // A move the magnet has caught: the pin it will join, lit while the hand is still down. Without it
    // the part jumps onto a target the user never saw, which is what made the magnet feel greedy.
    if (gestures.moving) gestures.magnetTarget?.let { drawMagnetTarget(canvas, box, it) }
    // Interactive parameter sliders for a selected plot
    val plot = singleSelectedPlot()
    if (plot != null && plot.parameters.isNotEmpty()) {
        val tracks = PlotSliders.computeSliderTracks(plot, box, scrollX, scrollY)
        PlotSliders.draw(canvas, tracks, chrome)
    }
}

/**
 * The targets the **shape gesture** in the draft has caught — a wire's two ends, a placed part's — as the
 * very ring a live move wears ([drawMagnetTarget]).
 *
 * The hold is what makes this readable: while the hand jitters on the edge of the reach the ring stays on the
 * pin it is going to join instead of flickering on and off with the nearest-target answer.
 */
internal fun DrawingSurfaceView.drawShapeMagnetTargets(canvas: Canvas) {
    val box = layout.boxes.getOrNull(ink.currentPage) ?: return
    shapeDraft.magnet.caught.filterNotNull().distinctBy { it.pinId }.forEach {
        drawMagnetTarget(canvas, box, it)
    }
}

/**
 * The pin a move has caught, as a dot inside a ring at the target's page position.
 *
 * Chrome only: nothing here is in the document, and the same reading is painted by the desktop sheet
 * (`PageCanvasOverlay`), so both shells answer "what will this join" before the release.
 */
internal fun DrawingSurfaceView.drawMagnetTarget(
    canvas: Canvas,
    box: PageBox,
    target: CircuitSnapping.PinTarget,
) {
    val x = box.toViewX(target.absX, scrollX)
    val y = box.toViewY(target.absY, scrollY)
    canvas.drawCircle(x, y, CanvasChrome.HANDLE_DRAW_PX, chrome.handle)
    canvas.drawCircle(x, y, CanvasChrome.HANDLE_DRAW_PX * 1.6f, chrome.selectionStroke)
}

/** Draw the guide overlay in view px: the setsquare's outline, or the compass's circle and hub. */
internal fun DrawingSurfaceView.drawGuide(canvas: Canvas) {
    val g = guide ?: return
    val box = layout.boxes.getOrNull(guideDrag.page) ?: return
    val s = box.scale
    fun vx(x: Double) = box.toViewX(x, scrollX)
    fun vy(y: Double) = box.toViewY(y, scrollY)
    when (g) {
        is DrawingGuide.Setsquare -> {
            val c = g.corners()
            chrome.guidePath.reset()
            chrome.guidePath.moveTo(vx(c[0].first), vy(c[0].second))
            chrome.guidePath.lineTo(vx(c[1].first), vy(c[1].second))
            chrome.guidePath.lineTo(vx(c[2].first), vy(c[2].second))
            chrome.guidePath.close()
            canvas.drawPath(chrome.guidePath, chrome.guideFill)
            canvas.drawPath(chrome.guidePath, chrome.guideStroke)
        }
        is DrawingGuide.Compass -> {
            canvas.drawCircle(vx(g.x), vy(g.y), (g.radius * s).toFloat(), chrome.guideStroke)
            canvas.drawCircle(vx(g.x), vy(g.y), HANDLE_DRAW_PX, chrome.guideHandle)
        }
        is DrawingGuide.Protractor -> {
            ProtractorRenderer.draw(canvas, g, chrome, s, ::vx, ::vy)
        }
        // The ruling snap draws nothing: the ruling it pulls ink onto *is* the page's own background,
        // already on screen, and it has no instrument and no handle to hold. The feedback is the ink
        // arriving on the lines.
        is DrawingGuide.Ruling -> return
    }
    val tip = guideDrag.tipOf(g)
    canvas.drawCircle(vx(tip.first), vy(tip.second), HANDLE_DRAW_PX, chrome.guideHandle)
}

/**
 * The eraser tip outline (view px): a thin circle at exactly the radius [PageEraser] will clear,
 * so the boundary is visible. Pure chrome — it is never part of the document or the saved file.
 */
internal fun DrawingSurfaceView.drawEraserTip(canvas: Canvas, vx: Float, vy: Float) {
    val box = layout.pageAt(vx + scrollX, vy + scrollY) ?: layout.boxes.getOrNull(ink.currentPage)
    val scale = box?.scale ?: 1f
    val radiusPt = com.mobixournal.render.effectiveEraserRadiusPt(baseWidthPt, eraserMode, zoom.toDouble())
    canvas.drawCircle(vx, vy, (radiusPt * scale).toFloat(), chrome.eraserOutline)
}

internal fun DrawingSurfaceView.drawHover(canvas: Canvas) {
    val r = (baseWidthPt * 3f).coerceIn(6f, 28f)
    chrome.tintHover(colorArgb)
    canvas.drawCircle(hoverX, hoverY, r, chrome.hover)
}

/** Draw the vertical-space grab line across the page being reflowed (view px). */
internal fun DrawingSurfaceView.drawVerticalSpaceGuide(canvas: Canvas) {
    val box = layout.boxes.getOrNull(vspace.page) ?: return
    val left = box.leftPx - scrollX
    val right = left + box.widthPx
    canvas.drawRect(left, vspace.lineViewY - 1f, right, vspace.lineViewY + 1f, chrome.selectionStroke)
}

/** Draw the live marquee: a rectangle from its page-pt corners, or the traced lasso path in lasso mode. */
internal fun DrawingSurfaceView.drawBand(canvas: Canvas) {
    val poly = gestures.lassoPoly
    val lassoBox = layout.boxes.getOrNull(gestures.bandPage)
    if (gestures.tracingLasso && lassoBox != null && poly.size >= 2) {
        // The path is closed the same way SelectionTester.inPolygon wraps last -> first, so the
        // shaded region is exactly the polygon that gets tested.
        chrome.lassoPath.reset()
        chrome.lassoPath.moveTo(lassoBox.toViewX(poly[0].x, scrollX), lassoBox.toViewY(poly[0].y, scrollY))
        for (i in 1 until poly.size) {
            chrome.lassoPath.lineTo(lassoBox.toViewX(poly[i].x, scrollX), lassoBox.toViewY(poly[i].y, scrollY))
        }
        chrome.lassoPath.close()
        canvas.drawPath(chrome.lassoPath, chrome.bandFill)
        canvas.drawPath(chrome.lassoPath, chrome.selectionStroke)
        return
    }
    // The corners live in page pt; convert with the current scroll so the rectangle rides the page as
    // the auto-scroll moves it under a held finger rather than staying glued to the viewport.
    if (lassoBox == null) return
    val sx = lassoBox.toViewX(gestures.bandStart.x, scrollX)
    val sy = lassoBox.toViewY(gestures.bandStart.y, scrollY)
    val ex = lassoBox.toViewX(gestures.bandEnd.x, scrollX)
    val ey = lassoBox.toViewY(gestures.bandEnd.y, scrollY)
    val l = min(sx, ex)
    val t = min(sy, ey)
    val r = max(sx, ex)
    val bot = max(sy, ey)
    canvas.drawRect(l, t, r, bot, chrome.bandFill)
    canvas.drawRect(l, t, r, bot, chrome.selectionStroke)
}

/** Draw the background-select marquee. It is always rectangular, even if lasso select is active. */
internal fun DrawingSurfaceView.drawBackgroundSelectBand(canvas: Canvas) {
    val l = min(backgroundSelectX0, backgroundSelectX1)
    val t = min(backgroundSelectY0, backgroundSelectY1)
    val r = max(backgroundSelectX0, backgroundSelectX1)
    val bot = max(backgroundSelectY0, backgroundSelectY1)
    canvas.drawRect(l, t, r, bot, chrome.bandFill)
    canvas.drawRect(l, t, r, bot, chrome.selectionStroke)
}

/**
 * Draw the region a released background-select marquee left behind, so the Copy/Cut buttons in the
 * bar have something visible to act on. It is held in page pt, so it tracks the page under scroll.
 */
internal fun DrawingSurfaceView.drawBackgroundRegion(canvas: Canvas) {
    val region = backgroundRegion ?: return
    val box = layout.boxes.getOrNull(backgroundRegionPage) ?: return
    val l = box.toViewX(region.left, scrollX)
    val t = box.toViewY(region.top, scrollY)
    val r = box.toViewX(region.right, scrollX)
    val bot = box.toViewY(region.bottom, scrollY)
    canvas.drawRect(l, t, r, bot, chrome.bandFill)
    canvas.drawRect(l, t, r, bot, chrome.selectionStroke)
}

/**
 * True when the pointer in hand rubs out: the Eraser tool, a pen flipped onto its eraser tip, or
 * a hovering stylus with the barrel held while the button is bound to [BarrelAction.ERASE] — the
 * same rule [InputClassifier] applies at pointer-down, so the preview matches what a touch does.
 */
internal fun DrawingSurfaceView.erasesNow(): Boolean =
    InputClassifier.classify(hoverKind, barrelButton.held, activeTool(), inputSettings) ==
        GestureIntent.ERASE

/** Points→pixels for a page PNG export: 2× the pt size (≈150 dpi) without ballooning the file. */
private const val EXPORT_PAGE_SCALE = 2f

/**
 * Flatten one page into a PNG at [EXPORT_PAGE_SCALE]. Draws through the same [BackgroundRenderer] /
 * [PageRenderer] the editor uses, so the file matches what is on screen — including a `pdf` or
 * `pixmap` background, whose cached bitmap is fetched synchronously (this runs off the drawing frame).
 * Returns false for a missing/degenerate page or a bitmap the heap could not take.
 */
internal fun DrawingSurfaceView.writePagePng(pageIndex: Int, out: java.io.OutputStream): Boolean {
    val page = pageAt(pageIndex) ?: return false
    if (page.width <= 0.0 || page.height <= 0.0) return false
    val width = (page.width * EXPORT_PAGE_SCALE).toInt().coerceAtLeast(1)
    val height = (page.height * EXPORT_PAGE_SCALE).toInt().coerceAtLeast(1)
    val bitmap = try {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    } catch (_: Throwable) {
        return false
    }
    return try {
        val canvas = Canvas(bitmap)
        val box = PageBox(
            index = pageIndex, topPx = 0f, leftPx = 0f,
            widthPx = width.toFloat(), heightPx = height.toFloat(), scale = EXPORT_PAGE_SCALE,
            source = com.mobixournal.format.mobix.PageSource.of(listOf(page)),
        )
        val pageImage = when (val bg = page.background) {
            is Background.Pdf -> pdfSource?.render(bg.pageNo, width)
            is Background.Pixmap -> imageSource.render(bg.filename, width)
            else -> null
        }
        BackgroundRenderer.draw(canvas, box, 0f, 0f, pageImage)
        PageRenderer.drawElements(canvas, page, EXPORT_PAGE_SCALE, 0f, 0f, strokePainter, elementRenderer)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    } catch (_: Throwable) {
        false
    } finally {
        bitmap.recycle()
    }
}

/** Serialise one page to SVG (see [PageSvgWriter]) and write it to [out]. */
internal fun DrawingSurfaceView.writePageSvg(pageIndex: Int, out: java.io.OutputStream): Boolean {
    val page = pageAt(pageIndex) ?: return false
    return runCatching {
        out.write(PageSvgWriter.write(page).toByteArray(Charsets.UTF_8))
        true
    }.getOrDefault(false)
}
