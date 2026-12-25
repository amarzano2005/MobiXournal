package com.mobixournal.render

import android.app.ActivityManager
import android.content.Context

/**
 * The single memory bound every bitmap cache in the app allocates through.
 *
 * Before this existed each cache carried its own budget — [InkCache] a per-entry pixel ceiling,
 * [PdfPageCache] a heap-proportional LRU byte budget — so on a PDF-backed document the real
 * footprint was the *sum* of two independent guesses and neither cache could see the other's cost.
 * Here the bytes are counted centrally: a cache [charge]s what it just allocated, and when the
 * total goes over, the budget asks its clients to give memory back, cheapest-to-lose first.
 *
 * **Locking rule:** a client is never called back while the budget's own lock is held. Clients hold
 * their own locks when charging (see [PdfPageCache.put]), so calling back under this lock would
 * invert the lock order and deadlock. [charge] therefore computes the overage under the lock,
 * releases it, and only then asks anyone to [Client.trim].
 */
class BitmapBudget(val totalBytes: Long) {

    /** A cache that holds bitmaps counted by this budget. */
    interface Client {
        /**
         * Release at least [bytes] worth of cached bitmaps and return how many bytes were actually
         * freed. The budget subtracts what is returned, so a client must **not** also [credit] it.
         * Free the entries that cost the least to lose (off-screen, least recently used); returning
         * less than asked is fine — the budget moves on to the next client.
         */
        fun trim(bytes: Long): Long

        /**
         * Phase 1 reclaim: release only unpinned/off-screen entries, sparing on-screen pinned ones.
         * Defaults to [trim] for simple caches without pinned state.
         */
        fun trimUnpinned(bytes: Long): Long = trim(bytes)

        /**
         * Emergency Phase 2 reclaim priority when pinned entries compete: lower values yield first.
         */
        val reclaimPriority: Int get() = 0
    }

    private val lock = Any()
    private val clients = ArrayList<Client>()
    private var used = 0L

    /** Register a cache client so it can be asked to trim when over budget. */
    fun register(client: Client) = synchronized(lock) { if (client !in clients) clients += client }

    /** Unregister a client (e.g. on teardown). */
    fun unregister(client: Client) = synchronized(lock) { clients -= client }

    /** Bytes currently charged across every client. */
    fun used(): Long = synchronized(lock) { used }

    /** How much can still be allocated before eviction starts. Negative while over budget. */
    fun headroom(): Long = synchronized(lock) { totalBytes - used }

    /**
     * The most one cached bitmap may cost: [share] of the whole budget. A single entry larger than
     * this makes every insert evict everything else, so each cache clamps its rasters to it rather
     * than thrashing.
     * @param share Fraction of total budget (e.g. 0.25 for 25%).
     * @return Maximum bytes per entry, at least 1 MB.
     */
    fun perEntryBytes(share: Double): Long = (totalBytes * share).toLong().coerceAtLeast(1L shl 20)

    /**
     * Account [bytes] just allocated by [client] and, if that puts the total over [totalBytes],
     * reclaim the overage in two phases:
     * 1. Unpinned/off-screen entries across all clients (other clients first).
     * 2. Pinned entries in [Client.reclaimPriority] order (lowest priority first) if still over.
     * @param client The cache that allocated the bytes.
     * @param bytes Bytes just allocated.
     */
    fun charge(client: Client, bytes: Long) {
        chargeIfRegistered(client, bytes)
    }

    /**
     * Account [bytes] for [client] only while it remains registered, returning `false` without
     * altering [used] or triggering reclaim if [client] was already unregistered (e.g. concurrent
     * cache teardown).
     */
    fun chargeIfRegistered(client: Client, bytes: Long): Boolean {
        val (overage, phase1, phase2) = synchronized(lock) {
            if (client !in clients) return false
            used += bytes
            if (used <= totalBytes) return true
            Triple(
                used - totalBytes,
                clients.sortedBy { it === client },
                clients.sortedWith(compareBy<Client> { it.reclaimPriority }.thenBy { it === client }),
            )
        }
        var want = overage
        for (c in phase1) {
            if (want <= 0) break
            val freed = c.trimUnpinned(want).coerceAtLeast(0)
            want -= freed
            synchronized(lock) { used = (used - freed).coerceAtLeast(0) }
        }
        for (c in phase2) {
            if (want <= 0) break
            val freed = c.trim(want).coerceAtLeast(0)
            want -= freed
            synchronized(lock) { used = (used - freed).coerceAtLeast(0) }
        }
        return true
    }

    /**
     * Account [bytes] released by a client outside a [Client.trim] call (its own eviction, clear).
     * @param bytes Bytes freed by the client.
     */
    fun credit(bytes: Long) = synchronized(lock) { used = (used - bytes).coerceAtLeast(0) }

    companion object {
        /** Share of the heap given to bitmap caches, clamped so tiny and huge heaps both behave. */
        private const val HEAP_SHARE = 4
        private val MIN = 24L shl 20
        private val MAX = 192L shl 20

        /**
         * The process-wide budget every cache uses by default. Sized from the JVM heap until
         * [configure] replaces it with the app's real Android heap class.
         */
        @Volatile
        var shared: BitmapBudget = BitmapBudget(clamp(Runtime.getRuntime().maxMemory() / HEAP_SHARE))
            private set

        /**
         * Size [shared] from the heap this app is actually allowed ([ActivityManager.memoryClass],
         * in MB) rather than the JVM's view of it. Call once at startup, before any cache is built.
         */
        fun configure(context: Context) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val heap = am.memoryClass.toLong() shl 20
            shared = BitmapBudget(clamp(heap / HEAP_SHARE))
        }

        private fun clamp(bytes: Long) = bytes.coerceIn(MIN, MAX)
    }
}
