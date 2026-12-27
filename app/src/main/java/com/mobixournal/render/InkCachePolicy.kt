package com.mobixournal.render

import kotlin.math.abs

/**
 * Pure job-selection policy for [InkCache.pump].
 *
 * Schedules visible non-prefetch rasters first (nearest to the visible viewport center), then
 * non-prefetch retained rasters, then speculative prefetch rasters only while still inside
 * [retained]. Stale prefetch jobs outside [retained] are never chosen.
 */
internal object InkCachePolicy {

    /** Minimal descriptor of a queued raster job, decoupled from Android types for JVM tests. */
    data class JobKey(val index: Int, val prefetch: Boolean)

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
