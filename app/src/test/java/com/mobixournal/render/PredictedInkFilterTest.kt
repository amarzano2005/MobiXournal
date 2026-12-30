package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictedInkFilterTest {

    @Test
    fun filterAcceptsValidPointsAndStopsAtMaxCount() {
        val last = StrokePoint(10.0, 20.0, 2.0)
        val candidates = listOf(
            14f to 20f,
            18f to 20f,
            22f to 20f,
            26f to 20f,
            30f to 20f,
            34f to 20f,
        )
        val filtered = PredictedInkFilter.filter(
            lastPoint = last,
            candidatesPx = candidates,
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f,
            density = 1f,
        )
        assertEquals(PredictedInkFilter.MAX_POINTS, filtered.size)
        assertEquals(14.0, filtered[0].x, 1e-6)
        assertEquals(26.0, filtered[3].x, 1e-6)
        assertTrue(filtered.all { it.width == 2.0 })
    }

    @Test
    fun filterSkipsMicroJitterAndStopsAtNonFiniteOrOversizedStep() {
        val last = StrokePoint(0.0, 0.0, 1.5)
        val candidates = listOf(
            0.2f to 0.1f,
            10f to 0f,
            Float.NaN to 0f,
            15f to 0f,
        )
        val filtered = PredictedInkFilter.filter(last, candidates, scale = 1f, offsetX = 0f, offsetY = 0f, density = 1f)
        assertEquals(1, filtered.size)
        assertEquals(10.0, filtered[0].x, 1e-6)

        val jump = PredictedInkFilter.filter(
            last,
            listOf(60f to 0f, 65f to 0f),
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f,
            density = 1f,
        )
        assertTrue(jump.isEmpty())
    }

    @Test
    fun filterEnforcesCumulativeReachAndProjectsThroughGuide() {
        val last = StrokePoint(0.0, 0.0, 1.5)
        val reach = PredictedInkFilter.filter(
            lastPoint = last,
            candidatesPx = listOf(30f to 0f, 60f to 0f, 80f to 0f),
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f,
            density = 1f,
        )
        assertEquals(2, reach.size)
        assertEquals(60.0, reach.last().x, 1e-6)

        val projected = PredictedInkFilter.filter(
            lastPoint = last,
            candidatesPx = listOf(20f to 10f),
            scale = 2f,
            offsetX = 10f,
            offsetY = 0f,
            density = 2f,
            project = { x, _ -> x to 0.0 },
        )
        assertEquals(1, projected.size)
        assertEquals(5.0, projected[0].x, 1e-6)
        assertEquals(0.0, projected[0].y, 1e-6)
    }

    @Test
    fun filterRejectsInvalidScaleOrDensity() {
        val last = StrokePoint(0.0, 0.0, 1.0)
        assertTrue(PredictedInkFilter.filter(last, listOf(5f to 5f), 0f, 0f, 0f, 1f).isEmpty())
        assertTrue(PredictedInkFilter.filter(last, listOf(5f to 5f), 1f, 0f, 0f, 0f).isEmpty())
        assertTrue(PredictedInkFilter.filter(last, listOf(5f to 5f), Float.NaN, 0f, 0f, 1f).isEmpty())
    }

    @Test
    fun buildRenderSegmentsExpandsDotAndAnchorsPredictedTail() {
        val single = listOf(StrokePoint(5.0, 6.0, 2.0))
        val (dotReal, dotTail) = PredictedInkFilter.buildRenderSegments(single, emptyList(), Tool.PEN)
        assertEquals(2, dotReal.size)
        assertTrue(dotTail.isEmpty())

        val line = listOf(StrokePoint(0.0, 0.0, 2.0), StrokePoint(4.0, 0.0, 2.0))
        val predicted = listOf(StrokePoint(8.0, 0.0, 2.0))
        val (real, tail) = PredictedInkFilter.buildRenderSegments(line, predicted, Tool.PEN)
        assertEquals(2, real.size)
        assertEquals(2, tail.size)
        assertEquals(line.last(), tail.first())
        assertEquals(predicted.last(), tail.last())
    }
}
