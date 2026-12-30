package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class LoopTrimTest {

    @Test
    fun `over-drawn 400 degree circle is trimmed and recognised`() {
        val pts = (0..80).map { i ->
            val t = (400.0 * PI / 180.0) * i / 80.0
            StrokePoint(200.0 + 60.0 * cos(t), 200.0 + 60.0 * sin(t), 1.5)
        }
        val fig = ShapeRecognizer.classify(pts, 1.5)
        assertNotNull("400 deg over-drawn circle should recognise", fig)
        assertEquals(FigureKind.CIRCLE, fig!!.kind)
    }

    @Test
    fun `over-drawn 410 degree ellipse is trimmed and recognised`() {
        val pts = (0..84).map { i ->
            val t = (410.0 * PI / 180.0) * i / 84.0
            StrokePoint(220.0 + 95.0 * cos(t), 180.0 + 48.0 * sin(t), 1.5)
        }
        val fig = ShapeRecognizer.classify(pts, 1.5)
        assertNotNull("410 deg over-drawn ellipse should recognise", fig)
        assertEquals(FigureKind.ELLIPSE, fig!!.kind)
    }

    @Test
    fun `over-drawn rectangle past closing corner is trimmed and recognised`() {
        val corners = listOf(
            100.0 to 100.0,
            280.0 to 100.0,
            280.0 to 210.0,
            100.0 to 210.0,
            100.0 to 100.0,
            200.0 to 100.0, // overshoot > 25% of diagonal
        )
        val pts = mutableListOf<StrokePoint>()
        for (i in 0 until corners.lastIndex) {
            val (ax, ay) = corners[i]
            val (bx, by) = corners[i + 1]
            val steps = 12
            for (s in 0 until steps) {
                val t = s.toDouble() / steps
                pts += StrokePoint(ax + (bx - ax) * t, ay + (by - ay) * t, 1.5)
            }
        }
        pts += StrokePoint(corners.last().first, corners.last().second, 1.5)
        val fig = ShapeRecognizer.classify(pts, 1.5)
        assertNotNull("over-drawn rectangle should recognise", fig)
        assertEquals(FigureKind.RECTANGLE, fig!!.kind)
    }

    @Test
    fun `figure eight is not falsely trimmed`() {
        val pts = (0..80).map { i ->
            val t = 2.0 * PI * i / 80.0
            StrokePoint(200.0 + 60.0 * sin(t), 200.0 + 60.0 * sin(t) * cos(t), 1.5)
        }
        // Start and end near each other on a figure-8; start/end are already close so LoopTrim returns null.
        assertNull(LoopTrim.trimOverdraw(pts))
    }

    @Test
    fun `open letter-like curve with small tail loop is not trimmed`() {
        val pts = mutableListOf<StrokePoint>()
        // Long straight tail before a small loop (<60% of total arc length).
        for (i in 0..30) pts += StrokePoint(50.0 + i * 5.0, 200.0, 1.5)
        for (i in 0..24) {
            val t = -PI / 2.0 + 2.2 * PI * i / 24.0
            pts += StrokePoint(200.0 + 18.0 * cos(t), 182.0 + 18.0 * sin(t), 1.5)
        }
        assertNull("small loop (<60% arc) must not be trimmed", LoopTrim.trimOverdraw(pts))
    }

    @Test
    fun `large tailed digits and letters 6 9 d p q are rejected by LoopTrim`() {
        val cases = linkedMapOf(
            "6" to buildList {
                // Descending stem shooting well above the loop before closing a big bowl.
                for (i in 0..16) add(StrokePoint(200.0 - 40.0 * (i / 16.0), 60.0 + 140.0 * (i / 16.0), 1.5))
                for (i in 0..32) {
                    val t = PI + 2.0 * PI * i / 32.0
                    add(StrokePoint(200.0 + 42.0 * cos(t), 200.0 + 42.0 * sin(t), 1.5))
                }
            },
            "9" to buildList {
                for (i in 0..32) {
                    val t = 2.0 * PI * i / 32.0
                    add(StrokePoint(200.0 + 42.0 * cos(t), 140.0 + 42.0 * sin(t), 1.5))
                }
                for (i in 1..16) add(StrokePoint(242.0, 140.0 + 140.0 * (i / 16.0), 1.5))
            },
            "d" to buildList {
                for (i in 0..32) {
                    val t = 2.0 * PI * i / 32.0
                    add(StrokePoint(200.0 + 42.0 * cos(t), 220.0 + 42.0 * sin(t), 1.5))
                }
                for (i in 1..16) add(StrokePoint(242.0, 220.0 - 150.0 * (i / 16.0), 1.5))
            },
            "p" to buildList {
                for (i in 0..16) add(StrokePoint(160.0, 290.0 - 150.0 * (i / 16.0), 1.5))
                for (i in 0..32) {
                    val t = PI + 2.0 * PI * i / 32.0
                    add(StrokePoint(202.0 + 42.0 * cos(t), 140.0 + 42.0 * sin(t), 1.5))
                }
            },
            "q" to buildList {
                for (i in 0..32) {
                    val t = 2.0 * PI * i / 32.0
                    add(StrokePoint(200.0 + 42.0 * cos(t), 140.0 + 42.0 * sin(t), 1.5))
                }
                for (i in 1..16) add(StrokePoint(242.0, 140.0 + 145.0 * (i / 16.0), 1.5))
            },
        )
        for ((label, pts) in cases) {
            assertNull("tailed '$label' must not be trimmed into a closed loop", LoopTrim.trimOverdraw(pts))
            assertNull("tailed '$label' must not recognise as a circle/ellipse", ShapeRecognizer.classify(pts, 1.5))
        }
    }
}
