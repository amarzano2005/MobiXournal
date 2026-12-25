package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shared budget's accounting and reclaim order — the point of the class is that two caches see
 * one bound, so these pin the cross-client behaviour rather than either cache's own policy.
 */
class BitmapBudgetTest {

    /** A client holding [held] bytes that gives back whatever it is asked for, up to what it has. */
    private class FakeClient(var held: Long) : BitmapBudget.Client {
        var calls = 0
        override fun trim(bytes: Long): Long {
            calls++
            val freed = minOf(held, bytes)
            held -= freed
            return freed
        }
    }

    @Test
    fun `charging under the total evicts nobody`() {
        val budget = BitmapBudget(1000)
        val a = FakeClient(0)
        budget.register(a)
        budget.charge(a, 400)
        assertEquals(400L, budget.used())
        assertEquals(600L, budget.headroom())
        assertEquals(0, a.calls)
    }

    @Test
    fun `one cache going over reclaims from the other`() {
        val budget = BitmapBudget(1000)
        val ink = FakeClient(600)
        val pdf = FakeClient(0)
        budget.register(ink)
        budget.register(pdf)
        budget.charge(ink, 600)
        budget.charge(pdf, 600) // 1200 charged: 200 over

        assertEquals(1000L, budget.used())
        assertEquals(400L, ink.held) // the other client paid, not the one that just allocated
        assertEquals(0, pdf.calls)
    }

    @Test
    fun `the charging cache pays only once the others are drained`() {
        val budget = BitmapBudget(1000)
        val ink = FakeClient(100)
        val pdf = FakeClient(900)
        budget.register(ink)
        budget.register(pdf)
        budget.charge(ink, 100)
        budget.charge(pdf, 900)
        budget.charge(pdf, 400) // 1400 charged: 400 over, ink can only give 100

        assertEquals(1000L, budget.used())
        assertEquals(0L, ink.held)
        assertTrue(pdf.calls > 0)
    }

    @Test
    fun `credit never drives the total negative`() {
        val budget = BitmapBudget(1000)
        val a = FakeClient(0)
        budget.register(a)
        budget.charge(a, 100)
        budget.credit(500)
        assertEquals(0L, budget.used())
    }

    @Test
    fun `an unregistered cache is no longer asked for memory`() {
        val budget = BitmapBudget(1000)
        val gone = FakeClient(800)
        val live = FakeClient(800)
        budget.register(gone)
        budget.register(live)
        budget.unregister(gone)
        budget.charge(live, 1600)
        assertEquals(0, gone.calls)
        assertEquals(1000L, budget.used())
    }

    @Test
    fun `per-entry ceiling is a share of the whole budget`() {
        val budget = BitmapBudget(64L shl 20)
        assertEquals(16L shl 20, budget.perEntryBytes(0.25))
    }

    @Test
    fun `unpinned entries are reclaimed across all clients before any pinned entry`() {
        val budget = BitmapBudget(1000)
        val pdf = object : BitmapBudget.Client {
            var unpinned = 200L
            var pinned = 500L
            override fun trimUnpinned(bytes: Long): Long {
                val freed = minOf(unpinned, bytes)
                unpinned -= freed
                return freed
            }
            override fun trim(bytes: Long): Long {
                val u = trimUnpinned(bytes)
                val p = minOf(pinned, bytes - u)
                pinned -= p
                return u + p
            }
        }
        val ink = object : BitmapBudget.Client {
            var unpinned = 300L
            var pinned = 0L
            override val reclaimPriority: Int get() = -1
            override fun trimUnpinned(bytes: Long): Long {
                val freed = minOf(unpinned, bytes)
                unpinned -= freed
                return freed
            }
            override fun trim(bytes: Long): Long = trimUnpinned(bytes)
        }
        budget.register(pdf)
        budget.register(ink)
        budget.charge(pdf, 700)
        budget.charge(ink, 300)
        // Charging 250 more requires freeing 250; Phase 1 frees all of pdf's 200 unpinned + 50 of ink's unpinned.
        budget.charge(ink, 250)

        assertEquals(1000L, budget.used())
        assertEquals(500L, pdf.pinned)
        assertEquals(0L, pdf.unpinned)
    }

    @Test
    fun `phase 2 reclaims lower reclaimPriority client before higher priority pinned entries`() {
        val budget = BitmapBudget(1000)
        val pdf = object : BitmapBudget.Client {
            var pinned = 600L
            override fun trimUnpinned(bytes: Long) = 0L
            override fun trim(bytes: Long): Long {
                val freed = minOf(pinned, bytes)
                pinned -= freed
                return freed
            }
        }
        val ink = object : BitmapBudget.Client {
            var pinned = 400L
            override val reclaimPriority: Int get() = -1
            override fun trimUnpinned(bytes: Long) = 0L
            override fun trim(bytes: Long): Long {
                val freed = minOf(pinned, bytes)
                pinned -= freed
                return freed
            }
        }
        budget.register(pdf)
        budget.register(ink)
        budget.charge(pdf, 600)
        budget.charge(ink, 400)
        // Charging 300 into pdf overflows by 300; Phase 1 yields 0, Phase 2 takes from ink (priority -1) first.
        budget.charge(pdf, 300)

        assertEquals(1000L, budget.used())
        assertEquals(100L, ink.pinned)
        assertEquals(900L, pdf.pinned + 300L)
    }

    @Test
    fun `chargeIfRegistered rejects unregistered clients without mutating used or trimming`() {
        val budget = BitmapBudget(1000)
        val live = FakeClient(500)
        val closed = FakeClient(0)
        budget.register(live)
        budget.charge(live, 500)

        val accepted = budget.chargeIfRegistered(closed, 700)

        assertEquals(false, accepted)
        assertEquals(500L, budget.used())
        assertEquals(0, live.calls)
        assertEquals(0, closed.calls)
    }

    @Test
    fun `concurrent chargeIfRegistered and unregister credit symmetrically back to zero`() {
        val budget = BitmapBudget(10_000_000)
        val clients = List(8) { FakeClient(0) }
        clients.forEach { budget.register(it) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        try {
            val futures = clients.mapIndexed { idx, client ->
                pool.submit {
                    repeat(500) { iter ->
                        if (budget.chargeIfRegistered(client, 100)) {
                            budget.credit(100)
                        }
                        if (idx % 2 == 0 && iter == 250) {
                            budget.unregister(client)
                        }
                    }
                }
            }
            futures.forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(0L, budget.used())
    }
}
