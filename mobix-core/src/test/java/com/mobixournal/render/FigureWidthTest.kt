package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which shape tools take the pen's filtered width, and which keep the tool's setting.
 *
 * The rule exists because the same hand drew a thin pen stroke and a full-width rectangle: a figure is
 * one width, so it starts at the width the pen was writing with, while a line, an arrow or a table's
 * rules are strokes and keep their setting.
 */
class FigureWidthTest {

    @Test
    fun theFigureToolsTakeThePensWidth() {
        val figures = listOf(
            ShapeKind.RECTANGLE, ShapeKind.SQUARE, ShapeKind.TRIANGLE,
            ShapeKind.TRAPEZOID, ShapeKind.POLYGON, ShapeKind.ELLIPSE,
        )
        figures.forEach { kind ->
            assertTrue("$kind becomes a living figure", FigureWidth.takesPressure(kind))
        }
    }

    @Test
    fun everyOtherShapeKeepsTheToolsWidth() {
        val strokes = listOf(
            ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.DOUBLE_ARROW, ShapeKind.COORDINATE_AXIS,
            ShapeKind.TABLE, ShapeKind.RESISTOR, ShapeKind.GROUND,
            ShapeKind.DIMENSION, ShapeKind.CHEM_BOND_SINGLE, ShapeKind.CHEM_BENZENE,
        )
        strokes.forEach { kind ->
            assertFalse("$kind stays a stroke", FigureWidth.takesPressure(kind))
        }
    }

    @Test
    fun aFigureDrawsAtTheFilteredWidthAndAStrokeAtTheSetting() {
        // A 4 pt pen at half pressure, through the one filter both shells use.
        val filtered = PressureCurve.widthPt(4f, 0.5f, true, 1f, PressureCurve.MINIMUM_PRESSURE_DEFAULT)

        assertEquals("the figure takes the pen's own width", filtered, FigureWidth.of(ShapeKind.RECTANGLE, 4.0, filtered), 1e-6)
        assertEquals("a line keeps the tool's width", 4.0, FigureWidth.of(ShapeKind.LINE, 4.0, filtered), 1e-6)
    }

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
    fun pressureOffGivesTheSameWidthToBoth() {
        val filtered = PressureCurve.widthPt(4f, 0.2f, enabled = false, multiplier = 1f, minimum = 0.05f)

        assertEquals("no pressure filter, no difference", FigureWidth.of(ShapeKind.POLYGON, 4.0, filtered), 4.0, 1e-6)
    }
}
