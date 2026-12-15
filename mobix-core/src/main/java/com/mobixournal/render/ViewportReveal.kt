package com.mobixournal.render

/**
 * Shared "bring a newly inserted element into view" arithmetic used by both shells.
 *
 * Each shell maps its viewport to a page-space visible interval and calls [revealAxis]; the returned
 * value moves that interval in the same units. A fully visible element stays put, a clipped element
 * moves just enough to clear the nearest edge, and an element larger than the viewport is shown from
 * its start.
 */
object ViewportReveal {

    /** Margin kept between a revealed element and the viewport edge, in density-independent pixels. */
    const val MARGIN_DP = 28f

    /**
     * How far the visible interval `[visibleStart, visibleEnd]` must move along one axis to reveal
     * `[itemStart, itemEnd]` with [margin] to spare. All coordinates and [margin] use the same units.
     */
    fun revealAxis(
        itemStart: Float,
        itemEnd: Float,
        visibleStart: Float,
        visibleEnd: Float,
        margin: Float,
    ): Float {
        val viewSize = visibleEnd - visibleStart
        if (viewSize <= 0f) return 0f
        val itemSize = itemEnd - itemStart
        return when {
            itemSize > viewSize -> itemStart - margin - visibleStart
            itemStart >= visibleStart && itemEnd <= visibleEnd -> 0f
            itemEnd > visibleEnd -> itemEnd + margin - visibleEnd
            else -> itemStart - margin - visibleStart
        }
    }
}
