package com.mobixournal.render

/**
 * The width a **figure** drawn with a shape tool takes from the pen (`docs/stack.md`, one width source).
 *
 * A shape tool's drag is not a stroke: it fixes one width for the whole figure, so a figure cannot carry
 * a taper. What it can do is start at the width the pen was drawing with, which is what a freehand stroke
 * the recogniser turned into a figure already does (its width is the mean of the drawn samples' filtered
 * widths). Without this the same hand produced a thin pen stroke and a full-width rectangle beside it.
 *
 * **Every** shape kind takes that width now: the figures, and the shapes that stay strokes — a line, an
 * arrow, an axis, a dimension, a table, a circuit part. A wire drawn with the same hand as the writing
 * beside it should weigh the same, and the kind was only an exception while the rule was new. The one
 * case that keeps the tool's setting is a gesture with no usable pressure, which is what switching
 * **Pressure sensitivity** off produces — the filter then returns the setting itself.
 *
 * Pure and JVM-testable (`FigureWidthTest`); both shells hold one [FigureWidthSamples] per drag.
 */

/**
 * A figure's width over one drag: the running **mean** of the widths the drag sampled.
 *
 * The press alone is a bad reading — a pen lands light and the force comes after it, so a figure sized
 * on that one sample came out far thinner than the same hand's writing. The mean over the whole drag
 * is the number the freehand recogniser already uses for the figure it replaces, so a shape and a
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
