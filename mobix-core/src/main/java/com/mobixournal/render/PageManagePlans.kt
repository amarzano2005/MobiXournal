package com.mobixournal.render

import com.mobixournal.design.ReorderMath

/** Which operation **Manage pages** is currently asking to perform. */
enum class PageManageMode { MOVE, DELETE }

/** Unambiguous destination for a [PageManageMode.MOVE] operation. */
enum class PageMoveDestination { AT_START, BEFORE_PAGE, AFTER_PAGE, AT_END }

/**
 * Editable state of the **Manage pages** dialog on both shells.
 *
 * Unlike the old separate `first`/`last`/`target` fields, [pages] accepts the same range syntax as
 * Import PDF (`3-5`, `2, 4-6`), and [destination] + [anchorPage] only appear in [PageManageMode.MOVE].
 */
data class PageManageRequest(
    val mode: PageManageMode = PageManageMode.MOVE,
    val pages: String = "",
    val destination: PageMoveDestination = PageMoveDestination.AT_START,
    val anchorPage: String = "",
)

/** Result of evaluating a [PageManageRequest] against a document of `pageCount` pages. */
sealed interface PageManageOutcome {
    val selected: List<Int>

    data class ReadyMove(
        override val selected: List<Int>,
        val targetIndex: Int,
        val previewOrder: List<Int>,
        val summary: String,
    ) : PageManageOutcome

    data class ReadyDelete(
        override val selected: List<Int>,
        val remainingCount: Int,
        val summary: String,
    ) : PageManageOutcome

    data class Refused(
        override val selected: List<Int>,
        val message: String,
    ) : PageManageOutcome
}

/** One entry in the compact miniature sheet preview strip. */
sealed interface PagePreviewSlot {
    data class Sheet(val pageIndex: Int) : PagePreviewSlot
    data object Ellipsis : PagePreviewSlot
}

/**
 * Pure validation, preview ordering, and formatting rules for the **Manage pages** dialog.
 *
 * Shared by Android and Windows desktop so both shells agree on range parsing, destination clamping,
 * refusal messages, and live page-order previews.
 */
object PageManagePlans {

    /**
     * Initial state when opening Manage pages on [current] (0-based) of [pageCount] pages.
     *
     * Opening from page 1 proposes [PageMoveDestination.AT_END] rather than [PageMoveDestination.AT_START]
     * so the dialog never opens already showing a no-op refusal on multi-page documents.
     */
    fun opening(pageCount: Int, current: Int): PageManageRequest {
        val at = (current + 1).coerceIn(1, pageCount.coerceAtLeast(1))
        val atFirst = at == 1 && pageCount > 1
        return PageManageRequest(
            mode = PageManageMode.MOVE,
            pages = "$at",
            destination = if (atFirst) PageMoveDestination.AT_END else PageMoveDestination.AT_START,
            anchorPage = if (atFirst) "$pageCount" else "1",
        )
    }

    /** Toggles 0-based [pageIndex] inside [request]'s `pages` expression. */
    fun togglePage(request: PageManageRequest, pageIndex: Int, pageCount: Int): PageManageRequest {
        if (pageIndex !in 0 until pageCount) return request
        val current = PageRanges.selection(request.pages, pageCount).indices().orEmpty()
        val updated = ImportPageSelection.toggle(current, pageIndex)
        return request.copy(pages = ImportPageSelection.text(updated))
    }

    /** Evaluates [request] against [pageCount] into a ready move/delete plan or a clear refusal. */
    fun evaluate(request: PageManageRequest, pageCount: Int): PageManageOutcome {
        val parsed = PageRanges.selection(request.pages, pageCount)
        if (parsed is PageRangePlan.Invalid) {
            return PageManageOutcome.Refused(emptyList(), parsed.message)
        }
        val selected = parsed.indices().orEmpty()
        return when (request.mode) {
            PageManageMode.DELETE -> evaluateDelete(selected, pageCount)
            PageManageMode.MOVE -> evaluateMove(request, selected, pageCount)
        }
    }

    private fun evaluateDelete(selected: List<Int>, pageCount: Int): PageManageOutcome {
        if (selected.size >= pageCount) {
            return PageManageOutcome.Refused(selected, "Cannot delete every page \u2014 at least 1 page must remain.")
        }
        val remaining = pageCount - selected.size
        val unit = if (remaining == 1) "page" else "pages"
        return PageManageOutcome.ReadyDelete(
            selected = selected,
            remainingCount = remaining,
            summary = "Deletes ${formatSelection(selected)} \u00b7 $remaining $unit remain \u00b7 PDF untouched.",
        )
    }

    private fun evaluateMove(
        request: PageManageRequest,
        selected: List<Int>,
        pageCount: Int,
    ): PageManageOutcome {
        if (selected.size >= pageCount) {
            return PageManageOutcome.Refused(selected, "All pages are selected \u2014 nothing to reorder.")
        }
        val selectedSet = selected.toSet()
        val rest = (0 until pageCount).filterNot { it in selectedSet }
        val targetIndex: Int
        val wherePhrase: String
        when (request.destination) {
            PageMoveDestination.AT_START -> {
                targetIndex = 0
                wherePhrase = "to the start"
            }
            PageMoveDestination.AT_END -> {
                targetIndex = rest.size
                wherePhrase = "to the end"
            }
            PageMoveDestination.BEFORE_PAGE, PageMoveDestination.AFTER_PAGE -> {
                val anchor = request.anchorPage.trim().toIntOrNull()
                if (anchor == null || anchor !in 1..pageCount) {
                    return PageManageOutcome.Refused(selected, "Enter a target page between 1 and $pageCount.")
                }
                val anchorIndex = anchor - 1
                if (anchorIndex in selectedSet) {
                    return PageManageOutcome.Refused(selected, "Page $anchor is in the selection \u2014 pick another page.")
                }
                val posInRest = rest.indexOf(anchorIndex)
                val before = request.destination == PageMoveDestination.BEFORE_PAGE
                targetIndex = if (before) posInRest else posInRest + 1
                wherePhrase = if (before) "before page $anchor" else "after page $anchor"
            }
        }
        val previewOrder = ReorderMath.moveGroup(pageCount, selectedSet, targetIndex)
        if (previewOrder == (0 until pageCount).toList()) {
            return PageManageOutcome.Refused(selected, "Selected pages are already in that position.")
        }
        return PageManageOutcome.ReadyMove(
            selected = selected,
            targetIndex = targetIndex,
            previewOrder = previewOrder,
            summary = "Moves ${formatSelection(selected)} $wherePhrase:",
        )
    }

    /** Formats a sorted list of 0-based indices into a human-readable phrase (`page 3` or `pages 2, 4–6`). */
    fun formatSelection(indices: List<Int>): String {
        if (indices.isEmpty()) return ""
        if (indices.size == 1) return "page ${indices.first() + 1}"
        return "pages ${ImportPageSelection.text(indices).replace('-', '\u2013').replace(",", ", ")}"
    }

    /**
     * Windows [order] down to at most [maxVisible] visible sheet slots, keeping the first page, last page,
     * and a contiguous slice centered on [highlight], inserting [PagePreviewSlot.Ellipsis] across gaps.
     */
    fun previewWindow(
        order: List<Int>,
        highlight: Set<Int>,
        maxVisible: Int = 10,
    ): List<PagePreviewSlot> {
        if (order.isEmpty()) return emptyList()
        val limit = maxVisible.coerceAtLeast(3)
        if (order.size <= limit) return order.map { PagePreviewSlot.Sheet(it) }
        val innerBudget = (limit - 2).coerceAtLeast(1)
        val focusPositions = order.indices.filter { order[it] in highlight }
        val center = if (focusPositions.isEmpty()) order.size / 2 else (focusPositions.first() + focusPositions.last()) / 2
        val maxStart = (order.size - 1 - innerBudget).coerceAtLeast(1)
        val start = (center - innerBudget / 2).coerceIn(1, maxStart)
        val end = (start + innerBudget - 1).coerceAtMost(order.lastIndex - 1)
        val result = ArrayList<PagePreviewSlot>(limit + 2)
        result += PagePreviewSlot.Sheet(order.first())
        if (start > 1) result += PagePreviewSlot.Ellipsis
        for (pos in start..end) result += PagePreviewSlot.Sheet(order[pos])
        if (end < order.lastIndex - 1) result += PagePreviewSlot.Ellipsis
        result += PagePreviewSlot.Sheet(order.last())
        return result
    }
}
