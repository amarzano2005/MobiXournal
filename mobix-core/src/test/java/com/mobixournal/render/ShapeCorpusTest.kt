package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Deterministic seeded human-tremor corpus verifying:
 * - Zero false positives under `Automatic` (`HandwritingGuard` + `AUTO_MIN_LINE_SIZE_PT`) across
 *   handwritten characters (`I`, `L`, `T`, `C`, `O`, `D`, `V`, `S`, `0`, `1`, `8`), check marks,
 *   and short underlines.
 * - Reliable recognition across noisy hand-drawn geometric primitives.
 */
class ShapeCorpusTest {

    private val width = 1.5
    private val rng = Random(20261229L)

    private fun jitter(pts: List<StrokePoint>, sigmaPt: Double): List<StrokePoint> =
        pts.map { p ->
            StrokePoint(p.x + rng.nextGaussian() * sigmaPt, p.y + rng.nextGaussian() * sigmaPt, width)
        }

    private fun polyline(vertices: List<Pair<Double, Double>>, stepsPerEdge: Int = 10, overshootPt: Double = 0.0): List<StrokePoint> {
        val out = ArrayList<StrokePoint>()
        for (i in 0 until vertices.lastIndex) {
            val (x0, y0) = vertices[i]
            val (x1, y1) = vertices[i + 1]
            val dx = x1 - x0
            val dy = y1 - y0
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-6)
            val ox = if (i < vertices.lastIndex - 1) overshootPt * dx / len else 0.0
            val oy = if (i < vertices.lastIndex - 1) overshootPt * dy / len else 0.0
            for (s in 0 until stepsPerEdge) {
                val t = s.toDouble() / stepsPerEdge
                out += StrokePoint(x0 + (dx + ox) * t, y0 + (dy + oy) * t, width)
            }
        }
        val (lx, ly) = vertices.last()
        out += StrokePoint(lx, ly, width)
        return out
    }

    private fun arc(cx: Double, cy: Double, rx: Double, ry: Double, startDeg: Double, sweepDeg: Double, steps: Int = 40): List<StrokePoint> =
        (0..steps).map { i ->
            val a = Math.toRadians(startDeg + sweepDeg * i / steps)
            StrokePoint(cx + rx * cos(a), cy + ry * sin(a), width)
        }

    private fun strokeOf(pts: List<StrokePoint>): Stroke = Stroke(
        tool = Tool.PEN, color = 0xFF000000.toInt(), capStyle = "round", points = pts, uniformWidth = true,
    )

    private fun classifyAuto(points: List<StrokePoint>, neighbours: List<Element>): RecognisedFigure? {
        if (HandwritingGuard.isLikelyHandwritingStroke(points, neighbours, zoom = 1.0f)) return null
        return ShapeRecognizer.classify(points, width, minLinePt = ShapeRecognizer.AUTO_MIN_LINE_SIZE_PT)
    }

    @Test
    fun `handwritten letters and digits on a text line produce zero false positives in Automatic`() {
        val anchorChar = strokeOf(polyline(listOf(60.0 to 100.0, 60.0 to 122.0), stepsPerEdge = 6))
        val neighbours = listOf<Element>(anchorChar)

        val glyphs = linkedMapOf(
            "I-stem" to polyline(listOf(84.0 to 100.0, 84.0 to 122.0), 6),
            "I-bar" to polyline(listOf(78.0 to 100.0, 90.0 to 100.0), 6),
            "L" to polyline(listOf(84.0 to 100.0, 84.0 to 122.0, 98.0 to 122.0), 6),
            "T-bar" to polyline(listOf(78.0 to 100.0, 96.0 to 100.0), 6),
            "C" to arc(92.0, 111.0, 9.0, 11.0, 45.0, 270.0, 20),
            "O" to arc(92.0, 111.0, 9.0, 11.0, 0.0, 360.0, 24),
            "D" to (polyline(listOf(84.0 to 100.0, 84.0 to 122.0), 6) + arc(84.0, 111.0, 12.0, 11.0, 90.0, -180.0, 16)),
            "V" to polyline(listOf(82.0 to 100.0, 90.0 to 122.0, 98.0 to 100.0), 6),
            "S" to (arc(90.0, 106.0, 7.0, 5.5, 30.0, 210.0, 14) + arc(90.0, 117.0, 7.0, 5.5, -150.0, 210.0, 14)),
            "0" to arc(92.0, 111.0, 7.0, 11.0, 0.0, 360.0, 24),
            "1" to polyline(listOf(86.0 to 104.0, 90.0 to 100.0, 90.0 to 122.0), 6),
            "8" to (arc(90.0, 105.5, 6.5, 5.5, 0.0, 360.0, 18) + arc(90.0, 116.5, 7.5, 5.5, 0.0, 360.0, 18)),
        )
        for ((name, raw) in glyphs) {
            val noisy = jitter(raw, 0.35)
            assertNull("handwritten '$name' must remain raw ink", classifyAuto(noisy, neighbours))
        }
    }

    @Test
    fun `diagonal check mark and short underline stay raw ink in Automatic`() {
        val check = jitter(polyline(listOf(100.0 to 160.0, 132.0 to 200.0, 195.0 to 118.0), 10), 0.4)
        assertNull("check mark must stay ink", classifyAuto(check, emptyList()))

        val shortUnderline = jitter(polyline(listOf(100.0 to 200.0, 132.0 to 200.0), 8), 0.3)
        assertNull("32 pt underline must stay ink in Automatic", classifyAuto(shortUnderline, emptyList()))
    }

    @Test
    fun `noisy hand-drawn geometric primitives are reliably recognised`() {
        val line = jitter(polyline(listOf(80.0 to 100.0, 280.0 to 102.0), 16), 0.5)
        assertEquals(FigureKind.LINE, classifyAuto(line, emptyList())?.kind)

        val rect = jitter(
            polyline(listOf(80.0 to 80.0, 240.0 to 80.0, 240.0 to 180.0, 80.0 to 180.0, 80.0 to 80.0), 12, overshootPt = 1.5),
            0.5,
        )
        assertEquals(FigureKind.RECTANGLE, classifyAuto(rect, emptyList())?.kind)

        val square = jitter(
            polyline(listOf(80.0 to 80.0, 200.0 to 80.0, 200.0 to 200.0, 80.0 to 200.0, 80.0 to 80.0), 12),
            0.4,
        )
        assertEquals(FigureKind.RECTANGLE, classifyAuto(square, emptyList())?.kind)

        val triangle = jitter(
            polyline(listOf(180.0 to 80.0, 270.0 to 220.0, 90.0 to 220.0, 180.0 to 80.0), 14),
            0.5,
        )
        assertEquals(FigureKind.TRIANGLE, classifyAuto(triangle, emptyList())?.kind)

        val circle = jitter(arc(200.0, 200.0, 75.0, 75.0, 0.0, 360.0, 48), 0.5)
        assertEquals(FigureKind.CIRCLE, classifyAuto(circle, emptyList())?.kind)

        val ellipse = jitter(arc(200.0, 200.0, 100.0, 52.0, 0.0, 360.0, 48), 0.5)
        assertEquals(FigureKind.ELLIPSE, classifyAuto(ellipse, emptyList())?.kind)

        val openArc = jitter(arc(200.0, 200.0, 80.0, 80.0, -30.0, 160.0, 36), 0.4)
        assertEquals(FigureKind.ARC, classifyAuto(openArc, emptyList())?.kind)

        val elbow = jitter(polyline(listOf(80.0 to 80.0, 200.0 to 80.0, 200.0 to 200.0), 12), 0.3)
        assertEquals(FigureKind.POLYLINE, classifyAuto(elbow, emptyList())?.kind)

        val arrowHead = polyline(
            listOf(100.0 to 150.0, 240.0 to 150.0, 218.0 to 136.0, 240.0 to 150.0, 218.0 to 164.0),
            stepsPerEdge = 8,
        )
        assertEquals(FigureKind.ARROW, classifyAuto(arrowHead, emptyList())?.kind)

        val doubleArrow = polyline(
            listOf(
                122.0 to 136.0, 100.0 to 150.0, 122.0 to 164.0, 100.0 to 150.0,
                260.0 to 150.0, 238.0 to 136.0, 260.0 to 150.0, 238.0 to 164.0,
            ),
            stepsPerEdge = 6,
        )
        assertEquals(FigureKind.DOUBLE_ARROW, classifyAuto(doubleArrow, emptyList())?.kind)

        // Curved single arrow (quarter-to-half arc + tangent barb chevron).
        val r = 90.0
        val body = (0..28).map { i ->
            val a = PI * i / 28.0
            StrokePoint(200.0 + r * cos(a), 200.0 + r * sin(a), width)
        }
        val tip = body.last()
        val head = polyline(
            listOf(tip.x to tip.y, tip.x + 14.0 to tip.y + 22.0, tip.x to tip.y, tip.x - 14.0 to tip.y + 22.0),
            stepsPerEdge = 4,
        )
        val curvedArrow = ShapeRecognizer.classify(body + head.drop(1), width)
        assertNotNull("curved arrow should be recognised", curvedArrow)
        assertTrue("expected CURVED_ARROW or ARC, got ${curvedArrow?.kind}", curvedArrow!!.kind == FigureKind.CURVED_ARROW)
    }

    @Test
    fun `standalone digits and letters stay raw ink at normal and high zoom`() {
        val standaloneGlyphs = linkedMapOf(
            "0" to arc(92.0, 111.0, 9.0, 14.0, 0.0, 360.0, 28),
            "1" to polyline(listOf(84.0 to 105.0, 90.0 to 98.0, 90.0 to 128.0), 6),
            "2" to (arc(90.0, 105.0, 8.0, 7.0, 180.0, 210.0, 14) + polyline(listOf(96.0 to 109.0, 82.0 to 128.0, 98.0 to 128.0), 6)),
            "3" to (arc(90.0, 105.0, 7.0, 6.0, -140.0, 230.0, 12) + arc(90.0, 118.0, 8.0, 7.0, -90.0, 250.0, 12)),
            "4" to polyline(listOf(94.0 to 100.0, 82.0 to 118.0, 98.0 to 118.0), 6),
            "5" to (polyline(listOf(98.0 to 100.0, 84.0 to 100.0, 84.0 to 112.0), 6) + arc(90.0, 120.0, 8.0, 8.0, -120.0, 260.0, 12)),
            "6" to (arc(94.0, 112.0, 12.0, 16.0, -70.0, -180.0, 14) + arc(90.0, 120.0, 8.0, 8.0, 180.0, 360.0, 20)),
            "7" to polyline(listOf(82.0 to 100.0, 98.0 to 100.0, 86.0 to 128.0), 6),
            "8" to (arc(90.0, 105.5, 6.5, 5.5, 0.0, 360.0, 18) + arc(90.0, 118.5, 7.5, 6.5, 0.0, 360.0, 18)),
            "9" to (arc(90.0, 106.0, 8.0, 8.0, 0.0, 360.0, 20) + polyline(listOf(98.0 to 106.0, 94.0 to 130.0), 6)),
            "O" to arc(92.0, 111.0, 12.0, 14.0, 0.0, 360.0, 24),
            "I" to polyline(listOf(90.0 to 96.0, 90.0 to 136.0), 8),
            "l" to polyline(listOf(90.0 to 96.0, 90.0 to 138.0), 8),
            "L" to polyline(listOf(84.0 to 100.0, 84.0 to 130.0, 104.0 to 130.0), 6),
            "C" to arc(92.0, 114.0, 11.0, 14.0, 45.0, 270.0, 20),
            "D" to (polyline(listOf(84.0 to 100.0, 84.0 to 130.0), 6) + arc(84.0, 115.0, 14.0, 15.0, 90.0, -180.0, 16)),
            "V" to polyline(listOf(82.0 to 100.0, 92.0 to 130.0, 102.0 to 100.0), 6),
            "A" to polyline(listOf(82.0 to 130.0, 92.0 to 100.0, 102.0 to 130.0), 6),
            "T" to polyline(listOf(78.0 to 100.0, 106.0 to 100.0), 6),
            "S" to (arc(90.0, 106.0, 7.0, 5.5, 30.0, 210.0, 14) + arc(90.0, 118.0, 7.0, 5.5, -150.0, 210.0, 14)),
            "-" to polyline(listOf(80.0 to 112.0, 120.0 to 112.0), 6),
            "/" to polyline(listOf(82.0 to 136.0, 98.0 to 96.0), 6),
        )
        for (zoom in listOf(1.0f, 2.5f)) {
            for ((name, raw) in standaloneGlyphs) {
                val noisy = jitter(raw, 0.25)
                assertTrue(
                    "standalone '$name' at zoom=$zoom must be protected by HandwritingGuard",
                    HandwritingGuard.isLikelyHandwritingStroke(noisy, emptyList(), zoom = zoom),
                )
            }
        }
    }

    @Test
    fun `vertical column of numbers and multi-stroke glyphs are protected while large diagrams are not`() {
        val digit1 = strokeOf(polyline(listOf(100.0 to 60.0, 100.0 to 84.0), 6))
        val digit2 = strokeOf(polyline(listOf(92.0 to 110.0, 110.0 to 110.0, 92.0 to 134.0, 110.0 to 134.0), 6))
        val digit0 = arc(101.0, 174.0, 9.0, 12.0, 0.0, 360.0, 20)
        val fractionBar = strokeOf(polyline(listOf(88.0 to 200.0, 114.0 to 200.0), 6))
        val denom = strokeOf(arc(101.0, 224.0, 8.0, 10.0, 0.0, 360.0, 18))
        val column = listOf<Element>(digit1, digit2, strokeOf(digit0), fractionBar, denom)

        assertTrue(HandwritingGuard.isInHandwritingCluster(digit0, listOf(digit1, digit2), zoom = 2.5f))
        assertEquals(column.indices.toSet(), HandwritingGuard.handwritingIndices(column, zoom = 2.5f))

        // Multi-stroke glyphs stay protected by standalone combined bounds at 1.0× and 2.5×.
        val twoStrokeZeroA = arc(100.0, 100.0, 10.0, 14.0, -90.0, 180.0, 16)
        val twoStrokeZeroB = arc(100.0, 100.0, 10.0, 14.0, 90.0, 180.0, 16)
        val letterA1 = polyline(listOf(90.0 to 130.0, 100.0 to 100.0, 110.0 to 130.0), 6)
        val letterA2 = polyline(listOf(94.0 to 118.0, 106.0 to 118.0), 4)
        val digit1Stem = polyline(listOf(100.0 to 98.0, 100.0 to 132.0), 6)
        for (zoom in listOf(1.0f, 2.5f)) {
            assertTrue(HandwritingGuard.isStandaloneGlyphBounds(listOf(twoStrokeZeroA, twoStrokeZeroB), zoom))
            assertTrue(HandwritingGuard.isStandaloneGlyphBounds(listOf(letterA1, letterA2), zoom))
            assertTrue(HandwritingGuard.isStandaloneGlyphBounds(digit1Stem, zoom))
        }

        // Large standalone diagrams remain eligible.
        val largeShaft = polyline(listOf(100.0 to 200.0, 260.0 to 200.0), 10)
        val largeTri = listOf(
            polyline(listOf(100.0 to 240.0, 260.0 to 240.0), 8),
            polyline(listOf(260.0 to 240.0, 180.0 to 120.0), 8),
            polyline(listOf(180.0 to 120.0, 100.0 to 240.0), 8),
        )
        assertTrue(!HandwritingGuard.isStandaloneGlyphBounds(largeShaft, zoom = 2.5f))
        assertTrue(!HandwritingGuard.isStandaloneGlyphBounds(largeTri, zoom = 2.5f))
    }

    @Test
    fun `short underline directly beneath a handwritten word passes HandwritingGuard while fraction bar stays protected`() {
        val word = listOf<Element>(
            strokeOf(polyline(listOf(100.0 to 100.0, 112.0 to 120.0), 4)),
            strokeOf(polyline(listOf(116.0 to 102.0, 128.0 to 120.0), 4)),
            strokeOf(polyline(listOf(132.0 to 102.0, 140.0 to 120.0), 4)),
        )
        val underline = polyline(listOf(98.0 to 128.0, 142.0 to 128.0), 8)
        assertTrue(
            "horizontal underline under a word must pass HandwritingGuard",
            !HandwritingGuard.isLikelyHandwritingStroke(underline, word, zoom = 1.0f),
        )
        // Adding a denominator below turns it into a fraction bar, which must remain protected.
        val fractionContext = word + strokeOf(polyline(listOf(114.0 to 138.0, 126.0 to 156.0), 4))
        assertTrue(
            "fraction bar with denominator below must stay protected",
            HandwritingGuard.isLikelyHandwritingStroke(underline, fractionContext, zoom = 1.0f),
        )
    }
}
