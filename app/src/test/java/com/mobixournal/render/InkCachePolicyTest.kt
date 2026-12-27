package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InkCachePolicyTest {

    private fun job(index: Int, prefetch: Boolean = false) = InkCachePolicy.JobKey(index, prefetch)

    @Test
    fun `visible non-prefetch job wins over retained and prefetch jobs, nearest to center first`() {
        val jobs = listOf(
            job(0, prefetch = true),
            job(1, prefetch = false),
            job(3, prefetch = false),
            job(4, prefetch = false),
            job(5, prefetch = true),
        )
        // Visible pages are [3, 4, 5] -> center = 4.0 -> non-prefetch page 4 wins over page 3 and prefetch 5.
        val picked = InkCachePolicy.pickNextIndex(
            jobs = jobs,
            visiblePages = setOf(3, 4, 5),
            retained = setOf(1, 2, 3, 4, 5, 6),
        )
        assertEquals(4, picked)
    }

    @Test
    fun `non-prefetch retained job wins over visible prefetch when no visible non-prefetch exists`() {
        val jobs = listOf(
            job(5, prefetch = true),
            job(2, prefetch = false),
        )
        val picked = InkCachePolicy.pickNextIndex(
            jobs = jobs,
            visiblePages = setOf(4, 5),
            retained = setOf(2, 3, 4, 5, 6),
        )
        assertEquals(2, picked)
    }

    @Test
    fun `prefetch job outside retained is ignored`() {
        val picked = InkCachePolicy.pickNextIndex(
            jobs = listOf(job(99, prefetch = true)),
            visiblePages = setOf(3, 4),
            retained = setOf(1, 2, 3, 4, 5, 6),
        )
        assertNull(picked)
    }

    @Test
    fun `retained prefetch job runs when no higher-priority jobs remain`() {
        val jobs = listOf(
            job(1, prefetch = true),
            job(5, prefetch = true),
        )
        val picked = InkCachePolicy.pickNextIndex(
            jobs = jobs,
            visiblePages = setOf(3, 4),
            retained = setOf(1, 2, 3, 4, 5, 6),
        )
        // center = 3.5 -> |5 - 3.5| = 1.5 < |1 - 3.5| = 2.5 -> page 5 picked first.
        assertEquals(5, picked)
    }

    @Test
    fun `ink retain margin is 2 pages either side`() {
        assertEquals(2, INK_RETAIN_MARGIN)
    }
}
