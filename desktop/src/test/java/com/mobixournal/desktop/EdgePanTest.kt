package com.mobixournal.desktop

import com.mobixournal.desktop.sheet.ChromeInset
import com.mobixournal.desktop.sheet.EDGE_PAN_BAND_DP
import com.mobixournal.desktop.sheet.edgePanDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgePanTest {

    private val viewW = 1000f
    private val viewH = 700f

    private fun delta(x: Float, y: Float, density: Float = 1f, chrome: ChromeInset = ChromeInset.NONE) =
        edgePanDelta(x, y, viewW, viewH, density = density, chrome = chrome)

    @Test
    fun `the middle of the canvas does not scroll`() {
        assertEquals("no horizontal travel away from the band", 0f, delta(viewW / 2f, viewH / 2f).first, 0f)
        assertEquals("no vertical travel either", 0f, delta(viewW / 2f, viewH / 2f).second, 0f)
        assertEquals("nor just inside the band", 0f, delta(EDGE_PAN_BAND_DP + 1f, viewH / 2f).first, 0f)
    }

    @Test
    fun `the band reveals what lies past the edge it is at`() {
        // Near the right edge the sheet has to travel left, which is a negative offset delta.
        assertTrue("the right edge scrolls right", delta(viewW - 4f, viewH / 2f).first < 0f)
        assertTrue("the left edge scrolls left", delta(4f, viewH / 2f).first > 0f)
        assertTrue("the bottom edge scrolls down", delta(viewW / 2f, viewH - 4f).second < 0f)
        assertTrue("the top edge scrolls up", delta(viewW / 2f, 4f).second > 0f)
    }

    @Test
    fun `the speed ramps from the band's inner edge and boosts smoothly on overshoot`() {
        val inner = delta(EDGE_PAN_BAND_DP - 4f, viewH / 2f).first
        val middle = delta(viewW - EDGE_PAN_BAND_DP / 2f, viewH / 2f).first
        val border = delta(viewW - 1f, viewH / 2f).first
        val overshoot = delta(viewW + 120f, viewH / 2f).first

        assertTrue("a shallow dip into the band is slow ($inner)", inner > 0f && inner < 1f)
        assertTrue("halfway across is quicker ($middle)", -middle > -inner)
        assertTrue("the border is faster than halfway ($border vs $middle)", -border > -middle)
        assertTrue("overshooting outside the window boosts travel ($overshoot vs $border)", -overshoot > -border)
    }

    @Test
    fun `hidpi scaling keeps the right and bottom bands at the real window edge`() {
        val density = 1.5f
        // At 150% DPI, 700 dp is still inside the 1000 dp canvas (previously it wrongly triggered past 667 dp).
        assertEquals("no premature scroll at 70% width on 150% DPI", 0f, delta(700f * density, 350f * density, density).first, 0f)
        assertTrue("real right band still triggers", delta(990f * density, 350f * density, density).first < 0f)
    }

    @Test
    fun `floating toolbar chrome insets move the safe trigger band inward`() {
        val chrome = ChromeInset(left = 60f, top = 48f, right = 0f)
        assertTrue("pointer just below top toolbar triggers scroll up", delta(500f, 56f, chrome = chrome).second > 0f)
        assertTrue("pointer just right of left rail triggers scroll left", delta(68f, 350f, chrome = chrome).first > 0f)
    }

    @Test
    fun `a canvas narrower than two bands keeps one direction per position`() {
        val near = edgePanDelta(2f, 2f, EDGE_PAN_BAND_DP, EDGE_PAN_BAND_DP)
        assertTrue("the top-left corner scrolls left and up", near.first > 0f && near.second > 0f)
        val far = edgePanDelta(EDGE_PAN_BAND_DP - 2f, EDGE_PAN_BAND_DP - 2f, EDGE_PAN_BAND_DP, EDGE_PAN_BAND_DP)
        assertTrue("the opposite one the other way", far.first < 0f && far.second < 0f)
        assertEquals("and a canvas with no width has nowhere to go", 0f, edgePanDelta(0f, 0f, 0f, 0f).first, 0f)
    }
}
