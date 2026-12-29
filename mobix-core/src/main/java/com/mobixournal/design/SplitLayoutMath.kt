package com.mobixournal.design

import kotlin.math.abs

/**
 * Pure geometry and magnetic snapping math for side-by-side split view panes.
 * Shared across Android and desktop shells so divider rules never diverge.
 */
object SplitLayoutMath {

    /** Minimum fraction either half may occupy of the usable workspace width. */
    const val MIN_FRACTION = 0.15f

    /** Balanced 50/50 split restored by double-clicking the divider. */
    const val EVEN_FRACTION = 0.5f

    /** Distance within which a dragged divider gently snaps to [SNAP_TARGETS]. */
    const val SNAP_THRESHOLD = 0.015f

    /** Magnetic snap detents (thirds and even split). */
    val SNAP_TARGETS = floatArrayOf(1f / 3f, 0.5f, 2f / 3f)

    /** Clamp [fraction] so neither pane can be collapsed away. */
    fun clampFraction(fraction: Float): Float =
        if (fraction.isNaN()) EVEN_FRACTION
        else fraction.coerceIn(MIN_FRACTION, 1f - MIN_FRACTION)

    /** Snap [fraction] to the nearest detent in [SNAP_TARGETS] within [SNAP_THRESHOLD]. */
    fun snapFraction(fraction: Float): Float {
        val clamped = clampFraction(fraction)
        for (target in SNAP_TARGETS) {
            if (abs(clamped - target) <= SNAP_THRESHOLD) return target
        }
        return clamped
    }

    /**
     * Compute the two pane spans for a divider centered at [fraction] of [totalSpan].
     * Together with [handleSpan] the returned pair tiles [totalSpan].
     */
    fun paneSpans(
        totalSpan: Float,
        fraction: Float,
        handleSpan: Float,
    ): Pair<Float, Float> {
        val total = totalSpan.coerceAtLeast(0f)
        val handle = handleSpan.coerceIn(0f, total)
        val first = (clampFraction(fraction) * total - handle / 2f).coerceIn(0f, total - handle)
        return first to (total - handle - first)
    }

    /** Updated split fraction after dragging [dragPx] from [startFraction] over [totalPx]. */
    fun fractionAfterDrag(startFraction: Float, dragPx: Float, totalPx: Float): Float =
        clampFraction(startFraction + dragPx / totalPx.coerceAtLeast(1f))
}
