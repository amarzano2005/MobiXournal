/**
 * [DrawingSurfaceView]'s selection surface: starting a rubber-band/tap selection, the PDF-text
 * selection built on the extracted text layer, and every edit that acts on a selection — delete,
 * restyle, copy/cut/paste and duplicate. Extensions on the view, so they read its state directly;
 * the selection itself is owned by [SelectionGestureController] and the element clipboard lives on
 * the view in `DrawingSurfaceView.kt`.
 */
package com.mobixournal.render

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement

// --- selection: rubber-band / tap to select, drag to move, delete ------------------------------

/** The three mutually-exclusive selection owners allowed on a pane. */
internal enum class PaneSelectionOwner { ELEMENT, PDF_TEXT, BACKGROUND_REGION }

/** Returns the selection owners that must be cleared when [next] activates. */
internal fun otherSelectionOwners(next: PaneSelectionOwner): Set<PaneSelectionOwner> =
    PaneSelectionOwner.entries.filterTo(mutableSetOf()) { it != next }

/** Clear every selection owner on this view except [owner]. */
internal fun DrawingSurfaceView.claimSelectionOwner(owner: PaneSelectionOwner) {
    for (other in otherSelectionOwners(owner)) {
        when (other) {
            PaneSelectionOwner.ELEMENT -> if (selection != null) gestures.clearSelection()
            PaneSelectionOwner.PDF_TEXT -> clearTextSelection()
            PaneSelectionOwner.BACKGROUND_REGION -> clearBackgroundRegion()
        }
    }
}

/** Down in Select mode: clear the other modes and let [SelectionGestureController] take it. */
internal fun DrawingSurfaceView.beginSelect(event: MotionEvent, lasso: Boolean = lassoMode, pointerIndex: Int = 0) {
    scroll.active = false
    erasing = false
    placing = false
    ink.current = null
    claimSelectionOwner(PaneSelectionOwner.ELEMENT)
    gestures.beginSelect(event, lasso, pointerIndex)
}

/** Delete every selected element as one undoable edit. */
fun DrawingSurfaceView.deleteSelection() {
    val sel = selection ?: return
    val before = doc
    doc = doc.copy(pages = SelectionOps.delete(doc.pages, sel.pageIndex, sel.refs))
    selection = null
    onSelectionChanged?.invoke(false)
    history.record(before)
    notifyHistory()
    relayout()
    render()
}

/** Drop the current selection (a view-only change; not recorded in history). */
fun DrawingSurfaceView.clearSelection() {
    if (selection == null) return
    gestures.clearSelection()
    render()
}

/** Recolour, re-width, and/or change line style of selected elements as one undoable edit. */
fun DrawingSurfaceView.restyleSelection(color: Int?, widthPt: Double?, scaleHighlighter: Boolean = false, lineStyle: com.mobixournal.format.model.LineStyle? = null) {
    val sel = selection ?: return
    val before = doc
    val pages = SelectionOps.restyle(doc.pages, sel.pageIndex, sel.refs, color, widthPt, scaleHighlighter, lineStyle)
    if (pages === doc.pages) return
    doc = doc.copy(pages = pages)
    history.record(before)
    notifyHistory()
    relayout(); render()
    onSelectionRectChanged?.invoke(selectionReports.strokes)
}

/** Align the selected elements to the selection's bounding box (one undoable edit; selection stays). */
fun DrawingSurfaceView.alignSelection(alignment: SelectionOps.SelectionAlign) {
    val sel = selection ?: return
    val before = doc
    val pages = SelectionOps.align(doc.pages, sel.pageIndex, sel.refs, alignment)
    if (pages === doc.pages) return
    doc = doc.copy(pages = pages)
    history.record(before)
    notifyHistory()
    relayout()
    render()
}

/** Spread the selected elements evenly along one axis (one undoable edit; selection stays). */
fun DrawingSurfaceView.distributeSelection(horizontal: Boolean) {
    val sel = selection ?: return
    val before = doc
    val pages = SelectionOps.distribute(doc.pages, sel.pageIndex, sel.refs, horizontal)
    if (pages === doc.pages) return
    doc = doc.copy(pages = pages)
    history.record(before)
    notifyHistory()
    relayout()
    render()
}

// --- the element clipboard: copy, cut, paste, duplicate ----------------------------------------

/**
 * Copy the selected elements to the app's clipboard (leaves the document and selection unchanged).
 *
 * It deliberately does **not** write Android's system clipboard. A picture copied to duplicate it is not
 * text, but the platform cannot know that: from Android 13 on, every `setPrimaryClip` raises the system's
 * copy banner over the page — the floating word-and-preview chip that says a *text* string was copied —
 * for a gesture that only ever meant "hold this for the next paste". The clip is the app's own
 * ([SelectionClipboard]), so a copy still pastes into the other pane, and what genuinely leaves the app
 * (a drag out of the canvas) still hands other applications all four flavours.
 */
fun DrawingSurfaceView.copySelection() {
    val sel = selection ?: return
    val page = pageAt(sel.pageIndex) ?: return
    val copied = SelectionOps.elementsAt(page, sel.refs)
    SelectionClipboard.elements = copied
    onClipboardChanged?.invoke(copied.isNotEmpty())
}

/** Copy then delete the selection (one undoable edit via [deleteSelection]). */
fun DrawingSurfaceView.cutSelection() {
    if (selection == null) return
    copySelection()
    deleteSelection()
}

/** Whether the clipboard currently holds anything to paste. */
fun DrawingSurfaceView.hasClipboard(): Boolean = SelectionClipboard.elements.isNotEmpty()

/**
 * Paste the clipboard onto the visible page, selecting the pasted copies. The copy lands centred on
 * the **current viewport** of the page the user is looking at — not back at the spot it was copied
 * from, which may be many screens away. Falls back to a small offset when the viewport isn't laid
 * out (or the clipboard has no measurable geometry).
 */
fun DrawingSurfaceView.pasteClipboard() {
    val clipboard = SelectionClipboard.elements
    // A copy made in another view (or window) arrives through the system clipboard; the app's own
    // element clipboard is used when it is the source, so the ordinary paste path is unchanged.
    val external = if (clipboard.isEmpty()) systemClipboardElements(context) else emptyList()
    val items = external.ifEmpty { clipboard }
    if (items.isEmpty()) return
    val target = visiblePageIndex()
    val bounds = SelectionOps.boundsOf(items)
    val elements = if (bounds != null && (external.isNotEmpty() || (width > 0 && height > 0))) {
        val (cx, cy) = viewportCentrePt(target)
        val page = pageAt(target)
        val bw = bounds.right - bounds.left
        val bh = bounds.bottom - bounds.top
        val (ox, oy) = page?.let { ElementEdits.imageOriginAround(it.width, it.height, bw, bh, cx, cy) }
            ?: ((cx - bw / 2.0) to (cy - bh / 2.0))
        items.map { SelectionOps.translate(it, ox - bounds.left, oy - bounds.top) }
    } else if (external.isNotEmpty()) return else items.map {
        SelectionOps.translate(it, DrawingSurfaceDefaults.PASTE_OFFSET_PT, DrawingSurfaceDefaults.PASTE_OFFSET_PT)
    }
    pasteOnto(target, elements)
}

/** Duplicate the selection in place (offset a little), selecting the duplicates. */
fun DrawingSurfaceView.duplicateSelection() {
    val sel = selection ?: return
    val page = pageAt(sel.pageIndex) ?: return
    val copies = SelectionOps.elementsAt(page, sel.refs).map {
        SelectionOps.translate(it, DrawingSurfaceDefaults.PASTE_OFFSET_PT, DrawingSurfaceDefaults.PASTE_OFFSET_PT)
    }
    pasteOnto(sel.pageIndex, copies)
}

/** Append [elements] to [pageIndex]'s top layer as one undoable edit and select them. */
private fun DrawingSurfaceView.pasteOnto(pageIndex: Int, elements: List<Element>) {
    if (elements.isEmpty()) return
    val before = doc
    val (pages, refs) = SelectionOps.addToTopLayer(doc.pages, pageIndex, elements)
    if (refs.isEmpty()) return
    doc = doc.copy(pages = pages)
    selection = ActiveSelection(pageIndex, refs)
    onSelectionChanged?.invoke(true)
    history.record(before)
    notifyHistory()
    relayout()
    render()
}

/** If the current selection contains exactly one [PlotElement], returns that element; otherwise null. */
fun DrawingSurfaceView.singleSelectedPlot(): PlotElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? PlotElement
}

/**
 * The page that holds [element], or null when no page does.
 *
 * The selected page is tried first — that is the element's page in the usual case, and it costs one
 * page read. The scan behind it exists because an editor can outlive the selection that opened it (the
 * selection moves to another page while a plot, table or circuit dialog stays open); an edit is about
 * the element, so it lands on the page that holds it rather than on "whatever page is selected now".
 * The scan materialises pages on the way, so it only runs when the selected page came back empty.
 */
internal fun DrawingSurfaceView.pageIndexHolding(element: Element): Int? {
    val sel = selection
    if (sel != null && pageAt(sel.pageIndex)?.let { ElementEdits.findOn(it, element) } != null) {
        return sel.pageIndex
    }
    for (index in 0 until pageSource.pageCount) {
        val page = pageAt(index) ?: continue
        if (ElementEdits.findOn(page, element) != null) return index
    }
    return null
}

/**
 * Replace [old] plot element with [new] in place: records history for undo,
 * keeps the same layer, z-order, and id, and repaints.
 */
fun DrawingSurfaceView.replacePlotElement(old: PlotElement, new: PlotElement, recordUndo: Boolean = true) {
    val before = if (recordUndo) doc else null
    val index = pageIndexHolding(old) ?: selection?.pageIndex ?: return
    val replaced = windowEditPage(index) { page ->
        ElementEdits.replaceElementOn(page, old, new)
            ?: fallbackReplacePlotOn(page, index, new)
            ?: page
    }
    if (replaced == null) return
    if (before != null) {
        history.record(before)
        notifyHistory()
    }
    relayout()
    render()
}

internal fun DrawingSurfaceView.fallbackReplacePlotOn(page: Page, pageIndex: Int, new: PlotElement): Page? {
    val sel = selection ?: return null
    // The selection's ref only addresses a plot on the page the selection is on.
    if (sel.pageIndex != pageIndex || sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val layer = page.layers.getOrNull(ref.layerIndex) ?: return null
    if (layer.elements.getOrNull(ref.elementIndex) !is PlotElement) return null
    val layers = page.layers.toMutableList()
    val els = layer.elements.toMutableList()
    els[ref.elementIndex] = new
    layers[ref.layerIndex] = Layer(els, layer.name)
    return page.copy(layers = layers)
}

/**
 * Returns the currently selected [TableElement] if the active selection consists of exactly one table.
 */
fun DrawingSurfaceView.singleSelectedTable(): TableElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? TableElement
}

/**
 * Returns the currently selected [MathBlockElement] if the selection consists of exactly one formula.
 */
fun DrawingSurfaceView.singleSelectedMathBlock(): MathBlockElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? MathBlockElement
}

/** Returns all elements on [pageIndex], for dynamic page-colour extraction in the colour studio. */
fun DrawingSurfaceView.elementsOnPage(pageIndex: Int): List<Element> =
    pageAt(pageIndex)?.layers?.flatMap { it.elements }.orEmpty()

/**
 * Replace [old] table element with [new] in place: keeps the same layer, z-order and id, and
 * repaints. Records history for undo when [recordUndo] is true (live editing sessions pass
 * `false` after the initial edit so an entire session collapses into one undo step).
 */
fun DrawingSurfaceView.replaceTableElement(
    old: TableElement,
    new: TableElement,
    recordUndo: Boolean = true,
) {
    val before = if (recordUndo) doc else null
    val index = pageIndexHolding(old) ?: selection?.pageIndex ?: return
    windowEditPage(index) { page -> ElementEdits.replaceElementOn(page, old, new) ?: page } ?: return
    if (before != null) {
        history.record(before)
        notifyHistory()
    }
    relayout()
    render()
}

/**
 * Replace [old] math block with [new] in place: records one undo step, keeps the same layer,
 * z-order and id, and repaints. The formula dialog edits the block's own source, so the drawing
 * follows from the new element without a stale cache.
 */
fun DrawingSurfaceView.replaceMathBlock(old: MathBlockElement, new: MathBlockElement, recordUndo: Boolean = true) {
    val before = if (recordUndo) doc else null
    val index = pageIndexHolding(old) ?: selection?.pageIndex ?: return
    windowEditPage(index) { page -> ElementEdits.replaceElementOn(page, old, new) ?: page } ?: return
    if (before != null) {
        history.record(before)
        notifyHistory()
    }
    relayout()
    render()
}

/** Returns the single selected legacy `.xopp` `<teximage>`, or null otherwise. */
fun DrawingSurfaceView.singleSelectedTexImage(): com.mobixournal.format.model.TexImageElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        as? com.mobixournal.format.model.TexImageElement
}

/** Replace a legacy `<teximage>` in place without silent conversion to `.mobix`. */
fun DrawingSurfaceView.replaceTexImage(
    old: com.mobixournal.format.model.TexImageElement,
    new: com.mobixournal.format.model.TexImageElement,
    recordUndo: Boolean = true,
) {
    val before = if (recordUndo) doc else null
    val index = pageIndexHolding(old) ?: selection?.pageIndex ?: return
    windowEditPage(index) { page -> ElementEdits.replaceElementOn(page, old, new) ?: page } ?: return
    if (before != null) {
        history.record(before)
        notifyHistory()
    }
    relayout()
    render()
}

/**
 * Returns the currently selected [ParametricShapeElement] if the active selection consists of
 * exactly one shape — the condition for offering its corner handles and its **Edit shape** action.
 */
fun DrawingSurfaceView.singleSelectedShape(): ParametricShapeElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        as? ParametricShapeElement
}

/**
 * Replace [old] shape with [new] in place: records history for undo, keeps the same layer, z-order
 * and id, and repaints. The element is found on the page that actually holds it, so an editor that
 * outlived its selection still edits the right figure.
 */
fun DrawingSurfaceView.replaceShapeElement(old: ParametricShapeElement, new: ParametricShapeElement, recordUndo: Boolean = true) {
    val before = if (recordUndo) doc else null
    val index = pageIndexHolding(old) ?: selection?.pageIndex ?: return
    windowEditPage(index) { page -> ElementEdits.replaceElementOn(page, old, new) ?: page } ?: return
    if (before != null) {
        history.record(before)
        notifyHistory()
    }
    relayout()
    render()
}

/**
 * Returns the currently selected [CircuitElement] if the active selection consists of exactly one circuit component.
 */
fun DrawingSurfaceView.singleSelectedCircuit(): CircuitElement? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? CircuitElement
}

/**
 * Replace [old] circuit element with [new] in place: records history for undo,
 * keeps the same layer, z-order, and id, and repaints.
 */
fun DrawingSurfaceView.replaceCircuitElement(old: CircuitElement, new: CircuitElement, recordUndo: Boolean = true) {
    val before = if (recordUndo) doc else null
    val index = pageIndexHolding(old) ?: selection?.pageIndex ?: return
    val replaced = windowEditPage(index) { page ->
        ElementEdits.replaceElementOn(page, old, new)
            ?: fallbackReplaceCircuitOn(page, index, new)
            ?: page
    }
    if (replaced == null) return
    if (before != null) {
        history.record(before)
        notifyHistory()
    }
    reportSelectionRect()
    relayout()
    render()
}

internal fun DrawingSurfaceView.fallbackReplaceCircuitOn(page: Page, pageIndex: Int, new: CircuitElement): Page? {
    val sel = selection ?: return null
    if (sel.pageIndex != pageIndex || sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val layer = page.layers.getOrNull(ref.layerIndex) ?: return null
    val els = layer.elements.toMutableList()
    if (ref.elementIndex !in els.indices) return null
    els[ref.elementIndex] = new
    val layers = page.layers.toMutableList()
    layers[ref.layerIndex] = Layer(els, layer.name)
    return page.copy(layers = layers)
}

// --- what the chrome already knows ----------------------------------------------------------------

/** The boxes last reported to the chrome, so a frame that moved neither selection reports nothing. */
internal class SelectionReports {
    var strokes: android.graphics.RectF? = null
    var text: TextSelectionReport? = null
}

/**
 * The active selection's bounding box in view px, padded like the drawn marquee, or null when nothing is
 * selected or its page isn't laid out. The same box [drawSelectionBox] outlines, so the chrome can hang
 * actions directly off what the user sees.
 */
fun DrawingSurfaceView.selectionScreenRect(): android.graphics.RectF? {
    val sel = selection ?: return null
    val box = layout.boxes.getOrNull(sel.pageIndex) ?: return null
    val page = pageAt(sel.pageIndex) ?: return null
    val b = SelectionTester.boundsOf(page, sel.refs) ?: return null
    val pad = DrawingSurfaceDefaults.SELECT_PAD_PX
    return android.graphics.RectF(
        (b.left * box.scale + box.leftPx - scrollX).toFloat() - pad,
        (b.top * box.scale + box.topPx - scrollY).toFloat() - pad,
        (b.right * box.scale + box.leftPx - scrollX).toFloat() + pad,
        (b.bottom * box.scale + box.topPx - scrollY).toFloat() + pad,
    )
}

/** Emit [onSelectionRectChanged] if the selection box moved since the last report. */
internal fun DrawingSurfaceView.reportSelectionRect() {
    val rect = selectionScreenRect()
    if (rect != selectionReports.strokes || gestures.transforming) {
        selectionReports.strokes = rect
        onSelectionRectChanged?.invoke(rect)
    }
}

/** Emit [onTextSelectionReport] if anything about the text selection changed since the last report. */
internal fun DrawingSurfaceView.reportTextSelectionRect() {
    reportActivePdfAnnotation()
    val report = textSelectionReport()
    if (report != selectionReports.text) {
        selectionReports.text = report
        onTextSelectionReport?.invoke(report)
    }
}

/** Whether the active selection distinguishes between aspect-locked and unlocked resize modes. */
fun DrawingSurfaceView.canToggleSelectionAspectLock(): Boolean {
    val sel = selection ?: return false
    val page = pageAt(sel.pageIndex) ?: return false
    val elements = sel.refs.mapNotNull { ref ->
        page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
    }
    return SelectionResizeMath.supportsAspectLockToggle(
        elements = elements,
        isShaft = gestures.shaftOfSelection(sel) != null,
    )
}

/** Returns the currently selected [Stroke] if the active selection consists of exactly one stroke. */
fun DrawingSurfaceView.singleSelectedStroke(): Stroke? {
    val sel = selection ?: return null
    if (sel.refs.size != 1) return null
    val ref = sel.refs.first()
    val page = pageAt(sel.pageIndex) ?: return null
    return page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? Stroke
}

fun DrawingSurfaceView.selectionStyleSummary(): SelectionStyleSummary =
    selection?.let { sel -> pageAt(sel.pageIndex)?.let { SelectionStyleSummary.of(SelectionOps.elementsAt(it, sel.refs)) } } ?: SelectionStyleSummary.EMPTY

/** Whether corner resizing on the active selection locks aspect ratio (`sx == sy`). */
fun DrawingSurfaceView.isSelectionAspectLocked(): Boolean =
    singleSelectedShape()?.aspectLocked ?: singleSelectedStroke()?.storedAspectLocked() ?: gestures.aspectLocked

/** Toggle proportional corner resizing (`sx == sy`), persisting on shapes and strokes, and repaint. */
fun DrawingSurfaceView.setSelectionAspectLocked(locked: Boolean) {
    val shape = singleSelectedShape()
    if (shape != null) {
        if (shape.aspectLocked == locked && gestures.aspectLocked == locked) return
        gestures.aspectLocked = locked
        if (shape.aspectLocked != locked) {
            replaceShapeElement(shape, shape.copy(aspectLocked = locked))
        } else {
            render()
        }
        return
    }
    val stroke = singleSelectedStroke()
    if (stroke != null) {
        gestures.aspectLocked = locked
        if (stroke.storedAspectLocked() != locked) {
            val index = selection?.pageIndex ?: pageIndexHolding(stroke) ?: return
            val before = doc
            val edited = windowEditPage(index) { page ->
                ElementEdits.replaceElementOn(page, stroke, stroke.withAspectLocked(locked)) ?: page
            }
            if (edited != null) {
                history.record(before); notifyHistory(); relayout()
            }
        }
        render(); return
    }
    if (gestures.aspectLocked == locked) return
    gestures.aspectLocked = locked; render()
}

/** True when the current selection contains at least one shape that [beautifySelection] will recognise. */
fun DrawingSurfaceView.selectionHasBeautifiableStrokes(): Boolean {
    val sel = selection ?: return false
    val page = pageAt(sel.pageIndex) ?: return false
    return SelectionBeautifier.hasBeautifiableStrokes(
        page = page,
        refs = sel.refs,
        sensitivity = shapeRecognitionSensitivity,
        zoom = zoom,
        calibration = shapeCandidates.calibration,
    )
}

/** Retroactively beautifies recognised shapes inside the current selection in one undoable edit. */
fun DrawingSurfaceView.beautifySelection(): Int {
    val sel = selection ?: return 0
    val page = pageAt(sel.pageIndex) ?: return 0
    val result = SelectionBeautifier.beautify(
        page = page,
        selectedRefs = sel.refs,
        snapToGrid = snapToGrid,
        sensitivity = shapeRecognitionSensitivity,
        zoom = zoom,
        aspectLocked = gestures.defaultAspectLocked,
        calibration = shapeCandidates.calibration,
    )
    if (result.convertedCount == 0) return 0
    val before = doc
    val updatedPages = doc.pages.toMutableList().also { it[sel.pageIndex] = result.page }
    doc = doc.copy(pages = updatedPages)
    if (result.replacedRefs.isNotEmpty()) selection = sel.copy(refs = result.replacedRefs)
    history.record(before)
    notifyHistory()
    relayout()
    render()
    onSelectionRectChanged?.invoke(selectionReports.strokes)
    return result.convertedCount
}
