/**
 * Post-snap multi-hypothesis candidate state and replacement helpers for [DrawingSurfaceView].
 *
 * Bridges both the live hold-to-snap candidate strip ([HoldSnap.candidates]) and the post-snap
 * pill so tapping `"Circle"`, `"Ellipse"`, `"Rectangle"`, or `"Keep ink"` updates the page
 * cleanly without erasing the user's original freehand ink.
 */
package com.mobixournal.render

import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool

internal class PostSnapCandidateState {
    var candidates: List<ShapeCandidate> = emptyList()
    var selectedIndex: Int = 0
    var pageIndex: Int = -1
    var layerIndex: Int = -1
    var beforeDoc: Document? = null
    var rawPoints: List<StrokePoint> = emptyList()
    var pxPerPt: Float = 1f
    var color: Int = 0xFF000000.toInt()
    var widthPt: Double = 1.5
    var lineStyle: LineStyle = LineStyle.PLAIN
    var tool: Tool = Tool.PEN
    var onChanged: (() -> Unit)? = null
    var calibration: ShapeCalibration = ShapeCalibration.EMPTY
    var lastSnappedKind: FigureKind? = null
    var lastSnappedEdits: Int = -1
    var onCalibrationFeedback: ((FigureKind, Boolean) -> Unit)? = null

    fun flushPendingAcceptance(currentEdits: Int) {
        val kind = lastSnappedKind ?: return
        if (currentEdits > lastSnappedEdits) {
            lastSnappedKind = null
            lastSnappedEdits = -1
            onCalibrationFeedback?.invoke(kind, true)
        }
    }

    fun recordSnap(kind: FigureKind, editsCount: Int) {
        flushPendingAcceptance(editsCount)
        lastSnappedKind = kind
        lastSnappedEdits = editsCount
    }

    fun recordRejection(kind: FigureKind) {
        lastSnappedKind = null
        lastSnappedEdits = -1
        onCalibrationFeedback?.invoke(kind, false)
    }

    fun onUndo(editsBeforeUndo: Int) {
        val kind = lastSnappedKind ?: return
        if (editsBeforeUndo - lastSnappedEdits in 0..2) {
            recordRejection(kind)
        }
    }

    val hasPostSnap: Boolean
        get() = ShapeCandidates.shouldShowPill(candidates, isHolding = false) && beforeDoc != null

    fun clear() {
        val changed = candidates.isNotEmpty() || beforeDoc != null
        candidates = emptyList()
        selectedIndex = 0
        pageIndex = -1
        layerIndex = -1
        beforeDoc = null
        rawPoints = emptyList()
        if (changed) onChanged?.invoke()
    }
}

internal fun DrawingSurfaceView.activeShapeCandidates(): ActiveShapeCandidates? {
    if ((holdSnap.snapped || holdSnap.keepInkChosen) &&
        ShapeCandidates.shouldShowPill(holdSnap.candidates, isHolding = true)
    ) {
        return ActiveShapeCandidates(
            candidates = holdSnap.candidates,
            selectedIndex = holdSnap.selectedCandidateIndex,
            isHolding = true,
        )
    }
    if (shapeCandidates.hasPostSnap) {
        return ActiveShapeCandidates(
            candidates = shapeCandidates.candidates,
            selectedIndex = shapeCandidates.selectedIndex,
            isHolding = false,
        )
    }
    return null
}

internal fun DrawingSurfaceView.pickShapeCandidate(index: Int) {
    if ((holdSnap.snapped || holdSnap.keepInkChosen) &&
        ShapeCandidates.shouldShowPill(holdSnap.candidates, isHolding = true)
    ) {
        val picked = holdSnap.candidates.getOrNull(index)
        if (picked != null && picked.isKeepInk) {
            holdSnap.figure?.kind?.let { shapeCandidates.recordRejection(it) }
        }
        holdSnap.selectCandidate(index)
        return
    }
    if (!shapeCandidates.hasPostSnap || index !in shapeCandidates.candidates.indices) return
    val state = shapeCandidates
    val before = state.beforeDoc ?: return
    val basePage = before.pages.getOrNull(state.pageIndex) ?: return
    val layer = basePage.layers.getOrNull(state.layerIndex) ?: return
    val chosen = state.candidates[index]
    if (chosen.isKeepInk) {
        state.candidates.firstOrNull { !it.isKeepInk }?.figure?.kind?.let { state.recordRejection(it) }
    }
    val newElement: Element = if (chosen.isKeepInk) {
        val simplified = StrokeSimplifier.simplify(
            state.rawPoints,
            StrokeSimplifier.toleranceFor(state.pxPerPt, strokePrecision),
        )
        val pts = InkGeometry.ensureDotPoints(simplified, state.tool)
        withAudioStamp(
            Stroke(
                tool = state.tool,
                color = state.color,
                capStyle = "round",
                points = pts,
                uniformWidth = state.tool == Tool.HIGHLIGHTER,
                lineStyle = state.lineStyle,
            ),
        )
    } else {
        val fig = chosen.figure ?: return
        val living = if (state.tool == Tool.PEN) {
            ParametricShapes.elementFor(
                fig,
                strokeColor = state.color,
                strokeWidth = state.widthPt,
                lineStyle = state.lineStyle,
                aspectLocked = gestures.defaultAspectLocked,
            )
        } else null
        living ?: withAudioStamp(
            Stroke(
                tool = state.tool,
                color = state.color,
                capStyle = "round",
                points = fig.points,
                uniformWidth = true,
                lineStyle = state.lineStyle,
                extraAttrs = if (state.tool == Tool.PEN) FigurePins.FIGURE_ATTRS else emptyMap(),
            ),
        )
    }
    val dropped = chosen.consumedPreviousCount.coerceAtMost(layer.elements.size)
    val nextElements = layer.elements.dropLast(dropped) + newElement
    val updatedLayers = basePage.layers.toMutableList().also {
        it[state.layerIndex] = layer.copy(elements = nextElements)
    }
    val updatedPages = before.pages.toMutableList().also {
        it[state.pageIndex] = basePage.copy(layers = updatedLayers)
    }
    state.selectedIndex = index
    doc = before.copy(pages = updatedPages)
    relayout()
    state.onChanged?.invoke()
    render()
}

internal fun DrawingSurfaceView.dismissShapeCandidates() {
    shapeCandidates.clear()
}

internal fun DrawingSurfaceView.buildHoldSnap(): HoldSnap = HoldSnap(
    schedule = { runnable, delayMs -> postDelayed(runnable, delayMs) },
    unschedule = { runnable -> removeCallbacks(runnable) },
    freehand = { !shapeDraft.active },
    inking = { tool == Tool.PEN || tool == Tool.HIGHLIGHTER },
    stroke = { ink.current },
    zoom = { zoom },
    contextSnap = { pageContextSnap(ink.currentPage, activeSnapKey = holdSnap.activeSnapKey) },
    previousElements = {
        pageAt(ink.currentPage)?.let { p -> p.layers.getOrNull(resolvedActiveLayer(p))?.elements }.orEmpty()
    },
    strokeColor = { strokeColor() },
    lineStyle = { currentLineStyle },
    onHapticTick = { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) },
    onCandidatesChanged = { shapeCandidates.onChanged?.invoke() },
    onSnapped = { lowLatency.clearPrediction(); render() },
)

internal fun DrawingSurfaceView.tryCommitMultiStrokeArrow(pageIndex: Int, raw: List<StrokePoint>): Boolean {
    if (raw.size < 5) return false
    val page = pageAt(pageIndex) ?: return false
    val layer = page.layers.getOrNull(resolvedActiveLayer(page)) ?: return false
    val previous = layer.elements.lastOrNull() as? Stroke ?: return false
    val colour = strokeColor()
    if (previous.tool != Tool.PEN || previous.color != colour) return false
    if (HandwritingGuard.isInHandwritingCluster(raw, layer.elements, zoom) ||
        HandwritingGuard.isStandaloneGlyphBounds(previous.points, zoom)
    ) return false
    val average = raw.map { it.width }.average()
    val context = RecognitionContext(shapeRecognitionSensitivity, zoom)
    val arrow = MultiStrokeRecognizer.tryArrow(previous, raw, average, context) ?: return false
    recordRawSnapIntermediate(pageIndex, raw, gestureBox()?.scale ?: zoom)
    val arrowStroke = withAudioStamp(
        Stroke(
            tool = Tool.PEN,
            color = colour,
            capStyle = "round",
            points = arrow.points,
            uniformWidth = true,
            lineStyle = currentLineStyle,
            extraAttrs = FigurePins.FIGURE_ATTRS,
        ),
    )
    windowEditPage(pageIndex) { p ->
        val idx = resolvedActiveLayer(p)
        val l = p.layers.getOrNull(idx) ?: return@windowEditPage p
        val updated = p.layers.toMutableList().also {
            it[idx] = l.copy(elements = l.elements.dropLast(1) + arrowStroke)
        }
        p.copy(layers = updated)
    } ?: return false
    relayout()
    return true
}

internal fun DrawingSurfaceView.commitHeldMultiStroke(
    pageIndex: Int,
    figure: RecognisedFigure,
    consumedPreviousCount: Int,
    raw: List<StrokePoint>,
    pxPerPt: Float,
): Boolean {
    if (consumedPreviousCount <= 0 || tool != Tool.PEN) return false
    val page = pageAt(pageIndex) ?: return false
    val layerIdx = resolvedActiveLayer(page)
    val layer = page.layers.getOrNull(layerIdx) ?: return false
    if (layer.elements.size < consumedPreviousCount) return false
    val widthPt = raw.map { it.width }.average()
    val colour = strokeColor()
    val newElement: Element = ParametricShapes.elementFor(
        figure = figure,
        strokeColor = colour,
        strokeWidth = widthPt,
        lineStyle = currentLineStyle,
        aspectLocked = gestures.defaultAspectLocked,
    ) ?: withAudioStamp(
        Stroke(
            tool = Tool.PEN,
            color = colour,
            capStyle = "round",
            points = figure.points,
            uniformWidth = true,
            lineStyle = currentLineStyle,
            extraAttrs = FigurePins.FIGURE_ATTRS,
        ),
    )
    recordRawSnapIntermediate(pageIndex, raw, pxPerPt)
    val edited = windowEditPage(pageIndex) { p ->
        val idx = resolvedActiveLayer(p)
        val l = p.layers.getOrNull(idx) ?: return@windowEditPage p
        val updated = p.layers.toMutableList().also {
            it[idx] = l.copy(elements = l.elements.dropLast(consumedPreviousCount) + newElement)
        }
        p.copy(layers = updated)
    } ?: return false
    relayout()
    return true
}

internal fun DrawingSurfaceView.recordPostSnapCandidates(
    pageIndex: Int,
    beforeDoc: Document?,
    raw: List<StrokePoint>,
    pxPerPt: Float,
    candidates: List<ShapeCandidate>,
    selectedIndex: Int = 0,
) {
    if (beforeDoc == null || !ShapeCandidates.shouldShowPill(candidates, isHolding = false) || raw.isEmpty()) {
        shapeCandidates.clear()
        return
    }
    val page = beforeDoc.pages.getOrNull(pageIndex) ?: return
    shapeCandidates.candidates = candidates
    shapeCandidates.selectedIndex = selectedIndex.coerceIn(0, candidates.lastIndex)
    shapeCandidates.pageIndex = pageIndex
    shapeCandidates.layerIndex = resolvedActiveLayer(page)
    shapeCandidates.beforeDoc = beforeDoc
    shapeCandidates.rawPoints = raw
    shapeCandidates.pxPerPt = pxPerPt
    shapeCandidates.color = strokeColor()
    shapeCandidates.widthPt = raw.map { it.width }.average()
    shapeCandidates.lineStyle = currentLineStyle
    shapeCandidates.tool = tool
    shapeCandidates.onChanged?.invoke()
}

internal fun DrawingSurfaceView.applyShapeRecognitionSettings(
    recognizeOnLift: Boolean,
    recognizeOnHold: Boolean,
    sensitivity: Float,
    calibrationEncoded: String,
) {
    recognizeShapes = recognizeOnLift
    shapeRecognitionSensitivity = sensitivity
    holdSnap.enabled = recognizeOnHold
    holdSnap.sensitivity = sensitivity
    val decoded = ShapeCalibration.decode(calibrationEncoded)
    shapeCandidates.calibration = decoded
    holdSnap.calibration = decoded
}

internal fun DrawingSurfaceView.heldConsumedStrokes(box: PageBox): Set<Stroke> {
    if (box.index != ink.currentPage) return emptySet()
    val current = ink.current ?: return emptySet()
    val count = holdSnap.hiddenPreviousCount(current.size)
    if (count <= 0) return emptySet()
    val layer = box.page.layers.getOrNull(resolvedActiveLayer(box.page)) ?: return emptySet()
    val set = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Stroke, Boolean>())
    for (el in layer.elements.takeLast(count)) {
        if (el is Stroke) set.add(el)
    }
    return set
}

internal fun DrawingSurfaceView.drawPageElementsWithDimmedHold(
    canvas: android.graphics.Canvas,
    box: PageBox,
    hidden: Set<Int>,
    heldConsumed: Set<Stroke>,
) {
    val offsetX = box.leftPx - scrollX
    val offsetY = box.topPx - scrollY
    PageRenderer.drawElements(
        canvas, box.page, box.scale, offsetX, offsetY,
        strokePainter, elementRenderer, hidden, visibleBounds(box),
        strokeOverride = { s ->
            if (s in heldConsumed) {
                val dimmed = (s.color and 0x00FFFFFF) or (0x2E shl 24)
                strokePainter.draw(
                    canvas, s.points, s.tool, dimmed, box.scale, offsetX, offsetY,
                    s.lineStyle, s.fill, capStyle = s.capStyle,
                )
                true
            } else false
        },
    )
}
