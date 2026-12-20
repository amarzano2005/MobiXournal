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
}
