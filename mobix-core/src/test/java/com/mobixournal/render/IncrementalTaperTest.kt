package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test

class IncrementalTaperTest {
    @Test fun everyPrefixMatchesTheFullContourIncludingRepeatedPointsAndProjectionChanges() {
        val random = java.util.Random(4)
        val points = ArrayList<StrokePoint>()
        val taper = IncrementalTaper()
        repeat(1000) { index ->
            val x = if (index % 5 == 0) points.lastOrNull()?.x ?: 0.0 else random.nextDouble() * 100
            val y = if (index % 5 == 0) points.lastOrNull()?.y ?: 0.0 else random.nextDouble() * 100
            points += StrokePoint(x, y, random.nextDouble() * 4)
            if (points.size >= 2) assertArrayEquals(InkGeometry.taperOutline(points, 2f, 3f, 4f),
                taper.outline(points, 2f, 3f, 4f, index), 0f)
        }
        assertTrue(taper.processedPoints < 3000)
        assertArrayEquals(InkGeometry.taperOutline(points, 1f, -2f, 7f), taper.outline(points, 1f, -2f, 7f, points.size), 0f)
    }

    @Test fun everyPrefixShapesMatchesTaperShapesIncludingRepeatedPointsAndProjectionChanges() {
        val random = java.util.Random(7)
        val points = ArrayList<StrokePoint>()
        val taper = IncrementalTaper()
        repeat(400) { index ->
            val x = if (index % 5 == 0) points.lastOrNull()?.x ?: 0.0 else random.nextDouble() * 100
            val y = if (index % 5 == 0) points.lastOrNull()?.y ?: 0.0 else random.nextDouble() * 100
            points += StrokePoint(x, y, random.nextDouble() * 12)
            if (points.size >= 2) {
                val expected = InkGeometry.taperShapes(points, 2f, 3f, 4f)
                val actual = taper.shapes(points, 2f, 3f, 4f, index)
                assertArrayEquals(expected.discs, actual.discs, 0f)
                assertArrayEquals(expected.quads, actual.quads, 0f)
            }
        }
        val shiftedExpected = InkGeometry.taperShapes(points, 1f, -2f, 7f)
        val shiftedActual = taper.shapes(points, 1f, -2f, 7f, points.size)
        assertArrayEquals(shiftedExpected.discs, shiftedActual.discs, 0f)
        assertArrayEquals(shiftedExpected.quads, shiftedActual.quads, 0f)
    }
}
