package com.mobixournal.render

import android.view.MotionEvent
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A live selection: the page it lives on and the position-addressed elements it holds. */
internal data class ActiveSelection(val pageIndex: Int, val refs: Set<ElementRef>)

/**
 * Every gesture that creates or transforms a selection: the rubber-band/lasso that picks elements,
 * and the move / resize / rotate drags of what is picked. A resize is proportional from a corner
 * handle and single-axis from an edge handle (see [ResizeAxis]).
 *
 * This is the one owner of [selection] and of the transform's gesture-start snapshot — a live
 * resize or rotate recomputes from that snapshot each frame, so a drag never accumulates rounding
 * drift. [DrawingSurfaceView] keeps only the routing (which handler a MOVE goes to) and the drawing
 * of the marquee/outline, and reads the state it paints through this class.
 *
 * It touches the canvas only through the callbacks it is handed, so the whole select-and-transform
 * path is testable without a `SurfaceView`. The pure page maths stays in [SelectionOps] and
 * [SelectionTester]; this class turns touches into calls on them.
 */
internal class SelectionGestureController(
    /** The working document, read fresh at the start of every gesture (the view owns it). */
    private val document: () -> Document,
    /**
     * A page of the working document, read through the canvas's page source (the view owns it). The
     * controller reads a page the same way the canvas draws it, so a document read one page at a time
     * never has its whole page list walked by a gesture.
     */
    private val pageAt: (Int) -> Page?,
    private val setDocument: (Document) -> Unit,
    private val layout: () -> StackedLayout,
    private val viewport: ViewportState,
    private val activeLayerOf: (Page) -> Int,
    /** True when a rotate snaps to fixed angle steps. */
    private val snapRotation: () -> Boolean,
    /** True when dragging a parametric shape corner snaps adjacent sides to 0/30/45/90°. */
    private val snapVertices: () -> Boolean = { false },
    /** Latch the pre-gesture document, so the whole drag records as one undo step on release. */
    private val beginGesture: (Document) -> Unit,
    /** Re-fit the layout and repaint after a live transform changed the document. */
    private val refresh: () -> Unit,
    /** Repaint without re-laying out (the marquee overlay). */
    private val render: () -> Unit,
    /** Notified whenever the selection appears or clears, so the chrome can show contextual actions. */
    private val onSelectionChanged: (Boolean) -> Unit,
    /** Screen density (px per dp) for pointer-aware tap slop and pick radii. */
    private val density: () -> Float = { 1f },
) {

    /** The current selection (a page index + the refs of its selected elements), or null. */
    var selection: ActiveSelection? = null
        set(value) {
            if (field?.refs != value?.refs || field?.pageIndex != value?.pageIndex) {
                selectedSplineNodeIndex = 0
            }
            field = value
            val single = value?.refs?.singleOrNull()?.let { r -> pageAt(value.pageIndex)?.layers?.getOrNull(r.layerIndex)?.elements?.getOrNull(r.elementIndex) }
            aspectLocked = when (single) { is ParametricShapeElement -> single.aspectLocked; is Stroke -> single.storedAspectLocked() ?: defaultAspectLocked; else -> defaultAspectLocked }
        }

    // Live rubber-band marquee in page-local pt so auto-scroll extends rather than shifts it.
    var banding = false
        private set
    internal var activeTableCellHighlight: Triple<TableElement, Int, Int>? = null
    var bandPage = 0
        private set
    var bandStart = Vec2(0.0, 0.0)
        private set
    var bandEnd = Vec2(0.0, 0.0)
        private set
    /** Free-form lasso path captured in page-local pt on [bandPage]. */
    val lassoPoly = ArrayList<Vec2>()
    var tracingLasso = false
        private set
    private var bandPrecision: PointerPrecision = PointerPrecision.TOUCH_FINGER
    var activePointerId: Int = -1; private set

    private fun precisionOf(event: MotionEvent, pointerIndex: Int = 0): PointerPrecision = when (event.getToolType(pointerIndex)) {
        MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER -> PointerPrecision.TOUCH_STYLUS
        MotionEvent.TOOL_TYPE_MOUSE -> PointerPrecision.DESKTOP
        else -> PointerPrecision.TOUCH_FINGER
    }

    /**
     * The pin this drag has magnetically caught, across the frames of the move.
     *
     * The hold is what keeps a part from twitching between snapped and free while the hand rests on the
     * edge of the reach, and [magnetTarget] is what the sheet lights so the join is visible before the
     * release. One per controller: [beginMove] starts it empty and [reset] drops it with the gesture.
     */
    private val magnet = PinMagnet()

    /** The hold of a **shaft** drag, whose rule is in `ShaftMagnet.kt` (`shaftEndOnPin`). */
    private val endMagnet = PointMagnet()

    /** The target the live move is caught by, or null — view state, painted by the canvas. */
    val magnetTarget: CircuitSnapping.PinTarget? get() = magnet.caught

    // Live move of the current selection (also the base snapshot for resize/rotate, so a live
    // transform recomputes from the gesture-start document each frame and never drifts).
    var moving = false; private set
    var livePointerPtX = 0.0; private set
    var livePointerPtY = 0.0; private set
    private var startDoc: Document? = null
    private var moveStartPtX = 0.0; private var moveStartPtY = 0.0

    // Live resize about a fixed anchor (the opposite corner, or the opposite edge for a one-axis
    // stretch), in page-local pt.
    var resizing = false
        private set
    private var resizeAnchorX = 0.0
    private var resizeAnchorY = 0.0
    private var resizeAxis = ResizeAxis.BOTH
    var defaultAspectLocked: Boolean = true
    var aspectLocked: Boolean = true
    private var resizeStartPtX = 0.0
    private var resizeStartPtY = 0.0

    // Live rotate about the selection centre (pt); strokes only.
    var rotating = false
        private set
    private var rotatePivotX = 0.0
    private var rotatePivotY = 0.0
    private var rotateStartAngle = 0.0

    // Live corner drag on a single selected ParametricShapeElement or SplineElement.
    var draggingVertex = false
        private set
    private var vertexIndex = -1
    private var vertexBase: ParametricShapeElement? = null
    private var splineGrab: SplineHandleGrab? = null
    var selectedSplineNodeIndex: Int = 0

    // Live parameter slider drag on a selected PlotElement.
    var slidingParam = false
        private set
    private var activeTrack: PlotSliderTrack? = null
    private var sliderPlotRef: ElementRef? = null

    // Live column/row divider drag on a selected TableElement.
    var draggingDivider = false
        private set
    private var activeDivider: TableDividerHit? = null

    /** True while any of the transforms or slider adjustments is mid-drag. */
    val transforming: Boolean
        get() = moving || resizing || rotating || slidingParam || draggingDivider || draggingVertex

    /** Drop the selection without recording anything (a view-only change). */
    fun clearSelection() {
        if (selection == null) return
        selection = null
        onSelectionChanged(false)
    }

    /** Forget every live gesture and the snapshot behind it (a cancel, or a fresh document). */
    fun reset() {
        magnet.reset()
        endMagnet.reset()
        activePointerId = -1
        moving = false
        resizing = false
        rotating = false
        banding = false
        slidingParam = false
        draggingDivider = false
        draggingVertex = false
        vertexIndex = -1
        vertexBase = null
        splineGrab = null
        activeDivider = null
        activeTrack = null
        sliderPlotRef = null
        startDoc = null
    }

    /** Release the gesture-start snapshot once the edit has been recorded. */
    fun releaseSnapshot() {
        startDoc = null
    }

    /**
     * Down in Select mode. With a live selection, a touch near a corner **resizes proportionally**, near
     * an edge midpoint **resizes that one axis**, near the right-edge rotate knob (strokes only)
     * **rotates**, and inside the outline **moves**; otherwise it starts a new rubber-band (or lasso).
     * The handle hit-tests run in view px against the drawn outline.
     */
    fun beginSelect(event: MotionEvent, lasso: Boolean, pointerIndex: Int = 0) {
        val sel = selection
        if (sel != null && dispatchHandle(event, sel, pointerIndex)) return
        beginBand(event, lasso, pointerIndex)
    }

    /**
     * The selection's own half of a press — its grips, sliders, dividers or body — for a caller that is not
     * a select tool and must not start a marquee when it misses (`PlacementPick.kt`).
     */
    fun pressSelection(event: MotionEvent, pointerIndex: Int = 0): Boolean =
        selection?.let { dispatchHandle(event, it, pointerIndex) } ?: false

    /** Try to start a resize/rotate/move for [sel] from a down at [pointerIndex]; else false. */
    private fun dispatchHandle(event: MotionEvent, sel: ActiveSelection, pointerIndex: Int = 0): Boolean {
        val ex = event.getX(pointerIndex); val ey = event.getY(pointerIndex)
        val pid = event.getPointerId(pointerIndex)
        val box = layout().boxes.getOrNull(sel.pageIndex) ?: return false
        val page = pageAt(sel.pageIndex) ?: return false
        val b = SelectionTester.boundsOf(page, sel.refs) ?: return false

        // Pick/resize/move handles for a single plot, table, or parametric shape.
        if (sel.refs.size == 1) {
            val ref = sel.refs.first()
            val plot = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? PlotElement
            if (plot != null && plot.parameters.isNotEmpty()) {
                val tracks = PlotSliders.computeSliderTracks(plot, box, viewport.scrollX, viewport.scrollY)
                val hit = PlotSliders.hitTestSlider(tracks, ex, ey)
                if (hit != null) { activePointerId = pid; beginSlide(hit, ref, ex); return true }
            }
            val table = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? TableElement
            if (table != null) {
                val hit = TableDividers.hitTest(table, ref, box, viewport.scrollX, viewport.scrollY, ex, ey)
                if (hit != null) { activePointerId = pid; beginDividerDrag(hit); return true }
            }
            val shape = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
                as? ParametricShapeElement
            if (shape != null && !aspectLocked) {
                val hit = vertexHandleAt(shape, box, ex, ey)
                if (hit >= 0) { activePointerId = pid; beginVertexDrag(shape, hit); return true }
            }
            val spline = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? SplineElement
            if (spline != null) {
                val grab = hitTestSplineHandle(spline, box, viewport.scrollX, viewport.scrollY, ex, ey)
                if (grab != null) { activePointerId = pid; selectedSplineNodeIndex = grab.nodeIndex; draggingVertex = true; splineGrab = grab; snapshot(); refresh(); return true }
            }
        }

        // A selected line or arrow: its two ends are its only handles, and they are asked first.
        if (beginShaftResize(event, box, pointerIndex)) return true

        // Rotate knob, offered only when every element is a stroke (`turnKnob` places it).
        if (isAllStrokes(sel)) {
            val singleEl = sel.refs.singleOrNull()?.let { r -> page.layers.getOrNull(r.layerIndex)?.elements?.getOrNull(r.elementIndex) }
            val knob = turnKnob(event, b, box, viewport, shaftOfSelection(sel), singleEl, pointerIndex)
            if (knob != null) { activePointerId = pid; beginRotate(event, box, knob.pivotX, knob.pivotY, pointerIndex); return true }
        }
        // Handle resize (skipped for a single parametric shape unless aspect-lock is active).
        val inBody = insideSelectionBody(
            ex, ey,
            box.toViewX(b.left, viewport.scrollX), box.toViewY(b.top, viewport.scrollY),
            box.toViewX(b.right, viewport.scrollX), box.toViewY(b.bottom, viewport.scrollY),
            box.scale,
        )
        if (!inBody && beginHandleResize(event, box, b, page, pointerIndex)) return true
        val ptX = box.toPtX(ex, viewport.scrollX); val ptY = box.toPtY(ey, viewport.scrollY)
        val singleEl = sel.refs.singleOrNull()?.let { r -> page.layers.getOrNull(r.layerIndex)?.elements?.getOrNull(r.elementIndex) }
        val movePadPt = ElementInteraction.pickPadPt(box.scale, precisionOf(event, pointerIndex), density())
        val hitsBody = hitsAndroidSelectionBody(singleEl, b, ptX, ptY, aspectLocked, shaftOfSelection(sel) != null, movePadPt)
        if (hitsBody) { activePointerId = pid; beginMove(event, box, pointerIndex); return true }
        return false
    }

    /** Start the resize a touch at ([event]) on one of [b]'s handles means; false when it is on none. */
    private fun beginHandleResize(event: MotionEvent, box: PageBox, b: Bounds, page: Page?, pointerIndex: Int = 0): Boolean {
        val start = handleResizeStart(event, box, b, viewport, selection, page, aspectLocked, pointerIndex) ?: return false
        activePointerId = event.getPointerId(pointerIndex); beginResize(start)
        return true
    }

    /**
     * Start the **length** drag of a selected line or arrow from one of its two ends; false when the press
     * is on neither. Asked **before** the body, because a short shaft fills its own inset box and a move
     * there would swallow the lengthening press.
     */
    private fun beginShaftResize(event: MotionEvent, box: PageBox, pointerIndex: Int = 0): Boolean {
        val shaft = selection?.let { shaftOfSelection(it) } ?: return false
        val start = shaftResizeStart(event, box, viewport, shaft, pointerIndex) ?: return false
        activePointerId = event.getPointerId(pointerIndex); beginResize(start)
        return true
    }

    /** Latch a resize from its grab point: the axis, the end that stays, and the pointer's start. */
    private fun beginResize(start: ResizeStart) {
        resizing = true
        endMagnet.reset()
        snapshot()
        resizeAxis = start.axis
        resizeAnchorX = start.anchorX
        resizeAnchorY = start.anchorY
        resizeStartPtX = start.startPtX
        resizeStartPtY = start.startPtY
    }

    /**
     * The shaft of a single selected **line or arrow**, or null — its two ends are the only resize
     * handles those families have (`SelectionShaft`).
     */
    fun shaftOfSelection(sel: ActiveSelection): SelectionShaft? {
        val ref = sel.refs.singleOrNull() ?: return null
        val page = pageAt(sel.pageIndex) ?: return null
        return shaftOf(page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex))
    }

    /**
     * The index of the shape's vertex under a touch at ([viewX], [viewY]), or -1 when none is within
     * [DrawingSurfaceDefaults.HANDLE_HIT_PX] of it. Runs in view px against the drawn dots, so what
     * the user sees is what they can grab.
     */
    private fun vertexHandleAt(
        shape: ParametricShapeElement,
        box: PageBox,
        viewX: Float,
        viewY: Float,
    ): Int {
        for (i in shape.vertices.indices) {
            val v = shape.vertices[i]
            val x = box.toViewX(v.x, viewport.scrollX)
            val y = box.toViewY(v.y, viewport.scrollY)
            if (hypot(viewX - x, viewY - y) <= DrawingSurfaceDefaults.HANDLE_HIT_PX) return i
        }
        return -1
    }

    /** Latch the drag base and start dragging vertex [index] of [shape]. */
    private fun beginVertexDrag(shape: ParametricShapeElement, index: Int) {
        draggingVertex = true
        vertexIndex = index
        vertexBase = shape
        snapshot()
    }

    /**
     * Move the dragged corner to the pointer (snapping sides to 0/30/45/90° when [snapVertices] holds).
     * Re-applied from the live base each frame so the drag accumulates no rounding drift.
     */
    fun dragVertex(event: MotionEvent) { val idx = event.trackedPointerIndex(activePointerId); if (idx >= 0) dragVertexTo(event.getX(idx), event.getY(idx)) }

    /** Re-apply a live corner/spline handle drag at a view-px position (shared with edge auto-scroll). */
    fun dragVertexTo(viewX: Float, viewY: Float) {
        val sel = selection ?: return
        val box = layout().boxes.getOrNull(sel.pageIndex) ?: return
        val page = pageAt(sel.pageIndex) ?: return
        val rawX = box.toPtX(viewX, viewport.scrollX)
        val rawY = box.toPtY(viewY, viewport.scrollY)
        splineGrab?.let { grab ->
            val updated = moveSplineHandle(grab, rawX, rawY)
            val edited = ElementEdits.replaceElementOn(page, grab.spline, updated) ?: return
            setDocument(document().copy(pages = document().pages.toMutableList().also { it[sel.pageIndex] = edited }))
            splineGrab = grab.copy(spline = updated)
            refresh()
            return
        }
        val base = vertexBase ?: return
        val (x, y) = if (!ParametricShapes.isConic(base) && snapVertices()) ParametricShapes.snappedVertex(base, vertexIndex, rawX, rawY) else rawX to rawY
        val updated = ParametricShapes.moveVertex(base, vertexIndex, x, y)
        if (updated === base) return
        val edited = ElementEdits.replaceElementOn(page, base, updated) ?: return
        setDocument(document().copy(pages = document().pages.toMutableList().also { it[sel.pageIndex] = edited }))
        vertexBase = updated
        refresh()
    }

    /** End a vertex drag; the whole drag records as one undo step with the rest of the gesture. */
    fun commitVertexDrag() {
        draggingVertex = false
        vertexIndex = -1
        vertexBase = null
        splineGrab = null
    }

    /** True if every element in [sel] supports rotation (`Stroke`, `CircuitElement`, `ParametricShapeElement`, `SplineElement`). */
    fun isAllStrokes(sel: ActiveSelection): Boolean {
        val page = pageAt(sel.pageIndex) ?: return false
        return sel.refs.isNotEmpty() && sel.refs.all {
            val el = page.layers.getOrNull(it.layerIndex)?.elements?.getOrNull(it.elementIndex)
            el is Stroke || el is CircuitElement || el is ParametricShapeElement || el is SplineElement
        }
    }

    /** Checks whether a touch hits a parameter slider of a single selected plot. */
    fun tryBeginSlide(event: MotionEvent, pointerIndex: Int = 0): Boolean {
        val sel = selection ?: return false
        val box = layout().boxes.getOrNull(sel.pageIndex) ?: return false
        val page = pageAt(sel.pageIndex) ?: return false
        if (sel.refs.size != 1) return false
        val ref = sel.refs.first()
        val plot = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? PlotElement ?: return false
        if (plot.parameters.isEmpty()) return false
        val tracks = PlotSliders.computeSliderTracks(plot, box, viewport.scrollX, viewport.scrollY)
        val hit = PlotSliders.hitTestSlider(tracks, event.getX(pointerIndex), event.getY(pointerIndex)) ?: return false
        activePointerId = event.getPointerId(pointerIndex); beginSlide(hit, ref, event.getX(pointerIndex))
        return true
    }

    private fun beginSlide(track: PlotSliderTrack, ref: ElementRef, touchX: Float) {
        slidingParam = true
        activeTrack = track
        sliderPlotRef = ref
        snapshot()
        val newVal = track.valueForTouch(touchX)
        applySliderValue(newVal)
    }

    private fun applySliderValue(newVal: Double) {
        val track = activeTrack ?: return
        val ref = sliderPlotRef ?: return
        val sel = selection ?: return
        val doc = document()
        val page = pageAt(sel.pageIndex) ?: return
        val oldPlot = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? PlotElement ?: return
        val newPlot = PlotElementFactory.updateParameter(oldPlot, track.paramName, newVal)
        // The slider's plot is on the selected page, so replace it there: no whole-document search.
        val edited = ElementEdits.replaceElementOn(page, oldPlot, newPlot) ?: return
        setDocument(doc.copy(pages = doc.pages.toMutableList().also { it[sel.pageIndex] = edited }))
        activeTrack = track.copy(value = newVal)
        render()
    }

    fun slideParam(event: MotionEvent) {
        val track = activeTrack ?: return
        val idx = event.trackedPointerIndex(activePointerId); if (idx < 0) return
        applySliderValue(track.valueForTouch(event.getX(idx)))
    }

    fun commitSlide() {
        slidingParam = false
        activeTrack = null
        sliderPlotRef = null
    }

    /** Checks whether a touch hits a row or column divider of a single selected table. */
    fun tryBeginDividerDrag(event: MotionEvent, pointerIndex: Int = 0): Boolean {
        val sel = selection ?: return false
        val box = layout().boxes.getOrNull(sel.pageIndex) ?: return false
        val page = pageAt(sel.pageIndex) ?: return false
        if (sel.refs.size != 1) return false
        val ref = sel.refs.first()
        val table = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex) as? TableElement ?: return false
        val hit = TableDividers.hitTest(table, ref, box, viewport.scrollX, viewport.scrollY, event.getX(pointerIndex), event.getY(pointerIndex)) ?: return false
        activePointerId = event.getPointerId(pointerIndex); beginDividerDrag(hit)
        return true
    }

    private fun beginDividerDrag(hit: TableDividerHit) {
        draggingDivider = true
        activeDivider = hit
        snapshot()
    }

    fun dragDivider(event: MotionEvent) {
        val hit = activeDivider ?: return
        val idx = event.trackedPointerIndex(activePointerId); if (idx < 0) return
        val sel = selection ?: return
        val box = layout().boxes.getOrNull(sel.pageIndex) ?: return
        val page = pageAt(sel.pageIndex) ?: return
        val table = page.layers.getOrNull(hit.tableRef.layerIndex)?.elements?.getOrNull(hit.tableRef.elementIndex) as? TableElement ?: return

        val newTable = if (hit.isColumn) {
            val touchXPt = box.toPtX(event.getX(idx), viewport.scrollX)
            val newWidth = (touchXPt - hit.startPt).coerceAtLeast(TableElementFactory.MIN_COL_WIDTH_PT)
            TableElementFactory.updateColWidth(table, hit.index, newWidth)
        } else {
            val touchYPt = box.toPtY(event.getY(idx), viewport.scrollY)
            val newHeight = (touchYPt - hit.startPt).coerceAtLeast(TableElementFactory.MIN_ROW_HEIGHT_PT)
            TableElementFactory.updateRowHeight(table, hit.index, newHeight)
        }

        val edited = ElementEdits.replaceElementOn(page, table, newTable) ?: return
        val doc = document()
        setDocument(doc.copy(pages = doc.pages.toMutableList().also { it[sel.pageIndex] = edited }))
        render()
    }

    fun commitDividerDrag() {
        draggingDivider = false
        activeDivider = null
    }

    private fun beginMove(event: MotionEvent, box: PageBox, pointerIndex: Int = 0) {
        magnet.reset()
        moving = true
        snapshot()
        moveStartPtX = box.toPtX(event.getX(pointerIndex), viewport.scrollX)
        moveStartPtY = box.toPtY(event.getY(pointerIndex), viewport.scrollY)
        livePointerPtX = moveStartPtX
        livePointerPtY = moveStartPtY
    }

    private fun beginRotate(event: MotionEvent, box: PageBox, pivotX: Double, pivotY: Double, pointerIndex: Int = 0) {
        rotating = true
        snapshot()
        rotatePivotX = pivotX
        rotatePivotY = pivotY
        rotateStartAngle = atan2(box.toPtY(event.getY(pointerIndex), viewport.scrollY) - pivotY, box.toPtX(event.getX(pointerIndex), viewport.scrollX) - pivotX)
    }

    /** Latch the document a transform starts from, both as the undo point and as the live base. */
    private fun snapshot() {
        val d = document()
        beginGesture(d)
        startDoc = d
    }

    /** Drag the selection: translate the elements from their gesture-start positions, live. */
    fun moveSelect(event: MotionEvent) { val idx = event.trackedPointerIndex(activePointerId); if (idx >= 0) moveTo(event.getX(idx), event.getY(idx)) }

    /**
     * Re-apply the live move for a **view-px** pointer position. Exposed apart from [moveSelect] so
     * the drag auto-scroll can re-run the move with the finger's last position after it scrolls the
     * page under a held finger — the selection then travels with the scrolling sheet.
     */
    fun moveSelectTo(viewX: Float, viewY: Float) = moveTo(viewX, viewY)

    private fun moveTo(viewX: Float, viewY: Float) = transform { sel, start, box ->
        val curX = box.toPtX(viewX, viewport.scrollX)
        val curY = box.toPtY(viewY, viewport.scrollY)
        livePointerPtX = curX
        livePointerPtY = curY
        val rawDx = curX - moveStartPtX
        val rawDy = curY - moveStartPtY
        // The reach is **screen** pixels whatever the zoom (`thresholdFor`), the magnet holds the pin it
        // caught between frames, and the pin the press went down on is asked before the nearest pair.
        val (dx, dy) = magnet.translation(
            start.pages.getOrNull(sel.pageIndex), sel.refs, rawDx, rawDy,
            CircuitSnapping.thresholdFor(box.scale), grab = moveStartPtX to moveStartPtY,
        )
        SelectionOps.translate(
            start.pages, sel.pageIndex, sel.refs,
            dx, dy,
        )
    }

    /**
     * Resize the selection about the gesture's anchor. A corner drag scales both axes — by one ratio
     * ([ResizeAxis.BOTH]) for a picture or a mixed selection, by each axis's own ([ResizeAxis.FREE])
     * for a single figure — and an edge drag scales **only its own axis**. Either way the transform is recomputed from
     * the gesture-start snapshot each frame, so a long drag accumulates no rounding drift.
     */
    fun resizeSelect(event: MotionEvent) { val idx = event.trackedPointerIndex(activePointerId); if (idx >= 0) resizeSelectTo(event.getX(idx), event.getY(idx)) }

    /** Re-apply a live resize at a view-px position (shared with edge auto-scroll). */
    fun resizeSelectTo(viewX: Float, viewY: Float) = transform { sel, start, box ->
        livePointerPtX = box.toPtX(viewX, viewport.scrollX)
        livePointerPtY = box.toPtY(viewY, viewport.scrollY)
        if (resizeAxis == ResizeAxis.SHAFT) {
            // A line's or an arrow's end follows the hand's own travel from where the end was — not from the
            // press, which lands up to a fingertip off the ink — and lands on the pin it is aimed at
            // (`shaftEndDrag`).
            shaftEndDrag(
                start.pages, sel.pageIndex, sel.refs,
                resizeAnchorX, resizeAnchorY,
                resizeStartPtX, resizeStartPtY,
                livePointerPtX, livePointerPtY,
                box.scale, endMagnet,
            )
        } else {
            val (sx, sy) = SelectionResizeMath.dragScaleFactors(
                resizeAxis, resizeAnchorX, resizeAnchorY, resizeStartPtX, resizeStartPtY, livePointerPtX, livePointerPtY,
                DrawingSurfaceDefaults.MIN_RESIZE, DrawingSurfaceDefaults.MAX_RESIZE,
            )
            SelectionOps.scaleXY(start.pages, sel.pageIndex, sel.refs, sx, sy, resizeAnchorX, resizeAnchorY)
        }
    }

    /** Rotate the selection's strokes by the angle swept around the pivot since the gesture start. */
    fun rotateSelect(event: MotionEvent) { val idx = event.trackedPointerIndex(activePointerId); if (idx >= 0) rotateSelectTo(event.getX(idx), event.getY(idx)) }

    /** Re-apply a live rotation at a view-px position (shared with edge auto-scroll). */
    fun rotateSelectTo(viewX: Float, viewY: Float) = transform { sel, start, box ->
        val swept = atan2(box.toPtY(viewY, viewport.scrollY) - rotatePivotY, box.toPtX(viewX, viewport.scrollX) - rotatePivotX) - rotateStartAngle
        // Snapping the swept angle (not the absolute one) keeps the steps relative to where the
        // selection started, so a snapped drag returns exactly to the original orientation at rest.
        val angle = if (snapRotation()) Snapping.snapAngle(swept) else swept
        SelectionOps.rotate(start.pages, sel.pageIndex, sel.refs, angle, rotatePivotX, rotatePivotY)
    }

    /** The shared body of the three live transforms: recompute from the snapshot, then repaint. */
    private inline fun transform(pages: (ActiveSelection, Document, PageBox) -> List<Page>) {
        val sel = selection ?: return
        val start = startDoc ?: return
        val box = layout().boxes.getOrNull(sel.pageIndex) ?: return
        setDocument(document().copy(pages = pages(sel, start, box)))
        refresh()
    }

    /**
     * Finish a move: if the selection's centre now sits over a different page, re-home the elements
     * onto that page's top layer (mapping through both pages' pt frames so they land where they're
     * dropped). The whole move records as one undoable edit by the caller's gesture bookkeeping.
     *
     * A press inside the outline that never travelled leaves the selection **selected**: the box's air is
     * part of what the reader picked, so letting go there would drop the selection on the very press that
     * meant to hold it. Only a press outside the outline clears it ([beginBand]).
     */
    fun commitMove() {
        val sel = selection ?: return
        val srcBox = layout().boxes.getOrNull(sel.pageIndex) ?: return
        val page = pageAt(sel.pageIndex) ?: return
        val b = SelectionTester.boundsOf(page, sel.refs) ?: return
        val centreXContent = ((b.left + b.right) / 2 * srcBox.scale + srcBox.leftPx).toFloat()
        val centreYContent = ((b.top + b.bottom) / 2 * srcBox.scale + srcBox.topPx).toFloat()
        val target = layout().nearestPage(centreXContent, centreYContent) ?: return
        if (target.index == sel.pageIndex) return
        val s = srcBox.scale.toDouble() / target.scale.toDouble()
        val dx = (srcBox.leftPx - target.leftPx) / target.scale.toDouble()
        val dy = (srcBox.topPx - target.topPx) / target.scale.toDouble()
        val (pages, refs) = SelectionOps.moveToPage(document().pages, sel.pageIndex, target.index, sel.refs, s, dx, dy)
        setDocument(document().copy(pages = pages))
        selection = if (refs.isEmpty()) null else ActiveSelection(target.index, refs)
        onSelectionChanged(selection != null)
        refresh()
    }

    private fun beginBand(event: MotionEvent, lasso: Boolean, pointerIndex: Int = 0) {
        val ex = event.getX(pointerIndex); val ey = event.getY(pointerIndex)
        clearSelection()
        activePointerId = event.getPointerId(pointerIndex)
        banding = true
        bandPage = layout().pageAt(ex + viewport.scrollX, ey + viewport.scrollY)?.index ?: 0
        val box = layout().boxes.getOrNull(bandPage)
        val start = if (box != null) Vec2(box.toPtX(ex, viewport.scrollX), box.toPtY(ey, viewport.scrollY)) else Vec2(0.0, 0.0)
        bandStart = start
        bandEnd = start
        bandPrecision = precisionOf(event, pointerIndex)
        tracingLasso = lasso
        lassoPoly.clear()
        if (tracingLasso) addLassoPoint(ex, ey)
        render()
    }

    fun bandMove(event: MotionEvent) { val idx = event.trackedPointerIndex(activePointerId); if (idx >= 0) bandTo(event.getX(idx), event.getY(idx)) }

    /**
     * Re-apply the live marquee end from a **view-px** pointer position. The shared body of [bandMove]
     * and the drag auto-scroll, which re-runs it under a held finger after the page scrolls so the band
     * reaches the content arriving from the edge.
     */
    fun bandTo(viewX: Float, viewY: Float) {
        val box = layout().boxes.getOrNull(bandPage) ?: return
        bandEnd = Vec2(box.toPtX(viewX, viewport.scrollX), box.toPtY(viewY, viewport.scrollY))
        if (tracingLasso) addLassoPoint(viewX, viewY)
        render()
    }

    /** Record one lasso sample, converting view px -> page-local pt against the banding page. */
    private fun addLassoPoint(viewX: Float, viewY: Float) {
        val box = layout().boxes.getOrNull(bandPage) ?: return
        lassoPoly.add(Vec2(box.toPtX(viewX, viewport.scrollX), box.toPtY(viewY, viewport.scrollY)))
    }

    /**
     * Up from a marquee: a tap (no real drag) picks the topmost element; a rectangle drag selects
     * everything wholly enclosed; a lasso drag selects everything wholly inside the traced polygon.
     */
    fun commitBand() {
        val box = layout().boxes.getOrNull(bandPage) ?: return
        val page = pageAt(bandPage) ?: return
        val layer = activeLayerOf(page)
        val region = if (tracingLasso) SelectionRegion.Polygon(lassoPoly)
            else rectRegion(bandStart.x, bandStart.y, bandEnd.x, bandEnd.y)
        val refs = region.pickedAtLift(page, bandStart, box.scale, layer, bandPrecision, density())
        selection = if (refs.isEmpty()) null else ActiveSelection(bandPage, refs)
        onSelectionChanged(selection != null)
        render()
    }

}
