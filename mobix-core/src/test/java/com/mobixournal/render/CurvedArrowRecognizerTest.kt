package com.mobixournal.render

import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurvedArrowRecognizerTest {

    private val width = 1.5

    private fun arcPoints(
        cx: Double,
        cy: Double,
        r: Double,
        startDeg: Double,
        endDeg: Double,
        steps: Int = 24,
    ): List<StrokePoint> {
        val s = Math.toRadians(startDeg)
        val e = Math.toRadians(endDeg)
        return (0..steps).map { i ->
            val a = s + (e - s) * i / steps
            StrokePoint(cx + r * cos(a), cy + r * sin(a), width)
        }
    }

    private fun chevronAt(
        tip: StrokePoint,
        forwardAngle: Double,
        barbLen: Double = 22.0,
        barbAngleDeg: Double = 28.0,
        stepsPerLeg: Int = 4,
    ): List<StrokePoint> {
        val bRad = Math.toRadians(barbAngleDeg)
        val a1 = forwardAngle + PI - bRad
        val a2 = forwardAngle + PI + bRad
        val b1 = StrokePoint(tip.x + barbLen * cos(a1), tip.y + barbLen * sin(a1), width)
        val b2 = StrokePoint(tip.x + barbLen * cos(a2), tip.y + barbLen * sin(a2), width)
        return segment(tip, b1, stepsPerLeg).drop(1) +
            segment(b1, tip, stepsPerLeg).drop(1) +
            segment(tip, b2, stepsPerLeg).drop(1)
    }

    private fun segment(a: StrokePoint, b: StrokePoint, steps: Int = 8): List<StrokePoint> =
        (0..steps).map { i ->
            val t = i.toDouble() / steps
            StrokePoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, width)
        }

    @Test
    fun `recognises curved single arrow and aligns barbs to end tangent`() {
        val body = arcPoints(cx = 200.0, cy = 200.0, r = 90.0, startDeg = 180.0, endDeg = 40.0, steps = 32)
        val tip = body.last()
        // CW sweep (180° -> 40°): tangent at 40° points along (sin(40°), -cos(40°)).
        val endRad = Math.toRadians(40.0)
        val tangentAngle = atan2(-cos(endRad), sin(endRad))
        val stroke = body + chevronAt(tip, tangentAngle, barbLen = 24.0)

        val fig = ShapeRecognizer.classify(stroke, width)
        assertNotNull("curved arrow should be recognised", fig)
        assertEquals(FigureKind.CURVED_ARROW, fig!!.kind)

        val pts = fig.points
        val outTip = pts[pts.size - 2]
        val barbA = pts[pts.size - 3]
        val barbB = pts[pts.size - 1]
        val barbAngleA = atan2(barbA.y - outTip.y, barbA.x - outTip.x)
        val barbAngleB = atan2(barbB.y - outTip.y, barbB.x - outTip.x)
        val expectedBack = tangentAngle + PI
        assertTrue(abs(angleDeltaDeg(barbAngleA, expectedBack) - 28.0) < 12.0 ||
            abs(angleDeltaDeg(barbAngleA, expectedBack) + 28.0) < 12.0)
        assertTrue(abs(angleDeltaDeg(barbAngleB, expectedBack) - 28.0) < 12.0 ||
            abs(angleDeltaDeg(barbAngleB, expectedBack) + 28.0) < 12.0)
    }

    @Test
    fun `recognises straight bidirectional arrow with canonical 8 points`() {
        val start = StrokePoint(100.0, 200.0, width)
        val end = StrokePoint(280.0, 200.0, width)
        val headStart = chevronAt(start, PI, barbLen = 24.0)
        val headEnd = chevronAt(end, 0.0, barbLen = 24.0)
        // Draw: start barb1 -> start -> start barb2 -> start -> shaft -> end -> end barb1 -> end -> end barb2
        val stroke = headStart.asReversed() + segment(start, end, 14).drop(1) + headEnd

        val fig = ShapeRecognizer.classify(stroke, width)
        assertNotNull("straight double arrow should be recognised", fig)
        assertEquals(FigureKind.DOUBLE_ARROW, fig!!.kind)
        assertEquals(8, fig.points.size)
        assertEquals(1 to 4, FigurePins.endIndices(ShapeKind.DOUBLE_ARROW, fig.points))
        assertEquals(start.x, fig.points[1].x, 5.0)
        assertEquals(end.x, fig.points[4].x, 5.0)
    }

    @Test
    fun `recognises curved bidirectional arrow`() {
        val body = arcPoints(cx = 220.0, cy = 220.0, r = 95.0, startDeg = 200.0, endDeg = 20.0, steps = 32)
        val startTip = body.first()
        val endTip = body.last()
        val sRad = Math.toRadians(200.0)
        val eRad = Math.toRadians(20.0)
        // CW sweep: forward tangent is (sin(a), -cos(a)), start head points backward (-sin, cos).
        val startHeadAngle = atan2(cos(sRad), -sin(sRad))
        val endHeadAngle = atan2(-cos(eRad), sin(eRad))
        val stroke = chevronAt(startTip, startHeadAngle, barbLen = 26.0).asReversed() +
            body +
            chevronAt(endTip, endHeadAngle, barbLen = 26.0)

        val fig = ShapeRecognizer.classify(stroke, width)
        assertNotNull("curved double arrow should be recognised", fig)
        assertEquals(FigureKind.DOUBLE_ARROW, fig!!.kind)
        assertTrue("curved double arrow retains arc samples", fig.points.size > 12)
    }

    @Test
    fun `composes two-stroke curved arrow and straight arrow upgrade`() {
        val body = arcPoints(cx = 200.0, cy = 200.0, r = 80.0, startDeg = 180.0, endDeg = 60.0, steps = 28)
        val endRad = Math.toRadians(60.0)
        val tangentAngle = atan2(-cos(endRad), sin(endRad))
        val head = chevronAt(body.last(), tangentAngle, barbLen = 22.0)
        val prevArc = Stroke(tool = Tool.PEN, color = 0xFF000000.toInt(), capStyle = "round", points = body, uniformWidth = true)

        val curved = MultiStrokeRecognizer.tryArrow(prevArc, head, width)
        assertNotNull("two-stroke curved arrow should compose", curved)
        assertEquals(FigureKind.CURVED_ARROW, curved!!.kind)

        // Upgrading a straight 5-point arrow into a DOUBLE_ARROW.
        val tail = StrokePoint(100.0, 120.0, width)
        val tip = StrokePoint(260.0, 120.0, width)
        val bA = StrokePoint(238.0, 108.0, width)
        val bB = StrokePoint(238.0, 132.0, width)
        val prevArrow = Stroke(
            tool = Tool.PEN, color = 0xFF000000.toInt(), capStyle = "round",
            points = listOf(tail, tip, bA, tip, bB), uniformWidth = true,
        )
        val tailHead = chevronAt(tail, PI, barbLen = 22.0)
        val upgraded = MultiStrokeRecognizer.tryArrow(prevArrow, tailHead, width)
        assertNotNull("adding barbs to tail should upgrade to DOUBLE_ARROW", upgraded)
        assertEquals(FigureKind.DOUBLE_ARROW, upgraded!!.kind)
        assertEquals(8, upgraded.points.size)
    }

    @Test
    fun `composes two semicircles into one closed circle`() {
        val upper = arcPoints(cx = 200.0, cy = 200.0, r = 70.0, startDeg = 0.0, endDeg = 180.0, steps = 24)
        val lower = arcPoints(cx = 200.0, cy = 200.0, r = 70.0, startDeg = 180.0, endDeg = 360.0, steps = 24)
        val prev = Stroke(tool = Tool.PEN, color = 0xFF000000.toInt(), capStyle = "round", points = upper, uniformWidth = true)

        val circle = MultiStrokeRecognizer.tryTwoSemicircleCircle(prev, lower, width)
        assertNotNull("two semicircles should compose into CIRCLE", circle)
        assertEquals(FigureKind.CIRCLE, circle!!.kind)
        assertTrue(hypot(circle.points.first().x - circle.points.last().x, circle.points.first().y - circle.points.last().y) < 1e-3)
        // Average radius close to 70 pt.
        val avgR = circle.points.dropLast(1).map { hypot(it.x - 200.0, it.y - 200.0) }.average()
        assertEquals(70.0, avgR, 3.0)
    }

    @Test
    fun `rejects handwritten C and plain arc from curved arrow`() {
        // Small letter-sized C (chord < 60 pt).
        val smallC = arcPoints(cx = 50.0, cy = 50.0, r = 18.0, startDeg = 45.0, endDeg = 315.0, steps = 20)
        assertNull("small handwritten C stays ink", ShapeRecognizer.classify(smallC, width))

        // Large plain arc stays ARC, not CURVED_ARROW.
        val plainArc = arcPoints(cx = 200.0, cy = 200.0, r = 90.0, startDeg = 0.0, endDeg = 160.0, steps = 28)
        assertEquals(FigureKind.ARC, ShapeRecognizer.classify(plainArc, width)?.kind)

        // Two overlapping semicircles on the same half must not compose into a circle.
        val half1 = arcPoints(cx = 200.0, cy = 200.0, r = 70.0, startDeg = 0.0, endDeg = 175.0, steps = 24)
        val half2 = arcPoints(cx = 200.0, cy = 200.0, r = 70.0, startDeg = 5.0, endDeg = 180.0, steps = 24)
        val prev = Stroke(tool = Tool.PEN, color = 0xFF000000.toInt(), capStyle = "round", points = half1, uniformWidth = true)
        assertNull("overlapping semicircles must not become a circle", MultiStrokeRecognizer.tryTwoSemicircleCircle(prev, half2, width))
    }

    @Test
    fun `rejects flat horizontal bars on vertical stem so T and I never become arrows`() {
        val stem = Stroke(
            tool = Tool.PEN, color = 0xFF000000.toInt(), capStyle = "round",
            points = segment(StrokePoint(150.0, 100.0, width), StrokePoint(150.0, 220.0, width), 12),
            uniformWidth = true,
        )
        val topBar = segment(StrokePoint(125.0, 100.0, width), StrokePoint(175.0, 100.0, width), 8)
        assertNull("T crossbar must not become an arrow", MultiStrokeRecognizer.tryArrow(stem, topBar, width))

        val bottomBar = segment(StrokePoint(125.0, 220.0, width), StrokePoint(175.0, 220.0, width), 8)
        assertNull("I bottom bar must not become an arrow", MultiStrokeRecognizer.tryArrow(stem, bottomBar, width))
    }

    private fun angleDeltaDeg(aRad: Double, bRad: Double): Double {
        var d = Math.toDegrees(aRad - bRad) % 360.0
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }
}
