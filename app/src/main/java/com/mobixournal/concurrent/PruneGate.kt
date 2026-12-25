package com.mobixournal.concurrent

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates cache/session pruning against background workers that are NOT tracked by
 * `MainActivity.inBackground` (for example `EditorPane.writer`, lazy tab hydration, preview
 * rasterisers, and `Dispatchers.IO` audio workers).
 *
 * Workers hold an idempotent [Lease] for the duration of their file access. If a prune request
 * arrives while any lease is held, it is deferred until the last lease closes, at which point
 * [onDrainedWithPendingPrune] runs outside the lock.
 */
class PruneGate(private val onDrainedWithPendingPrune: () -> Unit) {

    private val lock = Any()
    private var activeLeases = 0
    private var pendingPrune = false

    val activeCount: Int get() = synchronized(lock) { activeLeases }

    val isIdle: Boolean get() = synchronized(lock) { activeLeases == 0 }

    /** Acquire a lease that prevents pruning until [Lease.close] is called. */
    fun acquire(): Lease {
        synchronized(lock) { activeLeases++ }
        return Lease()
    }

    /** Request a prune pass once all active leases have drained. */
    fun deferPrune() {
        synchronized(lock) { pendingPrune = true }
    }

    /** Clear a previously deferred prune marker when a prune sweep begins. */
    fun clearPending() {
        synchronized(lock) { pendingPrune = false }
    }

    inner class Lease internal constructor() : AutoCloseable {
        private val closed = AtomicBoolean(false)

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            val shouldRun = synchronized(lock) {
                activeLeases = (activeLeases - 1).coerceAtLeast(0)
                if (activeLeases == 0 && pendingPrune) {
                    pendingPrune = false
                    true
                } else {
                    false
                }
            }
            if (shouldRun) onDrainedWithPendingPrune()
        }
    }
}
