package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.REVEAL_MARGIN_DP
import com.mobixournal.desktop.sheet.Viewport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The canvas transform, tested without a window.
 *
 * The two properties that decide whether zooming and panning feel right are asserted directly: the
 * point under the cursor does not move when the wheel turns, and the page cannot be dragged out of the
 * window. Both are invisible failures in a window — the page just drifts a little each gesture — which
 * is exactly why the arithmetic is a plain class.
 */
class ViewportTest {

    private val pageW = 600f
    private val pageH = 800f
    private val viewW = 1000f
    private val viewH = 700f

    @Test
    fun `showing a match scrolls the sheet to it and leaves a visible one alone`() {
        // A page taller than the window at this zoom, opened at its top.
        val tall = 3000f
        val start = Viewport(zoom = 1f, offsetY = 0f)

        val low = start.showing(10f, 2400f, 120f, 2430f, pageW, tall, viewW, viewH)
        assertTrue("the sheet moved down", low.offsetY < 0f)
        assertTrue("the word sits inside the window", 2430f + low.offsetY <= viewH)
        assertTrue("and not above its own margin", 2400f + low.offsetY >= REVEAL_MARGIN_DP - 0.5f)

        val near = low.showing(10f, 2420f, 120f, 2445f, pageW, tall, viewW, viewH)
        assertEquals("a match already in view does not jerk the sheet", low.offsetY, near.offsetY, 0.5f)
    }

    @Test
    fun `a match taller than the window is shown from its top`() {
        val tall = 3000f
        val showing = Viewport(zoom = 1f).showing(10f, 500f, 120f, 2500f, pageW, tall, viewW, viewH)

        assertEquals(
            "the beginning of the match is what the reader is shown",
            REVEAL_MARGIN_DP,
            500f + showing.offsetY,
            0.5f,
        )
    }

    @Test
    fun `zoom keeps the point under the cursor fixed`() {
        // A page that overflows the window on both axes: with a page that fits there is nothing to pan,
        // so the clamp re-centres it — that is the behaviour asserted in the next test, not this one.
        val wide = 1400f
        val tall = 1200f
        val start = Viewport.centred(1f, wide, tall, viewW, viewH)
        val anchorX = 320f
        val anchorY = 210f
        val before = start.toPage(anchorX, anchorY)

        val zoomed = start.zoomBy(1.5f, anchorX, anchorY, wide, tall, viewW, viewH)
        val after = zoomed.toPage(anchorX, anchorY)

        assertEquals("zoom was applied", 1.5f, zoomed.zoom, 1e-4f)
        assertEquals("the page point under the cursor keeps its x", before.first, after.first, 0.01f)
        assertEquals("and its y", before.second, after.second, 0.01f)
    }

    @Test
    fun `zooming at the centre keeps the point under the centre fixed`() {
        val start = Viewport.centred(2f, pageW, pageH, viewW, viewH)
        val before = start.toPage(viewW / 2f, viewH / 2f)
        val zoomed = start.zoomTo(3f, pageW, pageH, viewW, viewH)
        val after = zoomed.toPage(viewW / 2f, viewH / 2f)
        assertEquals("the page point under the window centre keeps its x", before.first, after.first, 0.01f)
        assertEquals("and its y", before.second, after.second, 0.01f)
    }

    @Test
    fun `screen and page coordinates round-trip`() {
        val viewport = Viewport(1.7f, -120f, -60f).clamped(pageW, pageH, viewW, viewH)
        val (x, y) = viewport.toScreen(123.5f, 456.25f)
        val (backX, backY) = viewport.toPage(x, y)
        assertEquals(123.5f, backX, 1e-3f)
        assertEquals(456.25f, backY, 1e-3f)
    }

    @Test
    fun `zoom is clamped to the range the shell promises`() {
        val start = Viewport.centred(1f, pageW, pageH, viewW, viewH)
        // The limits are percentages of the fit width, which is the scale the readout calls 100 %.
        val fit = Viewport.fitWidthZoom(pageW, viewW)
        val tiny = start.zoomBy(0.01f, viewW / 2f, viewH / 2f, pageW, pageH, viewW, viewH)
        assertEquals("never smaller than 25%", fit * Viewport.MIN_ZOOM, tiny.zoom, 1e-4f)

        val huge = start.zoomBy(100f, viewW / 2f, viewH / 2f, pageW, pageH, viewW, viewH)
        assertEquals("never larger than 3 200%", fit * Viewport.MAX_ZOOM, huge.zoom, 1e-4f)
    }

    @Test
    fun `the window zooms far past 400 percent`() {
        // A stroke retouched by hand, a glyph, a symbol: 400 % was the ceiling and it was the wrong one.
        assertTrue("the deepest zoom is well past 400 %", Viewport.MAX_ZOOM >= 16f)
        val deep = Viewport.centred(1f, pageW, pageH, viewW, viewH).zoomTo(24f, pageW, pageH, viewW, viewH)
        assertTrue("a quarter of the page still lands", deep.zoom > 4f)
    }

    @Test
    fun `a page smaller than the window is centred and stays centred`() {
        val fitted = Viewport.fitZoom(pageW, pageH, viewW, viewH)
        val centred = Viewport.centred(fitted, pageW, pageH, viewW, viewH)
        assertTrue("the fitted page fits", centred.showsWholePage(pageW, pageH, viewW, viewH))
        assertEquals("centred horizontally", (viewW - pageW * fitted) / 2f, centred.offsetX, 0.01f)
        assertEquals("centred vertically", (viewH - pageH * fitted) / 2f, centred.offsetY, 0.01f)

        val dragged = centred.pannedBy(400f, 400f, pageW, pageH, viewW, viewH)
        assertEquals("dragging a fitted page does not move it", centred.offsetX, dragged.offsetX, 0.01f)
        assertEquals(centred.offsetY, dragged.offsetY, 0.01f)
    }

    @Test
    fun `a zoomed page cannot be dragged off the window`() {
        val zoomed = Viewport.centred(3f, pageW, pageH, viewW, viewH)
        val farRight = zoomed.pannedBy(10_000f, 10_000f, pageW, pageH, viewW, viewH)
        assertEquals("the page's left edge cannot pass the window's left edge", 0f, farRight.offsetX, 0.01f)
        assertEquals(0f, farRight.offsetY, 0.01f)

        val farLeft = zoomed.pannedBy(-10_000f, -10_000f, pageW, pageH, viewW, viewH)
        assertEquals(
            "the page's right edge cannot pass the window's right edge",
            viewW - pageW * 3f,
            farLeft.offsetX,
            0.01f,
        )
        assertEquals(viewH - pageH * 3f, farLeft.offsetY, 0.01f)
    }

    @Test
    fun `fit width fills the window horizontally and leaves the page scrollable vertically`() {
        val zoom = Viewport.fitWidthZoom(pageW, viewW)
        val width = pageW * zoom
        assertTrue("the page's width fills the usable window", width <= viewW && width > viewW * 0.85f)
        assertTrue("and its height does not fit", pageH * zoom > viewH)
    }

    /**
     * The reason `AUTO` exists: a sheet is shown whole, and the strip a lecture note is saved as is
     * read at its width. The tablet writes 850 × 2976 pt when a page is filled top to bottom, and fitting
     * that whole leaves 12 pt handwriting three pixels tall.
     */
    @Test
    fun `auto fit shows a sheet whole and reads a strip by its width`() {
        val sheetW = 595f
        val sheetH = 842f
        assertEquals("A4 is a sheet", FitMode.PAGE, FitMode.AUTO.resolve(sheetW, sheetH))
        assertEquals(
            "and its zoom is the whole-page fit",
            FitMode.PAGE.zoomFor(sheetW, sheetH, viewW, viewH),
            FitMode.AUTO.zoomFor(sheetW, sheetH, viewW, viewH),
        )

        val stripW = 850f
        val stripH = 2976f
        assertEquals("a lecture strip is fitted to its width", FitMode.WIDTH, FitMode.AUTO.resolve(stripW, stripH))
        val zoom = FitMode.AUTO.zoomFor(stripW, stripH, viewW, viewH)!!
        assertEquals("which is the width fit", Viewport.fitWidthZoom(stripW, viewW), zoom, 1e-4f)
        assertTrue("and the writing stays legible at $zoom", zoom > 0.6f)
        assertTrue("the whole fit would have been a third of that", FitMode.PAGE.zoomFor(stripW, stripH, viewW, viewH)!! < zoom / 2f)

        assertEquals(
            "asking for the whole sheet still means the whole sheet",
            FitMode.PAGE,
            FitMode.PAGE.resolve(stripW, stripH),
        )
    }

    /** A wide page is not a strip: the ratio only answers "is it much taller than it is wide". */
    @Test
    fun `a page wider than it is tall is never a strip`() {
        assertEquals(FitMode.PAGE, FitMode.AUTO.resolve(1200f, 700f))
        assertEquals(FitMode.PAGE, FitMode.AUTO.resolve(0f, 0f))
    }

    @Test
    fun `fit modes report the zoom they imply`() {
        assertEquals(FitMode.WIDTH, FitMode.WIDTH)
        val pageZoom = FitMode.PAGE.zoomFor(pageW, pageH, viewW, viewH)!!
        val widthZoom = FitMode.WIDTH.zoomFor(pageW, pageH, viewW, viewH)!!
        assertTrue("fit page is the smaller of the two", pageZoom < widthZoom)
        assertEquals("no mode means the user's own zoom", null, FitMode.NONE.zoomFor(pageW, pageH, viewW, viewH))
    }

    @Test
    fun `clamped and inChrome preserve four-sided desk margin when overflowing`() {
        val margin = com.mobixournal.desktop.sheet.PAGE_MARGIN_DP
        val top = Viewport(zoom = 1f, offsetX = 500f, offsetY = 500f)
            .inChrome(com.mobixournal.desktop.sheet.ChromeInset.NONE, pageW, pageH, viewW, viewH, margin = margin)
        assertEquals("fits horizontally with margins, so centred", (viewW - pageW) / 2f, top.offsetX, 0.01f)
        assertEquals("top edge stops at desk margin", margin, top.offsetY, 0.01f)

        val bottom = Viewport(zoom = 1f, offsetX = -500f, offsetY = -500f)
            .clamped(pageW, pageH, viewW, viewH, margin = margin)
        assertEquals("bottom edge stops at desk margin", viewH - pageH - margin, bottom.offsetY, 0.01f)
    }
}
