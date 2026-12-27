package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class ConicFitTest {

    @Test
    fun `taubin circle fit accurately recovers radius of noisy short arc`() {
        val cx = 200.0
        val cy = 200.0
        val r = 100.0
        val start = 0.0
        val sweep = 115.0 * PI / 180.0
        val pts = (0..40).map { i ->
            val t = start + sweep * i / 40.0
            val radialNoise = if (i % 2 == 0) 3.5 else -3.5
            StrokePoint(cx + (r + radialNoise) * cos(t), cy + (r + radialNoise) * sin(t), 1.5)
        }

        val taubin = ConicFit.fitCircleTaubin(pts)
        assertNotNull("taubin must fit short noisy arc", taubin)
        assertEquals(r, taubin!!.radius, 2.5)
        assertEquals(cx, taubin.cx, 3.0)
        assertEquals(cy, taubin.cy, 3.0)
    }

    @Test
    fun `direct ellipse fit recovers tilted ellipse even with closure gap`() {
        val cx = 250.0
        val cy = 210.0
        val major = 100.0
        val minor = 45.0
        val tilt = 32.0 * PI / 180.0
        val cosT = cos(tilt)
        val sinT = sin(tilt)

        // Only 310 degrees of arc (open gap ~50 degrees).
        val pts = (0..50).map { i ->
            val t = (310.0 * PI / 180.0) * i / 50.0
            val u = major * cos(t)
            val v = minor * sin(t)
            StrokePoint(cx + u * cosT - v * sinT, cy + u * sinT + v * cosT, 1.5)
        }

        val fit = ConicFit.fitEllipseDirect(pts)
        assertNotNull("direct Halir-Flusser fit must succeed", fit)
        assertEquals(cx, fit!!.cx, 0.5)
        assertEquals(cy, fit.cy, 0.5)
        assertEquals(major, fit.a, 0.5)
        assertEquals(minor, fit.b, 0.5)
        val fitDeg = Math.toDegrees(fit.theta)
        val diffDeg = abs(((fitDeg - 32.0) % 180.0 + 270.0) % 180.0 - 90.0)
        assertTrue("expected ~32 deg tilt, got $fitDeg", diffDeg < 1.0)
    }

    @Test
    fun `arc recognizer uses taubin fit on 125 degree arc`() {
        val cx = 180.0
        val cy = 220.0
        val r = 90.0
        val pts = (0..36).map { i ->
            val t = (125.0 * PI / 180.0) * i / 36.0
            StrokePoint(cx + r * cos(t), cy + r * sin(t), 1.5)
        }
        val fig = ShapeRecognizer.classify(pts, 1.5)
        assertNotNull(fig)
        assertEquals(FigureKind.ARC, fig!!.kind)
    }
}
