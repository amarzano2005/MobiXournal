package com.mobixournal.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.mobixournal.format.model.Page
import java.util.concurrent.Executors

/**
 * Off-screen rasterisation of a page's ink, so panning and flinging blit a bitmap instead of
 * re-submitting every stroke to the canvas each frame.
 *
 * One bitmap per page index, rasterised at a **zoom bucket** rather than the exact on-screen size:
 * buckets step geometrically (see [BUCKET_RATIO]), so the in-between zooms are a scaled blit of at
 * most ~19 % stretch. An entry is dropped when the page's content changes (page identity), when its
 * hidden-layer set changes, or when it leaves the kept window ([retain]).
 *
 * **The raster is produced on a worker, never inside the frame.** Rasterising a page costs tens of
 * milliseconds on a text-heavy sheet, and doing it on the drawing thread is what a fling or a pinch
 * felt like: every page entering the viewport, and every bucket edge a pinch crossed, paused the
 * frame to draw a whole page into a new bitmap. A miss now queues the raster and answers "not
 * cached" for that frame — the caller draws the page's elements directly, which is exact, just not a
 * blit — and [onReady] asks for one more frame once the bitmap exists. The canvas therefore glides
 * at frame rate and the blit takes over a frame or two later.
 *
 * While a pinch moves through buckets the frame keeps **blitting the nearest raster it already
 * has** ([standIn]), up to [STAND_IN_MAX] of upscale, so a pinch never shows a bare redraw either;
 * the worker follows with the sharp one. A pinch that runs on keeps superseding the queued bucket,
 * which is what should happen: only the bucket the fingers come to rest on is worth rasterising.
 *
 * The cache **declines** any page whose bucket would exceed [budgetPx] — at deep zoom a page spans
 * many screens and its full raster would dwarf the screen it feeds. [draw] returns false there and
 * the caller falls back to drawing elements directly, where viewport culling already does the work.
 *
 * Every raster is charged to a shared [BitmapBudget], so this cache and [PdfPageCache] live under
 * one bound instead of two independent guesses; when the total goes over, [trim] hands back the
 * off-screen pages first.
 *
 * **Threading rules** (the same ones [BitmapLruCache] states): [lock] is held only for map
 * operations and is *never* held while rasterising, while blitting or while charging the budget —
 * a charge can call straight back into another cache's [trim], and holding ours across that call
 * inverts the lock order between two caches and deadlocks the drawing thread. [retain] and [clear]
 * recycle bitmaps because they run on the drawing thread, between frames; the worker only ever
 * *publishes* a bitmap and never recycles one, since the frame may still be blitting it.
 */
class InkCache(
    private val budget: BitmapBudget = BitmapBudget.shared,
    /** Invoked on the worker thread when a raster lands — the host asks for one more frame. */
    onReady: () -> Unit = {},
) : BitmapBudget.Client {

    /** Max pixels in one cached page raster, from this device's share of the shared budget. */
    private val budgetPx: Int =
        (budget.perEntryBytes(INK_PAGE_SHARE) / BYTES_PER_PX).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    override val reclaimPriority: Int get() = -1

    /** One cached raster: the bitmap, the page identity it was drawn from, and the hidden-layer set. */
    private class Entry(
        val bitmap: Bitmap,
        val page: Page,
        val hidden: Set<Int>,
        val widthPx: Int,
        val heightPx: Int,
        val generation: Int = 0,
    )

    /** One page's ink at one bucket, as the worker needs it — everything read off the frame. */
    private class Raster(
        val index: Int,
        val page: Page,
        val hidden: Set<Int>,
        val widthPx: Int,
        val heightPx: Int,
        val generation: Int = 0,
        val prefetch: Boolean = false,
    )

    /** Guards [entries], [retained], [visiblePages], [jobs] and [closed]. */
    private val lock = Any()
    private val entries = HashMap<Int, Entry>()

    /**
     * The pages last asked for by [retain] — the window the canvas is showing plus its margin. What
     * [trim] gives back last, and therefore what survives a scroll-back without a re-raster.
     */
    private var retained: Set<Int> = emptySet()
    private var visiblePages: Set<Int> = emptySet()

    /** The newest raster wanted per page index; a newer request replaces the queued one. */
    private val jobs = HashMap<Int, Raster>()

    /** What the worker is producing right now, so a repeated request doesn't queue the same work. */
    private val inFlight = HashMap<Int, Raster>()
    private var pinnedBitmap: Bitmap? = null
    private var working = false

    private val worker =
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, THREAD_NAME).apply { isDaemon = true } }

    /** Invoked (on the worker thread) whenever a newly rasterised page enters the cache. */
    @Volatile
    var onReady: (() -> Unit)? = onReady

    @Volatile
    private var closed = false
    @Volatile
    private var hiddenGeneration = 0

    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    /**
     * The worker's own painters. The drawing thread's are stateful (`Paint`/`Path` fields), so they
     * cannot be shared with a raster running on another thread; a second pair behaves identically
     * and keeps the worker's decoded images and parsed formulas cached across rasters.
     */
    private val workerStrokes = StrokePainter()
    private val workerElements = ElementRenderer(budget)

    init {
        budget.register(this)
    }

    /**
     * Blit page [box]'s ink at its on-screen position, rasterising it in the background if needed.
     * Returns false if this page can't be blitted this frame — no raster yet, or a bucket too large
     * to cache — and the caller must then draw its elements directly.
     */
    internal fun draw(
        canvas: Canvas,
        box: PageBox,
        scrollX: Float,
        scrollY: Float,
        hidden: Set<Int>,
        preferStandIn: Boolean = false,
        skipRasterize: Boolean = false,
        drawDelta: ((List<com.mobixournal.format.model.Element>) -> Unit)? = null,
    ): Boolean {
        if (box.widthPx <= 0f || box.heightPx <= 0f) return false
        val page = box.page
        if (!hasVisibleElements(page, hidden)) {
            dropEntry(box.index)
            return true
        }
        val bucketW = bucketWidth(box.widthPx)
        val bucketH = if (bucketW != null) ((box.heightPx / box.widthPx) * bucketW).toInt().coerceAtLeast(1) else 0
        val overBudget = bucketW == null || bucketW.toLong() * bucketH > budgetPx
        if (overBudget) {
            if (!preferStandIn && !skipRasterize) return false
            val standIn = synchronized(lock) {
                entries[box.index]?.takeIf { it.page === page && it.hidden == hidden && it.generation == hiddenGeneration }
            } ?: return false
            val left = box.toViewX(0.0, scrollX)
            val top = box.toViewY(0.0, scrollY)
            dst.set(left, top, left + box.widthPx, top + box.heightPx)
            canvas.drawBitmap(standIn.bitmap, null, dst, blit)
            return true
        }
        val targetW = bucketW!!
        val (entry, gen) = synchronized(lock) { entries[box.index] to hiddenGeneration }
        val usable = entry != null && entry.hidden == hidden && entry.generation == gen &&
            (skipRasterize || inkStandInUsable(entry.widthPx, targetW))
        if (usable && entry!!.page === page) {
            val left = box.toViewX(0.0, scrollX)
            val top = box.toViewY(0.0, scrollY)
            dst.set(left, top, left + box.widthPx, top + box.heightPx)
            canvas.drawBitmap(entry.bitmap, null, dst, blit)
            // A stand-in is a fine frame and a poor page: ask for the bucket the zoom actually wants.
            if (!skipRasterize && entry.widthPx != targetW) request(box.index, page, hidden, targetW, bucketH)
            return true
        }
        if (usable && drawDelta != null) {
            val delta = InkCachePolicy.appendedElements(entry!!.page, page, hidden)
            if (delta != null && delta.size <= InkCachePolicy.MAX_UI_DELTA_ELEMENTS) {
                val left = box.toViewX(0.0, scrollX)
                val top = box.toViewY(0.0, scrollY)
                dst.set(left, top, left + box.widthPx, top + box.heightPx)
                canvas.drawBitmap(entry.bitmap, null, dst, blit)
                drawDelta(delta)
                if (!skipRasterize) request(box.index, page, hidden, targetW, bucketH)
                return true
            }
        }
        if (!skipRasterize) request(box.index, page, hidden, targetW, bucketH)
        return false
    }

    /** Remove any cached raster or pending job for an empty page without recycling in-flight bitmaps. */
    private fun dropEntry(index: Int) {
        var freed = 0L
        synchronized(lock) {
            jobs.remove(index)
            entries.remove(index)?.bitmap?.let { freed = it.byteCount.toLong() }
        }
        if (freed > 0) budget.credit(freed)
    }

    /** Warm a nearby page's ink raster in the background if non-empty, uncached, and within headroom. */
    internal fun prefetch(box: PageBox, hidden: Set<Int>) {
        if (box.widthPx <= 0f || box.heightPx <= 0f) return
        if (!hasVisibleElements(box.page, hidden)) return
        val targetW = bucketWidth(box.widthPx) ?: return
        val targetH = ((box.heightPx / box.widthPx) * targetW).toInt().coerceAtLeast(1)
        val estBytes = targetW.toLong() * targetH * BYTES_PER_PX
        if (targetW.toLong() * targetH > budgetPx) return
        if (budget.used() + estBytes > (budget.totalBytes * PREFETCH_HEADROOM).toLong()) return
        val cached = synchronized(lock) {
            val entry = entries[box.index]
            entry != null && entry.page === box.page && entry.hidden == hidden && entry.widthPx == targetW
        }
        if (!cached) request(box.index, box.page, hidden, targetW, targetH, prefetch = true)
    }

    /** Drop every cached page not in [keep] — off-screen pages are the bulk of the memory. */
    fun retain(keep: Set<Int>, visible: Set<Int> = keep) {
        var freed = 0L
        synchronized(lock) {
            retained = HashSet(keep)
            visiblePages = HashSet(visible)
            val gone = entries.keys.filter { it !in keep }
            for (i in gone) entries.remove(i)?.bitmap?.let { bmp ->
                freed += bmp.byteCount.toLong()
                if (bmp !== pinnedBitmap) bmp.recycle()
            }
        }
        if (freed > 0) budget.credit(freed)
    }

    /** Drop everything (surface teardown, document swap). */
    fun clear() = retain(emptySet())

    /** Hide [element] in the background worker renderer and drop cached page rasters. */
    fun setHiddenTextElement(element: com.mobixournal.format.model.TextElement?) {
        synchronized(lock) {
            if (workerElements.hiddenTextElement === element) return
            workerElements.hiddenTextElement = element
            hiddenGeneration += 1
        }
        clear()
    }

    /** Stop the worker and release every raster. The view builds a fresh cache with the next view. */
    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            jobs.clear()
            inFlight.clear()
        }
        clear()
        budget.unregister(this)
        // The renderer belongs to the worker: closing it here would recycle bitmaps a raster still in
        // flight may be drawing with, so the worker closes it when it reaches the end of its queue.
        runCatching { worker.execute { workerElements.close() } }
        worker.shutdown()
    }

    /** Phase 1 reclaim: drop unretained and off-screen margin pages first, sparing [visiblePages]. */
    override fun trimUnpinned(bytes: Long): Long = trimLocked(bytes, allowVisible = false)

    /**
     * Give [bytes] back to the shared budget, off-screen pages first. Bitmaps handed back here are
     * **not** recycled: unlike [retain] this can run on another cache's worker thread while the
     * drawing thread still holds the bitmap for the current frame.
     */
    override fun trim(bytes: Long): Long = trimLocked(bytes, allowVisible = true)

    private fun trimLocked(bytes: Long, allowVisible: Boolean): Long {
        var freed = 0L
        val maxPass = if (allowVisible) 2 else 1
        synchronized(lock) {
            for (pass in 0..maxPass) {
                val it = entries.entries.iterator()
                while (freed < bytes && it.hasNext()) {
                    val e = it.next()
                    if (pass == 0 && e.key in retained) continue
                    if (pass == 1 && e.key in visiblePages) continue
                    freed += e.value.bitmap.byteCount.toLong()
                    it.remove()
                }
                if (freed >= bytes) break
            }
        }
        return freed
    }

    // --- the worker --------------------------------------------------------------------------

    /**
     * Queue page [index]'s ink at [widthPx] for background production. The newest request for a page
     * wins, and one already queued — or being produced — is not queued twice: the frame asks again
     * every frame until the raster lands, which during a pinch is many frames in a row.
     */
    private fun request(
        index: Int,
        page: Page,
        hidden: Set<Int>,
        widthPx: Int,
        heightPx: Int,
        prefetch: Boolean = false,
    ) {
        synchronized(lock) {
            if (closed) return
            val wanted = jobs[index] ?: inFlight[index]
            if (wanted != null && wanted.page === page && wanted.widthPx == widthPx && (!wanted.prefetch || prefetch)) return
            val gen = hiddenGeneration
            jobs[index] = Raster(index, page, HashSet(hidden), widthPx, heightPx, gen, prefetch)
            if (working) return
            working = true
        }
        // The cache can be closed by the drawing thread between the check above and this call.
        if (runCatching { worker.execute { pump() } }.isFailure) {
            synchronized(lock) { working = false }
        }
    }

    /**
     * Produce the queued rasters until there are none left.
     *
     * One task drains the map rather than one task per request: a pinch queues a raster per bucket
     * it crosses, and a queue of tasks would rasterise every intermediate bucket only to throw it
     * away. Reading the map again after each raster means the worker always picks up the newest
     * request for a page.
     */
    private fun pump() {
        while (true) {
            val job = synchronized(lock) {
                if (closed) {
                    working = false
                    jobs.clear()
                    return
                }
                val nextIndex = InkCachePolicy.pickNextIndex(
                    jobs = jobs.values.map { InkCachePolicy.JobKey(it.index, it.prefetch) },
                    visiblePages = visiblePages,
                    retained = retained,
                )
                val next = nextIndex?.let { jobs[it] }
                if (next == null) {
                    // Drop any stale speculative prefetch jobs outside retained.
                    jobs.entries.removeAll { it.value.prefetch && it.key !in retained }
                    working = false
                    return
                }
                jobs.remove(next.index)
                inFlight[next.index] = next
                next
            }
            val estBytes = job.widthPx.toLong() * job.heightPx * BYTES_PER_PX
            val skipSpeculative = job.prefetch && synchronized(lock) { job.index !in visiblePages } &&
                budget.used() + estBytes > (budget.totalBytes * PREFETCH_HEADROOM).toLong()
            if (skipSpeculative) {
                synchronized(lock) { inFlight.remove(job.index) }
                continue
            }
            val stampedEntry = tryStamp(job)
            if (stampedEntry != null) {
                publish(job, stampedEntry, incremental = true)
                continue
            }
            val fresh = rasterise(job)
            if (fresh == null) {
                synchronized(lock) { inFlight.remove(job.index) }
                continue
            }
            publish(job, fresh, incremental = false)
        }
    }

    /**
     * How many page rasters this cache has produced — the running total the frame watchdog reads.
     *
     * The number that separates "the sheet is cached and a frame is a blit" from "the sheet is rebuilt while
     * the hand is down": a stroke must add at most the rasters of the pages it touched, never one per frame.
     * Atomic because the worker writes it and the drawing thread reads it (`FrameWatchdog`).
     */
    private val produced = java.util.concurrent.atomic.AtomicInteger(0)
    private val stamped = java.util.concurrent.atomic.AtomicInteger(0)

    /** Full page rasters produced so far, across every page and bucket. */
    val rasters: Int get() = produced.get()

    /** Incremental tail stamps produced by copying an existing raster and drawing only appended elements. */
    val stamps: Int get() = stamped.get()

    /**
     * Put a finished raster in the cache, unless a newer request for the same page has replaced it
     * (its bucket is already the one nobody is asking for).
     */
    private fun publish(job: Raster, entry: Entry, incremental: Boolean) {
        val byteCount = entry.bitmap.byteCount.toLong()
        if (closed) {
            synchronized(lock) { inFlight.remove(job.index) }
            entry.bitmap.recycle()
            return
        }
        // Charge outside [lock] before inserting: charging reaches into every other client's trim,
        // and inserting only after charging prevents self-eviction and post-close budget leaks.
        val charged = budget.chargeIfRegistered(this, byteCount)
        var replaced = 0L
        var discard = false
        synchronized(lock) {
            inFlight.remove(job.index)
            val newer = jobs[job.index]
            discard = !charged || closed || job.generation != hiddenGeneration ||
                (newer != null && newer.widthPx != job.widthPx)
            if (!discard) {
                replaced = entries.put(job.index, entry)?.bitmap?.byteCount?.toLong() ?: 0L
            }
        }
        if (discard) {
            if (charged) budget.credit(byteCount)
            entry.bitmap.recycle()
            return
        }
        if (replaced > 0L) budget.credit(replaced)
        if (incremental) stamped.incrementAndGet() else produced.incrementAndGet()
        onReady?.invoke()
    }

    /** Copy the cached bitmap for [job] and stamp only newly appended elements, or null to full-rasterise. */
    private fun tryStamp(job: Raster): Entry? {
        val existing = synchronized(lock) {
            if (closed || job.generation != hiddenGeneration) return null
            val hit = entries[job.index] ?: return null
            if (hit.widthPx != job.widthPx || hit.heightPx != job.heightPx ||
                hit.generation != job.generation || hit.hidden != job.hidden ||
                hit.bitmap.isRecycled
            ) return null
            pinnedBitmap = hit.bitmap
            hit
        }
        try {
            val delta = InkCachePolicy.appendedElements(existing.page, job.page, job.hidden) ?: return null
            if (delta.size > InkCachePolicy.MAX_WORKER_STAMP_ELEMENTS) return null
            val copy = try {
                existing.bitmap.copy(Bitmap.Config.ARGB_8888, true)
            } catch (_: Throwable) {
                null
            } ?: return null
            val scale = (job.widthPx / job.page.width).toFloat()
            PageRenderer.drawElementList(
                Canvas(copy), delta, scale, 0f, 0f, workerStrokes, workerElements,
            )
            return Entry(copy, job.page, job.hidden, job.widthPx, job.heightPx, job.generation)
        } finally {
            synchronized(lock) { pinnedBitmap = null }
        }
    }

    /** Draw one page into a fresh bitmap. Called on the worker, never holding [lock]. */
    private fun rasterise(job: Raster): Entry? {
        val bitmap = try {
            Bitmap.createBitmap(job.widthPx, job.heightPx, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return null
        }
        val scale = (job.widthPx / job.page.width).toFloat()
        PageRenderer.drawElements(
            Canvas(bitmap), job.page, scale, 0f, 0f, workerStrokes, workerElements, job.hidden,
        )
        return Entry(bitmap, job.page, job.hidden, job.widthPx, job.heightPx, job.generation)
    }

    /**
     * The smallest bucket width at or above [widthPx], or null once that would blow the budget on
     * width alone. Buckets start at [BUCKET_BASE] and step by [BUCKET_RATIO].
     */
    private fun bucketWidth(widthPx: Float): Int? {
        var w = BUCKET_BASE.toFloat()
        while (w < widthPx) {
            w *= BUCKET_RATIO
            if (w > budgetPx) return null
        }
        return w.toInt()
    }

    private companion object {
        const val THREAD_NAME = "ink-raster"
        const val BYTES_PER_PX = 4
        const val INK_PAGE_SHARE = 0.18
        const val PREFETCH_HEADROOM = 0.75

        /** Narrowest bucket; below this a page is a thumbnail and the raster is nearly free. */
        const val BUCKET_BASE = 256

        /** Geometric step between buckets: ≤19% upscale between rasterisations. */
        const val BUCKET_RATIO = 1.19f
    }
}

/** True when [page] has at least one element on a non-hidden layer that needs ink rendering. */
internal fun hasVisibleElements(page: Page, hidden: Set<Int>): Boolean {
    for (i in page.layers.indices) {
        if (i !in hidden && page.layers[i].elements.isNotEmpty()) return true
    }
    return false
}

/**
 * How many pages either side of the viewport keep their ink raster alive.
 *
 * The margin is what makes a scroll *reversible*: the canvas used to retain only the pages on
 * screen, so the page a flick had just left was recycled on the very next frame and flicking back
 * paid a full re-raster for a page that had been drawn a moment ago. One page either side covers a
 * reading-speed scroll without holding a document's worth of bitmaps — the shared budget still
 * evicts them first ([InkCache.trim]).
 */
internal const val INK_RETAIN_MARGIN = 2

/** The on-screen pages plus [margin] either side, as the set [InkCache.retain] keeps. */
internal fun retainedAround(
    visible: List<PageBox>,
    pageCount: Int,
    margin: Int = INK_RETAIN_MARGIN,
): Set<Int> {
    if (visible.isEmpty() || pageCount <= 0) return emptySet()
    val first = (visible.first().index - margin).coerceAtLeast(0)
    val last = (visible.last().index + margin).coerceAtMost(pageCount - 1)
    if (last < first) return emptySet()
    return (first..last).toHashSet()
}

/** How far past its own width a cached raster may be stretched before the ink would visibly blur. */
internal const val INK_STAND_IN_MAX = 1.45f

/**
 * Whether a raster of [cachedWidth] is a presentable stand-in for a page now drawn at [wantedWidth].
 *
 * Upscaling is the only thing that costs quality, so the bound is on that direction: a raster may
 * stand in while it is stretched by at most [INK_STAND_IN_MAX] (a little past the ~19 % a bucket
 * already implies), and any raster **wider** than the wanted bucket qualifies, because shrinking a
 * sharper bitmap is free. Past the bound the ink would visibly blur, so the caller draws the
 * elements instead and waits for the worker.
 */
internal fun inkStandInUsable(cachedWidth: Int, wantedWidth: Int): Boolean {
    if (cachedWidth <= 0 || wantedWidth <= 0) return false
    return wantedWidth <= cachedWidth || wantedWidth <= cachedWidth * INK_STAND_IN_MAX
}
