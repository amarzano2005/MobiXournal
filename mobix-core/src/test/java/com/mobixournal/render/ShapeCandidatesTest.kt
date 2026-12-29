package com.mobixournal.render

import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeCandidatesTest {

    private val width = 1.5

    private fun polyline(corners: List<Pair<Double, Double>>, stepsPerEdge: Int = 12): List<StrokePoint> {
        val out = ArrayList<StrokePoint>()
        for (i in 0 until corners.lastIndex) {
            val (x0, y0) = corners[i]
            val (x1, y1) = corners[i + 1]
            val startStep = if (i == 0) 0 else 1
            for (s in startStep..stepsPerEdge) {
                val t = s.toDouble() / stepsPerEdge
                out += StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, width)
            }
        }
        return out
    }

    private fun arcPoints(cx: Double, cy: Double, r: Double, startDeg: Double, endDeg: Double, steps: Int = 24): List<StrokePoint> {
        val s = Math.toRadians(startDeg)
        val e = Math.toRadians(endDeg)
        return (0..steps).map { i ->
            val a = s + (e - s) * i / steps
            StrokePoint(cx + r * cos(a), cy + r * sin(a), width)
        }
    }

    @Test
    fun `classifyAll ranks Square then Rectangle then Keep ink and matches classify`() {
        val square = polyline(listOf(100.0 to 100.0, 220.0 to 100.0, 220.0 to 218.0, 100.0 to 218.0, 100.0 to 100.0))
        val top = ShapeRecognizer.classify(square, width)
        val all = ShapeRecognizer.classifyAll(square, width)

        assertNotNull(top)
        assertTrue(all.size >= 3)
        assertEquals(top!!.kind, all.first().figure?.kind)
        assertEquals("Square", all[0].label)
        assertTrue("Rectangle must appear as alternative", all.any { it.label == "Rectangle" })
        assertTrue("Keep ink must be last option", all.last().isKeepInk)
        assertEquals("Keep ink", all.last().label)
        assertTrue("Candidates capped at 5", all.size <= 5)
    }

    @Test
    fun `classifyAll offers Circle and Ellipse alternatives with Keep ink`() {
        val circle = arcPoints(200.0, 200.0, 80.0, 0.0, 360.0, 48)
        val all = ShapeRecognizer.classifyAll(circle, width)
        assertTrue(all.isNotEmpty())
        assertEquals(FigureKind.CIRCLE, all.first().figure?.kind)
        assertEquals("Circle", all.first().label)
        assertTrue(all.last().isKeepInk)
    }

    @Test
    fun `ShapeDwell multi-stroke overload previews two-stroke arrow and closing polygon`() {
        val color = 0xFF000000.toInt()
        val shaft = Stroke(
            tool = Tool.PEN, color = color, capStyle = "round",
            points = polyline(listOf(100.0 to 200.0, 260.0 to 200.0)), uniformWidth = true,
        )
        val chevron = polyline(listOf(230.0 to 175.0, 260.0 to 200.0, 230.0 to 225.0), stepsPerEdge = 6)

        val arrowMatch = ShapeDwell.figureFor(listOf(shaft), chevron, width, color, LineStyle.PLAIN)
        assertNotNull("multi-stroke arrow should preview on dwell", arrowMatch)
        assertEquals(FigureKind.ARROW, arrowMatch!!.figure.kind)
        assertEquals(1, arrowMatch.consumedPreviousCount)
        assertTrue(arrowMatch.candidates.last().isKeepInk)

        // Closing polygon (3rd edge of a triangle).
        val e1 = Stroke(tool = Tool.PEN, color = color, capStyle = "round", points = polyline(listOf(100.0 to 220.0, 220.0 to 220.0)), uniformWidth = true)
        val e2 = Stroke(tool = Tool.PEN, color = color, capStyle = "round", points = polyline(listOf(220.0 to 220.0, 160.0 to 100.0)), uniformWidth = true)
        val e3 = polyline(listOf(160.0 to 100.0, 100.0 to 220.0))

        val triMatch = ShapeDwell.figureFor(listOf(e1, e2), e3, width, color, LineStyle.PLAIN)
        assertNotNull("closing polygon should preview on dwell", triMatch)
        assertEquals(FigureKind.TRIANGLE, triMatch!!.figure.kind)
        assertEquals(2, triMatch.consumedPreviousCount)
    }

    @Test
    fun `ShapeDwell multi-stroke overload previews two-semicircle circle`() {
        val color = 0xFF000000.toInt()
        val upper = Stroke(
            tool = Tool.PEN, color = color, capStyle = "round",
            points = arcPoints(200.0, 200.0, 70.0, 0.0, 180.0, 24), uniformWidth = true,
        )
        val lower = arcPoints(200.0, 200.0, 70.0, 180.0, 360.0, 24)
        val match = ShapeDwell.figureFor(listOf(upper), lower, width, color, LineStyle.PLAIN)
        assertNotNull("two semicircles should preview as CIRCLE on dwell", match)
        assertEquals(FigureKind.CIRCLE, match!!.figure.kind)
        assertEquals(1, match.consumedPreviousCount)
    }

    @Test
    fun `ActiveShapeCandidates cycles circularly in both directions`() {
        val line = ShapeCandidate(RecognisedFigure(FigureKind.LINE, emptyList()), "Line", 0.0, com.mobixournal.design.ToolGlyph.LINE)
        val arc = ShapeCandidate(RecognisedFigure(FigureKind.ARC, emptyList()), "Arc", 0.1, com.mobixournal.design.ToolGlyph.SPLINE)
        val keep = ShapeCandidates.keepInkCandidate()
        val active = ActiveShapeCandidates(listOf(line, arc, keep), selectedIndex = 0)

        assertEquals("Arc", active.step(1).selected?.label)
        assertEquals("Keep ink", active.step(-1).selected?.label)
        assertEquals("Line", active.step(3).selected?.label)
    }

    @Test
    fun `shouldShowPill hides unambiguous plain line and shows ambiguous shapes`() {
        val straight = polyline(listOf(100.0 to 100.0, 260.0 to 100.0), stepsPerEdge = 12)
        val lineCands = ShapeRecognizer.classifyAll(straight, width)
        assertTrue(lineCands.isNotEmpty())
        assertTrue("plain line must not show candidate pill", !ShapeCandidates.shouldShowPill(lineCands, isHolding = false))
        assertTrue("plain line in hold without multi-stroke must not show pill", !ShapeCandidates.shouldShowPill(lineCands, isHolding = true))

        val square = polyline(listOf(100.0 to 100.0, 220.0 to 100.0, 220.0 to 218.0, 100.0 to 218.0, 100.0 to 100.0))
        val squareCands = ShapeRecognizer.classifyAll(square, width)
        assertTrue("ambiguous square/rectangle must show pill", ShapeCandidates.shouldShowPill(squareCands, isHolding = false))

        val oval = (0..48).map { i ->
            val a = 2.0 * Math.PI * i / 48.0
            StrokePoint(200.0 + 92.0 * kotlin.math.cos(a), 200.0 + 76.0 * kotlin.math.sin(a), width)
        }
        val ovalCands = ShapeRecognizer.classifyAll(oval, width)
        assertTrue("ambiguous circle/ellipse must show pill", ShapeCandidates.shouldShowPill(ovalCands, isHolding = false))

        val perfectCircle = arcPoints(200.0, 200.0, 80.0, 0.0, 360.0, 48)
        val perfectCands = ShapeRecognizer.classifyAll(perfectCircle, width)
        assertTrue("unambiguous perfect circle should not fabricate a rectangle pill", !ShapeCandidates.shouldShowPill(perfectCands, isHolding = false))
    }
}
