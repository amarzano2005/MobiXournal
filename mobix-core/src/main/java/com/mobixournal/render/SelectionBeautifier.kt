package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool

/**
 * Pure retroactive batch shape beautifier backing the lasso selection `"Beautify shapes"` command
 * in both shells.
 *
 * Reuses [HandwritingGuard], [MultiStrokeRecognizer], [ShapeRecognizer], and [ContextShapeSnap]:
 * 1. Filters out character-sized strokes clustered on horizontal handwriting lines.
 * 2. Composes consecutive compatible pen strokes into multi-stroke polygons, two-semicircle
 *    circles, and two-stroke arrows.
 * 3. Recognises remaining single freehand primitives.
 * 4. Runs one reciprocal [ContextShapeSnap] pass (`isHold = true`) against unselected active-layer
 *    geometry plus the other recognised figures in the batch so adjacent shapes align cleanly.
 */
object SelectionBeautifier {

    data class BeautifyResult(
        val page: Page,
        val replacedRefs: Set<ElementRef>,
        val convertedCount: Int,
    )

    private data class BatchItem(
        val figure: RecognisedFigure,
        val sourceStroke: Stroke,
        val widthPt: Double,
        val layerIndex: Int,
        val elementIndices: List<Int>,
    )

    /**
     * True when [refs] on [page] contains at least one stroke (or multi-stroke group) that [beautify]
     * will actually recognise as a shape — handwriting clusters and unrecognisable scribbles return `false`.
     */
    fun hasBeautifiableStrokes(
        page: Page,
        refs: Set<ElementRef>,
        sensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
        calibration: ShapeCalibration = ShapeCalibration.EMPTY,
    ): Boolean {
        if (refs.isEmpty()) return false
        val context = RecognitionContext(sensitivity, zoom, calibration)
        for ((layerIdx, layerRefs) in refs.groupBy { it.layerIndex }) {
            val layer = page.layers.getOrNull(layerIdx) ?: continue
            val selectedIndices = layerRefs.map { it.elementIndex }
                .filter { it in layer.elements.indices }
                .sorted()
            if (selectedIndices.isEmpty()) continue
            val (items, _) = recogniseLayer(layer.elements, selectedIndices, layerIdx, context, stopAtFirst = true)
            if (items.isNotEmpty()) return true
        }
        return false
    }

    fun beautify(
        page: Page,
        selectedRefs: Set<ElementRef>,
        snapToGrid: Boolean = false,
        sensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
        aspectLocked: Boolean = true,
        calibration: ShapeCalibration = ShapeCalibration.EMPTY,
    ): BeautifyResult {
        if (selectedRefs.isEmpty()) return BeautifyResult(page, emptySet(), 0)
        val context = RecognitionContext(sensitivity, zoom, calibration)
        val refsByLayer = selectedRefs.groupBy { it.layerIndex }
        val updatedLayers = page.layers.toMutableList()
        val replacedRefs = LinkedHashSet<ElementRef>()
        var convertedCount = 0

        for ((layerIdx, layerRefs) in refsByLayer) {
            val layer = page.layers.getOrNull(layerIdx) ?: continue
            val selectedIndices = layerRefs.map { it.elementIndex }
                .filter { it in layer.elements.indices }
                .sorted()
            if (selectedIndices.isEmpty()) continue

            val (items, consumed) = recogniseLayer(layer.elements, selectedIndices, layerIdx, context, stopAtFirst = false)
            if (items.isEmpty()) continue
            val (nextLayer, layerReplaced) = alignAndRebuildLayer(
                page, layerIdx, layer, items, consumed, snapToGrid, zoom, aspectLocked,
            )
            updatedLayers[layerIdx] = nextLayer
            replacedRefs += layerReplaced
            convertedCount += items.size
        }

        if (convertedCount == 0) return BeautifyResult(page, emptySet(), 0)
        return BeautifyResult(page.copy(layers = updatedLayers), replacedRefs, convertedCount)
    }

    private fun recogniseLayer(
        elements: List<Element>,
        selectedIndices: List<Int>,
        layerIdx: Int,
        context: RecognitionContext,
        stopAtFirst: Boolean,
    ): Pair<List<BatchItem>, Set<Int>> {
        val selectedElements = selectedIndices.map { elements[it] }
        val handwritingLocal = HandwritingGuard.handwritingIndices(selectedElements, context.zoom)
        val handwritingAbs = handwritingLocal.mapTo(HashSet()) { selectedIndices[it] }

        val consumed = HashSet<Int>()
        val items = ArrayList<BatchItem>()

        // Pass 1: multi-stroke compositions on consecutive compatible selected pen strokes.
        composeMultiStroke(elements, selectedIndices, handwritingAbs, consumed, items, context)
        if (stopAtFirst && items.isNotEmpty()) return items to consumed

        // Pass 2: single-stroke primitive recognition on remaining non-handwriting strokes.
        for (idx in selectedIndices) {
            if (idx in consumed || idx in handwritingAbs) continue
            val stroke = elements[idx] as? Stroke ?: continue
            if (FigurePins.isFigureStroke(stroke)) continue
            if (stroke.tool != Tool.PEN && stroke.tool != Tool.HIGHLIGHTER) continue
            if (stroke.points.size < 3) continue
            val widthPt = stroke.points.map { it.width }.average()
            val fig = ShapeRecognizer.classify(
                points = stroke.points,
                widthPt = widthPt,
                sensitivity = context.sensitivity,
                zoom = context.zoom,
                calibration = context.calibration,
            ) ?: continue
            items += BatchItem(fig, stroke, widthPt, layerIdx, listOf(idx))
            consumed += idx
            if (stopAtFirst) return items to consumed
        }
        return items to consumed
    }

    private fun alignAndRebuildLayer(
        page: Page,
        layerIdx: Int,
        layer: com.mobixournal.format.model.Layer,
        items: List<BatchItem>,
        consumed: Set<Int>,
        snapToGrid: Boolean,
        zoom: Float,
        aspectLocked: Boolean,
    ): Pair<com.mobixournal.format.model.Layer, Set<ElementRef>> {
        val excludeRefs = consumed.mapTo(HashSet()) { ElementRef(layerIdx, it) }
        val baseContext = PageContextSnap.collect(
            page = page,
            activeLayerIndex = layerIdx,
            visibleBounds = null,
            snapToGrid = snapToGrid,
            zoom = zoom,
            exclude = excludeRefs,
            isHold = true,
        )
        val alignedElements = ArrayList<Element>(items.size)
        val batchContextElements = items.map { item -> toElement(item.figure, item.sourceStroke, item.widthPt, aspectLocked) }
        for ((i, item) in items.withIndex()) {
            val peerSnap = PageContextSnap.collect(
                page = page.copy(
                    layers = listOf(layer.copy(elements = batchContextElements.filterIndexed { j, _ -> j != i })),
                ),
                activeLayerIndex = 0,
                visibleBounds = null,
                snapToGrid = false,
                zoom = zoom,
                isHold = true,
            )
            val combined = baseContext.copy(
                segments = baseContext.segments + peerSnap.segments,
                circles = baseContext.circles + peerSnap.circles,
                boxes = baseContext.boxes + peerSnap.boxes,
                pins = baseContext.pins + peerSnap.pins,
            )
            val snapped = ContextShapeSnap.snap(item.figure, combined).figure
            alignedElements += toElement(snapped, item.sourceStroke, item.widthPt, aspectLocked)
        }
        val insertAt = HashMap<Int, Element>()
        val removed = HashSet<Int>()
        for ((i, item) in items.withIndex()) {
            val anchor = item.elementIndices.last()
            insertAt[anchor] = alignedElements[i]
            for (ei in item.elementIndices) {
                if (ei != anchor) removed += ei
            }
        }
        val newElements = ArrayList<Element>(layer.elements.size)
        val layerReplaced = HashSet<ElementRef>()
        for (ei in layer.elements.indices) {
            if (ei in removed) continue
            val replacement = insertAt[ei]
            if (replacement != null) {
                layerReplaced += ElementRef(layerIdx, newElements.size)
                newElements += replacement
            } else {
                newElements += layer.elements[ei]
            }
        }
        return layer.copy(elements = newElements) to layerReplaced
    }

    private fun composeMultiStroke(
        elements: List<Element>,
        orderedSelected: List<Int>,
        handwritingAbs: Set<Int>,
        consumed: MutableSet<Int>,
        items: MutableList<BatchItem>,
        context: RecognitionContext,
    ) {
        val eligible = orderedSelected.filter { idx ->
            val el = elements[idx]
            idx !in handwritingAbs && el is Stroke && !FigurePins.isFigureStroke(el) && el.tool == Tool.PEN && el.points.size >= 2
        }
        var cursor = 0
        while (cursor < eligible.size) {
            val curIdx = eligible[cursor]
            if (curIdx in consumed) {
                cursor++
                continue
            }
            val curStroke = elements[curIdx] as Stroke
            val widthPt = curStroke.points.map { it.width }.average()

            // Collect contiguous preceding unconsumed selected strokes.
            val prevIndices = ArrayList<Int>()
            val prevElements = ArrayList<Element>()
            var look = cursor - 1
            while (look >= 0 && eligible[look] !in consumed && prevIndices.size < 7) {
                prevIndices.add(0, eligible[look])
                prevElements.add(0, elements[eligible[look]])
                look--
            }
            if (prevElements.isNotEmpty()) {
                val polyMatch = MultiStrokeRecognizer.tryPolygon(
                    prevElements, curStroke.points, widthPt, curStroke.color, curStroke.lineStyle, context,
                )
                if (polyMatch != null && polyMatch.consumedPreviousCount <= prevIndices.size) {
                    val usedIndices = prevIndices.takeLast(polyMatch.consumedPreviousCount) + curIdx
                    items += BatchItem(polyMatch.figure, curStroke, widthPt, 0, usedIndices)
                    consumed += usedIndices
                    cursor++
                    continue
                }
                val prevIdx = prevIndices.last()
                val prevStroke = elements[prevIdx] as Stroke
                if (prevStroke.color == curStroke.color) {
                    val circle = MultiStrokeRecognizer.tryTwoSemicircleCircle(prevStroke, curStroke.points, widthPt, context)
                    if (circle != null) {
                        val usedIndices = listOf(prevIdx, curIdx)
                        items += BatchItem(circle, curStroke, widthPt, 0, usedIndices)
                        consumed += usedIndices
                        cursor++
                        continue
                    }
                    val arrow = MultiStrokeRecognizer.tryArrow(prevStroke, curStroke.points, widthPt, context)
                    if (arrow != null) {
                        val usedIndices = listOf(prevIdx, curIdx)
                        items += BatchItem(arrow, curStroke, widthPt, 0, usedIndices)
                        consumed += usedIndices
                        cursor++
                        continue
                    }
                }
            }
            cursor++
        }
    }

    private fun toElement(
        figure: RecognisedFigure,
        source: Stroke,
        widthPt: Double,
        aspectLocked: Boolean,
    ): Element {
        if (source.tool == Tool.PEN) {
            ParametricShapes.elementFor(
                figure = figure,
                strokeColor = source.color,
                strokeWidth = widthPt,
                lineStyle = source.lineStyle,
                aspectLocked = aspectLocked,
            )?.let { return it }
        }
        return Stroke(
            tool = source.tool,
            color = source.color,
            capStyle = "round",
            points = figure.points,
            uniformWidth = true,
            lineStyle = source.lineStyle,
            extraAttrs = if (source.tool == Tool.PEN) FigurePins.FIGURE_ATTRS else emptyMap(),
        )
    }
}
