package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfCacheHoldersTest {

    @Test
    fun `two holders keep independent pins across retain and clearHolder`() {
        val holders = PdfCacheHolders()
        val pane0 = Any()
        val pane1 = Any()
        val page0 = PdfPageCache.Key(0, 1024)
        val page5 = PdfPageCache.Key(5, 1024)

        holders.pinWholePage(pane0, 0, page0)
        holders.pinWholePage(pane1, 5, page5)

        assertTrue(holders.isPinned(page0))
        assertTrue(holders.isPinned(page5))

        // Pane 1 scrolling/retaining only page 5 must not unpin Pane 0's page 0.
        holders.retain(pane1, setOf(5))
        assertTrue(holders.isPinned(page0))
        assertTrue(holders.isPinned(page5))

        // Clearing Pane 1 releases only Pane 1's pins.
        holders.clearHolder(pane1)
        assertTrue(holders.isPinned(page0))
        assertFalse(holders.isPinned(page5))
    }

    @Test
    fun `whole page and tile requests stay non-stale while any holder wants them`() {
        val holders = PdfCacheHolders()
        val pane0 = Any()
        val pane1 = Any()
        val wholePane0 = PdfPageCache.Key(2, 1024)
        val wholeOther = PdfPageCache.Key(2, 512)
        val gridPane1 = TileGrid(scale = 2048, fullH = 2800, cols = 4, rows = 6, c0 = 1, c1 = 2, r0 = 2, r1 = 3)
        val tilePane1 = PdfPageCache.Key(2, 2048, col = 1, row = 2)
        val tileRing = PdfPageCache.Key(2, 2048, col = 0, row = 1)
        val tileFar = PdfPageCache.Key(2, 2048, col = 3, row = 5)
        val untrackedPrefetch = PdfPageCache.Key(9, 1024)

        holders.setPageWidth(pane0, 2, 1024)
        holders.setTileGrid(pane1, 2, gridPane1)

        assertFalse("wanted by pane0", holders.isStale(wholePane0))
        assertTrue("wanted by neither pane", holders.isStale(wholeOther))
        assertFalse("inside pane1 visible grid", holders.isStale(tilePane1))
        assertFalse("inside pane1 1-cell prefetch ring", holders.isStale(tileRing))
        assertTrue("outside pane1 grid+ring", holders.isStale(tileFar))
        assertFalse("untracked page prefetch stays live", holders.isStale(untrackedPrefetch))

        // Zooming pane0 drops old width.
        holders.setPageWidth(pane0, 2, 1536)
        assertTrue(holders.isStale(wholePane0))
        assertFalse(holders.isStale(PdfPageCache.Key(2, 1536)))

        // Removing pane1 invalidates its tile requests.
        holders.clearHolder(pane1)
        assertTrue(holders.isStale(tilePane1))
        assertEquals(false, holders.isStale(PdfPageCache.Key(2, 1536)))
    }
}
