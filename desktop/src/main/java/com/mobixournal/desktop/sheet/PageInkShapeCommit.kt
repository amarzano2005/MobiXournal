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
import com.mobixournal.render.PageSelection
import com.mobixournal.render.ParametricShapes
import com.mobixournal.render.RecognitionContext
import com.mobixournal.render.SelectionOps
import com.mobixournal.render.ShapeKind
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
