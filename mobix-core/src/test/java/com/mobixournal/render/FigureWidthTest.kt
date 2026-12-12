package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How a shape's width is read over one drag.
 *
 * The width exists because the same hand drew a thin pen stroke and a full-width rectangle: a shape is
 * one width, so it takes the width the pen is writing with — every kind, from a rectangle to a resistor
 * — and it takes it as the **mean** of the drag's samples, because the press is the lightest reading of
 * a gesture.
 */
class FigureWidthTest {

    /**
     * The mean is what a figure is sized on: a pen's press is the lightest reading of its drag, so the
     * mean over the drag is the number that matches the hand's writing.
     */
    @Test
    fun theSamplesAverageIntoOneWidth() {
        val samples = FigureWidthSamples()
        samples.reset(0.6)
        samples.add(1.2)
        samples.add(1.8)

        assertEquals("0.6, 1.2 and 1.8 average to 1.2", 1.2, samples.mean, 1e-9)

        samples.reset(2.0)
        assertEquals("a fresh drag forgets the last one", 2.0, samples.mean, 1e-9)
    }

    @Test
    fun aShapeWithNoSampleHasNoWidth() {
        // A spline or a drag that never fed a sample reads zero, which the shells take as "use the setting".
        assertEquals(0.0, FigureWidthSamples().mean, 1e-12)
    }
}
