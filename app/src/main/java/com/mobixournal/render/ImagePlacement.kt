package com.mobixournal.render

/**
 * Insert [data] centred around [centerPt] (or the visible viewport centre on the active page), then
 * hand the canvas to Select and leave the new image selected. Read-only documents refuse the edit.
 */
fun DrawingSurfaceView.insertImageCentered(
    data: ByteArray,
    pageIndex: Int? = null,
    centerPt: Pair<Double, Double>? = null,
) {
    if (!EditAdmission.allowsElementEdit(isReadOnly)) {
        notifyReadOnlyBlocked()
        return
    }
    val visible = visiblePageIndex()
    val target = pageIndex?.takeIf { it in doc.pages.indices } ?: visible
    if (pageAt(target) == null) return
    val center = centerPt ?: if (pageIndex == null || target == visible) viewportCentrePt(target) else null
    textEdits.insertImageCentered(target, data, center)
    textEdits.onImageInserted?.invoke(target)
    selectInsertedElement(target)
    revealSelectionOnPage(target)
    render()
}

/** Insert [data] centred at [p] (clamped to the page), switch to Select, and leave it selected. */
internal fun DrawingSurfaceView.insertImageAt(p: Placement, data: ByteArray) {
    insertImageCentered(data, p.pageIndex, p.xPt to p.yPt)
}

/** Scroll the current selection into the usable viewport using the shared reveal arithmetic. */
internal fun DrawingSurfaceView.revealSelectionOnPage(pageIndex: Int) {
    val sel = selection ?: return
    if (sel.pageIndex != pageIndex) return
    if (viewport.usableWidth() <= 0f || viewport.usableHeight() <= 0f) return
    val box = layout.boxes.getOrNull(pageIndex) ?: return
    if (box.scale <= 0f) return
    val page = pageAt(pageIndex) ?: return
    val bounds = SelectionTester.boundsOf(page, sel.refs) ?: return
    val visibleLeft = box.toPtX(viewport.insetLeftPx, viewport.scrollX).toFloat()
    val visibleRight = box.toPtX(viewport.insetLeftPx + viewport.usableWidth(), viewport.scrollX).toFloat()
    val visibleTop = box.toPtY(viewport.insetTopPx, viewport.scrollY).toFloat()
    val visibleBottom = box.toPtY(viewport.insetTopPx + viewport.usableHeight(), viewport.scrollY).toFloat()
    val marginPt = ViewportReveal.MARGIN_DP * resources.displayMetrics.density / box.scale
    val dxPt = ViewportReveal.revealAxis(
        bounds.left.toFloat(), bounds.right.toFloat(), visibleLeft, visibleRight, marginPt,
    )
    val dyPt = ViewportReveal.revealAxis(
        bounds.top.toFloat(), bounds.bottom.toFloat(), visibleTop, visibleBottom, marginPt,
    )
    if (dxPt == 0f && dyPt == 0f) return
    viewport.scrollBy(dxPt * box.scale, dyPt * box.scale)
}

/** Place a LaTeX block at [p], switch to Select, and leave the new block selected. */
internal fun DrawingSurfaceView.insertTexAndSelect(
    p: Placement,
    latex: String,
    colorArgb: Int,
    flavor: com.mobixournal.format.model.MathFlavor = com.mobixournal.format.model.MathFlavor.LATEX,
    fontSizePt: Double? = null,
    align: com.mobixournal.format.model.MathAlign = com.mobixournal.format.model.MathAlign.CENTER,
    backgroundColor: Int? = null,
) {
    if (latex.isBlank()) return
    textEdits.insertTex(p, latex, colorArgb, flavor, fontSizePt, align, backgroundColor)
    textEdits.onImageInserted?.invoke(p.pageIndex)
    selectInsertedElement(p.pageIndex)
    revealSelectionOnPage(p.pageIndex)
    render()
}

/** Install the host's hand-off to Select that runs before a centred image is selected. */
internal fun DrawingSurfaceView.setOnImageInserted(handler: (Int) -> Unit) {
    textEdits.onImageInserted = handler
}
