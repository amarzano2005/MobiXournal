package com.mobixournal.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The floating selection bar's placement is pure geometry, so it is pinned here rather than left to
 * a device pass: a bar that clips off an edge or lands under the tab strip is exactly the kind of
 * thing a screenshot on one screen size would miss.
 *
 * The **default is below** the selection — the bar reads as the controls *of* the thing selected —
 * and it moves above only when the canvas ends below it.
 */
class SelectionActionAnchorTest {

    private val canvas = IntSize(1080, 1920)
    private val bar = IntSize(600, 100)
    private val gap = 10
    private val margin = 8

    private fun offset(anchorX: Float, top: Float, bottom: Float) = selectionBarOffset(
        anchorX = anchorX,
        selectionTop = top,
        selectionBottom = bottom,
        barSize = bar,
        canvasSize = canvas,
        gapPx = gap,
        marginPx = margin,
    )

    @Test
    fun `sits centred below the selection when there is room`() {
        // Selection spans y 800..1000, centred at x 540: bar centred under it, just past the bottom edge.
        assertEquals(IntOffset(240, 1010), offset(anchorX = 540f, top = 800f, bottom = 1000f))
    }

    @Test
    fun `moves above the selection when the canvas ends below it`() {
        // A bar below would sit at 1900, past the last legal row (1920 - 100 - 8); it goes above the
        // top edge instead: 1700 - 100 - 10.
        assertEquals(IntOffset(240, 1590), offset(anchorX = 540f, top = 1700f, bottom = 1890f))
    }

    @Test
    fun `stays clear of the left edge`() {
        // Centred would be x -250; clamped to the margin.
        assertEquals(IntOffset(8, 1010), offset(anchorX = 50f, top = 800f, bottom = 1000f))
    }

    @Test
    fun `stays clear of the right edge`() {
        // Centred would be x 770; the widest legal x is 1080 - 600 - 8.
        assertEquals(IntOffset(472, 1010), offset(anchorX = 1070f, top = 800f, bottom = 1000f))
    }

    @Test
    fun `is pulled inside the bottom edge when neither side has room`() {
        val short = IntSize(1080, 400)
        val offset = selectionBarOffset(
            anchorX = 540f,
            selectionTop = 100f,
            selectionBottom = 380f,
            barSize = bar,
            canvasSize = short,
            gapPx = gap,
            marginPx = margin,
        )
        // Below (390) and above (-10) both miss a 400px canvas; it stays under the selection, pulled
        // up to the last legal row (400 - 100 - 8) rather than jumping to the top of the canvas.
        assertEquals(IntOffset(240, 292), offset)
    }

    @Test
    fun `with nothing selected it takes the page-level spot at the bottom centre`() {
        // The paste-only bar: no selection to hang on, so the bottom edge is passed as "below" and the
        // bar lands just inside it — centred, and in the same pill the selection bar uses.
        assertEquals(IntOffset(240, 1810), offset(anchorX = 540f, top = 1920f, bottom = 1920f))
    }

    @Test
    fun `parks at the margin before the bar has been measured`() {
        val offset = selectionBarOffset(
            anchorX = 540f,
            selectionTop = 800f,
            selectionBottom = 1000f,
            barSize = IntSize.Zero,
            canvasSize = canvas,
            gapPx = gap,
            marginPx = margin,
        )
        assertEquals(IntOffset(8, 8), offset)
    }

    @Test
    fun `respects safe insets on all four edges`() {
        // Left edge inset = 120, top = 80, right = 100, bottom = 90.
        val leftClamped = selectionBarOffset(
            anchorX = 50f, selectionTop = 20f, selectionBottom = 40f,
            barSize = bar, canvasSize = canvas, gapPx = gap, marginPx = margin,
            safeLeftPx = 120, safeTopPx = 80, safeRightPx = 100, safeBottomPx = 90,
        )
        // minX = 120 + 8 = 128, below = 50 -> clamped to minY = 80 + 8 = 88.
        assertEquals(IntOffset(128, 88), leftClamped)

        val rightBottomClamped = selectionBarOffset(
            anchorX = 1070f, selectionTop = 1800f, selectionBottom = 1890f,
            barSize = bar, canvasSize = canvas, gapPx = gap, marginPx = margin,
            safeLeftPx = 120, safeTopPx = 80, safeRightPx = 100, safeBottomPx = 90,
        )
        // maxX = 1080 - 100 - 600 - 8 = 372, below = 1900 > maxY (1722), flips above = 1800 - 100 - 10 = 1690.
        assertEquals(IntOffset(372, 1690), rightBottomClamped)
    }
}
