/**
 * The **living figure** commit: a closed polygon the pen drew is kept as a `ParametricShapeElement`
 * instead of the uniform-width stroke it would flatten into, so its corners stay handles the editor
 * can drag (`docs/drawing-tools.md` → *Living figures*).
 *
 * Kept out of [DrawingSurfaceStrokes]' commit path on purpose: that path is about ink, and this is the
 * one place where a finished stroke decides *not* to become ink. Extensions on [DrawingSurfaceView],
 * so the decision reads the live tool, style and page like the rest of the gesture code.
 */
package com.mobixournal.render

import android.graphics.Canvas
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.render.CanvasChrome.Companion.HANDLE_DRAW_PX

/** True when the current selection is non-empty and contains only [Tool.HIGHLIGHTER] strokes. */
fun DrawingSurfaceView.selectionIsHighlighterOnly(): Boolean {
    val sel = selection ?: return false
    val page = pageAt(sel.pageIndex) ?: return false
    val elements = SelectionOps.elementsAt(page, sel.refs)
    return elements.isNotEmpty() && elements.all { it is Stroke && it.tool == Tool.HIGHLIGHTER }
}

/**
 * The figure the recogniser found for a freehand stroke, or null when it found nothing (or the
 * switch is off).
 *
 * The recogniser gets the **raw** samples, not the thinned ones: another implementation of the same
 * algorithm feeds it the whole recorded stroke, and thinning first would hide exactly the dense
 * detail its piecewise line fit reads to find corners. The highlighter is included because desktop
 * Xournal++ gives it the same recogniser — whether the result is *kept* as a figure is
 * [commitRecognisedFigure]'s decision, not this one's.
 */
internal fun DrawingSurfaceView.recogniseStroke(raw: List<StrokePoint>): RecognisedFigure? {
    val recognisable = tool == Tool.PEN || tool == Tool.HIGHLIGHTER
    if (!recognizeShapes || !recognisable || raw.isEmpty()) return null
    val activeElements = pageAt(ink.currentPage)?.let { p ->
        p.layers.getOrNull(resolvedActiveLayer(p))?.elements
    }.orEmpty()
    if (HandwritingGuard.isLikelyHandwritingStroke(raw, activeElements, zoom)) return null
    // Keep the thickness the stroke was actually drawn at, not the un-scaled base width, so
    // snapping to a primitive doesn't fatten the line under the user's hand.
    val fig = ShapeRecognizer.classify(
        points = raw,
        widthPt = raw.map { it.width }.average(),
        sensitivity = shapeRecognitionSensitivity,
        zoom = zoom,
        minLinePt = ShapeRecognizer.AUTO_MIN_LINE_SIZE_PT,
        calibration = shapeCandidates.calibration,
    ) ?: return null
    return pageContextSnap(ink.currentPage, isHold = false)?.let { ContextShapeSnap.snap(fig, it).figure } ?: fig
}

/** Collects visible active-layer geometry around the current stroke for context-aware snapping. */
internal fun DrawingSurfaceView.pageContextSnap(
    pageIndex: Int,
    isHold: Boolean = true,
    activeSnapKey: String? = null,
): PageContextSnap? {
    val page = pageAt(pageIndex) ?: return null
    val box = layout.boxes.getOrNull(pageIndex)
    val visible = if (box != null && width > 0 && height > 0) {
        Bounds(
            left = box.toPtX(0f, scrollX),
            top = box.toPtY(0f, scrollY),
            right = box.toPtX(width.toFloat(), scrollX),
            bottom = box.toPtY(height.toFloat(), scrollY),
        )
    } else null
    return PageContextSnap.collect(
        page = page,
        activeLayerIndex = resolvedActiveLayer(page),
        visibleBounds = visible,
        snapToGrid = snapToGrid,
        zoom = zoom,
        isHold = isHold,
    ).copy(activeSnapKey = activeSnapKey)
}

/** Composes two consecutive semicircular arcs into a living `CIRCLE` [ParametricShapeElement]. */
internal fun DrawingSurfaceView.tryCommitTwoSemicircleCircle(
    pageIndex: Int,
    raw: List<StrokePoint>,
): Boolean {
    if (raw.size < 6) return false
    val page = pageAt(pageIndex) ?: return false
    val layer = page.layers.getOrNull(resolvedActiveLayer(page)) ?: return false
    val previous = layer.elements.lastOrNull() as? Stroke ?: return false
    val colour = strokeColor()
    if (previous.tool != Tool.PEN || previous.color != colour) return false
    if (HandwritingGuard.isInHandwritingCluster(raw, layer.elements, zoom) ||
        HandwritingGuard.isStandaloneGlyphBounds(listOf(previous.points, raw), zoom)
    ) return false
    val average = raw.map { it.width }.average()
    val context = RecognitionContext(shapeRecognitionSensitivity, zoom)
    val circle = MultiStrokeRecognizer.tryTwoSemicircleCircle(previous, raw, average, context) ?: return false
    val shape = ParametricShapes.elementFor(
        figure = circle,
        strokeColor = colour,
        strokeWidth = average,
        lineStyle = currentLineStyle,
        aspectLocked = gestures.defaultAspectLocked,
    ) ?: return false
    recordRawSnapIntermediate(pageIndex, raw, gestureBox()?.scale ?: zoom)
    var replaced = false
    windowEditPage(pageIndex) { p ->
        val idx = resolvedActiveLayer(p)
        val l = p.layers.getOrNull(idx) ?: return@windowEditPage p
        if (l.elements.isEmpty()) return@windowEditPage p
        val updated = p.layers.toMutableList().also {
            it[idx] = l.copy(elements = l.elements.dropLast(1) + shape)
        }
        replaced = true
        p.copy(layers = updated)
    } ?: return false
    if (!replaced) return false
    relayout()
    return true
}

internal fun DrawingSurfaceView.drawShapePolygonOutline(canvas: Canvas, box: PageBox, shape: ParametricShapeElement): Boolean {
    val pts = if (ParametricShapes.isConic(shape)) {
        ParametricShapes.conicOutlinePoints(shape)
    } else {
        shape.vertices
    }
    if (pts.size < 3) return false
    chrome.lassoPath.reset()
    chrome.lassoPath.moveTo(box.toViewX(pts[0].x, scrollX), box.toViewY(pts[0].y, scrollY))
    for (i in 1 until pts.size) {
        chrome.lassoPath.lineTo(box.toViewX(pts[i].x, scrollX), box.toViewY(pts[i].y, scrollY))
    }
    chrome.lassoPath.close()
    canvas.drawPath(chrome.lassoPath, chrome.selectionFill)
    canvas.drawPath(chrome.lassoPath, chrome.selectionStroke)
    return true
}

/**
 * Draw a haloed dot on each corner of the selected figure — distinct from box edge handles and
 * drawn exactly where [SelectionGestureController] hit-tests them.
 */
internal fun DrawingSurfaceView.drawShapeVertexHandles(canvas: Canvas, box: PageBox) {
    val shape = singleSelectedShape() ?: return
    for (v in shape.vertices) {
        val vx = box.toViewX(v.x, scrollX)
        val vy = box.toViewY(v.y, scrollY)
        canvas.drawCircle(vx, vy, HANDLE_DRAW_PX + 2f, chrome.pinHalo)
        canvas.drawCircle(vx, vy, HANDLE_DRAW_PX, chrome.handle)
    }
}

/**
 * Commit [figure] as a living shape and return **true** when it was kept as geometry; false means the
 * caller should carry on and commit the stroke as ink.
 *
 * A highlighter's ink carries its own blending and stays a stroke, while a dashed or dotted outline
 * now travels cleanly on `ParametricShapeElement.lineStyle`.
 */
internal fun DrawingSurfaceView.commitRecognisedFigure(
    figure: RecognisedFigure,
    raw: List<StrokePoint>,
): Boolean {
    if (shapeDraft.active || tool != Tool.PEN) return false
    val shape = ParametricShapes.elementFor(
        figure = figure,
        strokeColor = strokeColor(),
        strokeWidth = raw.map { it.width }.average(),
        lineStyle = currentLineStyle,
        aspectLocked = gestures.defaultAspectLocked,
    ) ?: return false
    commitLivingShape(shape, select = false)
    return true
}

/**
 * Compose [raw] with immediately preceding matching pen strokes into a single living polygon
 * when it closes a 3..8-sided figure (`MultiStrokeRecognizer.tryPolygon`).
 */
internal fun DrawingSurfaceView.tryCommitMultiStrokePolygon(
    pageIndex: Int,
    raw: List<StrokePoint>,
): Boolean {
    if (raw.size < 2) return false
    val page = pageAt(pageIndex) ?: return false
    val layer = page.layers.getOrNull(resolvedActiveLayer(page)) ?: return false
    if (HandwritingGuard.isInHandwritingCluster(raw, layer.elements, zoom)) return false
    val average = raw.map { it.width }.average()
    val colour = strokeColor()
    val context = RecognitionContext(shapeRecognitionSensitivity, zoom)
    val match = MultiStrokeRecognizer.tryPolygon(
        previousElements = layer.elements,
        current = raw,
        widthPt = average,
        color = colour,
        lineStyle = currentLineStyle,
        context = context,
    ) ?: return false
    val consumedPts = layer.elements.takeLast(match.consumedPreviousCount)
        .filterIsInstance<Stroke>().map { it.points } + listOf(raw)
    if (HandwritingGuard.isStandaloneGlyphBounds(consumedPts, zoom)) return false
    val shape = ParametricShapes.elementFor(
        figure = match.figure,
        strokeColor = colour,
        strokeWidth = average,
        lineStyle = currentLineStyle,
        aspectLocked = gestures.defaultAspectLocked,
    ) ?: return false
    recordRawSnapIntermediate(pageIndex, raw, gestureBox()?.scale ?: zoom)
    var replaced = false
    windowEditPage(pageIndex) { p ->
        val idx = resolvedActiveLayer(p)
        val l = p.layers.getOrNull(idx) ?: return@windowEditPage p
        if (l.elements.size < match.consumedPreviousCount) return@windowEditPage p
        val updated = p.layers.toMutableList().also {
            it[idx] = l.copy(elements = l.elements.dropLast(match.consumedPreviousCount) + shape)
        }
        replaced = true
        p.copy(layers = updated)
    } ?: return false
    if (!replaced) return false
    relayout()
    return true
}

/**
 * Commit an explicit closed-polygon tool drag (`RECTANGLE`, `SQUARE`, `TRIANGLE`, `TRAPEZOID`, `POLYGON`)
 * as a living [ParametricShapeElement] and leave it selected; returns false for strokes such as lines,
 * arrows, axes, and ellipses.
 */
internal fun DrawingSurfaceView.commitShapeToolFigure(
    kind: ShapeKind?,
    points: List<StrokePoint>,
): Boolean {
    if (kind == null || tool != Tool.PEN) return false
    val shape = ParametricShapes.elementForShapeTool(
        kind = kind,
        points = points,
        strokeColor = strokeColor(),
        strokeWidth = shapeDraft.widthPt,
        lineStyle = currentLineStyle,
        aspectLocked = gestures.defaultAspectLocked,
    ) ?: return false
    commitLivingShape(shape, select = true)
    return true
}

private fun DrawingSurfaceView.commitLivingShape(shape: ParametricShapeElement, select: Boolean) {
    ElementEdits.addElement(doc, ink.currentPage, shape) { resolvedActiveLayer(it) }?.let { edited ->
        doc = edited
        if (select) selectInsertedElement(ink.currentPage)
        relayout()
    }
}

/**
 * Stores a transient intermediate [Document] containing the simplified raw freehand stroke on top
 * of [session]'s baseline so the first Undo after a shape snap restores the user's original ink.
 */
internal fun DrawingSurfaceView.recordRawSnapIntermediate(
    pageIndex: Int,
    raw: List<StrokePoint>,
    pxPerPt: Float,
) {
    val base = session.baseline ?: return
    val basePage = base.pages.getOrNull(pageIndex) ?: return
    if (raw.isEmpty()) return
    val simplified = StrokeSimplifier.simplify(raw, StrokeSimplifier.toleranceFor(pxPerPt, strokePrecision))
    val rawPts = InkGeometry.ensureDotPoints(simplified, tool)
    if (rawPts.size < 2) return
    val rawStroke = withAudioStamp(
        Stroke(
            tool = tool,
            color = strokeColor(),
            capStyle = "round",
            points = rawPts,
            uniformWidth = tool == Tool.HIGHLIGHTER,
            lineStyle = currentLineStyle,
        ),
    )
    val updatedPages = base.pages.toMutableList().also { it[pageIndex] = withStroke(basePage, rawStroke) }
    session.recordIntermediate(base.copy(pages = updatedPages))
}
