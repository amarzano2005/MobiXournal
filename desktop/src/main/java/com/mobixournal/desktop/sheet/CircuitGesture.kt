package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.ink.pagePointOf
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.runtime.MutableState
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.render.CircuitElementFactory
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.EndsMagnet
import com.mobixournal.render.FigureWidthSamples
import com.mobixournal.render.LivingPlacement
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.Vec2
import kotlin.math.hypot

/** Fixed snapped origin and moving endpoint, as in the Android shape draft. */
internal class FigurePlacementDrag(
    kind: ShapeKind,
    page: Page?,
    press: Vec2,
    private val scale: Float,
    hiddenLayers: Set<Int> = emptySet(),
    snapToGrid: Boolean = false,
) {
    private val magnet = EndsMagnet()
    private val grid = page?.takeIf { snapToGrid }?.let {
        com.mobixournal.render.Snapping.lattice(it.background, it.width)::snap
    }
    val targets = page?.let { CircuitSnapping.draftTargets(kind, it, hiddenLayers) }.orEmpty()
    private val dragTargets = if (com.mobixournal.render.FigurePinSnap.usesOutlineSnap(kind)) emptyList() else targets
    private val anchor = magnet.draftPoint(press.x, press.y, true, dragTargets, scale, grid)
    val endCaught: Boolean get() = magnet.caught.lastOrNull() != null
    val caught: List<CircuitSnapping.PinTarget> get() = magnet.caught.filterNotNull()
    val initialSpan = CircuitSpan(anchor.first, anchor.second, anchor.first, anchor.second)

    fun spanAt(pointer: Vec2): CircuitSpan {
        val (x, y) = magnet.draftPoint(pointer.x, pointer.y, false, dragTargets, scale, grid)
        return CircuitSpan(anchor.first, anchor.second, x, y)
    }
}

internal fun CircuitSpan.guided(tab: DesktopTab): CircuitSpan {
    val guide = tab.guide ?: return this
    val (sx, sy) = guide.project(tab.page, startX, startY)
    val (ex, ey) = guide.project(tab.page, endX, endY)
    if (sx == ex && sy == ey && (startX != endX || startY != endY)) return this
    return CircuitSpan(sx, sy, ex, ey)
}

internal data class CircuitSpan(
    val startX: Double,
    val startY: Double,
    val endX: Double,
    val endY: Double,
)

/**
 * The span a drag across [page] means for [kind], with both ends pulled onto the nearest pin or wire
 * end in reach.
 *
 * Pure, so the magnet is a JVM test rather than something to feel for with a pen. [scale] is the view's
 * page-points-to-pixels factor, which is what sets the magnet's reach on screen.
 */
internal fun circuitSpan(
    kind: ShapeKind,
    page: Page,
    startX: Double,
    startY: Double,
    endX: Double,
    endY: Double,
    scale: Float,
    /** The live drag's hold, one per end; null judges each frame on its own (a test, a click). */
    magnet: EndsMagnet? = null,
    hiddenLayers: Set<Int> = emptySet(),
): CircuitSpan {
    val targets = CircuitSnapping.draftTargets(kind, page, hiddenLayers)
    val (sx, sy) = magnet?.draftPoint(startX, startY, true, targets, scale)
        ?: CircuitSnapping.snapPoint(page, startX, startY, false, true, scale, targets)
    val (ex, ey) = magnet?.draftPoint(endX, endY, false, targets, scale)
        ?: CircuitSnapping.snapPoint(page, endX, endY, false, true, scale, targets)
    return CircuitSpan(sx, sy, ex, ey)
}

/**
 * The component [span] places, drawn in [ink] at [widthPt] — the preview the sheet paints while the pen
 * is still down, and (with an id minted at the commit) the element that lands.
 *
 * It is `CircuitElementFactory.placedElementFor`, the same placement rule the tablet commits with: a tap
 * is the family's canonical length, a drag spans its two ends. Nothing here decides geometry. The width
 * is the drag's own number ([FigureWidthSamples]) — the pen's filtered mean — not the strip's setting;
 * it defaults to the setting for a caller with no drag behind it (a test, a click).
 */
internal fun circuitPreview(
    kind: ShapeKind,
    span: CircuitSpan,
    ink: DesktopInk,
    widthPt: Double = ink.width.toDouble(),
): Element? {
    if (hypot(span.endX - span.startX, span.endY - span.startY) < 2.0) return null
    return CircuitElementFactory.placedElementFor(
        symbol = kind.name,
        startX = span.startX,
        startY = span.startY,
        endX = span.endX,
        endY = span.endY,
        strokeColor = ink.colour,
        strokeWidth = widthPt,
    )
}

/**
 * The element a lifted [span] commits: the same geometry and the same width the preview drew
 * ([circuitPreview]), with the identity the model mints at a placement ([LivingPlacement.circuitBetween]).
 */
internal fun circuitElementForSpan(
    kind: ShapeKind,
    span: CircuitSpan,
    ink: DesktopInk,
    widthPt: Double = ink.width.toDouble(),
): Element? =
    LivingPlacement.circuitBetween(
        kind = kind,
        startX = span.startX,
        startY = span.startY,
        endX = span.endX,
        endY = span.endY,
        colour = ink.colour,
        strokeWidthPt = widthPt,
    )

/**
 * A press with a **circuit slot**: the part is pulled out of the sheet along the pen.
 *
 * The gesture is the tablet's: the press anchors one end, every move re-aims the other through the
 * magnet, the sheet shows the part at the current span, and the lift hands that span over — so nothing
 * is written until it lifts, and the placement is one edit and one undo step.
 *
 * It is not ink ([DesktopTool.inksByPackets] is false for a circuit slot), so the pen's packets stand
 * aside and this Compose gesture keeps the drag even with the stylus in proximity. The drag reaches the
 * canvas's border and keeps pulling (`DragView`), so a component may be longer than the window.
 */
internal suspend fun AwaitPointerEventScope.circuitDrag(
    start: PointerInputChange,
    kind: ShapeKind,
    page: Page,
    /** The tab whose sheet paints the pin the drag has caught. */
    tab: DesktopTab,
    ink: DesktopInk,
    view: DragView,
    previewLiving: MutableState<Element?>?,
    snapToGrid: Boolean,
    /** The pressure a change carries, so the part's width follows the whole drag ([FigureWidthSamples]). */
    pressures: (PointerInputChange) -> Float = { 1f },
    onLiveDrag: ((() -> Unit)?) -> Unit,
    /** The part's span and the width the drag settled on, in pt. */
    onPlace: (ShapeKind, CircuitSpan, Double) -> Unit,
) {
    val (x0, y0) = pagePointOf(start.position.x, start.position.y, density, view.current())
    if (x0 !in 0.0..view.pageW.toDouble() || y0 !in 0.0..view.pageH.toDouble()) return
    // A part slot is a slot like the others: the press **lets go** of the selection before pulling the next
    // part out (`letGoForSlot`, the tablet's rule), so a tap on the sheet is the way out of a selection.
    letGoForSlot(tab)
    var lastX = start.position.x
    var lastY = start.position.y
    var cancelled = false
    val cancel = {
        cancelled = true
        previewLiving?.value = null
    }
    onLiveDrag(cancel)

    // One hold per end, for the whole drag: the part does not flicker between a pin and the hand while the
    // pen rests on the edge of the reach.
    val placement = FigurePlacementDrag(kind, page, Vec2(x0, y0), view.current().zoom * density, tab.hiddenOn(tab.page), snapToGrid)
    val widths = FigureWidthSamples().also { it.reset(figureDragWidth(ink, pressures(start))) }

    /** The span from the press to the pointer at ([px], [py]), magnet and preview in one place. */
    fun spanAt(px: Float, py: Float): CircuitSpan {
        val (x1, y1) = pagePointOf(px, py, density, view.current())
        return placement.spanAt(Vec2(x1, y1)).guided(tab)
    }

    fun preview(px: Float, py: Float) {
        val span = spanAt(px, py)
        // The pins the two ends have caught, lit while the hand is still down: the part lands on a pin the
        // user has already seen, not on one that only appears at the lift.
        tab.magnetTargets = placement.caught
        tab.draftPinSpan = span
        previewLiving?.value = circuitPreview(kind, span, ink, widths.mean)
    }

    tab.draftPinSpan = placement.initialSpan.guided(tab)
    tab.magnetTargets = placement.caught
    // The preview begins only once the hand pulls the part out, avoiding any natural-size flash on down.
    view.beginDrag(lastX, lastY) { px, py -> preview(px, py) }
    try {
        while (!cancelled) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == start.id } ?: continue
            if (cancelled) break
            lastX = change.position.x
            lastY = change.position.y
            view.moved(lastX, lastY)
            widths.add(figureDragWidth(ink, pressures(change)))
            preview(lastX, lastY)
            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                val span = tab.draftPinSpan ?: break
                previewLiving?.value = null
                if (!cancelled) onPlace(kind, span, widths.mean)
                break
            }
            change.consume()
        }
    } finally {
        view.endDrag()
        previewLiving?.value = null
        tab.magnetTargets = emptyList()
        tab.draftPinSpan = null
        onLiveDrag(null)
    }
}

/**
 * A press with a circuit slot, or false when [tool] is not one — the canvas's dispatch, kept beside the
 * drag it decides so the pointer file is about the pointer and not about components.
 *
 * A canvas with no shell behind it (`targets.onPlaceCircuit` null, as in a test) commits the family's own
 * default part, which is the same element the shell would build.
 */
internal suspend fun AwaitPointerEventScope.circuitPress(
    start: PointerInputChange,
    tool: DesktopTool,
    tab: DesktopTab,
    ink: DesktopInk,
    view: DragView,
    targets: PagePressTargets,
    onEdited: (Int) -> Unit,
    /** The pressure a change carries, so a dragged part takes the pen's filtered width. */
    pressures: (PointerInputChange) -> Float = { 1f },
): Boolean {
    if (circuitFamilyOf(tool) == null) return false
    val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return false
    circuitDrag(
        start = start,
        kind = targets.circuitKind,
        page = page,
        tab = tab,
        ink = ink,
        view = view,
        previewLiving = targets.livingPreview,
        snapToGrid = targets.figures.snapToGrid,
        pressures = pressures,
        onLiveDrag = targets.onLiveDrag,
        onPlace = targets.onPlaceCircuit ?: { kind, span, widthPt ->
            circuitElementForSpan(kind, span, ink, widthPt)?.let { element -> placeLivingElement(tab, element, onEdited) }
            Unit
        },
    )
    return true
}
