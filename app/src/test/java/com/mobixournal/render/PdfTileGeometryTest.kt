package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tile grid scaling, budget capping, and memo key matching for [PdfTileGeometry] and [TileMemo].
 */
class PdfTileGeometryTest {

    private val budget = BitmapBudget(64L shl 20) // 64 MB -> 16 MB per-entry cap

    @Test
    fun `rasterWidth never exceeds per-entry byte share`() {
        val w = PdfTileGeometry.rasterWidth(595.0, 842.0, budget, 4096)
        val h = (w.toLong() * 842.0 / 595.0).toLong()
        assertTrue(w * h * 4L <= budget.perEntryBytes(PdfTileGeometry.PAGE_SHARE))
    }

    @Test
    fun `tileScale is null below whole-page ceiling and snaps to nearest geometric step above it`() {
        val whole = PdfTileGeometry.rasterWidth(595.0, 842.0, budget, 4096)
        assertNull(PdfTileGeometry.tileScale(595.0, 842.0, budget, whole))

        val first = PdfTileGeometry.tileScale(595.0, 842.0, budget, whole + 64)
        assertNotNull(first)
        // Small zoom increments within the geometric step reuse the same tile scale.
        assertEquals(first, PdfTileGeometry.tileScale(595.0, 842.0, budget, whole + 128))
        assertTrue(first!! > whole + 64)

        // Just past the first geometric step snaps to `first` rather than jumping up another 1.25x.
        assertEquals(first, PdfTileGeometry.tileScale(595.0, 842.0, budget, first + 64))
    }

    @Test
    fun `fitTileGridToBudget steps down when visible cells exceed maxBytes`() {
        val whole = PdfTileGeometry.rasterWidth(595.0, 842.0, budget, 4096)
        val initial = PdfTileGeometry.tileScale(595.0, 842.0, budget, 6000)!!
        val grid = PdfTileGeometry.fitTileGridToBudget(
            pageWidthPt = 595.0,
            pageHeightPt = 842.0,
            initialScale = initial,
            minScale = whole,
            visLeft = 0f,
            visTop = 0f,
            visRight = 1f,
            visBottom = 1f,
            maxBytes = 24L shl 20,
        )
        assertNotNull(grid)
        assertTrue(grid!!.scale < initial)
        assertTrue(grid.scale >= whole)
    }

    @Test
    fun `TileMemo distinguishes queued vs cached-only calls and carries standInGrid`() {
        val standIn = TileGrid(scale = 2048, fullH = 2898, cols = 4, rows = 6, c0 = 0, c1 = 1, r0 = 0, r1 = 1)
        val memo = TileMemo(
            scale = 2560,
            c0 = 0,
            c1 = 1,
            r0 = 0,
            r1 = 1,
            generation = 3,
            queued = false,
            tiles = emptyList(),
            standInGrid = standIn,
        )
        assertTrue(memo.matches(2560, 0, 1, 0, 1, 3, queued = false))
        assertFalse(memo.matches(2560, 0, 1, 0, 1, 3, queued = true))
        assertEquals(standIn, memo.standInGrid)
    }
}
