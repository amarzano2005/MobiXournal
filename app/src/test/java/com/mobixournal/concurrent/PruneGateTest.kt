package com.mobixournal.concurrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PruneGateTest {

    @Test
    fun leaseCloseIsIdempotentAndDefersPruneUntilLastLeaseCloses() {
        val prunes = AtomicInteger(0)
        val gate = PruneGate { prunes.incrementAndGet() }

        val first = gate.acquire()
        val second = gate.acquire()
        assertFalse(gate.isIdle)
        assertEquals(2, gate.activeCount)

        gate.deferPrune()
        first.close()
        first.close() // idempotent: must not drop activeCount below 1
        assertEquals(1, gate.activeCount)
        assertEquals(0, prunes.get())

        second.close()
        assertTrue(gate.isIdle)
        assertEquals(0, gate.activeCount)
        assertEquals(1, prunes.get())

        // Subsequent closes without deferPrune do not re-trigger.
        gate.acquire().close()
        assertEquals(1, prunes.get())
    }

    @Test
    fun latestWriteQueueHoldsPruneLeaseAcrossDrainAndReleasesAfterward() {
        val prunes = AtomicInteger(0)
        val gate = PruneGate { prunes.incrementAndGet() }
        val entered = CountDownLatch(1)
        val releaseWrite = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val queue = LatestWriteQueue<Int>(
                executor = executor,
                onStart = { gate.acquire() },
                write = {
                    entered.countDown()
                    releaseWrite.await(2, TimeUnit.SECONDS)
                    true
                },
            )
            queue.submit(1)
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertFalse("gate must remain busy while queue drains", gate.isIdle)

            gate.deferPrune()
            assertEquals(0, prunes.get())

            releaseWrite.countDown()
            assertTrue(queue.awaitLatest(2000))
            // Allow drain()'s finally block to execute lease.close().
            val deadline = System.currentTimeMillis() + 1000
            while (prunes.get() == 0 && System.currentTimeMillis() < deadline) {
                Thread.sleep(5)
            }
            assertTrue("gate must become idle after drain", gate.isIdle)
            assertEquals("deferred prune must fire once drain finishes", 1, prunes.get())
        } finally {
            executor.shutdownNow()
        }
    }
}
