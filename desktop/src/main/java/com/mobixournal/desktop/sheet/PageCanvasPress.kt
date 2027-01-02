package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.activeTool
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.ink.pagePointOf
import com.mobixournal.desktop.ink.shapeKind
import com.mobixournal.desktop.io.DesktopPdfAnnotationEdit
import com.mobixournal.desktop.io.DesktopPdfTextHandles
import com.mobixournal.desktop.io.DesktopPdfTextNotice
import com.mobixournal.desktop.io.DesktopPdfTextSelect
import com.mobixournal.desktop.io.pdfTextAvailabilityOf
import com.mobixournal.desktop.io.retryPdfIndex
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.pickForDrag

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import com.mobixournal.render.ActiveTool
import com.mobixournal.render.PdfHitTolerance
import com.mobixournal.render.PdfTextPhase
import com.mobixournal.render.SelectionRegion
import kotlin.math.hypot

/**
 * What a **press that is not the pan** means, in the order the canvas offers it: a click slot, the PDF text
 * selection, a circuit's pull, a placed instrument, a selection or figure, a geometry slot, the vertical
 * space's grab line, and finally the ink.
 *
 * Split out of the gesture loop so the loop stays the order of a press rather than a list of tools, and the
 * list of tools stays a list (`SourceStructureTest` caps a function's and a file's length). Every branch
 * either takes the drag and returns — the gesture is then its own, and the press is spent — or leaves the
 * press to the next one.
 */
@Suppress("LongParameterList")
internal suspend fun AwaitPointerEventScope.pressAfterPan(
    down: PointerInputChange,
    tool: DesktopTool,
    tab: DesktopTab,
    viewport: Viewport,
    density: Float,
    pageW: Float,
    pageH: Float,
    shapeInk: DesktopInk,
    dragView: DragView,
    targets: PagePressTargets,
    guideAim: MutableState<GuideAim?>?,
    grabLine: MutableState<Double?>?,
    liveShift: MutableState<LiveShift?>?,
    liveSelection: MutableState<LiveSelection?>? = null,
    previewRegion: MutableState<SelectionRegion?>?,
    onEdited: (Int) -> Unit,
    taps: TapTracker,
    /** The canvas's own pairing for the PDF text's double click, kept apart from the selection tools' one. */
    pdfTaps: TapTracker,
    draft: SnapshotStateList<InkSample>,
    gesture: PageInkGesture,
    packetsOwn: () -> Boolean,
) {
    // A slot whose product is not ink **clicks** instead of drawing — the Text box it opens, the take the
    // Audio slot replays — so the gesture ends at the press and no page edit is recorded.
    if (clickSlotTakesThePress(down, tool, tab, viewport, density, pageW, pageH, targets)) return
    if (targets.hasOpenTextBox) {
        targets.onDismissText?.invoke()
        return
    }
    // A press on the page that begins something else drops a PDF range first: a click off the text and Escape
    // are the same command, and ink must never be laid over the wash (`docs/pdf.md`). The PDF text entry is its
    // own dismissal — its press re-anchors or misses, and a miss clears the range with the notice that says why.
    if (tab.pdfTextSelection != null && tool != DesktopTool.PDF_TEXT_SELECT) dismissSelection(tab)
    if (tab.activePdfAnnotation != null) tab.activePdfAnnotation = null
    // The **PDF text** slot reads instead of drawing: a press anchors the word under it and the drag
    // extends the range in the page's own reading order. Nothing is written — the selection is view
    // state (`docs/pdf.md`) — so the gesture ends at the lift and no page edit is recorded.
    if (tool == DesktopTool.PDF_TEXT_SELECT) {
        pdfTextDrag(down, tab, dragView)
        return
    }
    // A press with a **placement slot** on the object that slot makes picks it up — and the same press
    // then drags it (`placementPress`), instead of placing a second object on top of the one already there.
    // Paper that holds none of them lets go of the selection and falls through to the slot's own gesture.
    // The canvas's own tracker and editor go with it: the pick hands the press to the selection's gesture,
    // and a plot or a formula must still open its editor on a double click.
    if (
        placementPress(
            down, tool, tab, dragView, density, targets.onLiveDrag, onEdited, targets.onEditLiving, taps, targets.figures.snapToGrid,
        )
    ) return
    // A **circuit** slot pulls the part out along the pen, from the press to the pointer, aimed at the
    // page's pins: its own two ends, not a box — the tablet's rule, and the one a rotated part needs
    // (`CircuitGesture.circuitPress`).
    if (circuitPress(down, tool, tab, shapeInk, dragView, targets, onEdited, pressures = gesture::pressureAt)) return
    // A press on the placed **instrument** poses it, whatever tool is in hand: the guide is an aid on the
    // page, not a tool that inks, and this is the gesture the guides slot exists for (`GuideGesture`).
    if (guideDrag(down, tool, tab, dragView, targets.onLiveDrag, guideAim)) return
    // A selection, a living element or a figure takes the drag before the ink sees it.
    if (preInkPress(
            down, tool, tab, dragView, pageW, pageH, previewRegion, onEdited, taps, targets, liveSelection,
            ink = shapeInk, pressures = gesture::pressureAt,
        )
    ) return
    if (splinePress(down, tool, tab, shapeInk, dragView, density, onEdited, targets.onLiveDrag, targets.onEditLiving, taps)) return
    tool.shapeKind()?.let { kind ->
        shapeDrag(
            down, kind, tab, shapeInk, dragView, draft, targets.onLiveDrag, onEdited,
            figures = targets.figures,
            page = runCatching { tab.document.page(tab.page) }.getOrNull(),
            pressures = gesture::pressureAt,
        )
        return
    }
    // The vertical-space tool reflows the page under a grab line instead of drawing on it, and it needs
    // both of its readings: the line it shows and the offset the sheet replays (`LiveShift`).
    if (tool.activeTool() == ActiveTool.VERTICAL_SPACE && grabLine != null && liveShift != null) {
        verticalSpaceDrag(down, tab, dragView, grabLine, liveShift, onEdited)
        return
    }
    // A mouse **double click** on a PDF word reads it, with whatever ink tool is in hand: reading must not
    // cost a tool switch. Asked last, so every gesture above keeps its press — a grip, an element in front of
    // the text, a figure or the reflow rule outrank the words behind them — and the first click of the pair
    // inks nothing (`PageCanvasPress.kt`, `docs/pdf.md`).
    if (tool.inkTool() != null && pdfWordPress(down, tab, dragView, density, pdfTaps, packetsOwn, gesture)) return
    inkDrag(down, gesture, packetsOwn)
}

/**
 * **Reading a PDF with the mouse**, without picking a tool: a double click on a word selects it.
 *
 * The window's form of the tablet's finger hold, and deliberately the same rule — the *owner* of a press is
 * decided before any ink ([PdfWordPresses.read]), so a grip, a placement, a guide or an element in front of
 * the text keeps its gesture, and the text only answers what nothing else claimed.
 *
 * Two things make it a reading gesture rather than a drawing one:
 *  - the **first click of the pair writes nothing**. A click on a word that drew a dot would leave exactly
 *    the mark a selection must never leave, and withdrawing it afterwards would be an undo step the reader
 *    never asked for. A click *is* the reading press; ink needs a stroke, which is a drag, and a drag is
 *    handed to the tool from the press (`holdReadingClick`);
 *  - only the **mouse** reads this way. The pen's packets keep drawing with the tool in hand, so a pen that
 *    lands on a word is still a pen.
 */

/** What one press on a PDF page is: a reading candidate, and maybe the second of a pair. */
internal data class PdfWordPress(
    /** The press belongs to the page's text, not to the tool: it inks nothing. */
    val reading: Boolean,
    /** The second press of a double click: the reading range starts here and a held drag extends it. */
    val second: Boolean,
)

/**
 * The rule, as a value — the same shape the tablet's `pdfTextPressAllowed` takes, so the two shells can be
 * read side by side and a test can name each condition instead of driving a pointer.
 */
internal object PdfWordPresses {

    /**
     * The press radius, in page points, for this window: the tablet's own 8 dp, at the window's DPI, divided
     * by the zoom so a word is as easy to hit at 30 % as at 300 % (`PdfHitTolerance` bounds the result).
     */
    fun tolerancePt(density: Float, zoom: Float): Double =
        PdfHitTolerance.ofScreenPx(PdfHitTolerance.PRESS_SLOP_DP * density, (zoom * density).toDouble())

    /** Tighter mouse hit slack in page points so dense PDF pages still leave whitespace for panning. */
    fun mouseTolerancePt(density: Float, zoom: Float): Double =
        PdfHitTolerance.ofScreenPx(PdfHitTolerance.MOUSE_SLOP_DP * density, (zoom * density).toDouble())

    /**
     * Read one press.
     *
     * [isMouse] is the device; [hasPackets] is the pen owning the stroke (`DesktopTool.inksByPackets` while
     * the tablet streams), and a pen that draws never reads. [elementInFront] is a text box, a figure or a
     * living element under the pointer — PDF text lies *behind* the page's own content, so whatever is in
     * front of it answers first. [wordUnder] is the strict hit: whitespace is not a word, and a press there
     * leaves the press to the tool rather than starting a range on the nearest word from across the page.
     * [second] is the double-click tracker's answer, which only means something for a reading press.
     */
    fun read(
        isMouse: Boolean,
        hasPackets: Boolean,
        elementInFront: Boolean,
        wordUnder: Boolean,
        second: Boolean,
    ): PdfWordPress {
        val reading = isMouse && !hasPackets && !elementInFront && wordUnder
        return PdfWordPress(reading = reading, second = reading && second)
    }
}

/**
 * Take the press for the page's text when it is a mouse reading press. True means this gesture owns it.
 *
 * [taps] is the canvas's **own** tracker for this gesture (not the selection tools' one): the two pairings
 * must not consume each other's presses, or a click with the pen followed by a click with the marquee would
 * read as one double click.
 */
@Suppress("LongParameterList")
internal suspend fun AwaitPointerEventScope.pdfWordPress(
    down: PointerInputChange,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    taps: TapTracker,
    packetsOwn: () -> Boolean,
    gesture: PageInkGesture,
): Boolean {
    if (down.type != PointerType.Mouse) return false
    if (tab.pdfIndex == null) return false
    val viewport = view.current()
    val (x, y) = pagePointOf(down.position.x, down.position.y, density, viewport)
    if (x !in 0.0..view.pageW.toDouble() || y !in 0.0..view.pageH.toDouble()) return false
    val tol = PdfWordPresses.tolerancePt(density, viewport.zoom)
    val page = runCatching { tab.document.page(tab.page) }.getOrNull()
    val pxPerPt = viewport.zoom * density
    val press = PdfWordPresses.read(
        isMouse = true,
        hasPackets = packetsOwn(),
        elementInFront = page != null && pickForDrag(page, x, y, tol) != null,
        wordUnder = DesktopPdfTextSelect.begin(tab, x, y, tol) != null,
        second = taps.isSecond(System.currentTimeMillis(), x * pxPerPt, y * pxPerPt),
    )
    if (!press.reading) return false
    if (press.second) {
        // The second press anchors the word under it and a held drag extends the range in reading order.
        pdfTextDrag(down, tab, view, clickCount = 2)
        return true
    }
    return holdReadingClick(down, gesture, packetsOwn)
}

/** Tracks single/double/triple clicks within system click tolerance for PDF text selection. */
internal class ClickStreak(
    private val windowMs: Long = 350L,
    private val slopPx: Double = 12.0,
) {
    private var lastMs = 0L
    private var lastX = 0.0
    private var lastY = 0.0
    private var count = 0

    fun nextCount(nowMs: Long, px: Double, py: Double): Int {
        val consecutive = lastMs != 0L &&
            nowMs - lastMs in 0..windowMs &&
            hypot(px - lastX, py - lastY) <= slopPx
        count = if (consecutive) (count % 3) + 1 else 1
        lastMs = nowMs
        lastX = px
        lastY = py
        return count
    }
}

/** Whether a hovered pointer sits over selectable PDF text so the cursor shows an I-beam. */
internal fun isOverPdfWord(
    tab: DesktopTab,
    hover: Offset?,
    sheet: SheetLayout,
    density: Float,
    tool: DesktopTool,
    panMode: Boolean,
): Boolean {
    if (panMode || hover == null) return false
    if (tool != DesktopTool.HAND && tool != DesktopTool.PDF_TEXT_SELECT) return false
    if (tab.pdfIndex == null) return false
    val (px, py) = sheet.viewport.toPage(hover.x / density, hover.y / density)
    if (px !in 0f..sheet.pageW || py !in 0f..sheet.pageH) return false
    val tol = PdfWordPresses.mouseTolerancePt(density, sheet.zoom)
    return DesktopPdfTextSelect.begin(tab, px.toDouble(), py.toDouble(), tol) != null
}

/**
 * In Hand mode, primary mouse clicks/drags over PDF words select text directly (char drag, double-click
 * word, triple-click line, Shift+Click extend), while drags on whitespace clear selection and pan.
 */
internal suspend fun AwaitPointerEventScope.handPdfTextPress(
    down: PointerInputChange,
    shiftPressed: Boolean,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    clicks: ClickStreak,
): Boolean {
    if (down.type != PointerType.Mouse) return false
    if (tab.pdfIndex == null) return false
    val viewport = view.current()
    val (x, y) = pagePointOf(down.position.x, down.position.y, density, viewport)
    if (x !in 0.0..view.pageW.toDouble() || y !in 0.0..view.pageH.toDouble()) return false
    if (shiftPressed && tab.pdfTextSelection != null && tab.pdfTextSelection?.page == tab.page) {
        pdfTextDrag(down, tab, view, shiftPressed = true)
        return true
    }
    val tol = PdfWordPresses.mouseTolerancePt(density, viewport.zoom)
    if (DesktopPdfTextSelect.begin(tab, x, y, tol) == null) {
        if (tab.pdfTextSelection != null) dismissSelection(tab)
        return DesktopPdfAnnotationEdit.tapAt(tab, x, y, PdfWordPresses.tolerancePt(density, viewport.zoom))
    }
    val pxPerPt = viewport.zoom * density
    val count = clicks.nextCount(System.currentTimeMillis(), x * pxPerPt, y * pxPerPt)
    pdfTextDrag(down, tab, view, clearOnClickWithoutDrag = (count == 1), shiftPressed = false, clickCount = count)
    return true
}

private enum class PdfDragMode { CHAR, WORD, LINE, SHIFT_EXTEND }

/**
 * PDF text selection drag with edge auto-scroll: Shift+Click extends an active selection,
 * 1-click drags symmetrically by caret boundary (deferred past touchSlop so clicks never flash),
 * 2-click anchors and extends word-by-word, and 3-click anchors and extends visual line-by-line.
 */
internal suspend fun AwaitPointerEventScope.pdfTextDrag(
    start: PointerInputChange,
    tab: DesktopTab,
    view: DragView,
    clearOnClickWithoutDrag: Boolean = false,
    shiftPressed: Boolean = false,
    clickCount: Int = 1,
) {
    val (x, y) = pagePointOf(start.position.x, start.position.y, density, view.current())
    val index = tab.pdfIndex
    val pdfPage = DesktopPdfTextSelect.pdfPageOf(tab)
    if (index == null || pdfPage == null) {
        reportPdfTextUnavailable(tab)
        return
    }
    val slopDp = if (start.type == PointerType.Mouse) PdfHitTolerance.MOUSE_SLOP_DP else PdfHitTolerance.PRESS_SLOP_DP
    val tol = PdfHitTolerance.ofScreenPx(slopDp * density, (view.current().zoom * density).toDouble())
    val existing = tab.pdfTextSelection?.takeIf { it.page == tab.page }
    val mode = when {
        shiftPressed && existing != null -> PdfDragMode.SHIFT_EXTEND
        clickCount >= 3 -> PdfDragMode.LINE
        clickCount == 2 -> PdfDragMode.WORD
        else -> PdfDragMode.CHAR
    }
    val anchorCaret = if (mode == PdfDragMode.CHAR) index.text.hitCaret(pdfPage, x, y, tol) else null
    val anchorLine = if (mode == PdfDragMode.LINE) index.text.lineRangeAt(pdfPage, x, y, tol) else null
    val initial: com.mobixournal.desktop.io.DesktopPdfTextSelection? = when (mode) {
        PdfDragMode.SHIFT_EXTEND -> DesktopPdfTextSelect.extend(tab, existing!!, x, y)
        PdfDragMode.LINE -> anchorLine?.let { (lo, hi) -> com.mobixournal.desktop.io.DesktopPdfTextSelection(tab.page, lo, hi) }
        PdfDragMode.WORD -> DesktopPdfTextSelect.begin(tab, x, y, tol)
        PdfDragMode.CHAR -> if (anchorCaret != null) DesktopPdfTextSelect.beginChar(tab, x, y, tol) else null
    }
    if (initial == null) {
        dismissSelection(tab)
        reportPdfTextMiss(tab)
        return
    }
    DesktopPdfTextNotice.clear()
    tab.pdfTextTouchHandles = (start.type == PointerType.Touch)
    val deferInitial = mode == PdfDragMode.CHAR && clearOnClickWithoutDrag
    if (!deferInitial) {
        tab.activePdfAnnotation = null
        tab.pdfTextSelection = initial
        tab.pdfTextSelecting = true
    }
    var dragged = false
    val slop = viewConfiguration.touchSlop
    fun updateAtScreen(sx: Float, sy: Float) {
        val (px, py) = pagePointOf(sx, sy, density, view.current())
        val next = resolvePdfDragSelection(mode, tab, index.text, pdfPage, initial, anchorCaret, anchorLine, px, py)
        if (next != null) tab.pdfTextSelection = next
    }
    view.beginDrag(start.position.x, start.position.y) { sx, sy -> if (dragged) updateAtScreen(sx, sy) }
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull() ?: break
            view.moved(change.position.x, change.position.y)
            if (!dragged && (change.position - start.position).getDistance() > slop) {
                dragged = true
                tab.activePdfAnnotation = null
                tab.pdfTextSelecting = true
            }
            if (dragged) updateAtScreen(change.position.x, change.position.y)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) break
            change.consume()
        }
    } finally {
        view.endDrag()
        tab.pdfTextSelecting = false
    }
    if (!dragged && clearOnClickWithoutDrag && clickCount == 1 && !shiftPressed) {
        dismissSelection(tab)
        DesktopPdfAnnotationEdit.tapAt(tab, x, y, PdfWordPresses.tolerancePt(density, view.current().zoom))
    }
}

private fun resolvePdfDragSelection(
    mode: PdfDragMode,
    tab: DesktopTab,
    text: com.mobixournal.render.PdfTextIndex,
    pdfPage: Int,
    initial: com.mobixournal.desktop.io.DesktopPdfTextSelection,
    anchorCaret: com.mobixournal.render.PdfCaret?,
    anchorLine: Pair<Int, Int>?,
    px: Double,
    py: Double,
): com.mobixournal.desktop.io.DesktopPdfTextSelection? = when (mode) {
    PdfDragMode.CHAR -> {
        val a = anchorCaret ?: return DesktopPdfTextSelect.extend(tab, initial, px, py)
        val f = text.anchorCaret(pdfPage, px, py) ?: return null
        val range = text.caretSelection(pdfPage, a, f) ?: return null
        com.mobixournal.desktop.io.DesktopPdfTextSelection(tab.page, range.anchor, range.focus, range.anchorChar, range.focusChar)
    }
    PdfDragMode.LINE -> {
        val (aLo, aHi) = anchorLine ?: return DesktopPdfTextSelect.extend(tab, initial, px, py)
        val w = text.anchorWord(pdfPage, px, py) ?: return null
        val (tLo, tHi) = text.lineRangeForWord(pdfPage, w) ?: return null
        if (tLo < aLo) com.mobixournal.desktop.io.DesktopPdfTextSelection(tab.page, anchor = aHi, focus = tLo)
        else com.mobixournal.desktop.io.DesktopPdfTextSelection(tab.page, anchor = aLo, focus = tHi)
    }
    PdfDragMode.WORD, PdfDragMode.SHIFT_EXTEND -> DesktopPdfTextSelect.extend(tab, initial, px, py)
}

private fun reportPdfTextUnavailable(tab: DesktopTab) {
    val availability = pdfTextAvailabilityOf(tab)
    if (availability.canRetry) {
        DesktopPdfTextNotice.unavailable(availability) { tab.retryPdfIndex() }
    } else if (availability.phase == PdfTextPhase.INDEXING) {
        DesktopPdfTextNotice.reading()
    }
}

private fun reportPdfTextMiss(tab: DesktopTab) {
    val availability = pdfTextAvailabilityOf(tab)
    if (availability.canRetry) {
        DesktopPdfTextNotice.unavailable(availability) { tab.retryPdfIndex() }
    } else if (availability.phase == PdfTextPhase.INDEXING) {
        DesktopPdfTextNotice.reading()
    } else if (availability.wordsOnPage > 0) {
        DesktopPdfTextNotice.missedWord()
    } else {
        DesktopPdfTextNotice.noText()
    }
}

/**
 * The first click of the pair: it writes nothing, until it turns out to be a drag.
 *
 * A drag is the tool's — the same stroke it would have drawn had it started anywhere — so it is handed to the
 * ink router **from the press**, which is why the stroke still contains its first sample. A lift without
 * travel ends the gesture with nothing written: no dot, no page edit, no undo step.
 */
private suspend fun AwaitPointerEventScope.holdReadingClick(
    down: PointerInputChange,
    gesture: PageInkGesture,
    packetsOwn: () -> Boolean,
): Boolean {
    val slop = viewConfiguration.touchSlop
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull() ?: return true
        if (change.changedToUpIgnoreConsumed() || !change.pressed) return true
        if ((change.position - down.position).getDistance() > slop) {
            inkDrag(down, gesture, packetsOwn)
            return true
        }
    }
}

/**
 * A drag that **adjusts** an existing PDF text selection by one of its endpoint handles.
 *
 * It is asked before the pan and before the tool in hand, because a press on a dot is a press on a control:
 * panning the page or drawing under the very handle the reader is reaching for is the gesture the range's
 * handles exist to prevent. False when the press missed both dots, and then the gesture carries on exactly as
 * it would have — the check costs a hit test and changes nothing else.
 *
 * A **pen** never grabs a handle. A stylus press is the tool's, the rule the reading double click already keeps
 * (the workstation's tablet reaches Compose as a mouse copy, so preventing a stray stroke is the pen's owner's
 * job); a mouse or a touch drag moves the passage, and the keyboard reaches the same move from the handle's
 * focus.
 *
 * The capsule waits for the lift: [DesktopTab.pdfTextSelecting] is set for the drag and cleared in `finally`, so
 * the Copy/Highlight bar is [com.mobixournal.render.PdfTextActionPhase.EXTENDING] until the range is settled
 * again — the same phase a range being drawn passes through, not a second flag.
 */
internal suspend fun AwaitPointerEventScope.pdfTextHandleDrag(
    down: PointerInputChange,
    tab: DesktopTab,
    view: DragView,
): Boolean {
    if (!tab.pdfTextTouchHandles) return false
    if (down.type == PointerType.Stylus) return false
    val (x, y) = pagePointOf(down.position.x, down.position.y, density, view.current())
    val grab = DesktopPdfTextHandles.grab(tab, x, y, density, view.current().zoom) ?: return false
    tab.pdfTextSelecting = true
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull() ?: break
            val (px, py) = pagePointOf(change.position.x, change.position.y, density, view.current())
            DesktopPdfTextHandles.dragTo(tab, grab, px, py)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) break
            change.consume()
        }
    } finally {
        tab.pdfTextSelecting = false
    }
    return true
}
