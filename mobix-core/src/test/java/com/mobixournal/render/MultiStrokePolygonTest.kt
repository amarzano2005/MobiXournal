package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MultiStrokePolygonTest {

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val RED = 0xFFFF0000.toInt()
        const val WIDTH = 1.5
    }

    @Test
    fun `three separate strokes in mixed directions compose into triangle`() {
        val a = 100.0 to 240.0
        val b = 220.0 to 100.0
        val c = 320.0 to 240.0
        val prev = listOf<Element>(
            penStroke(lineSamples(a, b)),
            // Drawn in reverse direction (C -> B) to verify endpoint orientation matching.
            penStroke(lineSamples(c, b, bow = 2.0)),
        )
        val closing = lineSamples(a, c, bow = -1.5)

        val match = MultiStrokeRecognizer.tryPolygon(prev, closing, WIDTH, BLACK, LineStyle.PLAIN)
        assertNotNull("three meeting segments must compose into a triangle", match)
        assertEquals(2, match!!.consumedPreviousCount)
        assertEquals(FigureKind.TRIANGLE, match.figure.kind)
        assertEquals(4, match.figure.points.size)
    }

    @Test
    fun `four strokes drawn top-left-right-bottom compose into squared rectangle`() {
        val prev = listOf<Element>(
            penStroke(lineSamples(100.0 to 102.0, 260.0 to 99.0)),
            penStroke(lineSamples(98.0 to 103.0, 101.0 to 220.0)),
            penStroke(lineSamples(262.0 to 101.0, 259.0 to 219.0)),
        )
        val bottom = lineSamples(102.0 to 222.0, 258.0 to 221.0)

        val match = MultiStrokeRecognizer.tryPolygon(prev, bottom, WIDTH, BLACK, LineStyle.PLAIN)
        assertNotNull("four edges drawn out of winding order must compose into rectangle", match)
        assertEquals(3, match!!.consumedPreviousCount)
        assertEquals(FigureKind.RECTANGLE, match.figure.kind)
        assertEquals(5, match.figure.points.size)
        // Verify squared corners: adjacent edges orthogonal.
        val corners = match.figure.points.dropLast(1)
        for (i in 0 until 4) {
            val prevPt = corners[(i + 3) % 4]
            val curPt = corners[i]
            val nextPt = corners[(i + 1) % 4]
            val dot = (prevPt.x - curPt.x) * (nextPt.x - curPt.x) +
                (prevPt.y - curPt.y) * (nextPt.y - curPt.y)
            assertTrue("corner $i must be right angle", abs(dot) < 1e-3)
        }
    }

    @Test
    fun `four strokes for trapezoid and rhombus compose into general polygon`() {
        val trapVerts = listOf(140.0 to 100.0, 240.0 to 100.0, 300.0 to 210.0, 90.0 to 210.0)
        val trapPrev = (0 until 3).map { i -> penStroke(lineSamples(trapVerts[i], trapVerts[i + 1])) }
        val trapMatch = MultiStrokeRecognizer.tryPolygon(
            trapPrev,
            lineSamples(trapVerts[3], trapVerts[0]),
            WIDTH,
            BLACK,
            LineStyle.PLAIN,
        )
        assertNotNull("trapezoid must compose", trapMatch)
        assertEquals(3, trapMatch!!.consumedPreviousCount)
        assertEquals(FigureKind.POLYGON, trapMatch.figure.kind)
        assertEquals(5, trapMatch.figure.points.size)

        val rhombusVerts = listOf(200.0 to 100.0, 260.0 to 200.0, 200.0 to 300.0, 140.0 to 200.0)
        val rhombusPrev = (0 until 3).map { i -> penStroke(lineSamples(rhombusVerts[i], rhombusVerts[i + 1])) }
        val rhombusMatch = MultiStrokeRecognizer.tryPolygon(
            rhombusPrev,
            lineSamples(rhombusVerts[3], rhombusVerts[0]),
            WIDTH,
            BLACK,
            LineStyle.PLAIN,
        )
        assertNotNull("rhombus must compose", rhombusMatch)
        assertEquals(FigureKind.POLYGON, rhombusMatch!!.figure.kind)
        assertEquals(5, rhombusMatch.figure.points.size)
    }

    @Test
    fun `pentagon and hexagon with hand wobble and small endpoint gaps compose`() {
        val pentagon = regularVertices(cx = 200.0, cy = 200.0, r = 90.0, sides = 5)
        val pentPrev = (0 until 4).map { i ->
            penStroke(lineSamples(pentagon[i], pentagon[i + 1], gapShift = 3.0, bow = 2.0))
        }
        val pentMatch = MultiStrokeRecognizer.tryPolygon(
            pentPrev,
            lineSamples(pentagon[4], pentagon[0], gapShift = -3.0, bow = 1.8),
            WIDTH,
            BLACK,
            LineStyle.PLAIN,
        )
        assertNotNull("5-stroke pentagon must compose", pentMatch)
        assertEquals(4, pentMatch!!.consumedPreviousCount)
        assertEquals(FigureKind.POLYGON, pentMatch.figure.kind)
        assertEquals(6, pentMatch.figure.points.size)

        val hexagon = regularVertices(cx = 200.0, cy = 200.0, r = 100.0, sides = 6)
        val hexPrev = (0 until 5).map { i ->
            penStroke(lineSamples(hexagon[i], hexagon[i + 1], gapShift = 2.5, bow = 1.5))
        }
        val hexMatch = MultiStrokeRecognizer.tryPolygon(
            hexPrev,
            lineSamples(hexagon[5], hexagon[0], gapShift = -2.5, bow = 1.5),
            WIDTH,
            BLACK,
            LineStyle.PLAIN,
        )
        assertNotNull("6-stroke hexagon must compose", hexMatch)
        assertEquals(5, hexMatch!!.consumedPreviousCount)
        assertEquals(FigureKind.POLYGON, hexMatch.figure.kind)
        assertEquals(7, hexMatch.figure.points.size)
    }

    @Test
    fun `open L-shaped polylines compose into rectangle or pentagon`() {
        val l1 = polylineSamples(listOf(100.0 to 100.0, 260.0 to 100.0, 260.0 to 210.0))
        val l2 = polylineSamples(listOf(258.0 to 211.0, 101.0 to 210.0, 99.0 to 102.0))
        val rectMatch = MultiStrokeRecognizer.tryPolygon(
            listOf(penStroke(l1)),
            l2,
            WIDTH,
            BLACK,
            LineStyle.PLAIN,
        )
        assertNotNull("two L-strokes closing must compose into rectangle", rectMatch)
        assertEquals(1, rectMatch!!.consumedPreviousCount)
        assertEquals(FigureKind.RECTANGLE, rectMatch.figure.kind)

        val pent = regularVertices(cx = 200.0, cy = 200.0, r = 90.0, sides = 5)
        val lBent = polylineSamples(listOf(pent[0], pent[1], pent[2], pent[3]))
        val prev = listOf<Element>(penStroke(lBent), penStroke(lineSamples(pent[3], pent[4])))
        val pentMatch = MultiStrokeRecognizer.tryPolygon(
            prev,
            lineSamples(pent[4], pent[0]),
            WIDTH,
            BLACK,
            LineStyle.PLAIN,
        )
        assertNotNull("multi-segment polyline + single strokes closing pentagon must compose", pentMatch)
        assertEquals(2, pentMatch!!.consumedPreviousCount)
        assertEquals(FigureKind.POLYGON, pentMatch.figure.kind)
        assertEquals(6, pentMatch.figure.points.size)
    }

    @Test
    fun `rejects curved arcs, letter-sized ink, mismatched style, open chain, and bowtie`() {
        // Two curved parentheses '(' + ')' must not become a polygon.
        val leftArc = arcSamples(cx = 200.0, cy = 200.0, r = 80.0, startRad = PI * 0.65, endRad = PI * 1.35)
        val rightArc = arcSamples(cx = 200.0, cy = 200.0, r = 80.0, startRad = -PI * 0.35, endRad = PI * 0.35)
        assertNull(
            "curved arcs must not compose into polygon",
            MultiStrokeRecognizer.tryPolygon(listOf(penStroke(leftArc)), rightArc, WIDTH, BLACK, LineStyle.PLAIN),
        )

        // Small letter-sized triangle (< 45 pt diagonal).
        val smallPrev = listOf<Element>(
            penStroke(lineSamples(10.0 to 10.0, 24.0 to 10.0)),
            penStroke(lineSamples(24.0 to 10.0, 17.0 to 24.0)),
        )
        assertNull(
            "tiny handwriting-scale strokes must stay ink",
            MultiStrokeRecognizer.tryPolygon(
                smallPrev,
                lineSamples(17.0 to 24.0, 10.0 to 10.0),
                WIDTH,
                BLACK,
                LineStyle.PLAIN,
            ),
        )

        // Mismatched color / lineStyle breaks chain.
        val diffColorPrev = listOf<Element>(
            penStroke(lineSamples(100.0 to 200.0, 200.0 to 100.0), color = RED),
            penStroke(lineSamples(200.0 to 100.0, 300.0 to 200.0)),
        )
        assertNull(
            "mismatched stroke color must block composition",
            MultiStrokeRecognizer.tryPolygon(
                diffColorPrev,
                lineSamples(300.0 to 200.0, 100.0 to 200.0),
                WIDTH,
                BLACK,
                LineStyle.PLAIN,
            ),
        )

        // Open U-shape (3 sides of a square, not closed).
        val openPrev = listOf<Element>(
            penStroke(lineSamples(100.0 to 100.0, 240.0 to 100.0)),
            penStroke(lineSamples(240.0 to 100.0, 240.0 to 220.0)),
        )
        assertNull(
            "unclosed 3-stroke U shape must not compose",
            MultiStrokeRecognizer.tryPolygon(
                openPrev,
                lineSamples(240.0 to 220.0, 100.0 to 220.0),
                WIDTH,
                BLACK,
                LineStyle.PLAIN,
            ),
        )

        // Self-intersecting hourglass / bowtie (4 segments).
        val bowtiePrev = listOf<Element>(
            penStroke(lineSamples(100.0 to 100.0, 240.0 to 220.0)),
            penStroke(lineSamples(240.0 to 220.0, 100.0 to 220.0)),
            penStroke(lineSamples(100.0 to 220.0, 240.0 to 100.0)),
        )
        assertNull(
            "self-intersecting bowtie must be rejected",
            MultiStrokeRecognizer.tryPolygon(
                bowtiePrev,
                lineSamples(240.0 to 100.0, 100.0 to 100.0),
                WIDTH,
                BLACK,
                LineStyle.PLAIN,
            ),
        )
    }

    private fun penStroke(
        points: List<StrokePoint>,
        color: Int = BLACK,
        lineStyle: LineStyle = LineStyle.PLAIN,
    ): Stroke = Stroke(
        tool = Tool.PEN,
        color = color,
        capStyle = "round",
        points = points,
        uniformWidth = true,
        lineStyle = lineStyle,
    )

    private fun regularVertices(cx: Double, cy: Double, r: Double, sides: Int): List<Pair<Double, Double>> =
        List(sides) { i ->
            val a = -PI / 2.0 + 2.0 * PI * i / sides
            (cx + r * cos(a)) to (cy + r * sin(a))
        }

    private fun lineSamples(
        start: Pair<Double, Double>,
        end: Pair<Double, Double>,
        gapShift: Double = 0.0,
        bow: Double = 0.0,
        steps: Int = 14,
    ): List<StrokePoint> {
        val dx = end.first - start.first
        val dy = end.second - start.second
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1.0)
        val nx = -dy / len
        val ny = dx / len
        return (0..steps).map { i ->
            val t = i.toDouble() / steps
            val offset = if (i == 0 || i == steps) gapShift else bow * sin(PI * t)
            StrokePoint(start.first + dx * t + nx * offset, start.second + dy * t + ny * offset, WIDTH)
        }
    }

    private fun polylineSamples(vertices: List<Pair<Double, Double>>): List<StrokePoint> {
        val out = ArrayList<StrokePoint>()
        for (i in 0 until vertices.lastIndex) {
            val seg = lineSamples(vertices[i], vertices[i + 1], steps = 10)
            if (i > 0) out.addAll(seg.drop(1)) else out.addAll(seg)
        }
        return out
    }

    private fun arcSamples(
        cx: Double,
        cy: Double,
        r: Double,
        startRad: Double,
        endRad: Double,
        steps: Int = 24,
    ): List<StrokePoint> = (0..steps).map { i ->
        val a = startRad + (endRad - startRad) * i / steps
        StrokePoint(cx + r * cos(a), cy + r * sin(a), WIDTH)
    }
}
