/**
 * The **plot insertions**: the two ways a graph gets onto a page — as ordinary ink
 * ([insertMultiPlot], the single-formula [insertPlot]) and as a living [PlotElement]
 * ([insertPlotElement]) that keeps its formula.
 *
 * They are split out of `DrawingSurfaceStrokes` because they are their own topic: that file is about
 * capturing ink from events, this one is about what a plotted function becomes once it is on the page.
 * Both share the placement arithmetic ([PlotElementFactory.boxFor]), so a graph lands in the same place
 * whichever path produced it, and both are extensions on the view so they read its state directly.
 */
package com.mobixournal.render

import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.PlotInfoSide
import com.mobixournal.format.model.PlotShading
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.InkTokens.FIGURE_LABEL_FONT
import com.mobixournal.render.InkTokens.FIGURE_LABEL_SIZE_PT

/**
 * Insert a **plotted function** on the visible page as one undoable edit: the graph's frame, axes,
 * ticks and curve ([FunctionPlot]) in the live pen colour, plus a text box for every tick number.
 *
 * The whole plot is ordinary ink, so it selects, moves, restyles, erases and saves like anything else
 * drawn by hand — and nothing about the formula reaches the file, which has nowhere to keep it.
 *
 * @param source The formula, e.g. `sin(x)`; an unparsable one inserts nothing at all.
 * @param xMin Left edge of the x range the curve is sampled over.
 * @param xMax Right edge of the x range.
 */
fun DrawingSurfaceView.insertPlot(
    source: String,
    xMin: Double,
    xMax: Double,
    samples: Int = FunctionPlot.DEFAULT_SAMPLES,
) {
    val color = strokeColor()
    val curve = PlotCurve(source = source, color = color, lineStyle = currentLineStyle)
    insertMultiPlot(
        curves = listOf(curve),
        xMin = xMin,
        xMax = xMax,
        samples = samples,
    )
}

/**
 * Inserts one or more plotted functions onto the active page, along with optional critical points
 * and analysis summary text table.
 *
 * The strokes take the width the tool in hand shows ([nominalShapeWidthPt]): a dialog insertion has no
 * press to read, so nothing is filtered, exactly as the desktop places it from its own ink — "one width
 * source" in docs/stack.md.
 */
fun DrawingSurfaceView.insertMultiPlot(
    curves: List<PlotCurve>,
    xMin: Double,
    xMax: Double,
    samples: Int = FunctionPlot.DEFAULT_SAMPLES,
    showCriticalPoints: Boolean = false,
    includeDerivative: Boolean = false,
    includeSummary: Boolean = false,
    infoSide: PlotInfoSide = PlotInfoSide.BELOW,
) {
    val index = visiblePageIndex()
    val page = pageAt(index) ?: return
    val (centreX, centreY) = viewportCentrePt(index)
    // The box comes from the factory that also places the *element* insertion, so a graph lands in the
    // same spot whichever of the two paths produced it.
    val box = PlotElementFactory.boxFor(page, centreX, centreY)
    val widthPt = box.width
    val heightPt = box.height
    val leftPt = box.left
    val topPt = box.top
    val defaultColor = strokeColor()

    val result = MultiFunctionPlotter.plot(
        curves = curves,
        xMin = xMin,
        xMax = xMax,
        leftPt = leftPt,
        topPt = topPt,
        widthPt = widthPt,
        heightPt = heightPt,
        strokeWidthPt = nominalShapeWidthPt(),
        samples = samples,
        showCriticalPoints = showCriticalPoints,
        includeDerivative = includeDerivative,
        includeSummary = includeSummary,
        axisColor = defaultColor,
    )
    if (result.pathGroups.isEmpty()) return

    val newStrokes = result.pathGroups.flatMap { group ->
        group.strokes.map { pts -> Stroke(tool, group.color, "round", pts, true, lineStyle = group.lineStyle) }
    }
    val newLabels = result.labels.map { (text, x, y) ->
        TextElement(FIGURE_LABEL_FONT, FIGURE_LABEL_SIZE_PT, x, y, defaultColor, text)
    }
    // The report goes on the side the dialog asked for, by the same arithmetic the living element uses
    // (`PlotInfoPlacement`), so the two insertions put the same text in the same place.
    val summaryAt = PlotInfoPlacement.origin(
        side = infoSide,
        summaryText = result.summaryText,
        left = leftPt,
        top = topPt,
        right = leftPt + widthPt,
        bottom = topPt + heightPt,
        legendHeightPt = result.legendHeightPt,
    )
    val summaryElements = if (result.summaryText.isNotEmpty()) {
        listOf(
            TextElement(
                FIGURE_LABEL_FONT,
                FIGURE_LABEL_SIZE_PT,
                summaryAt.x,
                summaryAt.y,
                defaultColor,
                result.summaryText,
            ),
        )
    } else emptyList()
    val allNewElements = newStrokes + newLabels + summaryElements

    val before = doc
    val layers = page.layers.ifEmpty { listOf(Layer(emptyList())) }.toMutableList()
    val target = resolvedActiveLayer(page).coerceIn(0, layers.lastIndex)
    val baseIndex = layers[target].elements.size
    layers[target] = Layer(layers[target].elements + allNewElements, layers[target].name)
    val pages = doc.pages.toMutableList()
    pages[index] = page.copy(layers = layers)
    doc = doc.copy(pages = pages)
    val refs = allNewElements.indices.map { ElementRef(target, baseIndex + it) }.toSet()
    selection = ActiveSelection(index, refs)
    onSelectionChanged?.invoke(true)
    history.record(before)
    notifyHistory()
    relayout()
    render()
}

/**
 * Insert a **living plot** on the visible page as one undoable edit: the element that keeps the
 * formula, its domain and its display flags, instead of the ink they compile to.
 *
 * The screen does not change — the new element draws through [LivingInk], the same compiler the ink
 * insertion runs directly — but the document now holds a graph that can be reopened and corrected
 * rather than a pile of anonymous strokes. Saving the document as a `.xopp` still flattens it
 * ([XoppSynthesis], because that format has nowhere to keep a recipe); a `.mobix` keeps it.
 *
 * The new element is deliberately **left unselected**: a living entity has no box to drag until its
 * family's editor lands, and outlining something no op can move would be a lie (`ElementBounds`).
 *
 * @param curves The curves as the graph dialog states them (formula, colour, line style).
 * @param xMin Left end of the domain.
 * @param xMax Right end of the domain.
 * @param showCriticalPoints Whether roots, extrema and inflections are marked.
 * @param includeDerivative Whether the first derivative is drawn alongside.
 * @param includeSummary Whether the analysis summary is computed and kept with the element.
 * @param infoSide The side of the frame that report is written on.
 * @param shadeIntegral The area the plot stands for, or null for none — the wash `PlotInk` draws and
 *   the range the summary's integral is taken over (`docs/math-engine.md`, section 3).
 * @param bounds The box a **slot's press** reserved for this graph ([Placement.bounds]), or null for a caller
 *   that has only a viewport: the plot lands in the hand's box instead of a centred default.
 *
 * Its strokes take the width the tool in hand shows ([nominalShapeWidthPt]) — the same number the plain-ink
 * [insertMultiPlot] uses, because a dialog insertion reads no pressure ("one width source", docs/stack.md).
 */
internal fun resolvePlotInsertPageIndex(requested: Int?, pageCount: Int, visiblePage: Int): Int =
    requested?.takeIf { it in 0 until pageCount } ?: visiblePage

fun DrawingSurfaceView.insertPlotElement(
    curves: List<PlotCurve>,
    xMin: Double,
    xMax: Double,
    showCriticalPoints: Boolean = false,
    includeDerivative: Boolean = false,
    includeSummary: Boolean = false,
    infoSide: PlotInfoSide = PlotInfoSide.BELOW,
    shadeIntegral: PlotShading? = null,
    bounds: Bounds? = null,
    pageIndex: Int? = null,
) {
    if (curves.isEmpty()) return
    val index = resolvePlotInsertPageIndex(pageIndex, doc.pages.size, visiblePageIndex())
    val page = pageAt(index) ?: return
    val (centreX, centreY) = viewportCentrePt(index)
    val element = PlotElementFactory.plotElementIn(
        box = bounds?.let { PlotBox(it.left, it.top, it.width, it.height) }
            ?: PlotElementFactory.boxFor(page, centreX, centreY),
        curves = curves,
        xMin = xMin,
        xMax = xMax,
        showCriticalPoints = showCriticalPoints,
        includeDerivative = includeDerivative,
        // The tool's own width and colour, verbatim: a dialog insertion has no press to filter, so the
        // number is the one the rail shows (`nominalShapeWidthPt`, docs/stack.md, one width source).
        strokeWidthPt = nominalShapeWidthPt(),
        axisColor = strokeColor(),
        includeSummary = includeSummary,
        infoSide = infoSide,
        shadeIntegral = shadeIntegral,
    )
    ElementEdits.addElement(doc, index, element) { resolvedActiveLayer(it) }
        ?.let {
            commitElementEdit(it)
            // Left selected, as a placed table or part is: the slot stays in hand, and the selection's
            // handles are what sizes the graph before the next press.
            selectInsertedElement(index)
        }
}

