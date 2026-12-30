package com.mobixournal.desktop.sheet

import com.mobixournal.audio.withAudio
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.shapeStroke
import com.mobixournal.desktop.ink.warmInk
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ElementBounds
import com.mobixournal.render.FigurePins
import com.mobixournal.render.MultiStrokeRecognizer
import com.mobixournal.render.PageContextSnap
import com.mobixournal.render.PageSelection
import com.mobixournal.render.ParametricShapes
import com.mobixournal.render.RecognitionContext
import com.mobixournal.render.RecognisedFigure
import com.mobixournal.render.SelectionOps
import com.mobixournal.render.ShapeCandidate
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.StrokeSimplifier
import com.mobixournal.render.TextAdvance
import com.mobixournal.render.measurementText
import com.mobixournal.render.rectRegion
import kotlin.math.hypot

/**
 * Pure measurement label builder for desktop dimension arrows, matching Android's `DimensionLabel.kt`.
 */
internal object DesktopDimensionLabel {
    const val LABEL_SIZE_PT = 10.0
    const val LABEL_LIFT_PT = 4.0
    const val LABEL_FONT = "Sans"

    fun textElement(sx: Double, sy: Double, ex: Double, ey: Double, colorArgb: Int): TextElement? {
        val text = measurementText(hypot(ex - sx, ey - sy)) ?: return null
        val textWidth = TextAdvance.pt(text, LABEL_SIZE_PT)
        return TextElement(
            font = LABEL_FONT,
            size = LABEL_SIZE_PT,
            x = (sx + ex) / 2.0 - textWidth / 2.0,
            y = (sy + ey) / 2.0 - LABEL_SIZE_PT - LABEL_LIFT_PT,
            color = colorArgb,
            content = text,
        )
    }
}

/**
 * Multi-stroke arrow replacement and single-shape commit helpers extracted from [PageInkGesture].
 *
 * Keeps commit-time figure persistence beside [PageInkGesture] without changing undo semantics.
 */
internal fun commitMultiStrokeArrowOnTab(
    tab: DesktopTab,
    ink: DesktopInk,
    index: Int,
    before: DesktopDocument.Snapshot,
    samples: List<InkSample>,
    zoom: Float,
    density: Float,
    precision: com.mobixournal.render.StrokePrecision,
    recognitionSensitivity: Float,
    onEdited: (Int) -> Unit,
): Boolean {
    val width = ink.width.toDouble()
    val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
    val average = points.map { it.width }.average()
    val context = RecognitionContext(recognitionSensitivity, zoom)
    var replaced = false
    val edited = tab.document.editPage(index) { page ->
        val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
        val layer = page.layers.getOrNull(layerIdx) ?: return@editPage page
        val previous = layer.elements.lastOrNull() as? Stroke ?: return@editPage page
        if (previous.tool != Tool.PEN || previous.color != ink.colour) return@editPage page
        if (com.mobixournal.render.HandwritingGuard.isInHandwritingCluster(points, layer.elements, zoom) ||
            com.mobixournal.render.HandwritingGuard.isStandaloneGlyphBounds(previous.points, zoom)
        ) return@editPage page
        val arrow = MultiStrokeRecognizer.tryArrow(previous, points, average, context)
            ?: return@editPage page
        val arrowStroke = Stroke(
            tool = Tool.PEN,
            color = ink.colour,
            capStyle = "round",
            points = arrow.points,
            uniformWidth = true,
            lineStyle = ink.lineStyle,
            extraAttrs = FigurePins.FIGURE_ATTRS,
        )
        val stamped = DesktopAudioSession.stamp(tab)?.let { arrowStroke.withAudio(it) } ?: arrowStroke
        val updatedLayers = page.layers.toMutableList().also {
            it[layerIdx] = layer.copy(elements = layer.elements.dropLast(1) + stamped)
        }
        replaced = true
        page.copy(layers = updatedLayers)
    }
    if (!replaced || edited == null) return false
    recordMaybeSnapped(tab, before, index, true, samples, Tool.PEN, ink, zoom, density, precision)
    onEdited(index)
    tab.warmInk()
    return true
}

/**
 * One shape's commit: an ordinary stroke on the page's active layer, one undo step — and the figure is left
 * **selected**.
 *
 * The slot that drew it is gone on the lift, and the marks that show where the figure can join go with it
 * (`FigurePins.selectionMarks`): the figure kept its pins, the sheet just stopped saying so, which reads as a
 * figure with no pins. The selection is what keeps them on screen — and it is also what lets the figure be
 * dragged onto the pin it marks, since a selection is what the magnet moves. Inserted living elements already
 * land selected (`LivingSlots`).
 */
internal fun commitShape(
    points: List<StrokePoint>,
    kind: ShapeKind,
    tab: DesktopTab,
    ink: DesktopInk,
    onEdited: (Int) -> Unit,
    aspectLocked: Boolean = true,
    /** The width the drag settled on (`FigureWidth`): the pen's filtered width for a figure. */
    widthPt: Double = ink.width.toDouble(),
) {
    val element: Element =
        ParametricShapes.elementForShapeTool(
            kind,
            points,
            ink.colour,
            widthPt,
            ink.lineStyle,
            aspectLocked = aspectLocked,
        )
            ?: shapeStroke(points, ink.colour, widthPt.toFloat(), ink.lineStyle, kind)
            ?: return
    val index = tab.page
    val page = runCatching { tab.document.page(index) }.getOrNull() ?: return
    val (grown, refs) = SelectionOps.addToLayerOn(page, listOf(element), tab.inkLayer(page))
    if (refs.isEmpty()) return
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { grown } == null) return
    tab.record(before)
    val bounds = ElementBounds.of(element)
    tab.selection = PageSelection(rectRegion(bounds.left, bounds.top, bounds.right, bounds.bottom), refs)
    onEdited(index)
}

/**
 * Commit a multi-stroke dimension arrow (two halves around the midpoint gap) plus its centred
 * measurement `<text>` label as **one** undo step, selecting them together.
 */
internal fun commitDimensionShape(
    sx: Double,
    sy: Double,
    ex: Double,
    ey: Double,
    tab: DesktopTab,
    ink: DesktopInk,
    onEdited: (Int) -> Unit,
    widthPt: Double = ink.width.toDouble(),
    constrained: Boolean = false,
) {
    val dx = ex - sx
    val dy = ey - sy
    val len = kotlin.math.hypot(dx, dy)
    if (len < 1.0) return
    val (tx, ty) = if (constrained) {
        val step = kotlin.math.PI / 4.0
        val angle = kotlin.math.round(kotlin.math.atan2(dy, dx) / step) * step
        sx + kotlin.math.cos(angle) * len to sy + kotlin.math.sin(angle) * len
    } else {
        ex to ey
    }
    val strokes = com.mobixournal.render.ShapeBuilder.buildMulti(
        ShapeKind.DIMENSION, sx, sy, tx, ty, widthPt,
    ).orEmpty().mapNotNull { shapeStroke(it, ink.colour, widthPt.toFloat(), ink.lineStyle, ShapeKind.DIMENSION) }
    if (strokes.isEmpty()) return
    val label = DesktopDimensionLabel.textElement(sx, sy, tx, ty, ink.colour)
    val elements: List<Element> = if (label != null) strokes + label else strokes
    val index = tab.page
    val page = runCatching { tab.document.page(index) }.getOrNull() ?: return
    val (grown, refs) = SelectionOps.addToLayerOn(page, elements, tab.inkLayer(page))
    if (refs.isEmpty()) return
    val before = tab.document.snapshot()
    if (tab.document.editPage(index) { grown } == null) return
    tab.record(before)
    val bounds = SelectionOps.boundsOf(elements)
    if (bounds != null) {
        tab.selection = PageSelection(rectRegion(bounds.left, bounds.top, bounds.right, bounds.bottom), refs)
    }
    onEdited(index)
}

/** Collects visible active-layer neighbours on [tab] for context-aware shape snapping. */
internal fun collectDesktopContextSnap(
    tab: DesktopTab,
    pageIndex: Int,
    snapToGrid: Boolean,
    zoom: Float,
    isHold: Boolean = true,
    viewport: Viewport? = null,
    activeSnapKey: String? = null,
): PageContextSnap? {
    val page = runCatching { tab.document.page(pageIndex) }.getOrNull() ?: return null
    val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
    val visible = if (viewport != null && tab.viewWidth > 0f && tab.viewHeight > 0f) {
        val (l, t) = viewport.toPage(0f, 0f)
        val (r, b) = viewport.toPage(tab.viewWidth, tab.viewHeight)
        com.mobixournal.render.Bounds(l.toDouble(), t.toDouble(), r.toDouble(), b.toDouble())
    } else null
    return PageContextSnap.collect(
        page = page,
        activeLayerIndex = layerIdx,
        visibleBounds = visible,
        snapToGrid = snapToGrid,
        zoom = zoom,
        isHold = isHold,
    ).copy(activeSnapKey = activeSnapKey)
}

internal fun updateHeldConsumedRefs(tab: DesktopTab, pageIndex: Int, count: Int) {
    if (count <= 0) {
        if (tab.heldConsumedRefs.isNotEmpty()) tab.heldConsumedRefs = emptySet()
        return
    }
    val page = runCatching { tab.document.page(pageIndex) }.getOrNull() ?: return
    val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
    val layer = page.layers.getOrNull(layerIdx) ?: return
    val start = (layer.elements.size - count).coerceAtLeast(0)
    tab.heldConsumedRefs = (start until layer.elements.size)
        .mapTo(HashSet()) { com.mobixournal.render.ElementRef(layerIdx, it) }
}

internal fun classifyOnLiftOnTab(
    tab: DesktopTab,
    drawnTool: Tool,
    samples: List<InkSample>,
    ink: DesktopInk,
    recognitionSensitivity: Float,
    zoom: Float,
): List<ShapeCandidate> {
    if (samples.size < 3 || (drawnTool != Tool.PEN && drawnTool != Tool.HIGHLIGHTER)) return emptyList()
    val width = ink.width.toDouble()
    val points = samples.map { StrokePoint(it.x, it.y, if (drawnTool == Tool.PEN) width * it.factor else width) }
    val average = points.map { it.width }.average()
    val layerEls = runCatching { tab.document.page(tab.page) }.getOrNull()?.let { p ->
        p.layers.getOrNull(tab.inkLayer(p).coerceIn(0, (p.layers.size - 1).coerceAtLeast(0)))?.elements
    }.orEmpty()
    if (com.mobixournal.render.HandwritingGuard.isLikelyHandwritingStroke(points, layerEls, zoom)) return emptyList()
    return com.mobixournal.render.ShapeRecognizer.classifyAll(
        points, average, recognitionSensitivity, zoom,
        minLinePt = com.mobixournal.render.ShapeRecognizer.AUTO_MIN_LINE_SIZE_PT,
        calibration = tab.shapeCalibration,
    )
}

/** Composes two consecutive semicircular arcs into a living `CIRCLE` parametric shape on Desktop. */
internal fun tryCommitTwoSemicircleCircleOnTab(
    tab: DesktopTab,
    ink: DesktopInk,
    index: Int,
    before: DesktopDocument.Snapshot,
    samples: List<InkSample>,
    zoom: Float,
    density: Float,
    precision: com.mobixournal.render.StrokePrecision,
    recognitionSensitivity: Float,
    defaultFigureAspectLock: Boolean,
    onEdited: (Int) -> Unit,
): Boolean {
    if (samples.size < 6) return false
    val width = ink.width.toDouble()
    val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
    val average = points.map { it.width }.average()
    val context = RecognitionContext(recognitionSensitivity, zoom)
    var replaced = false
    val edited = tab.document.editPage(index) { page ->
        val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
        val layer = page.layers.getOrNull(layerIdx) ?: return@editPage page
        val previous = layer.elements.lastOrNull() as? Stroke ?: return@editPage page
        if (previous.tool != Tool.PEN || previous.color != ink.colour) return@editPage page
        if (com.mobixournal.render.HandwritingGuard.isInHandwritingCluster(points, layer.elements, zoom) ||
            com.mobixournal.render.HandwritingGuard.isStandaloneGlyphBounds(listOf(previous.points, points), zoom)
        ) return@editPage page
        val circle = MultiStrokeRecognizer.tryTwoSemicircleCircle(previous, points, average, context)
            ?: return@editPage page
        val shape = ParametricShapes.elementFor(
            circle, ink.colour, average, ink.lineStyle, aspectLocked = defaultFigureAspectLock,
        ) ?: return@editPage page
        val updatedLayers = page.layers.toMutableList().also {
            it[layerIdx] = layer.copy(elements = layer.elements.dropLast(1) + shape)
        }
        replaced = true
        page.copy(layers = updatedLayers)
    }
    if (!replaced || edited == null) return false
    recordMaybeSnapped(tab, before, index, true, samples, Tool.PEN, ink, zoom, density, precision)
    onEdited(index)
    tab.warmInk()
    return true
}

/** Composes 2..8 consecutive pen strokes into a closed living polygon on Desktop. */
internal fun commitMultiStrokePolygonOnTab(
    tab: DesktopTab,
    ink: DesktopInk,
    index: Int,
    before: DesktopDocument.Snapshot,
    samples: List<InkSample>,
    zoom: Float,
    density: Float,
    precision: com.mobixournal.render.StrokePrecision,
    recognitionSensitivity: Float,
    defaultFigureAspectLock: Boolean,
    onEdited: (Int) -> Unit,
): Boolean {
    if (samples.size < 2) return false
    val width = ink.width.toDouble()
    val points = samples.map { StrokePoint(it.x, it.y, width * it.factor) }
    val average = points.map { it.width }.average()
    val context = RecognitionContext(recognitionSensitivity, zoom)
    var replaced = false
    val edited = tab.document.editPage(index) { page ->
        val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
        val layer = page.layers.getOrNull(layerIdx) ?: return@editPage page
        if (com.mobixournal.render.HandwritingGuard.isInHandwritingCluster(points, layer.elements, zoom)) {
            return@editPage page
        }
        val match = MultiStrokeRecognizer.tryPolygon(layer.elements, points, average, ink.colour, ink.lineStyle, context)
            ?: return@editPage page
        val consumedPts = layer.elements.takeLast(match.consumedPreviousCount)
            .filterIsInstance<Stroke>().map { it.points } + listOf(points)
        if (com.mobixournal.render.HandwritingGuard.isStandaloneGlyphBounds(consumedPts, zoom)) {
            return@editPage page
        }
        val shape = ParametricShapes.elementFor(
            match.figure, ink.colour, average, ink.lineStyle, aspectLocked = defaultFigureAspectLock,
        ) ?: return@editPage page
        val updatedLayers = page.layers.toMutableList().also {
            it[layerIdx] = layer.copy(elements = layer.elements.dropLast(match.consumedPreviousCount) + shape)
        }
        replaced = true
        page.copy(layers = updatedLayers)
    }
    if (!replaced || edited == null) return false
    recordMaybeSnapped(tab, before, index, true, samples, Tool.PEN, ink, zoom, density, precision)
    onEdited(index)
    tab.warmInk()
    return true
}

/** Commits a held multi-stroke composition, dropping [consumedPreviousCount] preceding strokes. */
internal fun commitHeldMultiStrokeOnTab(
    tab: DesktopTab,
    ink: DesktopInk,
    index: Int,
    before: DesktopDocument.Snapshot,
    figure: RecognisedFigure,
    consumedPreviousCount: Int,
    samples: List<InkSample>,
    zoom: Float,
    density: Float,
    precision: com.mobixournal.render.StrokePrecision,
    defaultFigureAspectLock: Boolean,
    onEdited: (Int) -> Unit,
): Boolean {
    if (consumedPreviousCount <= 0) return false
    val width = ink.width.toDouble()
    val average = if (samples.isEmpty()) width else samples.map { width * it.factor }.average()
    val element: Element = ParametricShapes.elementFor(
        figure, ink.colour, average, ink.lineStyle, aspectLocked = defaultFigureAspectLock,
    ) ?: Stroke(
        tool = Tool.PEN,
        color = ink.colour,
        capStyle = "round",
        points = figure.points,
        uniformWidth = true,
        lineStyle = ink.lineStyle,
        extraAttrs = FigurePins.FIGURE_ATTRS,
    ).let { s -> DesktopAudioSession.stamp(tab)?.let { s.withAudio(it) } ?: s }
    var replaced = false
    val edited = tab.document.editPage(index) { page ->
        val layerIdx = tab.inkLayer(page).coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
        val layer = page.layers.getOrNull(layerIdx) ?: return@editPage page
        if (layer.elements.size < consumedPreviousCount) return@editPage page
        val updatedLayers = page.layers.toMutableList().also {
            it[layerIdx] = layer.copy(elements = layer.elements.dropLast(consumedPreviousCount) + element)
        }
        replaced = true
        page.copy(layers = updatedLayers)
    }
    if (!replaced || edited == null) return false
    recordMaybeSnapped(tab, before, index, true, samples, Tool.PEN, ink, zoom, density, precision)
    onEdited(index)
    tab.warmInk()
    return true
}

/** Replaces a just-snapped element with the selected [ShapeCandidate] (or raw ink for `"Keep ink"`). */
internal fun replacePostSnapCandidateOnTab(
    tab: DesktopTab,
    index: Int,
    before: DesktopDocument.Snapshot,
    candidate: ShapeCandidate,
    rawSamples: List<InkSample>,
    drawnTool: Tool,
    ink: DesktopInk,
    zoom: Float,
    density: Float,
    precision: com.mobixournal.render.StrokePrecision,
    defaultFigureAspectLock: Boolean,
    onEdited: (Int) -> Unit,
) {
    val width = ink.width.toDouble()
    val average = if (rawSamples.isEmpty()) width else rawSamples.map { width * it.factor }.average()
    val element: Element = if (candidate.isKeepInk) {
        val rawStroke = com.mobixournal.desktop.ink.strokeOf(drawnTool, ink.colour, ink.width, rawSamples, ink.lineStyle)
            ?: return
        val tol = StrokeSimplifier.toleranceFor(zoom * density, precision)
        val simplified = rawStroke.copy(points = StrokeSimplifier.simplify(rawStroke.points, tol))
        DesktopAudioSession.stamp(tab)?.let { simplified.withAudio(it) } ?: simplified
    } else {
        val fig = candidate.figure ?: return
        val living = if (drawnTool == Tool.PEN) {
            ParametricShapes.elementFor(fig, ink.colour, average, ink.lineStyle, aspectLocked = defaultFigureAspectLock)
        } else null
        living ?: Stroke(
            tool = drawnTool,
            color = ink.colour,
            capStyle = "round",
            points = fig.points,
            uniformWidth = true,
            lineStyle = ink.lineStyle,
            extraAttrs = if (drawnTool == Tool.PEN) FigurePins.FIGURE_ATTRS else emptyMap(),
        ).let { s -> DesktopAudioSession.stamp(tab)?.let { s.withAudio(it) } ?: s }
    }
    val basePage = before.overlay[index] ?: before.model.pages.getOrNull(index) ?: return
    val layerIdx = tab.inkLayer(basePage).coerceIn(0, (basePage.layers.size - 1).coerceAtLeast(0))
    val layer = basePage.layers.getOrNull(layerIdx) ?: return
    val dropped = candidate.consumedPreviousCount.coerceAtMost(layer.elements.size)
    val nextLayers = basePage.layers.toMutableList().also {
        it[layerIdx] = layer.copy(elements = layer.elements.dropLast(dropped) + element)
    }
    val nextPage = basePage.copy(layers = nextLayers)
    tab.document.editPage(index) { nextPage }
    onEdited(index)
    tab.warmInk()
}
