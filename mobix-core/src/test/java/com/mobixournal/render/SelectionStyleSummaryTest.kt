package com.mobixournal.render

import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.SplineNode
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionStyleSummaryTest {

    private fun stroke(color: Int, width: Double, style: LineStyle) = Stroke(
        tool = Tool.PEN,
        color = color,
        capStyle = null,
        points = listOf(StrokePoint(0.0, 0.0, width), StrokePoint(10.0, 10.0, width)),
        uniformWidth = true,
        lineStyle = style,
    )

    @Test
    fun textSelectionReportsItsColor() {
        val text = TextElement(x = 0.0, y = 0.0, color = 0xFF3333CC.toInt(), font = "Sans", size = 14.0, content = "Hi")
        val summary = SelectionStyleSummary.of(listOf(text))
        assertEquals(0xFF3333CC.toInt(), summary.color)
        assertNull(summary.widthPt)
        assertNull(summary.lineStyle)
    }

    @Test
    fun homogeneousMultiSelectionReportsSharedStyle() {
        val s = stroke(0xFFFF0000.toInt(), 1.41, LineStyle.DASHED)
        val shape = ParametricShapeElement(
            shape = "rectangle",
            vertices = listOf(ShapeVertex(0.0, 0.0), ShapeVertex(10.0, 10.0)),
            strokeColor = 0xFFFF0000.toInt(),
            strokeWidth = 1.41,
            lineStyle = LineStyle.DASHED,
        )
        val spline = SplineElement(
            nodes = listOf(SplineNode(0.0, 0.0), SplineNode(10.0, 10.0)),
            color = 0xFFFF0000.toInt(),
            width = 1.41,
            lineStyle = LineStyle.DASHED,
        )
        val summary = SelectionStyleSummary.of(listOf(s, shape, spline))
        assertEquals(0xFFFF0000.toInt(), summary.color)
        assertEquals(1.41, summary.widthPt!!, 0.01)
        assertEquals(LineStyle.DASHED, summary.lineStyle)
    }

    @Test
    fun mixedSelectionClearsDifferingFields() {
        val a = stroke(0xFF000000.toInt(), 0.85, LineStyle.PLAIN)
        val b = stroke(0xFF000000.toInt(), 2.6, LineStyle.DOTTED)
        val summary = SelectionStyleSummary.of(listOf(a, b))
        assertEquals(0xFF000000.toInt(), summary.color)
        assertNull(summary.widthPt)
        assertNull(summary.lineStyle)
    }

    @Test
    fun pressureStrokeMatchesNearestWidthSlotIgnoringLandingTaper() {
        val slots = listOf(0.85f, 1.41f, 2.26f)
        val stroke = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = null,
            points = listOf(
                StrokePoint(0.0, 0.0, 0.12),
                StrokePoint(2.0, 0.0, 0.95),
                StrokePoint(4.0, 0.0, 1.28),
                StrokePoint(6.0, 0.0, 1.32),
                StrokePoint(8.0, 0.0, 1.35),
                StrokePoint(10.0, 0.0, 0.15),
            ),
            uniformWidth = false,
            lineStyle = LineStyle.DASHED,
        )
        val summary = SelectionStyleSummary.of(listOf(stroke))
        assertEquals(1.41f, summary.matchWidthSlot(slots))
        assertEquals(LineStyle.DASHED, summary.lineStyle)
    }

    @Test
    fun uniformCustomWidthDoesNotFalselyMatchSlot() {
        val slots = listOf(0.85f, 1.41f, 2.26f)
        val summary = SelectionStyleSummary.of(listOf(stroke(0xFF000000.toInt(), 5.0, LineStyle.PLAIN)))
        assertNull(summary.matchWidthSlot(slots))
    }

    @Test
    fun twoPressureStrokesWithSimilarPeaksKeepSharedSlot() {
        val slots = listOf(0.85f, 1.41f, 2.26f)
        val a = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = null,
            points = listOf(StrokePoint(0.0, 0.0, 0.1), StrokePoint(5.0, 0.0, 1.30), StrokePoint(10.0, 0.0, 1.34)),
            uniformWidth = false,
        )
        val b = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = null,
            points = listOf(StrokePoint(0.0, 0.0, 0.1), StrokePoint(5.0, 0.0, 1.22), StrokePoint(10.0, 0.0, 1.25)),
            uniformWidth = false,
        )
        assertEquals(1.41f, SelectionStyleSummary.of(listOf(a, b)).matchWidthSlot(slots))
    }
}
