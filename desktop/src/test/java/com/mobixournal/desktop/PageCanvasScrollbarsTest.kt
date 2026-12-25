package com.mobixournal.desktop

import com.mobixournal.desktop.sheet.offsetForThumbDelta
import com.mobixournal.desktop.sheet.offsetForTrackClick
import com.mobixournal.desktop.sheet.scrollbarThumbMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCanvasScrollbarsTest {

    @Test
    fun `returns null when content fits inside viewport with margins`() {
        assertNull(
            scrollbarThumbMetrics(
                offset = 0f,
                contentDp = 500f,
                viewDp = 600f,
                trackLengthPx = 600f,
                minThumbPx = 28f,
                marginDp = 32f,
            ),
        )
    }

    @Test
    fun `computes proportional thumb and maps start middle and end offsets`() {
        val margin = 32f
        val start = scrollbarThumbMetrics(
            offset = 32f,
            contentDp = 1200f,
            viewDp = 600f,
            trackLengthPx = 600f,
            minThumbPx = 28f,
            marginDp = margin,
        )
        assertNotNull(start)
        assertEquals(0f, start!!.startPx, 0.01f)
        assertTrue("thumb length is proportional and above min", start.lengthPx > 200f && start.lengthPx < 350f)

        val endOffset = 600f - 1200f - margin
        val end = scrollbarThumbMetrics(
            offset = endOffset,
            contentDp = 1200f,
            viewDp = 600f,
            trackLengthPx = 600f,
            minThumbPx = 28f,
            marginDp = margin,
        )!!
        assertEquals(600f - end.lengthPx, end.startPx, 0.01f)

        val midOffset = (32f + endOffset) / 2f
        val mid = scrollbarThumbMetrics(
            offset = midOffset,
            contentDp = 1200f,
            viewDp = 600f,
            trackLengthPx = 600f,
            minThumbPx = 28f,
            marginDp = margin,
        )!!
        assertEquals((600f - mid.lengthPx) / 2f, mid.startPx, 0.5f)
    }

    @Test
    fun `respects minimum thumb length for extreme zoom levels`() {
        val thumb = scrollbarThumbMetrics(
            offset = 0f,
            contentDp = 50_000f,
            viewDp = 600f,
            trackLengthPx = 600f,
            minThumbPx = 28f,
            marginDp = 32f,
        )!!
        assertEquals(28f, thumb.lengthPx, 0.01f)
    }

    @Test
    fun `thumb drag and track click clamp inside legal viewport range`() {
        val thumb = scrollbarThumbMetrics(
            offset = 32f,
            contentDp = 1200f,
            viewDp = 600f,
            trackLengthPx = 600f,
            minThumbPx = 28f,
            marginDp = 32f,
        )!!
        val draggedDown = offsetForThumbDelta(32f, thumb.trackLengthPx - thumb.lengthPx, thumb)
        assertEquals(thumb.range.start, draggedDown, 0.05f)
        val clampedHigh = offsetForThumbDelta(32f, -500f, thumb)
        assertEquals(thumb.range.endInclusive, clampedHigh, 0.05f)
        val clampedLow = offsetForTrackClick(10_000f, thumb)
        assertEquals(thumb.range.start, clampedLow, 0.05f)
        val clickedStart = offsetForTrackClick(0f, thumb)
        assertEquals(thumb.range.endInclusive, clickedStart, 0.05f)
    }
}
