package com.mobixournal.format.mobix

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single low-priority daemon worker that warms upcoming pages of a [MobixPagedReader] off the UI
 * thread.
 *
 * Each call to [request] replaces any still-pending window with the latest requested indices so a
 * fast scroll never decodes superseded pages. Already-cached pages are skipped via
 * [MobixPagedReader.isPageMaterialized], and closing the prefetcher stops the worker cleanly without
 * throwing on in-flight reads.
 */
internal class PagePrefetcher(
    private val reader: MobixPagedReader,
) : AutoCloseable {

    private val lock = Object()
    private val closed = AtomicBoolean(false)
    private var started = false
    private var pending: IntArray = EMPTY
    private var generation = 0L
    private var worker: Thread? = null

    /** Schedule [indices] for background warm-up, superseding any earlier pending window. */
    fun request(indices: IntArray) {
        if (closed.get() || indices.isEmpty()) return
        synchronized(lock) {
            if (closed.get()) return
            pending = indices.copyOf()
            generation += 1L
            if (!started) {
                started = true
                worker = Thread(::runLoop, THREAD_NAME).apply {
                    isDaemon = true
                    priority = Thread.MIN_PRIORITY
                    start()
                }
            }
            lock.notifyAll()
        }
    }

    private fun runLoop() {
        while (!closed.get()) {
            val batch: IntArray
            val batchGen: Long
            synchronized(lock) {
                while (!closed.get() && pending.isEmpty()) {
                    try {
                        lock.wait()
                    } catch (_: InterruptedException) {
                        if (closed.get()) return
                    }
                }
                if (closed.get()) return
                batch = pending
                batchGen = generation
                pending = EMPTY
            }
            for (index in batch) {
                if (closed.get()) return
                val superseded = synchronized(lock) { generation != batchGen }
                if (superseded) break
                if (index !in 0 until reader.pageCount) continue
                if (reader.isPageMaterialized(index)) continue
                try {
                    reader.getPage(index)
                } catch (_: IllegalArgumentException) {
                    // Out-of-range after concurrent document change — ignore.
                } catch (_: IllegalStateException) {
                    // Reader or backing ZIP closed concurrently — stop cleanly.
                    if (closed.get()) return
                } catch (_: Exception) {
                    // Corrupt/missing page is surfaced by explicit foreground reads, not prefetch.
                }
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val toInterrupt: Thread?
        synchronized(lock) {
            pending = EMPTY
            generation += 1L
            toInterrupt = worker
            lock.notifyAll()
        }
        toInterrupt?.interrupt()
    }

    private companion object {
        const val THREAD_NAME = "mobix-page-prefetch"
        val EMPTY = IntArray(0)
    }
}
