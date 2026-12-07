package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageManagePlansTest {

    @Test
    fun `opening from page 1 proposes moving to end so it starts valid`() {
        val openFirst = PageManagePlans.opening(pageCount = 6, current = 0)
        assertEquals(PageManageMode.MOVE, openFirst.mode)
        assertEquals("1", openFirst.pages)
        assertEquals(PageMoveDestination.AT_END, openFirst.destination)
        assertTrue(PageManagePlans.evaluate(openFirst, 6) is PageManageOutcome.ReadyMove)

        val openMiddle = PageManagePlans.opening(pageCount = 6, current = 2)
        assertEquals("3", openMiddle.pages)
        assertEquals(PageMoveDestination.AT_START, openMiddle.destination)
        assertTrue(PageManagePlans.evaluate(openMiddle, 6) is PageManageOutcome.ReadyMove)
    }

    @Test
    fun `move supports non-contiguous pages and before or after destinations`() {
        val before = PageManagePlans.evaluate(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "2, 4-5",
                destination = PageMoveDestination.BEFORE_PAGE,
                anchorPage = "6",
            ),
            pageCount = 6,
        ) as PageManageOutcome.ReadyMove
        assertEquals(listOf(1, 3, 4), before.selected)
        assertEquals(listOf(0, 2, 1, 3, 4, 5), before.previewOrder)
        assertEquals("Moves pages 2, 4, 5 before page 6:", before.summary)

        val after = PageManagePlans.evaluate(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "1-2",
                destination = PageMoveDestination.AFTER_PAGE,
                anchorPage = "5",
            ),
            pageCount = 5,
        ) as PageManageOutcome.ReadyMove
        assertEquals(listOf(2, 3, 4, 0, 1), after.previewOrder)
        assertEquals("Moves pages 1, 2 after page 5:", after.summary)
    }

    @Test
    fun `move refuses anchor inside selection and already-in-place moves`() {
        val inSelection = PageManagePlans.evaluate(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "2-4",
                destination = PageMoveDestination.BEFORE_PAGE,
                anchorPage = "3",
            ),
            pageCount = 6,
        ) as PageManageOutcome.Refused
        assertEquals("Page 3 is in the selection \u2014 pick another page.", inSelection.message)

        val alreadyAtStart = PageManagePlans.evaluate(
            PageManageRequest(
                mode = PageManageMode.MOVE,
                pages = "1-2",
                destination = PageMoveDestination.AT_START,
            ),
            pageCount = 6,
        ) as PageManageOutcome.Refused
        assertEquals("Selected pages are already in that position.", alreadyAtStart.message)
    }

    @Test
    fun `delete reports remaining pages and refuses deleting whole document`() {
        val ok = PageManagePlans.evaluate(
            PageManageRequest(mode = PageManageMode.DELETE, pages = "2, 4-6"),
            pageCount = 10,
        ) as PageManageOutcome.ReadyDelete
        assertEquals(listOf(1, 3, 4, 5), ok.selected)
        assertEquals(6, ok.remainingCount)
        assertEquals("Deletes pages 2, 4\u20136 \u00b7 6 pages remain \u00b7 PDF untouched.", ok.summary)

        val refused = PageManagePlans.evaluate(
            PageManageRequest(mode = PageManageMode.DELETE, pages = "1-4"),
            pageCount = 4,
        ) as PageManageOutcome.Refused
        assertEquals("Cannot delete every page \u2014 at least 1 page must remain.", refused.message)
    }

    @Test
    fun `togglePage adds and removes indices using ImportPageSelection formatting`() {
        val start = PageManageRequest(pages = "3-5")
        val added = PageManagePlans.togglePage(start, pageIndex = 1, pageCount = 10)
        assertEquals("2-5", added.pages)
        val removed = PageManagePlans.togglePage(added, pageIndex = 3, pageCount = 10)
        assertEquals("2,3,5", removed.pages)
    }

    @Test
    fun `previewWindow keeps endpoints and focus for long documents`() {
        val order = (0 until 20).toList()
        val slots = PageManagePlans.previewWindow(order, highlight = setOf(10, 11), maxVisible = 8)
        assertEquals(PagePreviewSlot.Sheet(0), slots.first())
        assertEquals(PagePreviewSlot.Sheet(19), slots.last())
        assertTrue(PagePreviewSlot.Ellipsis in slots)
        assertTrue(PagePreviewSlot.Sheet(10) in slots)
        assertTrue(PagePreviewSlot.Sheet(11) in slots)
    }
}
