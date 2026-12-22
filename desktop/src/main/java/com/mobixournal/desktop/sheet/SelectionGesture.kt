package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.pagePointOf
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.runtime.MutableState
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isShiftPressed
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.ElementBounds
import com.mobixournal.render.PinMagnet
import com.mobixournal.render.PointMagnet
import com.mobixournal.render.PointerPrecision
import com.mobixournal.render.ElementRef
import com.mobixournal.render.PageSelection
import com.mobixournal.render.shaftOf
import com.mobixournal.render.shaftTurn
import com.mobixournal.render.rectRegion
import com.mobixournal.render.SelectionEdit
import com.mobixournal.render.SelectionRegion
import com.mobixournal.render.pickedAtLift
import com.mobixournal.render.Vec2
import kotlin.math.hypot

/**
 * The selection tools' drag: trace a region, or act on the one that is already there.
 *
 * Both marquee and lasso arrive here, and the **press** decides which of the two lives the drag has:
 *
 *  - a press on one of the outline's handles (or inside it) *transforms* the live selection — the body moves
 *    it, a corner scales it about the opposite corner, the handle above it turns it about its centre;
 *  - any other press *traces* a new region: a rectangle for the marquee, the freehand loop for the lasso.
 *
 * The traced region is previewed through [region] — the sheet paints it as the marching outline the whole
 * time it is being drawn — and becomes the tab's selection on lift, or clears it when the region caught
 * nothing. A transform is applied to the page on every move (the vertical-space drag's own approach: one edit
 * per frame, one undo step for the whole gesture), always recomputed from the page **as it was at grab time**,
 * so dragging back and forth cannot compound.
 *
 * A selection drag is not ink: it never asks the pen's packets to take it (`DesktopTool.inksByPackets`), so a
 * stylus in proximity still reaches it through the Compose pointer.
 *
 * A drag that reaches the canvas's edge **scrolls the view** while it keeps running ([DragView]): the
 * pointer can rest against the border and the sheet keeps travelling under it, so a marquee can catch more
 * than what happened to be on screen and an element can be carried past the edge.
 */
/**
 * The marquee or lasso taking this press, when the slot is one of them; false means the press is ink's.
 *
 * The rule it hides is one line in `pageGestures` (`SourceStructureTest` caps a function's length): a
 * selection slot only reaches its drag when the canvas has a region to write, which is why a canvas that
 * shows no preview cannot trace one.
 */
internal suspend fun AwaitPointerEventScope.selectionPress(
    down: PointerInputChange,
    tool: DesktopTool,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    region: MutableState<SelectionRegion?>?,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    onEdited: (Int) -> Unit,
    /** What a double-click on the selected element means: open its editor (the tablet's double-tap). */
    onEditLiving: (() -> Unit)? = null,
    /** The presses so far, so the second one can be told apart from two separate clicks. */
    taps: TapTracker = TapTracker(),
    snapVertices: Boolean = false,
    liveSelection: MutableState<LiveSelection?>? = null,
): Boolean {
    val selection = selectionToolOf(tool) ?: return false
    selectionDrag(
        start = down,
        tool = selection,
        tab = tab,
        view = view,
        density = density,
        region = region ?: return false,
        onLiveDrag = onLiveDrag,
        onEdited = onEdited,
        onEditLiving = onEditLiving,
        taps = taps, snapVertices = snapVertices,
        liveSelection = liveSelection,
    )
    return true
}

/**
 * Two presses in nearly the same place within [DOUBLE_TAP_MS] are one **double-click** — the window's form
 * of the tablet's double-tap, which opens a living element's editor.
 *
 * Plain Kotlin with an injected clock, because a rule about time is exactly the kind of thing a UI test
 * should not have to race: [isSecond] is a JVM test with made-up timestamps.
 */
internal class TapTracker(
    private val windowMs: Long = DOUBLE_TAP_MS,
    private val slopPx: Double = DOUBLE_TAP_SLOP_PX,
) {
    private var lastMs = 0L
    private var lastX = 0.0
    private var lastY = 0.0

    /** Whether this press, at ([px], [py]) screen pixels at [nowMs], is the second of a double-click. */
    fun isSecond(nowMs: Long, px: Double, py: Double): Boolean {
        val second = lastMs != 0L &&
            nowMs - lastMs in 0..windowMs &&
            hypot(px - lastX, py - lastY) <= slopPx
        if (second) {
            lastMs = 0L
        } else {
            lastMs = nowMs
            lastX = px
            lastY = py
        }
        return second
    }
}

/**
 * Resolve a press against the selected object before starting a new selection trace.
 */
internal suspend fun AwaitPointerEventScope.selectionDrag(
    start: PointerInputChange,
    tool: SelectionTool,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    /** Where an unusually traced region is published; null when the caller's press is on an object. */
    region: MutableState<SelectionRegion?>? = null,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    onEdited: (Int) -> Unit,
    onEditLiving: (() -> Unit)? = null,
    taps: TapTracker = TapTracker(),
    snapVertices: Boolean = false,
    liveSelection: MutableState<LiveSelection?>? = null,
) {
    val viewport = view.current()
    val (x0, y0) = pagePointOf(start.position.x, start.position.y, density, viewport)
    if (x0 !in 0.0..view.pageW.toDouble() || y0 !in 0.0..view.pageH.toDouble()) return
    // Convert the shared screen reach to page points for the current viewport.
    val pxPerPt = viewport.zoom * density
    val tol = (HANDLE_PX * density / pxPerPt).toDouble()
    val live = tab.selection
    val page = runCatching { tab.document.page(tab.page) }.getOrNull()
    // A **grip** on the selected element — a figure's corner, a table's divider — is found here and acted on
    // below the double-click: it is the finer control the tablet puts first, and a press a hair off the ink
    // should bend the figure rather than carry the whole selection.
    val living = live?.takeIf { it.refs.size == 1 }?.let { selectedLivingElement(tab) }
    val grip = living?.takeUnless { it is com.mobixournal.format.model.ParametricShapeElement && it.aspectLocked }
        ?.let { gripAt(it, x0, y0, tol) }
    val grabbed = if (live != null && page != null) activeHandle(page, live, x0, y0, pxPerPt, density) else SelectionHandle.NONE
    val second = taps.isSecond(start.uptimeMillis, (x0 * pxPerPt), (y0 * pxPerPt))
    if (living != null && grip != null) {
        val editsBefore = tab.document.edits
        dragLivingGrip(start.id, living, grip, x0, y0, tab, view, density, onLiveDrag, onEdited, snapVertices, liveSelection)
        if (second && tab.document.edits == editsBefore) onEditLiving?.invoke()
        return
    }
    if (grabbed.startsRegion()) {
        val area = region ?: return
        tab.selection = null
        traceRegion(start.id, tool, x0, y0, tab, view, density, area, onLiveDrag)
        return
    }
    val selection = requireNotNull(live)
    val editsBefore = tab.document.edits
    transformSelection(selection, grabbed, x0, y0, tab, view, density, onLiveDrag, onEdited, liveSelection)
    if (second && living != null && tab.document.edits == editsBefore) onEditLiving?.invoke()
}

/** Selection gestures can continue while a snapshot is written to the same file. */
internal class CancelSelectionDrag(private val cancel: () -> Unit) : () -> Unit {
    override fun invoke() = cancel()
}

/** The trace half: collect the drag into a rectangle or a loop, and hand it to the page on lift. */
private suspend fun AwaitPointerEventScope.traceRegion(
    pointerId: androidx.compose.ui.input.pointer.PointerId,
    tool: SelectionTool,
    x0: Double,
    y0: Double,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    region: MutableState<SelectionRegion?>,
    onLiveDrag: ((() -> Unit)?) -> Unit,
) {
    val points = mutableListOf(Vec2(x0, y0))
    // Where the pointer is on screen, kept across ticks: the edge scroll needs a position to read even
    // when no event has moved it.
    val press = view.current().toScreen(x0.toFloat(), y0.toFloat())
    var lastX = press.first * density
    var lastY = press.second * density
    var cancelled = false
    val cancel = CancelSelectionDrag {
        cancelled = true
        region.value = null
    }
    onLiveDrag(cancel)

    /** The region the pointer at ([px], [py]) traces, against the sheet as it stands now. */
    fun trace(px: Float, py: Float) {
        val (x1, y1) = pagePointOf(px, py, density, view.current())
        region.value = when (tool) {
            SelectionTool.MARQUEE -> rectRegion(x0, y0, x1, y1)
            SelectionTool.LASSO -> SelectionRegion.Polygon(points + Vec2(x1, y1))
        }
    }

    // The canvas's ticker calls [trace] back while the pointer rests at the border, so a marquee keeps
    // growing without a single new event.
    view.beginDrag(lastX, lastY) { px, py -> trace(px, py) }
    try {
        while (!cancelled) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == pointerId } ?: continue
            lastX = change.position.x
            lastY = change.position.y
            view.moved(lastX, lastY)
            trace(lastX, lastY)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                val traced = region.value
                region.value = null
                if (!cancelled && traced != null) {
                    val page = tab.document.page(tab.page)
                    val refs = traced.pickedAtLift(
                        page, Vec2(x0, y0), view.current().zoom * density, tab.inkLayer(page), PointerPrecision.DESKTOP, density,
                    )
                    tab.selection = finishedSelection(traced, refs, page)
                }
                break
            }
            // The loop is what the lasso commits; decimate by screen distance so high-rate mice/pens
            // don't inflate the polygon with thousands of sub-pixel vertices.
            if (tool == SelectionTool.LASSO) {
                val vp = view.current()
                val (x1, y1) = pagePointOf(lastX, lastY, density, vp)
                val last = points.last()
                val pxPerPt = (vp.zoom * density).toDouble().coerceAtLeast(1e-3)
                if (hypot(x1 - last.x, y1 - last.y) * pxPerPt >= LASSO_MIN_STEP_PX) {
                    points += Vec2(x1, y1)
                }
            }
            change.consume()
        }
    } finally {
        view.endDrag()
        region.value = null
        onLiveDrag(null)
    }
}

/** The transform half: move, scale or rotate, live, from the page as it was at grab time. */
private suspend fun AwaitPointerEventScope.transformSelection(
    selection: PageSelection,
    handle: SelectionHandle,
    x0: Double,
    y0: Double,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    onEdited: (Int) -> Unit,
    liveSelection: MutableState<LiveSelection?>? = null,
) {
    val pointerId = (currentEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
        ?: currentEvent.changes.firstOrNull { it.pressed })?.id ?: return
    val index = tab.page
    val original = runCatching { tab.document.page(index) }.getOrNull() ?: return
    val before = tab.document.snapshot()
    val magnet = PinMagnet()
    val endMagnet = PointMagnet()
    var lastPage = original
    var recorded = false
    var hasMoved = false
    var cancelled = false
    val cancel = CancelSelectionDrag {
        cancelled = true
        liveSelection?.value = null
        if (recorded) {
            tab.document.restore(before)
            tab.noteSelectionFrame()
            onEdited(index)
        }
        tab.selection = selection
    }
    onLiveDrag(cancel)
    if (liveSelection != null) liveSelection.value = LiveSelection(selection.refs, selection.region)
    val press = view.current().toScreen(x0.toFloat(), y0.toFloat())
    var lastX = press.first * density
    var lastY = press.second * density
    var lastShift = false

    fun apply(px: Float, py: Float) {
        if (cancelled || !px.isFinite() || !py.isFinite()) return
        val (x1, y1) = pagePointOf(px, py, density, view.current())
        if (handle == SelectionHandle.BODY || handle == SelectionHandle.SHAFT_TAIL || handle == SelectionHandle.SHAFT_TIP) {
            tab.selectionPinPointer = Vec2(x1, y1)
        }
        lastShift = currentEvent.keyboardModifiers.isShiftPressed
        val scale = view.current().zoom * density
        val hidden = tab.hiddenOn(index)
        if (liveSelection != null) {
            val preview = computeLiveSelection(
                original, selection, handle, x0, y0, x1, y1, lastShift, scale, magnet, endMagnet, hidden,
            )
            if (preview.hasTransform()) hasMoved = true
            liveSelection.value = preview
        } else {
            val (edited, next) = transformPageSelection(
                original, selection, handle, x0, y0, x1, y1, lastShift, scale, magnet, endMagnet, hidden,
            )
            if (edited != lastPage) {
                if (!recorded) {
                    tab.record(before)
                    recorded = true
                }
                tab.document.editPage(index) { edited }
                tab.noteSelectionFrame()
                lastPage = edited
                tab.selection = next
            }
        }
        tab.magnetTargets = listOfNotNull(magnet.caught, endMagnet.caught)
    }

    view.beginDrag(lastX, lastY) { px, py -> apply(px, py) }
    try {
        while (!cancelled) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == pointerId } ?: continue
            lastX = change.position.x
            lastY = change.position.y
            view.moved(lastX, lastY)
            apply(lastX, lastY)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) break
            change.consume()
        }
    } finally {
        view.endDrag()
        liveSelection?.value = null
        tab.magnetTargets = emptyList()
        tab.selectionPinPointer = null
        onLiveDrag(null)
        if (liveSelection != null && hasMoved && !cancelled) {
            recorded = commitLiveSelection(
                original, selection, handle, x0, y0, lastX, lastY, lastShift,
                tab, view, density, before, magnet, endMagnet, index,
            )
        }
        if (recorded && !cancelled) onEdited(index)
    }
}

private fun LiveSelection.hasTransform(): Boolean =
    dx != 0.0 || dy != 0.0 || angleRad != 0.0 || sx != 1.0 || sy != 1.0 || overrideElements != null

private fun commitLiveSelection(
    original: Page, selection: PageSelection, handle: SelectionHandle,
    x0: Double, y0: Double, lastX: Float, lastY: Float, lastShift: Boolean,
    tab: DesktopTab, view: DragView, density: Float,
    before: com.mobixournal.desktop.io.DesktopDocument.Snapshot,
    magnet: PinMagnet, endMagnet: PointMagnet, index: Int,
): Boolean {
    val (x1, y1) = pagePointOf(lastX, lastY, density, view.current())
    val (edited, next) = transformPageSelection(
        original, selection, handle, x0, y0, x1, y1, lastShift,
        view.current().zoom * density, magnet, endMagnet, tab.hiddenOn(index),
    )
    if (edited == original) return false
    tab.record(before)
    tab.document.editPage(index) { edited }
    tab.noteSelectionFrame()
    tab.selection = next
    return true
}

private fun computeLiveSelection(
    original: Page, selection: PageSelection, handle: SelectionHandle,
    x0: Double, y0: Double, x1: Double, y1: Double,
    isShiftPressed: Boolean, scale: Float,
    magnet: PinMagnet, endMagnet: PointMagnet, hiddenLayers: Set<Int>,
): LiveSelection = when (handle) {
    SelectionHandle.BODY -> {
        val (dx, dy) = if (x1 == x0 && y1 == y0) {
            magnet.reset()
            0.0 to 0.0
        } else {
            magnet.translation(
                original, selection.refs, x1 - x0, y1 - y0,
                CircuitSnapping.thresholdFor(scale), grab = x0 to y0, hiddenLayers = hiddenLayers,
            )
        }
        LiveSelection(selection.refs, selection.region.translate(dx, dy), dx = dx, dy = dy)
    }
    SelectionHandle.ROTATE -> {
        val turn = shaftOf(singleElementOf(original, selection))?.let { shaftTurn(it, 0.0) }
        val pivotX = turn?.pivotX ?: selection.bounds.let { (it.left + it.right) / 2 }
        val pivotY = turn?.pivotY ?: selection.bounds.let { (it.top + it.bottom) / 2 }
        val angle = rotationBetween(selection, x0, y0, x1, y1, snap = isShiftPressed, pivotX = pivotX, pivotY = pivotY)
        LiveSelection(
            selection.refs, selection.region.rotate(angle, pivotX, pivotY),
            angleRad = angle, pivotX = pivotX, pivotY = pivotY,
        )
    }
    SelectionHandle.SHAFT_TAIL, SelectionHandle.SHAFT_TIP -> {
        val (edited, next) = shaftStretch(original, selection, handle, x0, y0, x1, y1, scale, endMagnet, hiddenLayers)
        val overrides = selection.refs.mapNotNull { ref ->
            edited.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        }
        LiveSelection(selection.refs, next.region, overrideElements = overrides)
    }
    else -> {
        val isCorner = handle in setOf(
            SelectionHandle.TOP_LEFT, SelectionHandle.TOP_RIGHT,
            SelectionHandle.BOTTOM_LEFT, SelectionHandle.BOTTOM_RIGHT,
        )
        val own = selection.refs.singleOrNull()?.let { ref ->
            original.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        }
        val lockAspect = isCorner && cornerLocksAspect(own, isShiftPressed || selection.refs.size > 1)
        val (sx, sy) = scaleFactors(selection.bounds, handle, x1, y1, lockAspect, grab = Vec2(x0, y0))
        val (anchorX, anchorY) = anchorOf(selection.bounds, handle)
        LiveSelection(
            selection.refs, selection.region.scale(sx, sy, anchorX, anchorY),
            sx = sx, sy = sy, anchorX = anchorX, anchorY = anchorY,
        )
    }
}

/** Compute the modified page and selection for a move, rotate or scale transform. */
private fun transformPageSelection(
    original: Page,
    selection: PageSelection,
    handle: SelectionHandle,
    x0: Double,
    y0: Double,
    x1: Double,
    y1: Double,
    isShiftPressed: Boolean,
    scale: Float,
    /** The live drag's magnet; null for a path with no drag behind it (a test, a click). */
    magnet: PinMagnet? = null,
    endMagnet: PointMagnet = PointMagnet(),
    hiddenLayers: Set<Int> = emptySet(),
): Pair<Page, PageSelection> = when (handle) {
    SelectionHandle.BODY -> {
        // The magnet's reach is **screen** pixels at every zoom, and the one this drag caught holds across
        // frames (`PinMagnet`). `snapSelectionMove` is the same rule without a hold, kept for the paths
        // that have no drag to remember anything.
        val (dx, dy) = if (x1 == x0 && y1 == y0) {
            magnet?.reset()
            0.0 to 0.0
        } else magnet?.translation(
            original,
            selection.refs,
            x1 - x0,
            y1 - y0,
            CircuitSnapping.thresholdFor(scale),
            // The pin in hand, asked before the nearest pair: the join lands where the hand aimed.
            grab = x0 to y0,
            hiddenLayers = hiddenLayers,
        ) ?: snapSelectionMove(original, selection, x1 - x0, y1 - y0, scale = scale, grab = x0 to y0)
        SelectionEdit.move(original, selection, dx, dy)
    }
    SelectionHandle.ROTATE -> {
        // A shaft turns about the middle of its own ink — where its ring's stem starts — and a figure about
        // its box's centre.
        val turn = shaftOf(singleElementOf(original, selection))?.let { shaftTurn(it, 0.0) }
        val angle = rotationBetween(
            selection, x0, y0, x1, y1,
            snap = isShiftPressed,
            pivotX = turn?.pivotX ?: selection.bounds.let { (it.left + it.right) / 2 },
            pivotY = turn?.pivotY ?: selection.bounds.let { (it.top + it.bottom) / 2 },
        )
        if (turn == null) {
            SelectionEdit.rotate(original, selection, angle)
        } else {
            SelectionEdit.rotateAround(original, selection, angle, turn.pivotX, turn.pivotY)
        }
    }
    SelectionHandle.SHAFT_TAIL, SelectionHandle.SHAFT_TIP ->
        shaftStretch(original, selection, handle, x0, y0, x1, y1, scale, endMagnet, hiddenLayers)
    else -> {
        val isCorner = handle in setOf(
            SelectionHandle.TOP_LEFT,
            SelectionHandle.TOP_RIGHT,
            SelectionHandle.BOTTOM_LEFT,
            SelectionHandle.BOTTOM_RIGHT,
        )
        // A **figure's** corner changes its proportions — the free stretch the window has always offered,
        // and the only way to make a rectangle wide or a triangle squat. A **side** stretches one axis, an
        // **image's** corner keeps the picture's own proportions, and `Shift` locks any corner.
        val own = selection.refs.singleOrNull()?.let { ref ->
            original.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        }
        val lockAspect = isCorner && cornerLocksAspect(own, isShiftPressed || selection.refs.size > 1)
        val (sx, sy) = scaleFactors(selection.bounds, handle, x1, y1, lockAspect, grab = Vec2(x0, y0))
        val (anchorX, anchorY) = anchorOf(selection.bounds, handle)
        SelectionEdit.scale(original, selection, sx, sy, anchorX, anchorY)
    }
}

/** The grab radius of a handle, in dp on desktop. */
internal const val HANDLE_PX = com.mobixournal.render.ElementInteraction.DESKTOP_HANDLE_HIT_PX

/** How long a first click stays a candidate for a double-click, in milliseconds. */
internal const val DOUBLE_TAP_MS = 400L

/** How far the second click may land from the first, in screen pixels. */
internal const val DOUBLE_TAP_SLOP_PX = 8.0

/** Minimum screen-pixel distance between consecutive lasso vertices to avoid redundant polygon density. */
internal const val LASSO_MIN_STEP_PX = 2.5

/**
 * The grip half: drag a figure's corner or a table's divider, live, from the element as it was at grab
 * time — one edit per frame and **one** undo step for the whole gesture, the same shape as a transform.
 *
 * `Esc` (through [onLiveDrag]'s cancel) puts the element back exactly, and a drag that changes nothing
 * records nothing, so a click that brushed a grip leaves the page and its history alone.
 */
private suspend fun AwaitPointerEventScope.dragLivingGrip(
    pointerId: androidx.compose.ui.input.pointer.PointerId,
    element: Element,
    grip: LivingGrip,
    x0: Double,
    y0: Double,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    onEdited: (Int) -> Unit,
    snapVertices: Boolean,
    liveSelection: MutableState<LiveSelection?>? = null,
) {
    val index = tab.page
    val original = runCatching { tab.document.page(index) }.getOrNull() ?: return
    val ref = livingTargetOf(tab) ?: return
    val pointGrip = if (grip is LivingGrip.Vertex || grip.splineNodeIndex() != null) {
        livingGripsOf(element).firstOrNull { it.grip == grip }
    } else null
    grip.splineNodeIndex()?.let { tab.selectedSplineNodeIndex = it }
    val before = tab.document.snapshot()
    var lastElement = element
    var recorded = false
    var cancelled = false
    val cancel = CancelSelectionDrag {
        cancelled = true
        liveSelection?.value = null
        if (recorded) {
            tab.document.restore(before)
            tab.noteSelectionFrame()
            onEdited(index)
        }
        tab.selection = selectionOf(element, ref)
    }
    onLiveDrag(cancel)
    if (liveSelection != null) {
        liveSelection.value = LiveSelection(setOf(ref), selectionOf(element, ref).region, overrideElements = listOf(element))
    }
    val press = view.current().toScreen(x0.toFloat(), y0.toFloat())
    var lastX = press.first * density
    var lastY = press.second * density

    /** Bend the element so [grip] answers the pointer at ([px], [py]). */
    fun apply(px: Float, py: Float) {
        val (x1, y1) = pagePointOf(px, py, density, view.current())
        val edited = if (x1 == x0 && y1 == y0) element else dragGrip(
            element = element,
            grip = grip,
            dx = x1 - (pointGrip?.x ?: x0),
            dy = y1 - (pointGrip?.y ?: y0),
            snap = snapVertices || currentEvent.keyboardModifiers.isShiftPressed,
        )
        if (edited == lastElement) return
        lastElement = edited
        if (liveSelection != null) {
            liveSelection.value = LiveSelection(setOf(ref), selectionOf(edited, ref).region, overrideElements = listOf(edited))
            return
        }
        if (!recorded) {
            tab.record(before)
            recorded = true
        }
        val page = withElement(original, ref, edited) ?: return
        tab.document.editPage(index) { page }
        tab.noteSelectionFrame()
        tab.selection = selectionOf(edited, ref)
    }

    view.beginDrag(lastX, lastY) { px, py -> apply(px, py) }
    try {
        while (!cancelled) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == pointerId } ?: continue
            lastX = change.position.x
            lastY = change.position.y
            view.moved(lastX, lastY)
            apply(lastX, lastY)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) break
            change.consume()
        }
    } finally {
        view.endDrag()
        liveSelection?.value = null
        onLiveDrag(null)
        if (liveSelection != null && !cancelled && lastElement != element) {
            withElement(original, ref, lastElement)?.let { page ->
                tab.record(before)
                tab.document.editPage(index) { page }
                tab.noteSelectionFrame()
                tab.selection = selectionOf(lastElement, ref)
                recorded = true
            }
        }
        if (recorded && !cancelled) onEdited(index)
    }
}

/** Whether a press lands on the selection's handles or body. */
internal fun hitsActiveSelection(
    tab: DesktopTab,
    x0: Double,
    y0: Double,
    view: DragView,
    density: Float,
): Boolean {
    val live = tab.selection ?: return false
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
    val viewport = view.current()
    val pxPerPt = viewport.zoom * density
    val tol = (HANDLE_PX * density / pxPerPt).toDouble()
    val living = live.takeIf { it.refs.size == 1 }?.let { selectedLivingElement(tab) }
    val gripElement = living?.takeUnless { it is com.mobixournal.format.model.ParametricShapeElement && it.aspectLocked }
    if (gripElement?.let { gripAt(it, x0, y0, tol) } != null) return true
    return activeHandle(page, live, x0, y0, pxPerPt, density) != SelectionHandle.NONE
}

private fun activeHandle(page: Page, selection: PageSelection, x: Double, y: Double, scale: Float, density: Float): SelectionHandle {
    val element = singleElementOf(page, selection)
    if (com.mobixournal.desktop.tools.pressesOwnPin(element, x, y, CircuitSnapping.thresholdFor(scale))) {
        return SelectionHandle.BODY
    }
    val shaft = shaftOf(element)
    val handlePx = HANDLE_PX * density
    val movePadPt = com.mobixournal.render.ElementInteraction.pickPadPt(scale, PointerPrecision.DESKTOP, density)
    return selectionHandleAt(
        selection, x, y, (handlePx / scale).toDouble(), rotateGapPt = (ROTATE_GAP_PX / scale).toDouble(),
        includeRotate = canRotateSelection(page, selection), shaft = shaft,
        includeBoxResize = !element.usesFigureGrips() && element !is com.mobixournal.format.model.SplineElement,
        bodyHit = { com.mobixournal.render.ElementInteraction.selectedBody(element, selection.bounds, x, y,
            (element as? ParametricShapeElement)?.aspectLocked == true, shaft != null, movePadPt) },
        singleElement = element,
        handlePx = handlePx,
        handleInsidePx = com.mobixournal.render.ElementInteraction.DESKTOP_HANDLE_INSIDE_PX * density,
    )
}

/** An active selection owns the press, as on Android. A press outside only dismisses it. */
internal suspend fun AwaitPointerEventScope.placementPress(
    down: PointerInputChange,
    tool: DesktopTool,
    tab: DesktopTab,
    view: DragView,
    density: Float,
    onLiveDrag: ((() -> Unit)?) -> Unit,
    onEdited: (Int) -> Unit,
    /** What a double-click on the picked object means: open its editor (the tablet's double-tap). */
    onEditLiving: (() -> Unit)?,
    taps: TapTracker,
    snapVertices: Boolean = false,
): Boolean {
    if (placementOf(tool) == null) return false
    if (tab.selection == null) return false
    val (x0, y0) = pagePointOf(down.position.x, down.position.y, density, view.current())
    if (x0 !in 0.0..view.pageW.toDouble() || y0 !in 0.0..view.pageH.toDouble()) return false
    if (hitsActiveSelection(tab, x0, y0, view, density)) {
        selectionDrag(
            start = down, tool = SelectionTool.MARQUEE, tab = tab, view = view, density = density,
            onLiveDrag = onLiveDrag, onEdited = onEdited, onEditLiving = onEditLiving, taps = taps, snapVertices = snapVertices,
        )
        return true
    }
    tab.selection = null
    return true
}

/** The selection that follows [element] after a grip moved it — the outline travels with the ink. */
private fun selectionOf(element: Element, ref: ElementRef): PageSelection {
    val bounds = ElementBounds.of(element)
    return PageSelection(rectRegion(bounds.left, bounds.top, bounds.right, bounds.bottom), setOf(ref))
}
