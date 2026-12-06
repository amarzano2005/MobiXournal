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
    fun `settleResidual preserves visual continuity across commit`() {
        val sizes = listOf(40, 80, 50, 40)
        // Moving down from 0 to 2: new slot sits 80+50 = 130 px below old slot.
        assertEquals(10f, ReorderMath.settleResidual(0, 2, releaseOffsetPx = 140f, sizes = sizes), 0.001f)
        // Moving up from 2 to 0: new slot sits 40+80 = 120 px above old slot.
        assertEquals(20f, ReorderMath.settleResidual(2, 0, releaseOffsetPx = -100f, sizes = sizes), 0.001f)
        // Dropped back in the same slot (or cancelled): residual equals release offset.
        assertEquals(-18f, ReorderMath.settleResidual(1, 1, releaseOffsetPx = -18f, sizes = sizes), 0.001f)
        // Unmeasured entries fall back to fallbackPx.
        assertEquals(-5f, ReorderMath.settleResidual(0, 2, releaseOffsetPx = 95f, sizes = listOf(50, 0, 0), fallbackPx = 50), 0.001f)
        assertEquals(0f, ReorderMath.settleResidual(-1, 2, releaseOffsetPx = 50f, sizes = sizes), 0.001f)
    }

    @Test
    fun `moveRange and moveGroup compute exact index permutations`() {
        // Range 1..2 of [0, 1, 2, 3] moved to 0 -> [1, 2, 0, 3]; moved to 3 -> [0, 3, 1, 2].
        assertEquals(listOf(1, 2, 0, 3), ReorderMath.moveRange(count = 4, first = 1, last = 2, target = 0))
        assertEquals(listOf(0, 3, 1, 2), ReorderMath.moveRange(count = 4, first = 1, last = 2, target = 3))
        assertEquals(listOf(0, 1, 2, 3), ReorderMath.moveRange(count = 4, first = 1, last = 2, target = 2))
        // Non-contiguous group {0, 3} moved to target 1 in [0, 1, 2, 3, 4] -> rest=[1, 2, 4] -> [1, 0, 3, 2, 4].
        assertEquals(listOf(1, 0, 3, 2, 4), ReorderMath.moveGroup(count = 5, picked = setOf(0, 3), target = 1))
        assertEquals(listOf(0, 1, 2), ReorderMath.moveGroup(count = 3, picked = setOf(0, 1, 2), target = 0))
        assertEquals(emptyList<Int>(), ReorderMath.moveGroup(count = 0, picked = setOf(0), target = 0))
    }

    @Test
    fun `groupNeighborShift opens a multi-row gap matching moveGroup`() {
        val picked = setOf(1, 3)
        // [0, 1, 2, 3, 4, 5], target = 3 -> rest=[0, 2, 4, 5] -> [0, 2, 4, 1, 3, 5]
        assertEquals(0f, ReorderMath.groupNeighborShift(0, picked, target = 3, count = 6, rowSizePx = 100f), 0.001f)
        assertEquals(-100f, ReorderMath.groupNeighborShift(2, picked, target = 3, count = 6, rowSizePx = 100f), 0.001f)
        assertEquals(-200f, ReorderMath.groupNeighborShift(4, picked, target = 3, count = 6, rowSizePx = 100f), 0.001f)
        assertEquals(0f, ReorderMath.groupNeighborShift(5, picked, target = 3, count = 6, rowSizePx = 100f), 0.001f)
        // Picked rows themselves report 0f
        assertEquals(0f, ReorderMath.groupNeighborShift(1, picked, target = 3, count = 6, rowSizePx = 100f), 0.001f)
        assertEquals(0f, ReorderMath.groupNeighborShift(3, picked, target = 3, count = 6, rowSizePx = 100f), 0.001f)
        // Moving to top (target = 0) -> [1, 3, 0, 2, 4, 5]
        assertEquals(200f, ReorderMath.groupNeighborShift(0, picked, target = 0, count = 6, rowSizePx = 100f), 0.001f)
        assertEquals(100f, ReorderMath.groupNeighborShift(2, picked, target = 0, count = 6, rowSizePx = 100f), 0.001f)
    }

    @Test
    fun `groupDragTarget aligns grabbed item with landing for non-consecutive selections`() {
        val picked = setOf(1, 5)
        // Grabbing 5 (index 1 in picked) and dragging to row 6 -> block lands at [5, 6]
        assertEquals(5, ReorderMath.groupDragTarget(picked, from = 5, landing = 6, count = 10))
        // Grabbing 5 and dragging to row 0 -> clamped to 0 ([0, 1])
        assertEquals(0, ReorderMath.groupDragTarget(picked, from = 5, landing = 0, count = 10))
        // Grabbing 1 (index 0 in picked) and dragging to row 9 -> clamped to 8 ([8, 9])
        assertEquals(8, ReorderMath.groupDragTarget(picked, from = 1, landing = 9, count = 10))
        // Grabbing 1 and dropping at row 1 -> target 1 (gathers {1, 5} to [1, 2])
        assertEquals(1, ReorderMath.groupDragTarget(picked, from = 1, landing = 1, count = 10))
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
