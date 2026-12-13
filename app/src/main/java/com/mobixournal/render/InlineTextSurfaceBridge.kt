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
