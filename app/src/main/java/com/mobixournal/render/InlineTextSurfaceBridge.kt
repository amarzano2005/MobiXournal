package com.mobixournal.render

import com.mobixournal.format.model.TextElement

/** Snapshot of a laid-out page's screen transform for inline Compose overlays. */
data class PageTransform(
    val pageIndex: Int,
    val leftPx: Float,
    val topPx: Float,
    val scale: Float,
    val scrollX: Float,
    val scrollY: Float,
    val pageWidthPt: Double,
    val pageHeightPt: Double,
) {
    fun toViewX(xPt: Double): Float = (xPt * scale + leftPx - scrollX).toFloat()
    fun toViewY(yPt: Double): Float = (yPt * scale + topPx - scrollY).toFloat()
}

/** Current screen transform for [pageIndex], or null when not laid out. */
fun DrawingSurfaceView.pageTransform(pageIndex: Int): PageTransform? {
    val box = layout.boxes.getOrNull(pageIndex) ?: return null
    val page = pageAt(pageIndex) ?: return null
    return PageTransform(
        pageIndex = pageIndex,
        leftPx = box.leftPx,
        topPx = box.topPx,
        scale = box.scale,
        scrollX = scrollX,
        scrollY = scrollY,
        pageWidthPt = page.width,
        pageHeightPt = page.height,
    )
}

/** Currently selected [TextElement] if the active selection consists of exactly one text element. */
fun DrawingSurfaceView.singleSelectedText(): TextElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? TextElement
}

/** Page index of the single selected [TextElement], or -1 if none. */
fun DrawingSurfaceView.singleSelectedTextPage(): Int =
    if (singleSelectedText() != null) selection?.pageIndex ?: -1 else -1

/** Commit an inline rich-text edit on [pageIndex] as one undoable history entry. */
fun DrawingSurfaceView.commitInlineText(pageIndex: Int, existing: TextElement?, edited: TextElement?) =
    textEdits.commitInlineText(pageIndex, existing, edited)

/** Hide [element] in both [ElementRenderer] and [InkCache] while the inline Compose editor is active. */
fun DrawingSurfaceView.setHiddenTextElement(element: TextElement?) {
    if (elementRenderer.hiddenTextElement === element) return
    elementRenderer.hiddenTextElement = element
    inkCache.setHiddenTextElement(element)
    render()
}

/** Keep viewport scroll/zoom notifications unthrottled while an inline text overlay is tracking the page. */
fun DrawingSurfaceView.setInlineTextOverlayActive(active: Boolean) {
    viewportReporter.suppressThrottle = active
    if (active) flushViewportReports()
}

/**
 * Scroll the viewport so a text box at `[yPt, yPt + boxHeightPt]` on [pageIndex] sits above
 * [visibleBottomPx] (the top of the floating bar + IME).
 */
fun DrawingSurfaceView.panForTextBox(
    pageIndex: Int,
    yPt: Double,
    boxHeightPt: Double,
    visibleBottomPx: Float,
) {
    val box = layout.boxes.getOrNull(pageIndex) ?: return
    val marginPx = 24f
    val boxTopView = box.toViewY(yPt, scrollY)
    val boxBottomView = box.toViewY(yPt + boxHeightPt, scrollY)
    val maxBottom = (visibleBottomPx - marginPx).coerceAtLeast(80f)
    if (boxBottomView <= maxBottom && boxTopView >= marginPx) return

    val targetTopView = if (boxBottomView > maxBottom) {
        (maxBottom - (boxBottomView - boxTopView)).coerceAtLeast(marginPx)
    } else {
        marginPx
    }
    val deltaY = boxTopView - targetTopView
    if (kotlin.math.abs(deltaY) < 2f) return
    viewport.scrollToY((viewport.scrollY + deltaY).coerceAtLeast(0f))
    viewport.clamp()
    render()
}

/**
 * Advance edge auto-scroll for one frame while dragging an inline text box at window coordinates
 * ([winX], [winY]), returning the actual `(dxPx, dyPx)` viewport scroll delta in screen pixels.
 */
fun DrawingSurfaceView.edgeScrollForTextBox(
    winX: Float,
    winY: Float,
    dtSec: Float,
    visibleBottomPx: Float = height.toFloat(),
): Pair<Float, Float> {
    if (width <= 0 || height <= 0) return 0f to 0f
    val loc = IntArray(2)
    getLocationInWindow(loc)
    val viewX = winX - loc[0]
    val viewY = winY - loc[1]
    val bottomEdge = minOf(height - viewport.insetBottomPx, visibleBottomPx).coerceAtLeast(viewport.insetTopPx)
    val vp = EdgeScrollViewport(
        leftPx = viewport.insetLeftPx,
        topPx = viewport.insetTopPx,
        rightPx = (width - viewport.insetRightPx).coerceAtLeast(viewport.insetLeftPx),
        bottomPx = bottomEdge,
        density = resources.displayMetrics.density,
    )
    if (dtSec == 0f) {
        textEdgeScroll.begin(viewX, viewY, vp)
        return 0f to 0f
    }
    if (dtSec < 0f) {
        textEdgeScroll.reset()
        return 0f to 0f
    }
    val delta = textEdgeScroll.step(dtSec * 1000f, viewX, viewY, vp)
    if (delta.dxPx == 0f && delta.dyPx == 0f) return 0f to 0f
    val oldX = scrollX
    val oldY = scrollY
    scrollViewportBy(delta.dxPx, delta.dyPx)
    val movedX = scrollX != oldX
    val movedY = scrollY != oldY
    textEdgeScroll.notifyClamped(movedX, movedY)
    if (!movedX && !movedY) return 0f to 0f
    render()
    return (scrollX - oldX) to (scrollY - oldY)
}
