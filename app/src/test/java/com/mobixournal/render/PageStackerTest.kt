package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageStackerTest {

    private fun page(w: Double, h: Double) =
        Page(w, h, Background.Solid(0xFFFFFFFF.toInt(), "plain"), listOf(Layer(emptyList())))

    // Two 100x200pt pages in a 100px-wide view (scale 1.0) with a 10px gap.
    private val layout = PageStacker.stack(listOf(page(100.0, 200.0), page(100.0, 200.0)), 100, 10f)

    @Test fun stacksPagesTopToBottomWithGaps() {
        assertEquals(2, layout.boxes.size)
        assertEquals(0f, layout.boxes[0].topPx, 1e-4f) // the page starts at the content's top
        assertEquals(200f, layout.boxes[0].heightPx, 1e-4f)
        assertEquals(210f, layout.boxes[1].topPx, 1e-4f) // page + gap
        assertEquals(420f, layout.totalHeightPx, 1e-4f) // 2 pages + 1 gap + the trailing gap
        assertEquals(1f, layout.boxes[0].scale, 1e-4f)
    }

    @Test fun pageAtMapsContentYToItsBand() {
        assertEquals(0, layout.pageAt(5f)!!.index) // the first page is flush with the content's top
        assertEquals(0, layout.pageAt(50f)!!.index)
        assertNull("inter-page gap has no page", layout.pageAt(205f))
        assertEquals(1, layout.pageAt(300f)!!.index)
    }

    @Test fun visibleClipsToScrollWindow() {
        val onlyFirst = layout.visible(scrollY = 0f, viewHeightPx = 100f)
        assertEquals(listOf(0), onlyFirst.map { it.index })
        val both = layout.visible(scrollY = 150f, viewHeightPx = 200f)
        assertEquals(listOf(0, 1), both.map { it.index })
    }

    @Test fun emptyOrZeroWidthIsSafe() {
        assertTrue(PageStacker.stack(emptyList(), 100, 10f).boxes.isEmpty())
        assertTrue(PageStacker.stack(listOf(page(100.0, 200.0)), 0, 10f).boxes.isEmpty())
    }

    @Test fun defaultZoomFitsWidthAndPageStartsAtLeftZero() {
        val box = layout.boxes[0]
        assertEquals(1f, box.scale, 1e-4f)
        assertEquals(100f, box.widthPx, 1e-4f)
        assertEquals(0f, box.leftPx, 1e-4f) // fits exactly, so no centring offset
        assertEquals(100f, layout.contentWidthPx, 1e-4f)
    }

    @Test fun zoomScalesPagesAndWidensContent() {
        val zoomed = PageStacker.stack(listOf(page(100.0, 200.0)), 100, 10f, zoom = 2f)
        val box = zoomed.boxes[0]
        assertEquals(2f, box.scale, 1e-4f)
        assertEquals(200f, box.widthPx, 1e-4f) // twice as wide as the 100px view
        assertEquals(200f, zoomed.contentWidthPx, 1e-4f)
        assertEquals(0f, box.leftPx, 1e-4f) // widest page anchors the content band
    }

    @Test fun pagesSitOneBelowTheOther() {
        val stack = PageStacker.stack(List(3) { page(100.0, 200.0) }, 100, 10f)
        assertEquals(0f, stack.boxes[0].topPx, 1e-4f)
        assertEquals(210f, stack.boxes[1].topPx, 1e-4f) // page + gap
        assertEquals(420f, stack.boxes[2].topPx, 1e-4f)
        assertEquals(630f, stack.totalHeightPx, 1e-4f) // three pages, three gaps
        assertEquals(0, stack.pageAt(50f, 100f)!!.index)
        assertEquals(1, stack.pageAt(50f, 250f)!!.index)
        assertNull("the gap between two pages has no page", stack.pageAt(50f, 205f))
        // nearestPage resolves a probe beside a page to that page, so the viewport centre works.
        assertEquals(1, stack.nearestPage(2f, 250f)!!.index)
        // Probes in gaps or outside top/bottom margins resolve to the nearest page instead of null.
        assertEquals(0, stack.nearestPage(50f, -20f)!!.index)
        assertEquals(0, stack.nearestPage(50f, 204f)!!.index)
        assertEquals(1, stack.nearestPage(50f, 206f)!!.index)
        assertEquals(2, stack.nearestPage(50f, 999f)!!.index)
    }

    @Test fun nearestPageInGapSkipsThousandsOfOtherPages() {
        val stack = PageStacker.stack(List(10_000) { page(100.0, 200.0) }, 100, 10f)
        // Gap between page 9000 (1890000..1890200) and page 9001 (1890210..1890410).
        assertEquals(9000, stack.nearestPage(50f, 1_890_204f)!!.index)
        assertTrue(stack.examinedBoxes <= 2)
        assertEquals(9001, stack.nearestPage(50f, 1_890_206f)!!.index)
        assertTrue(stack.examinedBoxes <= 2)
    }

    @Test fun zoomedOutPageIsCentredInTheViewWidth() {
        val out = PageStacker.stack(listOf(page(100.0, 200.0)), 100, 10f, zoom = 0.5f)
        val box = out.boxes[0]
        assertEquals(50f, box.widthPx, 1e-4f)
        assertEquals(100f, out.contentWidthPx, 1e-4f) // view width, since the page is narrower
        assertEquals(25f, box.leftPx, 1e-4f) // (100 - 50) / 2, centred
    }
    @Test fun viewportLookupSkipsThousandsOfOtherPages() {
        val stack = PageStacker.stack(List(10_000) { page(100.0, 200.0) }, 100, 10f)
        assertEquals(9000, stack.pageAt(50f, 1_890_001f)!!.index)
        assertTrue(stack.examinedBoxes <= 1)
        assertEquals(listOf(9000), stack.visible(1_890_001f, 100f).map { it.index })
        assertTrue(stack.examinedBoxes <= 1)
    }
    @Test fun indexedBandsMatchLinearLookupForOverlapsAndSideBySidePages() {
        val source = object : com.mobixournal.format.mobix.PageSource {
            override val pageCount = 4
            override fun pageId(index: Int): String? = null
            override fun page(index: Int): Page = error("lookup must not decode pages")
        }
        val boxes = listOf(
            PageBox(0, 100f, 0f, 100f, 200f, 1f, source),
            PageBox(1, 0f, 0f, 100f, 150f, 1f, source),
            PageBox(2, 0f, 110f, 100f, 150f, 1f, source),
            PageBox(3, 400f, 0f, 100f, 100f, 1f, source),
        )
        val layout = StackedLayout(boxes, 500f, 210f)
        for (y in -10..510 step 10) {
            val fy = y.toFloat()
            assertEquals(boxes.firstOrNull { fy >= it.topPx && fy < it.bottomPx }, layout.pageAt(fy))
            assertEquals(boxes.filter { it.bottomPx > fy && it.topPx < fy + 40 }, layout.visible(fy, 40f))
            for (x in -10..220 step 20) {
                assertEquals(boxes.firstOrNull { it.contains(x.toFloat(), fy) }, layout.pageAt(x.toFloat(), fy))
            }
        }
    }
}
