package com.mobixournal.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReorderMathTest {

    @Test
    fun `uniform dropTarget moves and clamps to list bounds`() {
        assertEquals(3, ReorderMath.dropTarget(from = 1, offsetPx = 112f, pitchPx = 56, count = 6))
        assertEquals(1, ReorderMath.dropTarget(from = 1, offsetPx = 27f, pitchPx = 56, count = 6))
        assertEquals(0, ReorderMath.dropTarget(from = 0, offsetPx = -400f, pitchPx = 56, count = 8))
        assertEquals(7, ReorderMath.dropTarget(from = 7, offsetPx = 400f, pitchPx = 56, count = 8))
        assertEquals(4, ReorderMath.dropTarget(from = 4, offsetPx = 100f, pitchPx = 0, count = 8))
        assertEquals(4, ReorderMath.dropTarget(from = 4, offsetPx = 100f, pitchPx = 56, count = 0))
    }

    @Test
    fun `variable dropTarget accounts for heterogeneous item sizes`() {
        val sizes = listOf(40, 80, 40, 40)
        assertEquals(1, ReorderMath.dropTarget(from = 0, offsetPx = 35f, sizes = sizes, fallbackPx = 40, count = 4))
        assertEquals(2, ReorderMath.dropTarget(from = 0, offsetPx = 110f, sizes = sizes, fallbackPx = 40, count = 4))
        assertEquals(3, ReorderMath.dropTarget(from = 1, offsetPx = 120f, sizes = sizes, fallbackPx = 40, count = 4))
    }

    @Test
    fun `centerCrossTarget crosses neighbor midpoint`() {
        val sizes = listOf(40, 60, 40)
        assertEquals(1, ReorderMath.centerCrossTarget(from = 0, travelPx = 51f, sizes = sizes))
        assertEquals(0, ReorderMath.centerCrossTarget(from = 0, travelPx = 49f, sizes = sizes))
        assertEquals(1, ReorderMath.centerCrossTarget(from = 2, travelPx = -51f, sizes = sizes))
    }

    @Test
    fun `neighborShift opens gap toward carried item`() {
        assertEquals(0f, ReorderMath.neighborShift(index = 1, from = 1, landing = 3, carriedSizePx = 50f), 0.001f)
        assertEquals(-50f, ReorderMath.neighborShift(index = 2, from = 1, landing = 3, carriedSizePx = 50f), 0.001f)
        assertEquals(-50f, ReorderMath.neighborShift(index = 3, from = 1, landing = 3, carriedSizePx = 50f), 0.001f)
        assertEquals(0f, ReorderMath.neighborShift(index = 4, from = 1, landing = 3, carriedSizePx = 50f), 0.001f)
        assertEquals(50f, ReorderMath.neighborShift(index = 1, from = 3, landing = 1, carriedSizePx = 50f), 0.001f)
        assertEquals(50f, ReorderMath.neighborShift(index = 2, from = 3, landing = 1, carriedSizePx = 50f), 0.001f)
    }

    @Test
    fun `moveItem reorders immutably and preserves reference on no-op`() {
        val items = listOf(10, 20, 30, 40, 50)
        assertEquals(listOf(20, 30, 10, 40, 50), ReorderMath.moveItem(items, from = 0, to = 2))
        assertEquals(listOf(10, 20, 40, 50, 30), ReorderMath.moveItem(items, from = 2, to = 4))
        assertEquals(listOf(10, 50, 20, 30, 40), ReorderMath.moveItem(items, from = 4, to = 1))
        assertSame(items, ReorderMath.moveItem(items, from = 1, to = 1))
        assertSame(items, ReorderMath.moveItem(items, from = 1, to = 9))
        assertSame(items, ReorderMath.moveItem(items, from = -1, to = 2))
    }

    @Test
    fun `spanTarget resolves visible spans and clamps outside viewport`() {
        val spans = listOf(
            ReorderMath.Span(index = 0, start = 0f, size = 80f),
            ReorderMath.Span(index = 1, start = 88f, size = 80f),
            ReorderMath.Span(index = 2, start = 176f, size = 80f),
        )
        assertEquals(0, ReorderMath.spanTarget(spans, 0f, fallback = 0))
        assertEquals(1, ReorderMath.spanTarget(spans, 120f, fallback = 0))
        assertEquals(0, ReorderMath.spanTarget(spans, -40f, fallback = 2))
        assertEquals(2, ReorderMath.spanTarget(spans, 400f, fallback = 0))
        assertEquals(3, ReorderMath.spanTarget(emptyList(), 50f, fallback = 3))
    }

    @Test
    fun `edgeScrollSpeed ramps linearly inside edge bands`() {
        assertEquals(0f, ReorderMath.edgeScrollSpeed(200f, 64f, 500f, 56f, 600f), 0.001f)
        val topGentle = ReorderMath.edgeScrollSpeed(42f, 64f, 500f, 56f, 600f)
        val topEdge = ReorderMath.edgeScrollSpeed(0f, 64f, 500f, 56f, 600f)
        assertTrue(topGentle < 0f && topEdge < topGentle)
        assertEquals(-600f, topEdge, 0.001f)
        assertTrue(ReorderMath.edgeScrollSpeed(420f, 64f, 500f, 56f, 600f) > 0f)
        assertEquals(600f, ReorderMath.edgeScrollSpeed(500f, 64f, 500f, 56f, 600f), 0.001f)
        assertEquals(0f, ReorderMath.edgeScrollSpeed(10f, 0f, 0f, 56f, 600f), 0.001f)
    }

    @Test
    fun `reorder tokens stay within valid design bounds`() {
        assertEquals(380f, ReorderTokens.SPRING_STIFFNESS, 0.001f)
        assertEquals(1.0f, ReorderTokens.SPRING_DAMPING_RATIO, 0.001f)
        assertTrue(ReorderTokens.VERTICAL_LIFT_SCALE > 1f)
        assertTrue(ReorderTokens.HORIZONTAL_LIFT_SCALE > 1f)
        assertEquals(2f, ReorderTokens.LANDING_LINE_DP, 0.001f)
    }
}
