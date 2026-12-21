package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.tools.DesktopTool

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.render.PointMagnet
import com.mobixournal.render.ResizeAxis
import com.mobixournal.render.SelectionResizeMath
import com.mobixournal.render.Vec2
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.shaftResizeToPin
import com.mobixournal.render.Bounds
import com.mobixournal.render.SelectionShaft
import com.mobixournal.render.shaftOf
import com.mobixournal.render.shaftTurn
import com.mobixournal.render.ElementInteraction
import com.mobixournal.render.ElementRef
import com.mobixournal.render.PageSelection
import com.mobixournal.render.SelectionRegion
import com.mobixournal.render.SelectionTester
import com.mobixournal.render.rectRegion
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * The window's **selection geometry**: what a press on a selected page means, and the factors a drag on a
 * handle produces.
 *
 * Pure and free of Compose, so the decisions are a JVM test rather than a gesture to poke at. The editing
 * itself is not here — that is `SelectionEdit` in `mobix-core`, shared with the tablet — and neither is the
 * region: this file only answers *which* handle the pointer grabbed and *how far* it was dragged, in page
 * points. The canvas turns those answers into one `SelectionEdit` call per move.
 */

/** What a press inside a live selection grabbed. */
enum class SelectionHandle {
    /** Not on the selection: a new region starts here. */
    NONE,

    /** Inside the outline: the selection moves. */
    BODY,

    /** One of the four corner handles: the selection scales about the opposite corner. */
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,

    /** The handle above the outline: the selection turns about its centre. */
    ROTATE,

    /** Four edge handles: stretch a single axis. */
    TOP,
    BOTTOM,
    LEFT,
    RIGHT,

    /**
     * The two ends of a **line or an arrow**: the only handles those families have, because their one
     * degree of freedom is the length of their shaft (`SelectionShaft`). The dragged end follows the
     * pointer and the other stays.
     */
    SHAFT_TAIL,
    SHAFT_TIP,
}

/** The one element a selection holds, or null when it holds none or several. */
fun singleElementOf(page: Page, selection: PageSelection): Element? =
    selection.refs.singleOrNull()?.let { ref ->
        page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
    }

internal fun canRotateSelection(page: Page, selection: PageSelection): Boolean =
    selection.refs.isNotEmpty() && selection.refs.all { ref ->
        page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
            ?.let { ElementInteraction.profileOf(it).rotatable } == true
    }

/** How far above the outline's top edge the rotate handle sits, in page points at 100 %. */
const val ROTATE_HANDLE_GAP_PT = 26.0

/** The smallest scale a handle drag may produce, so a flourish cannot collapse the selection to a line. */
const val MIN_SELECTION_SCALE = com.mobixournal.render.SelectionResizeMath.MIN_SCALE

/**
 * The largest scale a handle drag may produce, so a stretch cannot fling the selection off the page.
 *
 * The tablet's own ceiling (`DrawingSurfaceDefaults.MAX_RESIZE`): a factor read off a drag is a ratio of a
 * span, and on a small box a hand's travel divided by a short span runs away.
 */
const val MAX_SELECTION_SCALE = com.mobixournal.render.SelectionResizeMath.MAX_SCALE

/**
 * The extent below which a box is **a line** on that axis rather than a box: the thickness a pen draws, so a
 * stroke's box is exactly that thick on its short side (a default pen, and the margin
 * `ElementBounds.TAP_PAD` gives a thin stroke so it stays pickable).
 *
 * Stretching across such an axis could only multiply it by a factor read from a point or two of travel, which
 * is why the handles that would do it are not offered there (`docs/selection.md`).
 */
const val FLAT_PT = com.mobixournal.render.SelectionResizeMath.FLAT_PT

/** True when the box has no extent worth stretching along x — a line, not a box with a width. */
val Bounds.isFlatX: Boolean get() = width <= FLAT_PT

/** True when the box has no extent worth stretching along y — see [isFlatX]. */
val Bounds.isFlatY: Boolean get() = height <= FLAT_PT

/** Where the rotate handle's centre is, in page points. */
fun rotateHandleOf(bounds: Bounds, gapPt: Double = ROTATE_HANDLE_GAP_PT): Pair<Double, Double> =
    (bounds.right + gapPt) to ((bounds.top + bounds.bottom) / 2.0)

/**
 * Whether a **corner** drag keeps the selection's proportions.
 *
 * Pictures and mixed selections lock proportions by default; `Shift` locks any corner, so a figure
 * can still be scaled proportionally by hand.
 */
fun cornerLocksAspect(element: Element?, shift: Boolean): Boolean =
    com.mobixournal.render.SelectionResizeMath.cornerLocksAspect(element, shift || element.desktopAspectLocked() == true, lockMixed = false)

fun selectionHandleAt(
    selection: PageSelection,
    x: Double,
    y: Double,
    tolPt: Double,
    rotateGapPt: Double = ROTATE_HANDLE_GAP_PT,
    includeEdges: Boolean = true,
    includeRotate: Boolean = true,
    /** The shaft when the selection is a single line or arrow; null for every other selection. */
    shaft: SelectionShaft? = null,
    /** False when a single parametric shape uses vertex grips instead of rectangular box handles. */
    includeBoxResize: Boolean = true,
    /** Optional true-shape body hit test overriding the rectangular [selection.region]. */
    bodyHit: (() -> Boolean)? = null,
    /** Optional single element whose top outline anchors the rotate stem. */
    singleElement: Element? = null,
    handlePx: Float = ElementInteraction.DESKTOP_HANDLE_HIT_PX,
    handleInsidePx: Float = ElementInteraction.DESKTOP_HANDLE_INSIDE_PX,
): SelectionHandle {
    val box = selection.bounds
    val (reachX, reachY) = handleReach(box, tolPt)
    // A line and an arrow are **not** figures: their shaft is the only thing a drag may change, so they
    // wear two end grips and a turn ring hung on the ink itself (`shaftTurn`) — no corners, no sides, and
    // no box, because a rectangle round a shaft promises eight handles the ink does not have.
    if (shaft != null) {
        val endReach = minOf(tolPt, shaft.length / 3.0).coerceAtLeast(tolPt / handlePx)
        if (near(x, y, shaft.tailX, shaft.tailY, endReach, endReach)) return SelectionHandle.SHAFT_TAIL
        if (near(x, y, shaft.tipX, shaft.tipY, endReach, endReach)) return SelectionHandle.SHAFT_TIP
        val turn = shaftTurn(shaft, rotateGapPt)
        if (includeRotate && kotlin.math.hypot(x - turn.ringX, y - turn.ringY) <= tolPt) return SelectionHandle.ROTATE
        val onInk = bodyHit?.invoke() ?: (com.mobixournal.render.StrokeHitTester.pointSegmentDistance(
            x, y, shaft.tailX, shaft.tailY, shaft.tipX, shaft.tipY,
        ) <= tolPt.coerceAtMost(ElementInteraction.MOVE_GRAB_PAD))
        if (onInk) return SelectionHandle.BODY
        return SelectionHandle.NONE
    }
    if (includeRotate) {
        val stem = com.mobixournal.render.ElementHitTester.rotateStemRight(singleElement, box, rotateGapPt)
        if (kotlin.math.hypot(x - stem.knobX, y - stem.knobY) <= tolPt) return SelectionHandle.ROTATE
    }
    val scale = handlePx / tolPt
    val insetX = minOf(handleInsidePx / scale, box.width / 3)
    val insetY = minOf(handleInsidePx / scale, box.height / 3)
    val interior = !box.isFlatX && !box.isFlatY && x > box.left + insetX && x < box.right - insetX &&
        y > box.top + insetY && y < box.bottom - insetY
    if (interior && (bodyHit?.invoke() ?: selection.region.inside(x, y))) return SelectionHandle.BODY
    if (includeBoxResize && !interior && !box.isFlatX && !box.isFlatY) {
        val corners = listOf(
            SelectionHandle.TOP_LEFT to (box.left to box.top),
            SelectionHandle.TOP_RIGHT to (box.right to box.top),
            SelectionHandle.BOTTOM_LEFT to (box.left to box.bottom),
            SelectionHandle.BOTTOM_RIGHT to (box.right to box.bottom),
        )
        for ((handle, at) in corners) {
            if (near(x, y, at.first, at.second, reachX, reachY)) return handle
        }
    }
    if (includeBoxResize && !interior && includeEdges) {
        val midX = (box.left + box.right) / 2.0
        val midY = (box.top + box.bottom) / 2.0
        val edges = listOf(
            SelectionHandle.TOP to (midX to box.top),
            SelectionHandle.BOTTOM to (midX to box.bottom),
            SelectionHandle.LEFT to (box.left to midY),
            SelectionHandle.RIGHT to (box.right to midY),
        )
        for ((handle, at) in edges) {
            if (handle.stretchesFlatAxis(box)) continue
            val vertical = handle == SelectionHandle.TOP || handle == SelectionHandle.BOTTOM
            val span = if (vertical) box.width else box.height
            if (!ElementInteraction.showEdgeHandlesForSpan((span * scale).toFloat(), span <= FLAT_PT)) continue
            if (near(x, y, at.first, at.second, reachX, reachY)) return handle
        }
    }
    if (bodyHit?.invoke() ?: selection.region.inside(x, y)) return SelectionHandle.BODY
    // A flat box's own band is its body: a press just above or below a line is still the line being held, and
    // that is exactly where the edge handle that could only multiply by one used to sit and do nothing.
    if (bodyHit == null && (box.isFlatX || box.isFlatY) &&
        x >= box.left - reachX && x <= box.right + reachX &&
        y >= box.top - reachY && y <= box.bottom + reachY
    ) {
        return SelectionHandle.BODY
    }
    return SelectionHandle.NONE
}

/**
 * The grab box of a handle, in page points: [tolPt], capped on each axis at a third of that axis's own extent
 * so the middle of the box always stays a move. An axis that is flat keeps the whole radius — see
 * [selectionHandleAt].
 */
private fun handleReach(bounds: Bounds, tolPt: Double): Pair<Double, Double> =
    (if (bounds.isFlatX) tolPt else minOf(tolPt, bounds.width / 3.0)) to
        (if (bounds.isFlatY) tolPt else minOf(tolPt, bounds.height / 3.0))

/** True when this handle would stretch an axis the box has no extent on — it is not offered at all. */
private fun SelectionHandle.stretchesFlatAxis(bounds: Bounds): Boolean = when (this) {
    SelectionHandle.TOP, SelectionHandle.BOTTOM -> bounds.isFlatY
    SelectionHandle.LEFT, SelectionHandle.RIGHT -> bounds.isFlatX
    else -> false
}

/** The corner a handle drag leaves **still** — the opposite one. */
fun anchorOf(bounds: Bounds, handle: SelectionHandle): Pair<Double, Double> = when (handle) {
    SelectionHandle.TOP_LEFT -> bounds.right to bounds.bottom
    SelectionHandle.TOP_RIGHT -> bounds.left to bounds.bottom
    SelectionHandle.BOTTOM_LEFT -> bounds.right to bounds.top
    SelectionHandle.BOTTOM_RIGHT -> bounds.left to bounds.top
    SelectionHandle.TOP -> bounds.left to bounds.bottom
    SelectionHandle.BOTTOM -> bounds.left to bounds.top
    SelectionHandle.LEFT -> bounds.right to bounds.top
    SelectionHandle.RIGHT -> bounds.left to bounds.top
    // A missing or moving handle has no fixed corner; the centre is the one answer that moves nothing else.
    else -> ((bounds.left + bounds.right) / 2.0) to ((bounds.top + bounds.bottom) / 2.0)
}

/**
 * The horizontal and vertical factors a corner or edge drag describes, about the selection's opposite corner.
 *
 * Each axis is its own ratio, so a side drag stretches a figure without forcing the other axis with it; both
 * are clamped — [MIN_SELECTION_SCALE] so crossing the anchor cannot invert the selection mid-gesture, and
 * [MAX_SELECTION_SCALE] so a short span cannot turn a hand's travel into an explosion.
 *
 * An axis the box has no extent on ([isFlatX] / [isFlatY]) keeps a factor of **one**: a line stretched from
 * either end gets longer, never taller, and a **corner** drag on it is the same end handle — the aspect lock
 * has no ratio to keep there, so it is skipped rather than letting it copy a factor read from a couple of
 * points of ink.
 */
fun scaleFactors(
    bounds: Bounds,
    handle: SelectionHandle,
    x: Double,
    y: Double,
    lockAspect: Boolean = false,
    grab: Vec2? = null,
): Pair<Double, Double> {
    val (anchorX, anchorY) = anchorOf(bounds, handle)
    val left = handle == SelectionHandle.LEFT || handle == SelectionHandle.TOP_LEFT || handle == SelectionHandle.BOTTOM_LEFT
    val top = handle == SelectionHandle.TOP || handle == SelectionHandle.TOP_LEFT || handle == SelectionHandle.TOP_RIGHT
    val axis = when (handle) {
        SelectionHandle.LEFT, SelectionHandle.RIGHT -> if (bounds.isFlatX) ResizeAxis.SHAFT else ResizeAxis.X
        SelectionHandle.TOP, SelectionHandle.BOTTOM -> if (bounds.isFlatY) ResizeAxis.SHAFT else ResizeAxis.Y
        SelectionHandle.TOP_LEFT, SelectionHandle.TOP_RIGHT, SelectionHandle.BOTTOM_LEFT, SelectionHandle.BOTTOM_RIGHT -> when {
            bounds.isFlatX && bounds.isFlatY -> ResizeAxis.SHAFT
            bounds.isFlatX -> ResizeAxis.Y
            bounds.isFlatY -> ResizeAxis.X
            lockAspect -> ResizeAxis.BOTH
            else -> ResizeAxis.FREE
        }
        else -> ResizeAxis.SHAFT
    }
    val startX = grab?.x ?: if (left) bounds.left else bounds.right
    val startY = grab?.y ?: if (top) bounds.top else bounds.bottom
    return SelectionResizeMath.dragScaleFactors(axis, anchorX, anchorY, startX, startY, x, y)
}

/**
 * The turn a rotate drag has described so far, in radians, from the grab point to the current one.
 *
 * [snap] rounds it to 15° steps — `Shift` while dragging, the same modifier a figure drag uses to keep a line
 * straight — because a hand-turned right angle is never a right angle.
 */
fun rotationBetween(
    selection: PageSelection,
    fromX: Double,
    fromY: Double,
    toX: Double,
    toY: Double,
    snap: Boolean = false,
    pivotX: Double = (selection.bounds.left + selection.bounds.right) / 2.0,
    pivotY: Double = (selection.bounds.top + selection.bounds.bottom) / 2.0,
): Double {
    val cx = pivotX
    val cy = pivotY
    val from = atan2(fromY - cy, fromX - cx)
    val to = atan2(toY - cy, toX - cx)
    var delta = to - from
    while (delta > PI) delta -= 2 * PI
    while (delta < -PI) delta += 2 * PI
    if (!snap) return delta
    val step = PI / 12.0
    return (delta / step).roundToInt() * step
}

/** True when (x, y) is within each axis's reach of (cx, cy) — the grab box of one handle. */
private fun near(x: Double, y: Double, cx: Double, cy: Double, tolX: Double, tolY: Double): Boolean =
    x >= cx - tolX && x <= cx + tolX && y >= cy - tolY && y <= cy + tolY

/** The selection [tool] starts, or null for a slot that is not one of the two marquee tools. */
internal fun selectionToolOf(tool: DesktopTool): SelectionTool? = when (tool) {
    DesktopTool.MARQUEE -> SelectionTool.MARQUEE
    DesktopTool.LASSO -> SelectionTool.LASSO
    else -> null
}

/** The two ways a region is traced. */
internal enum class SelectionTool { MARQUEE, LASSO }

/** True when the press starts a fresh region rather than acting on the live one. */
fun SelectionHandle.startsRegion(): Boolean = this == SelectionHandle.NONE

/**
 * The selection a finished trace means: `null` when it caught nothing, so no empty outline is left behind.
 * When [page] is given, the region tightens to the union of the caught elements' bounds (`SelectionTester.boundsOf`),
 * matching click-selection and Android instead of keeping an oversized marquee/lasso box.
 */
fun finishedSelection(region: SelectionRegion, caught: Set<ElementRef>, page: Page? = null): PageSelection? {
    if (caught.isEmpty()) return null
    val tight = page?.let { SelectionTester.boundsOf(it, caught) }
    val fitted = if (tight != null) rectRegion(tight.left, tight.top, tight.right, tight.bottom) else region
    return PageSelection(fitted, caught)
}

/**
 * The one transform a **line or an arrow** has: a length change about the end the drag leaves still.
 *
 * The factor is uniform, so the shaft keeps its direction and the glyph its shape — a longer arrow is the
 * same arrow drawn longer, and a line keeps the width of its pen (`SelectionOps.scaleXY`). A selection that
 * is no longer a single connector (the page changed under the drag) is handed back untouched.
 */
internal fun shaftStretch(
    original: Page,
    selection: PageSelection,
    handle: SelectionHandle,
    x0: Double,
    y0: Double,
    x1: Double,
    y1: Double,
    scale: Float = 1f,
    magnet: PointMagnet = PointMagnet(),
    hiddenLayers: Set<Int> = emptySet(),
): Pair<Page, PageSelection> {
    val shaft = shaftOf(singleElementOf(original, selection)) ?: return original to selection
    // The dragged end follows the pointer, so the far one is the anchor: the tail is dragged, the tip stays.
    val anchorX = if (handle == SelectionHandle.SHAFT_TAIL) shaft.tipX else shaft.tailX
    val anchorY = if (handle == SelectionHandle.SHAFT_TAIL) shaft.tipY else shaft.tailY
    val edited = shaftResizeToPin(
        listOf(original), 0, selection.refs, anchorX, anchorY, x0, y0, x1, y1, scale, magnet,
        MIN_SELECTION_SCALE, MAX_SELECTION_SCALE, hiddenLayers,
    ).single()
    val bounds = SelectionTester.boundsOf(edited, selection.refs) ?: return edited to selection
    return edited to selection.copy(region = rectRegion(bounds.left, bounds.top, bounds.right, bounds.bottom))
}
