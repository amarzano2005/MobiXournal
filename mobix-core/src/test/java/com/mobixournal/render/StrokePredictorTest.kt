package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class StrokePredictorTest {

    @Test
    fun `straight fast motion predicts damped points ahead of last sample`() {
        val samples = listOf(
            TimedInkSample(0.0, 10.0, 2.0, 100L),
            TimedInkSample(8.0, 10.0, 2.0, 108L),
            TimedInkSample(16.0, 10.0, 2.0, 116L),
            TimedInkSample(24.0, 10.0, 2.0, 124L),
        )
        val out = StrokePredictor.predict(samples, pxPerPt = 1f, density = 1f)
        assertEquals(2, out.size)
        assertTrue("first point advances forward", out[0].x > 24.0)
        assertTrue("second point advances further", out[1].x > out[0].x)
        assertEquals("y stays on straight line", 10.0, out[0].y, 1e-6)
        assertEquals("y stays on straight line", 10.0, out[1].y, 1e-6)
        assertEquals("width matches last sample", 2.0, out[0].width, 1e-6)
        assertTrue("second step is damped", (out[1].x - out[0].x) < (out[0].x - 24.0))
    }

    @Test
    fun `sharp corner suppresses prediction`() {
        val samples = listOf(
            TimedInkSample(0.0, 0.0, 2.0, 0L),
            TimedInkSample(10.0, 0.0, 2.0, 8L),
            TimedInkSample(10.0, 10.0, 2.0, 16L),
        )
        assertTrue(StrokePredictor.predict(samples, pxPerPt = 1f, density = 1f).isEmpty())
    }

    @Test
    fun `slow or stationary motion suppresses prediction`() {
        val slow = listOf(
            TimedInkSample(0.0, 0.0, 2.0, 0L),
            TimedInkSample(0.1, 0.0, 2.0, 10L),
            TimedInkSample(0.2, 0.0, 2.0, 20L),
        )
        assertTrue(StrokePredictor.predict(slow, pxPerPt = 1f, density = 1f).isEmpty())
    }

    @Test
    fun `equal timestamps from dwell snapped figures suppress prediction`() {
        val synthetic = listOf(
            TimedInkSample(0.0, 0.0, 2.0, 50L),
            TimedInkSample(20.0, 0.0, 2.0, 50L),
            TimedInkSample(40.0, 0.0, 2.0, 50L),
        )
        assertTrue(StrokePredictor.predict(synthetic, pxPerPt = 1f, density = 1f).isEmpty())
    }

    @Test
    fun `stale gap suppresses prediction`() {
        val stale = listOf(
            TimedInkSample(0.0, 0.0, 2.0, 0L),
            TimedInkSample(10.0, 0.0, 2.0, 8L),
            TimedInkSample(20.0, 0.0, 2.0, 60L),
        )
        assertTrue(StrokePredictor.predict(stale, pxPerPt = 1f, density = 1f).isEmpty())
    }

    @Test
    fun `high velocity prediction is clamped to max reach`() {
        val fast = listOf(
            TimedInkSample(0.0, 0.0, 2.0, 0L),
            TimedInkSample(100.0, 0.0, 2.0, 8L),
            TimedInkSample(200.0, 0.0, 2.0, 16L),
        )
        val out = StrokePredictor.predict(fast, pxPerPt = 1f, density = 1f)
        assertTrue(out.isNotEmpty())
        val firstStep = hypot(out[0].x - 200.0, out[0].y)
        val total = hypot(out.last().x - 200.0, out.last().y)
        assertTrue("first step $firstStep <= ${StrokePredictor.MAX_STEP_DP}", firstStep <= StrokePredictor.MAX_STEP_DP + 1e-6)
        assertTrue("total $total <= ${StrokePredictor.MAX_TOTAL_DP}", total <= StrokePredictor.MAX_TOTAL_DP + 1e-6)
    }

    @Test
    fun `fewer than three samples returns empty`() {
        val two = listOf(
            TimedInkSample(0.0, 0.0, 2.0, 0L),
            TimedInkSample(10.0, 0.0, 2.0, 8L),
        )
        assertTrue(StrokePredictor.predict(two, pxPerPt = 1f, density = 1f).isEmpty())
    }
}
