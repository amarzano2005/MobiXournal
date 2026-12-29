package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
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

class OpenPolylineRecognizerTest {

    private val width = 1.5

    private fun segment(a: StrokePoint, b: StrokePoint, steps: Int = 10): List<StrokePoint> =
        (0..steps).map { i ->
            val t = i.toDouble() / steps
            StrokePoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, width)
        }

    private fun lStroke(
        p0: StrokePoint,
        corner: StrokePoint,
        p1: StrokePoint,
    ): List<StrokePoint> = segment(p0, corner, 10) + segment(corner, p1, 10).drop(1)

    @Test
    fun `recognises orthogonal L-elbow and snaps near-axis legs`() {
        // Slight 3° lean off vertical/horizontal should snap clean to exact 90°.
        val stroke = lStroke(
            StrokePoint(100.0, 100.0, width),
            StrokePoint(104.0, 200.0, width),
            StrokePoint(210.0, 198.0, width),
        )
        val fig = ShapeRecognizer.classify(stroke, width)
        assertNotNull("L-elbow should be recognised", fig)
        assertEquals(FigureKind.POLYLINE, fig!!.kind)
        assertEquals(3, fig.points.size)
        val (p0, c, p1) = fig.points
        assertEquals(p0.x, c.x, 1.0)
        assertEquals(c.y, p1.y, 1.0)
    }

    @Test
    fun `accepts elbow within 12 degrees of 90 and enforces exact right angle`() {
        // Second leg turned 80° (10° off 90°) -> accepted and rebuilt to 90°.
        val rad = Math.toRadians(80.0)
        val start = StrokePoint(100.0, 100.0, width)
        val corner = StrokePoint(190.0, 100.0, width)
        val end = StrokePoint(corner.x + 80.0 * cos(rad), corner.y + 80.0 * sin(rad), width)
        val fig = ShapeRecognizer.classify(lStroke(start, corner, end), width)
        assertNotNull("80-degree corner is within 12 deg tolerance", fig)
        assertEquals(FigureKind.POLYLINE, fig!!.kind)
        val a = atan2(fig.points[0].y - fig.points[1].y, fig.points[0].x - fig.points[1].x)
        val b = atan2(fig.points[2].y - fig.points[1].y, fig.points[2].x - fig.points[1].x)
        val deg = Math.toDegrees(abs(a - b))
        val interior = if (deg > 180.0) 360.0 - deg else deg
        assertEquals(90.0, interior, 0.5)
    }

    @Test
    fun `rejects small handwritten L with leg under 40 pt`() {
        val smallL = lStroke(
            StrokePoint(50.0, 50.0, width),
            StrokePoint(50.0, 82.0, width),
            StrokePoint(75.0, 82.0, width),
        )
        assertNull("handwritten L (< 40 pt legs) must stay ink", ShapeRecognizer.classify(smallL, width))

        // One long leg + one short leg (30 pt < 40 pt).
        val shortFoot = lStroke(
            StrokePoint(50.0, 50.0, width),
            StrokePoint(50.0, 160.0, width),
            StrokePoint(80.0, 160.0, width),
        )
        assertNull("elbow with one leg < 40 pt must stay ink", ShapeRecognizer.classify(shortFoot, width))
    }

    @Test
    fun `rejects bends farther than 12 degrees from 90`() {
        val acute = lStroke(
            StrokePoint(100.0, 100.0, width),
            StrokePoint(200.0, 100.0, width),
            StrokePoint(160.0, 190.0, width),
        )
        assertNull("acute corner > 12 deg off 90 must stay ink", ShapeRecognizer.classify(acute, width))

        val obtuse = lStroke(
            StrokePoint(100.0, 100.0, width),
            StrokePoint(190.0, 100.0, width),
            StrokePoint(250.0, 160.0, width),
        )
        assertNull("obtuse 135-deg corner must stay ink", ShapeRecognizer.classify(obtuse, width))
    }

    @Test
    fun `adjuster keeps elbow right-angled when dragging endpoint`() {
        val fig = RecognisedFigure(
            FigureKind.POLYLINE,
            listOf(
                StrokePoint(100.0, 100.0, width),
                StrokePoint(100.0, 200.0, width),
                StrokePoint(200.0, 200.0, width),
            ),
        )
        val adjusted = ShapeAdjuster.adjust(fig, 200.0, 200.0, 260.0, 240.0)
        assertEquals(FigureKind.POLYLINE, adjusted.kind)
        assertEquals(100.0, adjusted.points[1].x, 0.1)
        assertEquals(240.0, adjusted.points[1].y, 0.1)
        assertTrue(hypot(adjusted.points[2].x - 260.0, adjusted.points[2].y - 240.0) < 0.1)
    }
}
