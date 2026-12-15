package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tile grid scaling and memo key matching for [PdfTileGeometry] and [TileMemo].
 */
class PdfTileGeometryTest {

    private val budget = BitmapBudget(64L shl 20) // 64 MB -> 16 MB per-entry cap

    @Test
    fun `tileScale is null below whole-page ceiling and geometric above it`() {
        val whole = PdfTileGeometry.rasterWidth(595.0, 842.0, budget, 4096)
        assertNull(PdfTileGeometry.tileScale(595.0, 842.0, budget, whole))

        val first = PdfTileGeometry.tileScale(595.0, 842.0, budget, whole + 64)
        assertNotNull(first)
        // Small zoom increments within the geometric step reuse the same tile scale.
        assertEquals(first, PdfTileGeometry.tileScale(595.0, 842.0, budget, whole + 128))
        assertTrue(first!! > whole + 64)
    }

    @Test
    fun `TileMemo distinguishes queued vs cached-only calls`() {
        val memo = TileMemo(scale = 2048, c0 = 0, c1 = 1, r0 = 0, r1 = 1, generation = 3, queued = false, tiles = emptyList())
        assertTrue(memo.matches(2048, 0, 1, 0, 1, 3, queued = false))
        assertFalse(memo.matches(2048, 0, 1, 0, 1, 3, queued = true))
    }
}
