package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import kotlin.math.abs

/**
 * Pure job-selection and incremental-append policy for [InkCache].
 *
 * Schedules visible non-prefetch rasters first (nearest to the visible viewport center), then
 * non-prefetch retained rasters, then speculative prefetch rasters only while still inside
 * [retained]. Stale prefetch jobs outside [retained] are never chosen.
 */
internal object InkCachePolicy {

    /** Max appended elements overlaid on the UI thread before waiting for the worker bitmap. */
    const val MAX_UI_DELTA_ELEMENTS = 16

    /** Max appended elements stamped onto a copied bitmap on the worker before full re-raster. */
    const val MAX_WORKER_STAMP_ELEMENTS = 160

    /** Minimal descriptor of a queued raster job, decoupled from Android types for JVM tests. */
    data class JobKey(val index: Int, val prefetch: Boolean)

    /**
     * Returns the elements appended to the topmost non-empty visible layer between [previous] and
     * [next], or null if the change cannot be represented by painting those elements on top of
     * [previous] (erases, replacements, reordering, dimension changes, layer count changes, or an
     * edit under a non-empty visible layer).
     */
    fun appendedElements(previous: Page, next: Page, hidden: Set<Int>): List<Element>? {
        if (previous === next) return null
        if (previous.width != next.width || previous.height != next.height) return null
        if (previous.layers.isEmpty() || previous.layers.size != next.layers.size) return null

        var appendedLayer = -1
        var delta: List<Element>? = null
        for (li in previous.layers.indices) {
            if (li in hidden) continue
            val oldEls = previous.layers[li].elements
            val newEls = next.layers[li].elements
            if (appendedLayer != -1) {
                if (newEls.isNotEmpty() || oldEls.isNotEmpty()) return null
                continue
            }
            if (oldEls === newEls) continue
            if (newEls.size < oldEls.size) return null
            for (i in oldEls.indices) {
                if (oldEls[i] !== newEls[i]) return null
            }
            if (newEls.size > oldEls.size) {
                appendedLayer = li
                delta = newEls.subList(oldEls.size, newEls.size)
            }
        }
        return delta?.takeIf { it.isNotEmpty() }
    }

    /**
     * Pick the page index of the next job to rasterise from [jobs], or null when none are eligible.
     *
     * Priority order:
     * 1. Non-prefetch jobs in [visiblePages] (nearest to visible center, lowest index tie-break).
     * 2. Non-prefetch jobs in [retained] (nearest to visible center, lowest index tie-break).
     * 3. Non-prefetch jobs outside [retained] (legacy explicit request).
     * 4. Prefetch jobs still in [retained] (nearest to visible center, lowest index tie-break).
     */
    fun pickNextIndex(
        jobs: Iterable<JobKey>,
        visiblePages: Set<Int>,
        retained: Set<Int>,
    ): Int? {
        val center = if (visiblePages.isEmpty()) 0.0 else visiblePages.average()
        var bestIndex: Int? = null
        var bestTier = Int.MAX_VALUE
        var bestDist = Double.MAX_VALUE

        for (job in jobs) {
            val index = job.index
            val tier = when {
                !job.prefetch && index in visiblePages -> 0
                !job.prefetch && index in retained -> 1
                !job.prefetch -> 2
                index in visiblePages -> 3
                index in retained -> 4
                else -> continue
            }
            val dist = if (visiblePages.isEmpty()) 0.0 else abs(index - center)
            if (tier < bestTier ||
                (tier == bestTier && dist < bestDist) ||
                (tier == bestTier && dist == bestDist && (bestIndex == null || index < bestIndex))
            ) {
                bestIndex = index
                bestTier = tier
                bestDist = dist
            }
        }
        return bestIndex
    }
}
