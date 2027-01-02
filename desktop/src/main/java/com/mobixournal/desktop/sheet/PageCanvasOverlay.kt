package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.ink.shapeKind
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.StrokePathCache
import com.mobixournal.desktop.ink.DraftStrokeCache
import com.mobixournal.desktop.ink.previewTool
import com.mobixournal.desktop.ink.strokeOf
import com.mobixournal.desktop.io.drawPdfPreviewBands
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopTool

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.FigurePins
import com.mobixournal.render.ElementInteraction
import com.mobixournal.render.InkGeometry
import com.mobixournal.render.StrokePredictor
import com.mobixournal.render.TimedInkSample
import com.mobixournal.format.model.Stroke as InkStroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.render.Vec2
import com.mobixournal.render.MagneticHighlighter
import com.mobixournal.render.PageSelection
import com.mobixournal.render.SelectionRegion
import com.mobixournal.render.ShapeKind
import kotlin.math.hypot

/**
 * Everything a page wears **above** its recorded sheet, in the page's own coordinate space: the stroke
 * being drawn, the element being pulled out, the pins a connection would join, the selection and its
 * handles, and the vertical-space grab line.
 *
 * It is drawn by the same rules as the ink it sits over — the figure's preview is the figure's own points
 * through the shared `strokeOf`, and the pins are the tablet's `CircuitSnapping` targets — so a preview
 * never promises something the lift would not write. Chrome only: nothing here is in the document.
 *
 * Split out of `PageCanvas.kt` because the sheet's painting is already its own subject and the file has a
 * line budget (`SourceStructureTest`); [pxPerPt] is the zoom × density every point is mapped with.
 */
internal fun DrawScope.paintLiveOverlay(
    page: Page,
    tool: DesktopTool,
    ink: DesktopInk,
    /** The pen's ink for a geometry slot — the picked tool's ink is only for its own live stroke. */
    shapeInk: DesktopInk,
    /** The connector whose **pins** the sheet marks, or null for a tool that cannot join anything. */
    connectorKind: ShapeKind?,
    /** The strokes in progress, one list per input path (the Compose pointer's, the tablet's). */
    drafts: List<List<InkSample>>,
    /** The living element a placement drag is drawing right now, if any — a component being pulled out. */
    previewLiving: Element?,
    /**
     * The magnetic highlighter's bands, in page points, or empty when the drag draws freehand.
     *
     * While a highlighter drag snaps to a PDF page's text lines (`MagneticHighlighter`), these bands are
     * painted **in place of** the freehand preview: the sheet shows the flat band the lift will write, not
     * the wavy path it would have written without the text layer underneath.
     */
    pdfBands: List<MagneticHighlighter.Band> = emptyList(),
    selection: PageSelection?,
    liveSelection: LiveSelection? = null,
    /**
     * The pins the gesture has magnetically caught — one for a move, one per end for a wire being drawn or a
     * part being placed — the targets the release will join.
     */
    magnetTargets: List<CircuitSnapping.PinTarget> = emptyList(),
    hoverPinPoint: Vec2? = null,
    selectionPinPointer: Vec2? = null,
    draftPinSpan: CircuitSpan? = null,
    hiddenLayers: Set<Int> = emptySet(),
    previewRegion: SelectionRegion?,
    backgroundRegion: SelectionRegion.Rect? = null,
    grabLineY: Double?,
    /** The instrument standing on **this** page, or null — the caller filters the tab's pose by its page. */
    guide: DesktopGuidePose? = null,
    /** The instrument a pose drag is holding right now, for the snap tick (null when nothing is posed). */
    guideAim: GuideAim? = null,
    pxPerPt: Float,
    measurer: TextMeasurer,
    selectedSplineNodeIndex: Int = 0,
    heldConsumedRefs: Set<com.mobixournal.render.ElementRef> = emptySet(),
) {
    // Dim preceding strokes replaced by an active multi-stroke hold preview so there is no double ink.
    drawDimmedHeldConsumed(page, heldConsumedRefs, pxPerPt, measurer)
    // The instrument first, under the stroke being drawn: the amber wash is 13 % of the sheet, so ink laid
    // along it reads as ink on paper ruled by a tool rather than as ink hidden under chrome.
    paintPlacedGuide(guide, pxPerPt, guideAim)
    // A geometry slot's preview is the figure's own points; a snapping highlighter's preview is its bands,
    // not the hand's path underneath them.
    val magnetic = pdfBands.isNotEmpty() && tool.inkTool() == com.mobixournal.format.model.Tool.HIGHLIGHTER
    paintDraftPreviews(tool, ink, shapeInk, drafts, magnetic = magnetic, pxPerPt = pxPerPt)
    // The snapped bands, at the highlighter's own translucency: a preview of the ink, not chrome.
    drawPdfPreviewBands(pdfBands, ink.colour, pxPerPt)
    // The element a placement drag has drawn so far, in the same painter the page uses: a component is
    // pulled out of the sheet along the pen, so the drag promises exactly what the lift writes.
    previewLiving?.let { preview -> drawElements(listOf(preview), pxPerPt, measurer) }
    // The one element the selection holds, when it is a single living recipe — drawn below by its grips,
    // and here to answer *which* connector's pins the sheet marks.
    val livingElement = selection?.takeIf { it.refs.size == 1 }?.let { picked ->
        val ref = picked.refs.first()
        page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
    }
    val draftOutlinePins = draftOutlinePinsOf(draftPinSpan, connectorKind, drafts)
    val visiblePins = visibleConnectionPins(
        page, connectorKind, draftPinSpan, selection, livingElement, hoverPinPoint, selectionPinPointer, pxPerPt, hiddenLayers, draftOutlinePins,
    )
    for (target in visiblePins) {
        if (magnetTargets.none { it.absX == target.absX && it.absY == target.absY }) drawPinTarget(target, pxPerPt)
    }
    // During a live selection drag, draw the selected elements in overlay via a GPU transform
    // (preserving Stroke object identities so StrokePathCache stays 100% warm).
    liveSelection?.let { paintLiveSelectionElements(page, it, pxPerPt, measurer) }
    val shownSelection = liveSelection?.let { PageSelection(it.region, it.refs) } ?: selection
    val shownLiving = liveSelection?.overrideElements?.singleOrNull() ?: livingElement
    shownSelection?.let { drawSelection(it, pxPerPt, living = shownLiving, selectedSplineNodeIndex = selectedSplineNodeIndex, canRotate = canRotateSelection(page, it)) }
    // Above the outline: *what* the move will join, while the hand is still down. The tablet paints the
    // same ring from the same target (`drawMagnetTarget`), so the two shells answer one question.
    magnetTargets.distinctBy { it.absX to it.absY }.forEach { drawMagnetTarget(it, pxPerPt) }
    previewRegion?.let { drawSelectionPreview(it, pxPerPt) }
    backgroundRegion?.let { drawSelectionPreview(it, pxPerPt) }
    // Above the ink, as the tablet draws it: the line the vertical-space drag would move the page at.
    grabLineY?.let { y ->
        drawLine(
            color = DesktopTheme.accent,
            start = Offset(0f, (y * pxPerPt).toFloat()),
            end = Offset((page.width * pxPerPt).toFloat(), (y * pxPerPt).toFloat()),
            strokeWidth = 1f,
        )
    }
}

private fun DrawScope.drawDimmedHeldConsumed(
    page: Page,
    refs: Set<com.mobixournal.render.ElementRef>,
    pxPerPt: Float,
    measurer: TextMeasurer,
) {
    if (refs.isEmpty()) return
    val dimmed = refs.mapNotNull { ref ->
        val el = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
        if (el is com.mobixournal.format.model.Stroke) {
            el.copy(color = (el.color and 0x00FFFFFF) or (0x2E shl 24))
        } else null
    }
    if (dimmed.isNotEmpty()) drawElements(dimmed, pxPerPt, measurer)
}

private fun draftOutlinePinsOf(
    draftPinSpan: CircuitSpan?,
    connectorKind: ShapeKind?,
    drafts: List<List<InkSample>>,
): List<Vec2> {
    if (draftPinSpan == null || connectorKind == null ||
        !com.mobixournal.render.FigurePinSnap.usesOutlineSnap(connectorKind)
    ) return emptyList()
    val samples = runCatching { drafts.firstOrNull()?.toList() }.getOrNull()?.takeIf { it.size >= 2 }
        ?: return emptyList()
    return FigurePins.pinsOf(
        connectorKind,
        samples.map { com.mobixournal.format.model.StrokePoint(it.x, it.y, 1.0) },
    ).map { (x, y) -> Vec2(x, y) }
}

/**
 * The pin a move has caught, as a dot inside a ring at the target's page position.
 *
 * Chrome only: the target is the page's own pin, and nothing here is written to the document.
 */
private fun DrawScope.drawMagnetTarget(target: CircuitSnapping.PinTarget, pxPerPt: Float) {
    val at = Offset((target.absX * pxPerPt).toFloat(), (target.absY * pxPerPt).toFloat())
    drawPinTarget(target, pxPerPt, radiusPx = MAGNET_DOT_PX)
    drawCircle(
        color = DesktopTheme.pin,
        radius = (MAGNET_DOT_PX + 4f) / pxPerPt,
        center = at,
        style = Stroke(width = 2.dp.toPx()),
    )
}

/** The magnet dot's radius in screen pixels — wider than a pin, since it is what the join will land on. */
private const val MAGNET_DOT_PX = 9.5f

/** Compatible targets within reach of the drawing or selection gesture, in page coordinates. */
internal fun visibleConnectionPins(
    page: Page,
    kind: ShapeKind?,
    draftSpan: CircuitSpan?,
    selection: PageSelection?,
    selected: Element?,
    hover: Vec2?,
    selectionPointer: Vec2?,
    pxPerPt: Float,
    hiddenLayers: Set<Int> = emptySet(),
    draftOutlinePins: List<Vec2> = emptyList(),
): List<CircuitSnapping.PinTarget> {
    if (draftSpan == null && selectionPointer != null && selection != null) {
        if (selection.refs.size != 1) return emptyList()
        val marks = FigurePins.selectionMarks(page, selected, exclude = selection.refs, hiddenLayers = hiddenLayers)
        val radius = ElementInteraction.PIN_REVEAL_RADIUS_PX / pxPerPt
        return marks.joinable.filter { target ->
            hypot(selectionPointer.x - target.absX, selectionPointer.y - target.absY) <= radius ||
                marks.own.any { (x, y) -> hypot(x - target.absX, y - target.absY) <= radius }
        }.distinctBy { it.absX to it.absY }
    }
    kind ?: return emptyList()
    val points = if (draftSpan != null) {
        draftOutlinePins.ifEmpty { listOf(Vec2(draftSpan.startX, draftSpan.startY), Vec2(draftSpan.endX, draftSpan.endY)) }
    } else listOfNotNull(hover)
    if (points.isEmpty()) return emptyList()
    val targets = CircuitSnapping.draftPinHints(kind, page, drawing = draftSpan != null, hiddenLayers = hiddenLayers)
    return points.flatMap { (x, y) ->
        ElementInteraction.filterTargetsByProximity(targets, x, y, pxPerPt)
    }.distinctBy { it.absX to it.absY }
}

/**
 * The strokes **in progress**, one preview per input path, painted with the rule the lift will use: a
 * geometry slot's figure from the same points `shapeFromDrag` built, and everything else through the shared
 * `strokeOf`. The drafts themselves, not copies, are the key the painted geometry is cached by — a fresh
 * list per frame would miss on every paint.
 */
private fun DrawScope.paintDraftPreviews(
    tool: DesktopTool,
    ink: DesktopInk,
    shapeInk: DesktopInk,
    drafts: List<List<InkSample>>,
    /** True while a magnetic highlighter's bands stand in for the freehand path. */
    magnetic: Boolean,
    pxPerPt: Float,
) {
    val previewTool = tool.previewTool() ?: return
    if (magnetic) return
    val previewInk = if (tool.shapeKind() != null) shapeInk else ink
    for (draft in drafts) {
        if (draft.isEmpty()) continue
        val isFigure = tool.shapeKind() != null
        // **One read of the draft per frame.** The list is the pen's own state and its coroutine appends
        // to it while a frame paints it, so reading it twice — once for the points the geometry is built
        // from, once more for the length the cache key is built with — could take a point set from one
        // moment and a length from the next. That frame painted a stroke deformed at its head and the next
        // frame painted it correctly, which is the "it warps by itself for an instant" a hand sees. A copy
        // is taken once, here, and everything below reads that copy: the geometry, the key's length and the
        // draft's identity stay one consistent view (the copy holds the same sample objects, so the
        // incremental caches still recognise the stroke).
        val samples = runCatching { draft.toList() }.getOrNull() ?: continue
        if (samples.size < 2) continue
        (if (!isFigure) runCatching {
            DraftStrokeCache.stroke(draft, samples, previewTool, previewInk.colour, previewInk.width, previewInk.lineStyle)
        }.getOrNull() else strokeOf(
            previewTool,
            previewInk.colour,
            previewInk.width,
            samples,
            previewInk.lineStyle,
        ))?.let { draftStroke ->
            val predicted = if (!isFigure && samples.size >= 3 && DraftPredictionFreshness.isFresh(draft, samples.size)) {
                val from = (samples.size - 6).coerceAtLeast(0)
                val recent = ArrayList<TimedInkSample>(samples.size - from)
                for (i in from until samples.size) {
                    val s = samples[i]
                    recent.add(TimedInkSample(s.x, s.y, (previewInk.width * s.factor).toDouble(), s.pointer.timeMs))
                }
                StrokePredictor.predict(recent, pxPerPt, density = drawContext.density.density)
            } else {
                emptyList()
            }
            val translucent = draftStroke.tool == Tool.HIGHLIGHTER || (draftStroke.color ushr 24) != 0xFF
            if (predicted.isNotEmpty() && translucent && draftStroke.points.size <= 512) {
                val combined = ArrayList<StrokePoint>(draftStroke.points.size + predicted.size).apply {
                    addAll(draftStroke.points)
                    addAll(predicted)
                }
                val combinedStroke = draftStroke.copy(points = combined)
                drawStrokeShapes(combinedStroke, buildUncachedShapes(combinedStroke, pxPerPt, smooth = true), pxPerPt)
            } else {
                // The draft is a stroke growing by a few samples per frame: its geometry is cached by the
                // list it lives in and the length it has reached, so a frame that only redraws (a scroll, a
                // hover, a selection moving) does not rebuild the whole outline again.
                val shapes = StrokePathCache.draft(
                    identity = draft,
                    tool = draftStroke.tool,
                    lineStyle = draftStroke.lineStyle,
                    points = draftStroke.points,
                    scale = pxPerPt,
                    smooth = !isFigure,
                )
                drawStrokeShapes(draftStroke, shapes, pxPerPt)
                if (predicted.isNotEmpty() && !translucent && draftStroke.points.isNotEmpty()) {
                    val tailPts = ArrayList<StrokePoint>(predicted.size + 1).apply {
                        add(draftStroke.points.last())
                        addAll(predicted)
                    }
                    val tailStroke = draftStroke.copy(points = tailPts)
                    drawStrokeShapes(tailStroke, buildUncachedShapes(tailStroke, pxPerPt, smooth = true), pxPerPt)
                }
            }
        }
    }
}

private fun buildUncachedShapes(stroke: InkStroke, pxPerPt: Float, smooth: Boolean): StrokePathCache.Shapes {
    val useTaper = !stroke.uniformWidth && stroke.tool != Tool.HIGHLIGHTER && !InkGeometry.uniformWidth(stroke.points)
    val taper = if (useTaper) PageInk.taperPath(stroke.points, pxPerPt, smooth = smooth) else null
    val poly = if (!useTaper || stroke.fill != null) PageInk.polyline(stroke.points, pxPerPt, smooth = smooth) else null
    val band = if (stroke.tool == Tool.HIGHLIGHTER) (InkGeometry.bandWidth(stroke.points) * pxPerPt).toFloat() else null
    return StrokePathCache.Shapes(polyline = poly, taper = taper, bandWidthPx = band)
}

/** Tracks when each live draft last grew so a resting tip waiting for dwell clears prediction immediately. */
private object DraftPredictionFreshness {
    private const val STALE_NANOS = 40_000_000L
    private class Entry(var size: Int, var changedAtNanos: Long)
    private val entries = java.util.WeakHashMap<Any, Entry>()

    fun isFresh(draft: Any, size: Int, nowNanos: Long = System.nanoTime()): Boolean {
        val prev = entries[draft]
        if (prev == null || prev.size != size) {
            entries[draft] = Entry(size, nowNanos)
            return true
        }
        return nowNanos - prev.changedAtNanos <= STALE_NANOS
    }
}

private fun DrawScope.drawPinTarget(
    target: CircuitSnapping.PinTarget,
    pxPerPt: Float,
    radiusPx: Float = PIN_DOT_PX,
) {
    drawPinDot(target.absX, target.absY, pxPerPt, radiusPx)
}

/** Draw a magnetic pin as a distinct diamond with a desk-coloured halo. */
private fun DrawScope.drawPinDot(x: Double, y: Double, pxPerPt: Float, radiusPx: Float) {
    val cx = (x * pxPerPt).toFloat()
    val cy = (y * pxPerPt).toFloat()
    val r = radiusPx / pxPerPt
    val halo = (radiusPx + PIN_HALO_PX) / pxPerPt
    drawPath(diamondPath(cx, cy, halo), DesktopTheme.desk)
    drawPath(diamondPath(cx, cy, r), DesktopTheme.pin)
}

private fun diamondPath(cx: Float, cy: Float, r: Float): androidx.compose.ui.graphics.Path =
    androidx.compose.ui.graphics.Path().apply {
        moveTo(cx, cy - r)
        lineTo(cx + r, cy)
        lineTo(cx, cy + r)
        lineTo(cx - r, cy)
        close()
    }

/** Half-diagonal of a proximity marker in screen pixels. */
private const val PIN_DOT_PX = 9f

/** Padding around a pin marker in screen pixels. */
private const val PIN_HALO_PX = 2.5f

private fun DrawScope.paintLiveSelectionElements(
    page: Page,
    live: LiveSelection,
    pxPerPt: Float,
    measurer: TextMeasurer,
) {
    val overrides = live.overrideElements
    if (overrides != null) {
        drawElements(overrides, pxPerPt, measurer)
        return
    }
    val selected = ArrayList<Element>(live.refs.size)
    for ((li, layer) in page.layers.withIndex()) {
        for (ei in layer.elements.indices) {
            if (com.mobixournal.render.ElementRef(li, ei) in live.refs) {
                selected.add(layer.elements[ei])
            }
        }
    }
    if (selected.isEmpty()) return
    withTransform({
        if (live.dx != 0.0 || live.dy != 0.0) {
            translate((live.dx * pxPerPt).toFloat(), (live.dy * pxPerPt).toFloat())
        }
        if (live.angleRad != 0.0) {
            rotate(
                degrees = Math.toDegrees(live.angleRad).toFloat(),
                pivot = Offset((live.pivotX * pxPerPt).toFloat(), (live.pivotY * pxPerPt).toFloat()),
            )
        }
        if (live.sx != 1.0 || live.sy != 1.0) {
            scale(
                scaleX = live.sx.toFloat(),
                scaleY = live.sy.toFloat(),
                pivot = Offset((live.anchorX * pxPerPt).toFloat(), (live.anchorY * pxPerPt).toFloat()),
            )
        }
    }) {
        drawElements(selected, pxPerPt, measurer)
    }
}
