package com.mobixournal.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SplitLayoutTest {

    @Test
    fun `fraction is clamped so neither pane can disappear`() {
        assertEquals(SPLIT_MIN_FRACTION, clampSplitFraction(0f), EPSILON)
        assertEquals(1f - SPLIT_MIN_FRACTION, clampSplitFraction(1f), EPSILON)
        assertEquals(0.5f, clampSplitFraction(0.5f), EPSILON)
        assertEquals(0.5f, clampSplitFraction(SPLIT_EVEN_FRACTION), EPSILON)
    }

    @Test
    fun `a NaN fraction falls back to the balanced split`() {
        assertEquals(SPLIT_EVEN_FRACTION, clampSplitFraction(Float.NaN), EPSILON)
    }

    @Test
    fun `dragging right grows the first pane by the distance crossed`() {
        assertEquals(0.6f, splitFractionAfterDrag(0.5f, 100f, 1_000f), EPSILON)
        assertEquals(0.35f, splitFractionAfterDrag(0.5f, -150f, 1_000f), EPSILON)
    }

    @Test
    fun `drag distance is accumulated from the start of the gesture`() {
        // Ten 10 px deltas are one 100 px drag, not ten percentages of a stale fraction.
        assertEquals(0.6f, splitFractionAfterDrag(0.5f, 10f * 10, 1_000f), EPSILON)
    }

    @Test
    fun `a drag past either edge stops at the minimum`() {
        assertEquals(
            1f - SPLIT_MIN_FRACTION,
            splitFractionAfterDrag(0.5f, 10_000f, 1_000f),
            EPSILON,
        )
        assertEquals(
            SPLIT_MIN_FRACTION,
            splitFractionAfterDrag(0.5f, -10_000f, 1_000f),
            EPSILON,
        )
    }

    @Test
    fun `a zero or negative width cannot divide by zero`() {
        val still = splitFractionAfterDrag(0.5f, 0f, 0f)
        assertFalse(still.isNaN())
        assertEquals(0.5f, still, EPSILON)

        val clamped = splitFractionAfterDrag(0.5f, 1_000f, 0f)
        assertFalse(clamped.isNaN())
        assertEquals(1f - SPLIT_MIN_FRACTION, clamped, EPSILON)
    }

    @Test
    fun `the panes and the handle tile the whole width`() {
        for (fraction in listOf(0.15f, 0.3f, 0.5f, 0.72f, 0.85f)) {
            val (first, second) = splitPaneSpans(1_600f, fraction, 56f)
            assertEquals(1_600f, first + 56f + second, EPSILON)
        }
    }

    @Test
    fun `the divider is centred where the fraction says`() {
        val (first, _) = splitPaneSpans(1_600f, 0.5f, 56f)
        assertEquals(800f, first + 28f, EPSILON)
        val (shifted, _) = splitPaneSpans(1_600f, 0.6f, 56f)
        assertEquals(960f, shifted + 28f, EPSILON)
    }

    @Test
    fun `the divider moves exactly as far as the finger drags`() {
        val total = 1_600f
        val handle = 56f
        val start = 0.5f
        val (startFirst, _) = splitPaneSpans(total, start, handle)
        for (drag in listOf(-200f, -60f, 0f, 45f, 260f)) {
            val moved = splitFractionAfterDrag(start, drag, total)
            val (movedFirst, _) = splitPaneSpans(total, moved, handle)
            assertEquals(drag, movedFirst - startFirst, EPSILON)
        }
    }

    @Test
    fun `a width narrower than the handle never yields a negative pane`() {
        val (first, second) = splitPaneSpans(12f, 0.5f, 56f)
        assertEquals(0f, first, EPSILON)
        assertEquals(0f, second, EPSILON)
    }

    @Test
    fun `snapSplitFraction snaps near thirds and even split only within threshold`() {
        assertEquals(1f / 3f, snapSplitFraction(0.33f), EPSILON)
        assertEquals(0.5f, snapSplitFraction(0.51f), EPSILON)
        assertEquals(2f / 3f, snapSplitFraction(0.66f), EPSILON)
        assertEquals(0.42f, snapSplitFraction(0.42f), EPSILON)
        assertEquals(SPLIT_MIN_FRACTION, snapSplitFraction(0f), EPSILON)
        assertEquals(1f - SPLIT_MIN_FRACTION, snapSplitFraction(1f), EPSILON)
    }

    @Test
    fun `workspace split produces identical panes at 50-50 excluding rail and sidebar`() {
        val total = 1_140f
        val rail = 64f
        val sidebar = 320f
        val handle = SPLIT_HANDLE_WIDTH.value
        val workspaceNoSidebar = total - rail
        val (leftA, rightA) = splitPaneSpans(workspaceNoSidebar, SPLIT_EVEN_FRACTION, handle)
        assertEquals(leftA, rightA, EPSILON)
        assertEquals(workspaceNoSidebar, leftA + handle + rightA, EPSILON)

        val workspaceWithSidebar = total - rail - sidebar
        val (leftB, rightB) = splitPaneSpans(workspaceWithSidebar, SPLIT_EVEN_FRACTION, handle)
        assertEquals(leftB, rightB, EPSILON)
        assertEquals(workspaceWithSidebar, leftB + handle + rightB, EPSILON)
    }

    @Test
    fun `computePane0StandInRect anchors top when unscrolled across open and close`() {
        val capturedW = 1000f
        val capturedH = 600f
        val extraBottom = 400f
        val totalH = 720f

        val atStart = computePane0StandInRect(
            capturedUsableW = capturedW,
            capturedUsableH = capturedH,
            extraTopPx = 0f,
            extraBottomPx = extraBottom,
            centerVerticalAnchor = false,
            liveUsableW = 1000f,
            liveTopPx = 90f,
            totalHeightPx = totalH,
        )
        assertEquals(0f, atStart.left, EPSILON)
        assertEquals(1000f, atStart.right, EPSILON)
        assertEquals(90f, atStart.top, EPSILON)
        assertEquals(1090f, atStart.bottom, EPSILON)

        val atMid = computePane0StandInRect(
            capturedUsableW = capturedW,
            capturedUsableH = capturedH,
            extraTopPx = 0f,
            extraBottomPx = extraBottom,
            centerVerticalAnchor = false,
            liveUsableW = 750f,
            liveTopPx = 87f,
            totalHeightPx = totalH,
        )
        assertEquals(0f, atMid.left, EPSILON)
        assertEquals(750f, atMid.right, EPSILON)
        assertEquals(87f, atMid.top, EPSILON)
        assertEquals(87f + 1000f * 0.75f, atMid.bottom, EPSILON)

        val atEnd = computePane0StandInRect(
            capturedUsableW = capturedW,
            capturedUsableH = capturedH,
            extraTopPx = 0f,
            extraBottomPx = extraBottom,
            centerVerticalAnchor = false,
            liveUsableW = 500f,
            liveTopPx = 84f,
            totalHeightPx = totalH,
        )
        assertEquals(0f, atEnd.left, EPSILON)
        assertEquals(500f, atEnd.right, EPSILON)
        assertEquals(84f, atEnd.top, EPSILON)
        assertEquals(84f + 1000f * 0.5f, atEnd.bottom, EPSILON)
    }

    @Test
    fun `computePane0StandInRect preserves vertical center when scrolled`() {
        val capturedW = 1000f
        val capturedH = 600f
        val extraTop = 300f
        val extraBottom = 300f
        val totalH = 720f

        for ((liveW, liveTop) in listOf(1000f to 90f, 750f to 87f, 500f to 84f)) {
            val rect = computePane0StandInRect(
                capturedUsableW = capturedW,
                capturedUsableH = capturedH,
                extraTopPx = extraTop,
                extraBottomPx = extraBottom,
                centerVerticalAnchor = true,
                liveUsableW = liveW,
                liveTopPx = liveTop,
                totalHeightPx = totalH,
            )
            val expectedCenter = liveTop + (totalH - liveTop) / 2f
            val actualCenter = (rect.top + rect.bottom) / 2f
            assertEquals(expectedCenter, actualCenter, EPSILON)
            assertEquals(liveW, rect.right - rect.left, EPSILON)
        }
    }

    private companion object {
        const val EPSILON = 0.0001f
    }
}
