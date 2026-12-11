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
