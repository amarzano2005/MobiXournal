package com.mobixournal.desktop

import com.mobixournal.desktop.sheet.PageBackdropTilePlan
import com.mobixournal.desktop.sheet.TileCell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopBackdropTileTest {

    @Test
    fun `nearest stand-in scale picks closest alternative and prefers higher detail on tie`() {
        assertEquals(3.0f, PageBackdropTilePlan.nearestStandInScale(listOf(2.0f, 3.0f, 5.0f), wantedScale = 3.5f))
        assertEquals(4.0f, PageBackdropTilePlan.nearestStandInScale(listOf(3.0f, 4.0f), wantedScale = 3.5f))
        assertNull(PageBackdropTilePlan.nearestStandInScale(listOf(3.5f), wantedScale = 3.5f))
    }

    @Test
    fun `overlappingCells returns every grid cell intersecting visible bounds`() {
        val cells = PageBackdropTilePlan.overlappingCells(
            fullW = 1024,
            fullH = 1024,
            tilePx = 512,
            visL = 0.2f,
            visT = 0.2f,
            visR = 0.8f,
            visB = 0.8f,
        )
        assertEquals(
            listOf(TileCell(0, 0), TileCell(1, 0), TileCell(0, 1), TileCell(1, 1)),
            cells,
        )
    }

    @Test
    fun `prefetchRing stays within 1 cell border and respects max count cap`() {
        val ring = PageBackdropTilePlan.prefetchRing(c0 = 1, c1 = 1, r0 = 1, r1 = 1, cols = 4, rows = 4)
        assertEquals(PageBackdropTilePlan.PREFETCH_MAX_PER_FRAME, ring.size)
        assertFalse(ring.contains(TileCell(1, 1)))
        assertTrue(ring.all { it.col in 0..2 && it.row in 0..2 })

        val corner = PageBackdropTilePlan.prefetchRing(c0 = 0, c1 = 0, r0 = 0, r1 = 0, cols = 2, rows = 2)
        assertEquals(listOf(TileCell(1, 0), TileCell(0, 1), TileCell(1, 1)), corner)
    }

    @Test
    fun `prefetch and zoom deferral obey cache headroom and 120ms settle window`() {
        val max = 100L
        assertTrue(PageBackdropTilePlan.canPrefetch(cacheBytes = 74L, maxCacheBytes = max, deferNewWork = false))
        assertFalse(PageBackdropTilePlan.canPrefetch(cacheBytes = 75L, maxCacheBytes = max, deferNewWork = false))
        assertFalse(PageBackdropTilePlan.canPrefetch(cacheBytes = 10L, maxCacheBytes = max, deferNewWork = true))

        val t0 = 1_000_000_000L
        assertTrue(PageBackdropTilePlan.isZoomBurstActive(t0, t0 + 50_000_000L))
        assertTrue(PageBackdropTilePlan.isZoomBurstActive(t0, t0 + 119_999_999L))
        assertFalse(PageBackdropTilePlan.isZoomBurstActive(t0, t0 + 120_000_000L))
        assertFalse(PageBackdropTilePlan.isZoomBurstActive(0L, t0))
    }
}
