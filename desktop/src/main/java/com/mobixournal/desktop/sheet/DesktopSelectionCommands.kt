package com.mobixournal.desktop.sheet
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopImagePlacement
import com.mobixournal.desktop.shell.DesktopTab

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import com.mobixournal.format.model.isLivingEntity
import com.mobixournal.render.Bounds
import com.mobixournal.render.ElementRef
import com.mobixournal.render.FigurePins
import com.mobixournal.render.PageSelection
import com.mobixournal.render.SelectionEdit
import com.mobixournal.render.SelectionOps
import com.mobixournal.render.rectRegion
import com.mobixournal.render.shaftOf
import com.mobixournal.render.storedAspectLocked
import com.mobixournal.render.withAspectLocked

/**
 * The window's **selection commands**: what the bar under the outline offers, and the two keys a
 * selection answers.
 *
 * Kept out of the shell (which is about the window, not about what a marquee caught) and out of the bar
 * (which draws buttons, not documents): every function here takes the tab, commits through the tab's own
 * page window as **one undo step**, and reports whether it did anything — the state a control greys
 * itself out on. The arithmetic is mobix-core's [SelectionEdit] and [SelectionOps], the same code the
 * tablet's action bar calls, so the two shells cannot disagree about what a duplicate or a recolour does.
 *
 * `docs/interface-contract.md` §5 asks a control to be *unavailable*, not a silent no-op: every command
 * below answers false when the selection (or the clipboard) cannot support it, and the bar draws that.
 */

/**
 * The window's clipboard: the elements a Copy took, in page points.
 *
 * One per shell rather than per tab, because a copy in one document is meant to be pasted into another —
 * that is the whole point of a clipboard, and the elements are self-contained model values (`.mobix`
 * keeps a living plot as its recipe, so a pasted plot is still a plot). [bounds] is kept beside them so a
 * paste can offset from where they came from without re-measuring on every press.
 */
class DesktopClipboard {

    var elements: List<Element> = emptyList()
        private set

    var bounds: Bounds? = null
        private set

    var systemContentsAtCopy: Any? = null
        private set

    val isEmpty: Boolean get() = elements.isEmpty()

    fun put(taken: List<Element>) {
        elements = taken
        bounds = SelectionOps.boundsOf(taken)
        systemContentsAtCopy = runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull()
    }

    fun clear() {
        elements = emptyList()
        bounds = null
        systemContentsAtCopy = null
    }

    fun hasSystemImage(systemClipboard: Clipboard? = runCatching { Toolkit.getDefaultToolkit().systemClipboard }.getOrNull()): Boolean {
        val transferable = runCatching { systemClipboard?.getContents(null) }.getOrNull() ?: return false
        return transferable.isDataFlavorSupported(DataFlavor.imageFlavor)
    }
}

/**
 * One command of the selection bar.
 *
 * Recolour and width take their value from the **strip's own ink** — the colour and width the pen would
 * write with, visible in the same window — rather than opening a second colour panel: the tablet's bar
 * does the same thing (it recolours to the pencil's colour and steps through the same widths), and the
 * strips are already where those two are chosen.
 */
enum class SelectionAction {
    CUT, COPY, PASTE, DUPLICATE, RECOLOUR, WIDTH, DELETE,
    ALIGN_LEFT, ALIGN_H_CENTRE, ALIGN_RIGHT, ALIGN_TOP, ALIGN_V_MIDDLE, ALIGN_BOTTOM,
    DISTRIBUTE_H, DISTRIBUTE_V,

    /** Open the selected living entity's editor — never an edit by itself, so the shell answers it. */
    EDIT, TOGGLE_PROPORTIONS,

    /** Retroactively recognise & align shapes inside the selection in one undoable edit. */
    BEAUTIFY,

    /** Direct spline knot & loop operations on the floating selection bar. */
    SPLINE_ADD_NODE,
    SPLINE_TOGGLE_SMOOTH,
    SPLINE_REMOVE_NODE,
    SPLINE_TOGGLE_CLOSED,
}

/**
 * How far a **duplicate** lands from the element it copied, in page points — a copy that hid its original
 * would look like nothing happened.
 *
 * A **paste** does not use it: it centres on what the window is showing (`pasteClipboard`), and nudging that
 * by a fixed amount would be the same wrong-place habit in a smaller size.
 */
const val PASTE_OFFSET_PT = 14.0

/** `Delete`: the caught elements go, as one edit and one undo step. */
internal fun deleteSelection(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val index = tab.page
    val before = tab.document.snapshot()
    val emptied = SelectionEdit.delete(tab.document.page(index), selection)
    if (tab.document.editPage(index) { emptied } == null) return false
    tab.record(before)
    tab.selection = null
    onEdited(index)
    return true
}

/**
 * A press on a **compatible pin** joins the selected element to it — the tablet's own press, on the window.
 *
 * A selection wears both halves of a pairing (`FigurePins.selectionMarks`), and the compatible marks are the
 * pins the element can be moved onto. On the window that was only a **promise**: a drag could carry the
 * element there, but a click on the mark itself fell through to the pick and started a marquee, so a pin the
 * sheet lit could not be used — the report the tablet answered first.
 *
 * The press moves the element onto the pin in **one undoable edit**, leaves it selected, and carries the
 * outline with it (`SelectionRegion.translate`), so the element can be joined again or dragged from there.
 * Only a **single** element joins — the selection the marks are drawn for — and only within the magnet's own
 * reach (`CircuitSnapping.thresholdFor`), so what the sheet promises and what a press does are one distance.
 */
internal fun joinSelectionToPin(
    tab: DesktopTab,
    page: Page,
    x: Double,
    y: Double,
    reachPt: Double,
    onEdited: (Int) -> Unit = {},
): Boolean {
    val selection = tab.selection ?: return false
    val ref = selection.refs.singleOrNull() ?: return false
    val join = FigurePins.pressJoin(page, ref, x, y, reachPt) ?: return false
    val index = tab.page
    val moved = SelectionOps.translate(listOf(page), 0, selection.refs, join.dx, join.dy).firstOrNull()
        ?: return false
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { moved } == null) return false
    tab.record(before)
    tab.selection = selection.copy(region = selection.region.translate(join.dx, join.dy))
    onEdited(index)
    return true
}

/**
 * A **slot in hand lets go** of the selection on the press — the tablet's rule, ported.
 *
 * The window's element slots stay armed after they place something, so the press on the sheet is how the next
 * object is put down; keeping the old one selected meant the only way to end a selection was `Esc` or another
 * tool. A press is the letting go, and it costs nothing: a click with a slot draws nothing here
 * (`MIN_SHAPE_DRAG_PT` in `PageInkGesture.shapeStroke`), while a drag still draws the next object.
 */
internal fun letGoForSlot(tab: DesktopTab): Boolean {
    if (tab.selection == null) return false
    tab.selection = null
    return true
}

/** `Esc` while something is selected: the outline or the sidebar's page pick goes before anything else. */
internal fun dismissSelection(tab: DesktopTab?): Boolean {
    if (tab == null) return false
    if (tab.selection != null) {
        tab.selection = null
        return true
    }
    if (tab.backgroundRegion != null) {
        tab.backgroundRegion = null
        return true
    }
    // A PDF text selection is cleared by the same key, in the same order: the ink selection first, then
    // the words, then the page pick.
    if (tab.pdfTextSelection != null) {
        tab.pdfTextSelection = null
        tab.pdfAppliedSelection.clear()
        tab.activePdfAnnotation = null
        return true
    }
    if (tab.activePdfAnnotation != null) {
        tab.activePdfAnnotation = null
        return true
    }
    if (!tab.pickedPages.isEmpty) {
        tab.pickedPages = com.mobixournal.desktop.sheet.PageSelection()
        return true
    }
    return false
}

/** What a copy takes: the caught elements, in the page's own order (cut and paste agree on it). */
internal fun copySelection(tab: DesktopTab, clipboard: DesktopClipboard): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val taken = SelectionOps.elementsAt(tab.document.page(tab.page), selection.refs)
    if (taken.isEmpty()) return false
    clipboard.put(taken)
    return true
}

/** `Ctrl+X`: the copy, then the deletion — the clipboard keeps them, the page loses them. */
internal fun cutSelection(
    tab: DesktopTab,
    clipboard: DesktopClipboard,
    onEdited: (Int) -> Unit = {},
): Boolean {
    if (!copySelection(tab, clipboard)) return false
    return deleteSelection(tab, onEdited)
}

/**
 * `Ctrl+V`: the clipboard lands **where the window is looking** — the pasted box centred on the visible
 * centre of the page in view — and **selected**, so the next gesture (a drag, a recolour) acts on what was
 * just pasted.
 *
 * Centring on the viewport, not on the spot the elements were copied from: after a pan or a zoom that spot
 * can be screens away, and a paste that obeyed it used to drop the copy in a corner of a page the reader was
 * not looking at. The tablet has always done it this way — the copy lands on the page in view, centred — and
 * `DesktopTab.visiblePageCenter` is the same arithmetic in the window's own units. A clipboard with no
 * measurable geometry keeps the box where it is, and `appendSelected` already answers that case.
 */
internal fun pasteClipboard(
    tab: DesktopTab,
    clipboard: DesktopClipboard,
    systemClipboard: Clipboard? = runCatching { Toolkit.getDefaultToolkit().systemClipboard }.getOrNull(),
    onEdited: (Int) -> Unit = {},
): Boolean {
    if (!clipboard.isEmpty) {
        val elements = clipboard.elements
        val box = clipboard.bounds
        val origin = if (box == null) {
            null
        } else {
            val (centreX, centreY) = tab.visiblePageCenter(tab.document.page(tab.page))
            (centreX - (box.right - box.left) / 2.0) to (centreY - (box.bottom - box.top) / 2.0)
        }
        return appendSelected(tab, elements, origin, onEdited)
    }

    val systemTransferable = runCatching { systemClipboard?.getContents(null) }.getOrNull()
    val isSystemImage = systemTransferable?.isDataFlavorSupported(DataFlavor.imageFlavor) == true
    if (isSystemImage && systemClipboard != null) {
        if (DesktopImagePlacement.pasteSystemImage(tab, systemClipboard, onEdited = onEdited)) {
            return true
        }
    }

    return false
}

/** `Ctrl+D`: a copy of the selection lands beside it, and the copy is what stays selected. */
internal fun duplicateSelection(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val elements = SelectionOps.elementsAt(tab.document.page(tab.page), selection.refs)
    if (elements.isEmpty()) return false
    val origin = selection.bounds.let { (it.left + PASTE_OFFSET_PT) to (it.top + PASTE_OFFSET_PT) }
    return appendSelected(tab, elements, origin, onEdited)
}

/**
 * Append [elements] to the page's top layer, translating them so their own box starts at [origin] (or
 * where they are, when the caller has no origin), and select what landed.
 */
private fun appendSelected(
    tab: DesktopTab,
    elements: List<Element>,
    origin: Pair<Double, Double>?,
    onEdited: (Int) -> Unit,
): Boolean {
    val index = tab.page
    val page = tab.document.page(index)
    val box = SelectionOps.boundsOf(elements)
    val dx = if (box == null || origin == null) 0.0 else origin.first - box.left
    val dy = if (box == null || origin == null) 0.0 else origin.second - box.top
    val moved = if (dx == 0.0 && dy == 0.0) elements else elements.map { SelectionOps.translate(it, dx, dy) }
    // Pasted ink lands on the tab's **active layer**, like a stroke: the tablet's own rule, so a paste
    // into a document with a picked layer does not jump to the top of the stack.
    val (appended: Page, refs: Set<ElementRef>) =
        SelectionOps.addToLayerOn(page, moved, tab.inkLayer(page))
    if (refs.isEmpty()) return false
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { appended } == null) return false
    tab.record(before)
    val box2 = SelectionOps.boundsOf(SelectionOps.elementsAt(appended, refs)) ?: return false
    tab.selection = PageSelection(rectRegion(box2.left, box2.top, box2.right, box2.bottom), refs)
    onEdited(index)
    return true
}

/** Recolour, re-width, and/or change line style of what is caught; a null leaves that field alone. */
internal fun restyleSelection(
    tab: DesktopTab,
    colour: Int? = null,
    widthPt: Double? = null,
    scaleHighlighter: Boolean = false,
    lineStyle: com.mobixournal.format.model.LineStyle? = null,
    onEdited: (Int) -> Unit = {},
): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val index = tab.page
    val current = tab.document.page(index)
    val restyled = SelectionOps.restyle(listOf(current), 0, selection.refs, colour, widthPt, scaleHighlighter, lineStyle)
        .firstOrNull()
        ?: return false
    if (restyled === current) return false
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { restyled } == null) return false
    tab.record(before)
    val box = SelectionOps.boundsOf(SelectionOps.elementsAt(restyled, selection.refs))
    if (box != null) tab.selection = PageSelection(rectRegion(box.left, box.top, box.right, box.bottom), selection.refs)
    onEdited(index)
    return true
}

internal fun selectionSupportsLineStyle(tab: DesktopTab): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
    return SelectionOps.elementsAt(page, selection.refs).any {
        it is Stroke || it is ParametricShapeElement || it is com.mobixournal.format.model.SplineElement
    }
}

internal fun selectionStyleSummary(tab: DesktopTab): com.mobixournal.render.SelectionStyleSummary {
    val selection = tab.selection ?: return com.mobixournal.render.SelectionStyleSummary.EMPTY
    if (selection.isEmpty) return com.mobixournal.render.SelectionStyleSummary.EMPTY
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return com.mobixournal.render.SelectionStyleSummary.EMPTY
    return com.mobixournal.render.SelectionStyleSummary.of(SelectionOps.elementsAt(page, selection.refs))
}

/** Align what is caught on the selection's own extent (two or more elements, or nothing happens). */
internal fun alignSelection(
    tab: DesktopTab,
    alignment: SelectionOps.SelectionAlign,
    onEdited: (Int) -> Unit = {},
): Boolean = editSelection(tab, onEdited) { pages, index, refs ->
    SelectionOps.align(pages, index, refs, alignment)
}

/** Space what is caught evenly between the two outermost elements (three or more). */
internal fun distributeSelection(
    tab: DesktopTab,
    horizontal: Boolean,
    onEdited: (Int) -> Unit = {},
): Boolean = editSelection(tab, onEdited) { pages, index, refs ->
    SelectionOps.distribute(pages, index, refs, horizontal)
}

/** Run a page-list edit over the selection, as one undo step, and report whether anything changed. */
private inline fun editSelection(
    tab: DesktopTab,
    onEdited: (Int) -> Unit,
    op: (List<Page>, Int, Set<ElementRef>) -> List<Page>,
): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val index = tab.page
    val current = tab.document.page(index)
    val edited = op(listOf(current), 0, selection.refs).firstOrNull() ?: return false
    if (edited === current) return false
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { edited } == null) return false
    tab.record(before)
    onEdited(index)
    return true
}

/**
 * The element the bar's pencil would open: the selection must name **exactly one** element and the window
 * must have an editor for it — a table, a plot, a figure, a component, a math block, or a text box (whose
 * face, size and ink the lane edits). Ink has none, so the pencil is unavailable for it rather than opening
 * an empty panel.
 */
internal fun livingTargetOf(tab: DesktopTab): ElementRef? {
    val selection = tab.selection ?: return null
    if (selection.refs.size != 1) return null
    val ref = selection.refs.first()
    val element = tab.document.page(tab.page).layers.getOrNull(ref.layerIndex)
        ?.elements?.getOrNull(ref.elementIndex) ?: return null
    return if (hasInspector(element)) ref else null
}

/**
 * What a bar button does: the dispatcher the canvas and the keyboard share, so a `Ctrl+D` and a
 * duplicate button cannot mean two different things. `EDIT` is the shell's (it opens a panel), so this
 * answers false for it and the caller handles that one itself.
 */
internal fun selectionIsHighlighterOnly(tab: DesktopTab): Boolean {
    val selection = tab.selection ?: return false
    if (selection.isEmpty) return false
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
    val elements = SelectionOps.elementsAt(page, selection.refs)
    return elements.isNotEmpty() && elements.all {
        it is com.mobixournal.format.model.Stroke && it.tool == com.mobixournal.format.model.Tool.HIGHLIGHTER
    }
}

internal fun performSelection(
    tab: DesktopTab,
    action: SelectionAction,
    ink: DesktopInk,
    clipboard: DesktopClipboard,
    scaleHighlighter: Boolean = true,
    onEdited: (Int) -> Unit = {},
): Boolean = when (action) {
    SelectionAction.COPY -> copySelection(tab, clipboard)
    SelectionAction.CUT -> cutSelection(tab, clipboard, onEdited)
    SelectionAction.PASTE -> pasteClipboard(tab, clipboard, onEdited = onEdited)
    SelectionAction.DUPLICATE -> duplicateSelection(tab, onEdited)
    SelectionAction.RECOLOUR -> restyleSelection(tab, colour = ink.colour, onEdited = onEdited)
    SelectionAction.WIDTH -> restyleSelection(
        tab, widthPt = ink.width.toDouble(), scaleHighlighter = scaleHighlighter, onEdited = onEdited,
    )
    SelectionAction.DELETE -> deleteSelection(tab, onEdited)
    SelectionAction.ALIGN_LEFT -> alignSelection(tab, SelectionOps.SelectionAlign.LEFT, onEdited)
    SelectionAction.ALIGN_H_CENTRE -> alignSelection(tab, SelectionOps.SelectionAlign.H_CENTRE, onEdited)
    SelectionAction.ALIGN_RIGHT -> alignSelection(tab, SelectionOps.SelectionAlign.RIGHT, onEdited)
    SelectionAction.ALIGN_TOP -> alignSelection(tab, SelectionOps.SelectionAlign.TOP, onEdited)
    SelectionAction.ALIGN_V_MIDDLE -> alignSelection(tab, SelectionOps.SelectionAlign.V_MIDDLE, onEdited)
    SelectionAction.ALIGN_BOTTOM -> alignSelection(tab, SelectionOps.SelectionAlign.BOTTOM, onEdited)
    SelectionAction.DISTRIBUTE_H -> distributeSelection(tab, horizontal = true, onEdited = onEdited)
    SelectionAction.DISTRIBUTE_V -> distributeSelection(tab, horizontal = false, onEdited = onEdited)
    SelectionAction.SPLINE_ADD_NODE -> splineAddMidpointNode(tab, onEdited)
    SelectionAction.SPLINE_TOGGLE_SMOOTH -> splineToggleSelectedSmooth(tab, onEdited)
    SelectionAction.SPLINE_REMOVE_NODE -> splineRemoveSelectedNode(tab, onEdited)
    SelectionAction.SPLINE_TOGGLE_CLOSED -> splineToggleClosed(tab, onEdited)
    SelectionAction.EDIT -> false
    SelectionAction.TOGGLE_PROPORTIONS -> toggleSelectionProportions(tab, onEdited)
    SelectionAction.BEAUTIFY -> beautifySelection(tab, onEdited)
}

internal object DesktopBeautifyNotice {
    var text by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set

    fun show(message: String) { text = message }
    fun clear() { text = null }
}

internal fun selectionHasBeautifiableStrokes(tab: DesktopTab): Boolean {
    val sel = tab.selection ?: return false
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
    return com.mobixournal.render.SelectionBeautifier.hasBeautifiableStrokes(
        page = page,
        refs = sel.refs,
        sensitivity = tab.shapeRecognitionSensitivity,
        zoom = tab.viewport.zoom,
        calibration = tab.shapeCalibration,
    )
}

internal fun beautifySelection(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean {
    val sel = tab.selection ?: return false
    val index = tab.page
    val page = runCatching { tab.document.page(index) }.getOrNull() ?: return false
    val result = com.mobixournal.render.SelectionBeautifier.beautify(
        page = page,
        selectedRefs = sel.refs,
        snapToGrid = tab.shapeSnapToGrid,
        sensitivity = tab.shapeRecognitionSensitivity,
        zoom = tab.viewport.zoom,
        aspectLocked = tab.shapeDefaultAspectLock,
        calibration = tab.shapeCalibration,
    )
    if (result.convertedCount == 0) {
        DesktopBeautifyNotice.show("No shapes recognised in selection")
        return false
    }
    DesktopBeautifyNotice.clear()
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { result.page } == null) return false
    tab.record(before)
    if (result.replacedRefs.isNotEmpty()) {
        val b = SelectionOps.boundsOf(SelectionOps.elementsAt(result.page, result.replacedRefs))
        val region = if (b != null) rectRegion(b.left, b.top, b.right, b.bottom) else sel.region
        tab.selection = PageSelection(region, result.replacedRefs)
    }
    onEdited(index)
    return true
}

private fun editSelectedSpline(
    tab: DesktopTab,
    onEdited: (Int) -> Unit,
    transform: (com.mobixournal.format.model.SplineElement, Int) -> Pair<com.mobixournal.format.model.SplineElement, Int>?,
): Boolean {
    val ref = tab.selection?.refs?.singleOrNull() ?: return false
    val pageIdx = tab.page
    val page = runCatching { tab.document.page(pageIdx) }.getOrNull() ?: return false
    val spline = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        as? com.mobixournal.format.model.SplineElement ?: return false
    val selIdx = tab.selectedSplineNodeIndex.coerceIn(0, (spline.nodes.size - 1).coerceAtLeast(0))
    val (updated, nextIdx) = transform(spline, selIdx) ?: return false
    val before = tab.document.snapshot()
    val edited = withElement(page, ref, updated) ?: return false
    if (tab.document.editPage(pageIdx) { edited } == null) return false
    tab.record(before)
    tab.selectedSplineNodeIndex = nextIdx.coerceIn(0, (updated.nodes.size - 1).coerceAtLeast(0))
    val b = com.mobixournal.render.ElementBounds.of(updated)
    tab.selection = com.mobixournal.render.PageSelection(com.mobixournal.render.SelectionRegion.Rect(b), setOf(ref))
    onEdited(pageIdx)
    return true
}

internal fun splineAddMidpointNode(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean =
    editSelectedSpline(tab, onEdited) { spline, idx ->
        val n = spline.nodes.size
        if (n < 2) return@editSelectedSpline null
        val nextIdx = if (idx < n - 1) idx + 1 else if (spline.closed) 0 else (idx - 1).coerceAtLeast(0)
        val a = spline.nodes[idx]
        val b = spline.nodes[nextIdx]
        val insertAt = if (idx < n - 1) idx + 1 else if (spline.closed) n else idx
        val mid = com.mobixournal.format.model.SplineNode(x = (a.x + b.x) / 2.0, y = (a.y + b.y) / 2.0)
        spline.copy(nodes = spline.nodes.toMutableList().apply { add(insertAt, mid) }) to insertAt
    }

internal fun splineToggleSelectedSmooth(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean =
    editSelectedSpline(tab, onEdited) { spline, idx ->
        com.mobixournal.render.SplineInk.toggleNodeSmooth(spline, idx) to idx
    }

internal fun splineRemoveSelectedNode(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean =
    editSelectedSpline(tab, onEdited) { spline, idx ->
        val updated = com.mobixournal.render.SplineInk.removeNode(spline, idx) ?: return@editSelectedSpline null
        updated to (idx - 1).coerceAtLeast(0)
    }

internal fun splineToggleClosed(tab: DesktopTab, onEdited: (Int) -> Unit = {}): Boolean =
    editSelectedSpline(tab, onEdited) { spline, idx ->
        if (!spline.closed && spline.nodes.size < 3) return@editSelectedSpline null
        spline.copy(closed = !spline.closed) to idx
    }

/** Null for selections whose handles do not offer a proportion lock. */
internal fun Element?.desktopAspectLocked(): Boolean? = when (this) {
    is ParametricShapeElement -> aspectLocked
    is Stroke -> if (shaftOf(this) == null) storedAspectLocked() ?: true else null
    else -> null
}

internal fun Element?.usesFigureGrips(): Boolean = this is ParametricShapeElement && !aspectLocked

internal fun toggleSelectionProportions(tab: DesktopTab, onEdited: (Int) -> Unit): Boolean {
    val ref = tab.selection?.refs?.singleOrNull() ?: return false
    val index = tab.page
    val before = tab.document.snapshot()
    var changed = false
    tab.document.editPage(index) { page ->
        val layer = page.layers.getOrNull(ref.layerIndex) ?: return@editPage page
        val element = layer.elements.getOrNull(ref.elementIndex) ?: return@editPage page
        val locked = element.desktopAspectLocked() ?: return@editPage page
        val replacement = when (element) {
            is ParametricShapeElement -> element.copy(aspectLocked = !locked)
            is Stroke -> element.withAspectLocked(!locked)
            else -> return@editPage page
        }
        changed = true
        val elements = layer.elements.toMutableList().apply { set(ref.elementIndex, replacement) }
        page.copy(layers = page.layers.toMutableList().apply { set(ref.layerIndex, layer.copy(elements = elements)) })
    } ?: return false
    if (!changed) return false
    tab.record(before)
    onEdited(index)
    return true
}
