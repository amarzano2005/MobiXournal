package com.mobixournal.render

/**
 * The width a **figure** drawn with a shape tool takes from the pen (`docs/stack.md`, one width source).
 *
 * A shape tool's drag is not a stroke: it fixes one width for the whole figure, so a figure cannot carry
 * a taper. What it can do is start at the width the pen was drawing with, which is what a freehand stroke
 * the recogniser turned into a figure already does (its width is the mean of the drawn samples' filtered
 * widths). Without this the same hand produced a thin pen stroke and a full-width rectangle beside it.
 *
 * Only the kinds that become a living figure take that width — rectangle, square, triangle, trapezoid,
 * polygon and ellipse ([ParametricShapes.shapeNameForTool]). A line, an arrow, a table, a circuit part or
 * a bond keeps the tool's width: their geometry is a stroke, and a tapered reading is not what a drawn
 * wire or a table's rules should get.
 *
 * Pure and JVM-testable (`FigureWidthTest`).
 */
object FigureWidth {

    /** True when a drag of [kind] becomes a living figure, so its width follows the pen. */
    fun takesPressure(kind: ShapeKind): Boolean = ParametricShapes.shapeNameForTool(kind) != null

    /**
     * The width the figure draws at: [pressureWidthPt] (the pen's filtered width) for a figure kind, and
     * [nominalWidthPt] (the tool's setting) for every other shape.
     */
    fun of(kind: ShapeKind, nominalWidthPt: Double, pressureWidthPt: Double): Double =
        if (takesPressure(kind)) pressureWidthPt else nominalWidthPt
}

/**
 * A figure's width over one drag: the running **mean** of the widths the drag sampled.
 *
 * The press alone is a bad reading — a pen lands light and the force comes after it, so a figure sized
 * on that one sample came out far thinner than the same hand's writing. The mean over the whole drag
 * is the number the freehand recogniser already uses for the figure it replaces, so a figure and a
 * recognised figure drawn with the same hand weigh the same.
 *
 * Pure and JVM-testable (`FigureWidthTest`); both shells hold one while a shape is dragged.
 */
class FigureWidthSamples {

    /** The mean so far, in pt; zero before the first sample. */
    var mean: Double = 0.0
        private set

    private var total = 0.0
    private var count = 0

    /** Forget every sample and start again at [widthPt] — one gesture's press. */
    fun reset(widthPt: Double) {
        total = widthPt
        count = 1
        mean = widthPt
    }

    /** Add one drag sample's width. */
    fun add(widthPt: Double) {
        total += widthPt
        count += 1
        mean = total / count
    }
}
