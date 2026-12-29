package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionBeautifierTest {

    private val black = 0xFF000000.toInt()
    private val width = 1.5

    private fun linePts(x0: Double, y0: Double, x1: Double, y1: Double, steps: Int = 10): List<StrokePoint> =
        (0..steps).map { i ->
            val t = i.toDouble() / steps
            StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, width)
        }

    private fun penStroke(pts: List<StrokePoint>): Stroke =
        Stroke(Tool.PEN, black, "round", pts, uniformWidth = true)

    @Test
    fun `beautifies mixed diagram while leaving handwriting cluster untouched`() {
        val hw1 = penStroke(linePts(40.0, 40.0, 40.0, 62.0, 6))
        val hw2 = penStroke(linePts(56.0, 40.0, 56.0, 62.0, 6))
        // Two-stroke straight arrow (shaft + chevron).
        val shaft = penStroke(linePts(100.0, 200.0, 240.0, 200.0, 12))
        val head = penStroke(
            linePts(220.0, 184.0, 240.0, 200.0, 4) + linePts(240.0, 200.0, 220.0, 216.0, 4).drop(1),
        )
        // Single-stroke square.
        val rectPts = linePts(300.0, 150.0, 400.0, 150.0, 8) +
            linePts(400.0, 150.0, 400.0, 250.0, 8).drop(1) +
            linePts(400.0, 250.0, 300.0, 250.0, 8).drop(1) +
            linePts(300.0, 250.0, 300.0, 150.0, 8).drop(1)
        val rect = penStroke(rectPts)

        val page = Page(
            width = 600.0,
            height = 400.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(elements = listOf(hw1, hw2, shaft, head, rect))),
        )
        val refs = (0..4).mapTo(LinkedHashSet()) { ElementRef(0, it) }

        val result = SelectionBeautifier.beautify(page, refs)
        assertEquals(2, result.convertedCount)
        val out = result.page.layers[0].elements
        // Handwriting strokes stay untouched raw ink (no figure attrs).
        assertTrue(!FigurePins.isFigureStroke(out[0] as Stroke))
        assertTrue(!FigurePins.isFigureStroke(out[1] as Stroke))
        // Multi-stroke arrow composed into one figure stroke; rect became a living ParametricShapeElement.
        assertTrue(out.any { it is Stroke && FigurePins.isFigureStroke(it) })
        assertTrue(out.any { it is ParametricShapeElement })
        assertEquals(4, out.size) // 2 hw + 1 composed arrow + 1 rect
    }

    @Test
    fun `returns unchanged page and zero count when nothing matches a primitive`() {
        val hw1 = penStroke(linePts(40.0, 40.0, 40.0, 62.0, 6))
        val hw2 = penStroke(linePts(56.0, 40.0, 56.0, 62.0, 6))
        val page = Page(
            width = 400.0,
            height = 300.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(elements = listOf(hw1, hw2))),
        )
        val refs = setOf(ElementRef(0, 0), ElementRef(0, 1))

        val result = SelectionBeautifier.beautify(page, refs)
        assertEquals(0, result.convertedCount)
        assertTrue(result.replacedRefs.isEmpty())
        assertEquals(page, result.page)
    }

    @Test
    fun `reciprocal alignment snaps nearby line endpoint to peer rectangle corner`() {
        val rectPts = linePts(200.0, 100.0, 300.0, 100.0, 8) +
            linePts(300.0, 100.0, 300.0, 200.0, 8).drop(1) +
            linePts(300.0, 200.0, 200.0, 200.0, 8).drop(1) +
            linePts(200.0, 200.0, 200.0, 100.0, 8).drop(1)
        val rect = penStroke(rectPts)
        // Line ends 6 pt left of the rectangle's top-left corner (200, 100).
        val line = penStroke(linePts(80.0, 100.0, 194.0, 100.0, 10))
        val page = Page(
            width = 500.0,
            height = 400.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(elements = listOf(rect, line))),
        )

        val result = SelectionBeautifier.beautify(page, setOf(ElementRef(0, 0), ElementRef(0, 1)))
        assertEquals(2, result.convertedCount)
        val snappedLine = result.page.layers[0].elements.filterIsInstance<Stroke>().single()
        assertEquals(200.0, snappedLine.points.last().x, 1.0)
        assertEquals(100.0, snappedLine.points.last().y, 1.0)
    }

    @Test
    fun `hasBeautifiableStrokes is false for handwriting and true for recognisable shapes`() {
        val hw1 = penStroke(linePts(40.0, 40.0, 40.0, 62.0, 6))
        val hw2 = penStroke(linePts(56.0, 40.0, 56.0, 62.0, 6))
        val hwPage = Page(
            width = 400.0,
            height = 300.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(elements = listOf(hw1, hw2))),
        )
        assertTrue(!SelectionBeautifier.hasBeautifiableStrokes(hwPage, setOf(ElementRef(0, 0), ElementRef(0, 1))))

        val rectPts = linePts(200.0, 100.0, 300.0, 100.0, 8) +
            linePts(300.0, 100.0, 300.0, 200.0, 8).drop(1) +
            linePts(300.0, 200.0, 200.0, 200.0, 8).drop(1) +
            linePts(200.0, 200.0, 200.0, 100.0, 8).drop(1)
        val rectPage = Page(
            width = 500.0,
            height = 400.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(elements = listOf(penStroke(rectPts)))),
        )
        assertTrue(SelectionBeautifier.hasBeautifiableStrokes(rectPage, setOf(ElementRef(0, 0))))
    }
}
