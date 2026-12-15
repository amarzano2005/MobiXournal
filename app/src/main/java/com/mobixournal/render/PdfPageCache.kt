package com.mobixournal.render

import android.graphics.Bitmap
import java.io.Closeable
import java.io.File

private const val MAX_TILES_PER_FRAME = PdfTileGeometry.MAX_TILES_PER_FRAME
private const val PREFETCH_HEADROOM = PdfTileGeometry.PREFETCH_HEADROOM

/**
 * Rasterises the pages of a single PDF to bitmaps for use as page backgrounds. Wraps the framework
 * [PdfRenderer] (dependency-free, API 21+ — see the dependency-free goal in `docs/pdf.md`).
 *
 * Rendering is the expensive part of scrolling a long PDF-backed document, so the cache is built to
 * keep it off the drawing frame:
 *  - entries are keyed by page, target-width bucket and (for tiles) grid cell, and evicted
 *    **least-recently-used** under a heap-proportional byte budget, so the pages you are actually
 *    scrolling through survive;
 *  - [request] returns the best whole-page bitmap already cached for that page (any width — the
 *    renderer scales it) and queues the exact size on a worker, calling [onPageReady] when the sharp
 *    version lands. It only rasterises inline when *nothing* is cached for the page, since drawing
 *    no background at all reads as a blank page;
 *  - [requestTiles] takes over past the whole-page ceiling: at high zoom only the visible cells of
 *    the page are rasterised, each at the true on-screen resolution, so text stays sharp however far
 *    you zoom while the heap stays bounded by the viewport rather than the page;
 *  - [prefetch] warms pages just outside the viewport so scrolling meets a filled cache.
 */
class PdfPageCache(
    val source: File,
    budget: BitmapBudget = BitmapBudget.shared,
) : BitmapLruCache<PdfPageCache.Key>(budget, "pdf-raster"), Closeable {

    // The platform renderer can only be handed a file and cannot be told about a font, so a source that lost
    // its font programs is opened through a repaired copy ([PdfRepairFiles]) — the document's own bytes stay
    // the user's own.
    private val rasterSource = PdfRasterSource(source) { PdfRepairFiles.renderable(it) }

    /**
     * Whole-page entries indexed page → cached widths, so [nearest] is a sorted lookup instead of a
     * scan of every entry. A pinch calls it on the drawing thread for each visible page each frame,
     * and the cache holds hundreds of tiles at high zoom.
     */
    private val pageWidths = HashMap<Int, java.util.TreeSet<Int>>()
    private val tileScaleCounts = HashMap<Int, HashMap<Int, Int>>()
    private val tileScales = HashMap<Int, java.util.TreeSet<Int>>()

    /**
     * Bumped whenever the cache's contents change, so [requestTiles] can tell a repeat of the same
     * request (reuse the memoised tile list) from one whose answer may have grown.
     */
    private var generation = 0
    /** Last tile list handed out per page, valid while grid and [generation] are unchanged. */
    private val tileMemo = HashMap<Int, TileMemo>()

    /**
     * The tile cells covering the viewport right now, per page. Eviction skips these: without it a
     * high zoom whose visible tiles plus prefetch ring outgrow [budget] evicts the very tiles being
     * drawn, so the next frame falls back to the upscaled whole-page bitmap, re-queues them, and the
     * page flickers between blurry and sharp forever. Kept flat in [pinnedKeys] so the eviction loop
     * tests membership once per candidate. Pruned by [retain] as pages leave the viewport.
     */
    private val pinnedByPage = HashMap<Int, Set<Key>>()
    private val pinnedKeys = HashSet<Key>()
    private val softPinnedByPage = HashMap<Int, Set<Key>>()
    private val softPinnedKeys = HashSet<Key>()
    private val sizes = HashMap<Int, Pair<Double, Double>>()
    private val latestPageWidth = HashMap<Int, Int>()
    private val latestTileGrid = HashMap<Int, TileGrid>()

    /** Invoked (on the worker thread) whenever a newly rasterised page enters the cache. */
    @Volatile var onPageReady: (() -> Unit)? = null

    /** The page count from the underlying PDF. */
    val pageCount: Int get() = rasterSource.pageCount

    /** Page [i]'s (width, height) in points (1/72"), the same unit `.xopp` uses. */
    fun pageSizePt(i: Int): Pair<Double, Double> {
        rasterSource.checkSource { synchronized(lock) { discardAll() } }
        synchronized(lock) { sizes[i] }?.let { return it }
        val size = rasterSource.pageSizePt(i)
        synchronized(lock) { sizes[i] = size }
        return size
    }

    /**
     * The best whole-page bitmap available for page [i] at [targetWidthPx]. An exact-bucket hit is
     * returned as-is; otherwise the nearest cached width for that page is returned as a stand-in
     * (upscaled by the renderer) and, below the tile threshold, the exact size is queued in the
     * background. In tile mode, tiles own high-resolution sharpness and whole-page rasters are
     * never queued. Null if out of range or closed.
     */
    fun request(i: Int, targetWidthPx: Int): Bitmap? {
        if (targetWidthPx <= 0 || i < 0) return null
        rasterSource.checkSource { synchronized(lock) { discardAll() } }
        if (closed || i >= pageCount) return null
        val (pw, ph) = pageSizePt(i)
        val key = Key(i, PdfTileGeometry.rasterWidth(pw, ph, budget, targetWidthPx))
        val inTileMode = PdfTileGeometry.tileScale(pw, ph, budget, targetWidthPx) != null
        synchronized(lock) {
            latestPageWidth[i] = key.width
            if (inTileMode) return cache[key] ?: nearest(i, key.width)
            latestTileGrid.remove(i)
            if (softPinnedByPage.remove(i) != null) rebuildSoftPinned()
            cache[key]?.let {
                pinWholePage(i, key)
                return it
            }
            enqueue(key, priority = true)
            val fallbackWidth = nearestWidth(i, key.width) ?: return null
            val fallbackKey = Key(i, fallbackWidth)
            pinWholePage(i, fallbackKey)
            return cache[fallbackKey]
        }
    }

    /** Return the best already-cached bitmap for page [i] without queuing new background raster work. */
    fun requestCachedOnly(i: Int, targetWidthPx: Int): Bitmap? {
        if (targetWidthPx <= 0 || i < 0 || closed || i >= pageCount) return null
        val (pw, ph) = pageSizePt(i)
        val width = PdfTileGeometry.rasterWidth(pw, ph, budget, targetWidthPx)
        synchronized(lock) { return nearest(i, width) }
    }

    /**
     * The rasterised tiles covering the visible part of page [i], which the caller draws over the
     * upscaled whole-page bitmap from [request]. The visible region is given as fractions of the
     * page (0..1) so this needs no screen geometry. Empty below the whole-page ceiling — there a
     * single page bitmap is already at full resolution and tiles would only duplicate it. Tiles not
     * yet rasterised are queued and omitted; they appear on a later frame via [onPageReady].
     */
    fun requestTiles(
        i: Int,
        targetWidthPx: Int,
        visLeft: Float,
        visTop: Float,
        visRight: Float,
        visBottom: Float,
        queueMissing: Boolean = true,
    ): List<PdfTile> {
        if (targetWidthPx <= 0 || i < 0) return emptyList()
        rasterSource.checkSource { synchronized(lock) { discardAll() } }
        if (closed || i >= pageCount) return emptyList()
        val (pw, ph) = pageSizePt(i)
        val wholeW = PdfTileGeometry.rasterWidth(pw, ph, budget, targetWidthPx)
        val scale = PdfTileGeometry.tileScale(pw, ph, budget, targetWidthPx) ?: return emptyList()
        val maxTileBytes = (budget.totalBytes * PdfTileGeometry.VISIBLE_TILE_SHARE).toLong()
        val grid = PdfTileGeometry.fitTileGridToBudget(
            pw, ph, scale, wholeW, visLeft, visTop, visRight, visBottom, maxTileBytes,
        ) ?: return emptyList()
        synchronized(lock) {
            if (queueMissing) latestTileGrid[i] = grid
            val memo = tileMemo[i]
            if (memo != null && memo.matches(grid.scale, grid.c0, grid.c1, grid.r0, grid.r1, generation, queueMissing)) {
                val cellCount = (grid.c1 - grid.c0 + 1) * (grid.r1 - grid.r0 + 1)
                val complete = memo.tiles.size >= cellCount && memo.tiles.none { it.isStandIn }
                pin(i, grid, memo.standInGrid, keepWholePage = !complete, wholeTargetWidth = wholeW)
                return memo.tiles
            }
            val exact = ArrayList<PdfTile>((grid.c1 - grid.c0 + 1) * (grid.r1 - grid.r0 + 1))
            var queued = 0
            var missing = 0
            for (r in grid.r0..grid.r1) for (c in grid.c0..grid.c1) {
                val bmp = cache[Key(i, grid.scale, c, r)]
                if (bmp == null) {
                    missing++
                    if (queueMissing && queued < MAX_TILES_PER_FRAME) {
                        enqueue(Key(i, grid.scale, c, r), priority = true)
                        queued++
                    }
                    continue
                }
                exact += PdfTileGeometry.makeTile(bmp, c, r, grid.scale, grid.fullH)
            }
            val standInGrid = if (missing > 0) {
                nearestTileScale(i, grid.scale)?.let { standInScale ->
                    PdfTileGeometry.visibleTileGrid(pw, ph, standInScale, visLeft, visTop, visRight, visBottom)
                }
            } else null
            val tiles = if (standInGrid != null) collectStandInTiles(i, standInGrid).also { it.addAll(exact) } else exact
            pin(i, grid, standInGrid, keepWholePage = missing > 0, wholeTargetWidth = wholeW)
            if (queueMissing && budget.used() < budget.totalBytes * PREFETCH_HEADROOM) {
                queued += prefetchRing(i, grid, queued)
            }
            tileMemo[i] = TileMemo(grid.scale, grid.c0, grid.c1, grid.r0, grid.r1, generation, queueMissing, tiles, standInGrid)
            return tiles
        }
    }

    /** Caller holds [lock]. Collect already-cached stand-in tiles for [standInGrid]. */
    private fun collectStandInTiles(i: Int, standInGrid: TileGrid): ArrayList<PdfTile> {
        val out = ArrayList<PdfTile>((standInGrid.c1 - standInGrid.c0 + 1) * (standInGrid.r1 - standInGrid.r0 + 1))
        for (r in standInGrid.r0..standInGrid.r1) for (c in standInGrid.c0..standInGrid.c1) {
            val bmp = cache[Key(i, standInGrid.scale, c, r)] ?: continue
            out += PdfTileGeometry.makeTile(bmp, c, r, standInGrid.scale, standInGrid.fullH, isStandIn = true)
        }
        return out
    }

    /**
     * Queue the ring of cells just outside the visible block, so a pan meets rasterised tiles at its
     * leading edge instead of the blurry under-layer. Caller holds [lock]; returns how many were
     * queued, never more than the remaining budget or [PdfTileGeometry.PREFETCH_MAX_PER_FRAME].
     */
    private fun prefetchRing(i: Int, grid: TileGrid, queued: Int): Int {
        val headroomTiles = (budget.headroom() / PdfTileGeometry.TILE_BYTES_APPROX).toInt().coerceAtLeast(0)
        val budgetCells = minOf(
            PdfTileGeometry.MAX_TILES_PER_FRAME - queued,
            PdfTileGeometry.PREFETCH_MAX_PER_FRAME,
            headroomTiles,
        )
        if (budgetCells <= 0) return 0
        var count = 0
        for (r in (grid.r0 - 1)..(grid.r1 + 1)) for (c in (grid.c0 - 1)..(grid.c1 + 1)) {
            if (r in grid.r0..grid.r1 && c in grid.c0..grid.c1) continue
            if (r < 0 || c < 0 || r >= grid.rows || c >= grid.cols) continue
            val key = Key(i, grid.scale, c, r)
            if (cache.containsKey(key)) continue
            enqueue(key)
            if (++count >= budgetCells) return count
        }
        return count
    }

    /** Caller holds [lock]. Hard-pin page [i]'s whole-page bitmap while not in tile mode. */
    private fun pinWholePage(i: Int, wholeKey: Key) {
        val keys = setOf(wholeKey)
        if (pinnedByPage[i] == keys) return
        pinnedByPage[i] = keys
        rebuildPinned()
    }

    /**
     * Caller holds [lock]. Hard-pin page [i]'s visible exact tiles and soft-pin any stand-in tiles
     * or whole-page fallback. Touches soft keys BEFORE exact tiles so exact tiles remain freshest
     * in LRU order.
     */
    private fun pin(i: Int, grid: TileGrid, standInGrid: TileGrid?, keepWholePage: Boolean, wholeTargetWidth: Int) {
        val soft = HashSet<Key>()
        if (keepWholePage) {
            nearestWidth(i, wholeTargetWidth)?.let { w ->
                val wholeKey = Key(i, w)
                soft += wholeKey
                cache[wholeKey]
            }
        }
        if (standInGrid != null) {
            for (r in standInGrid.r0..standInGrid.r1) for (c in standInGrid.c0..standInGrid.c1) {
                val key = Key(i, standInGrid.scale, c, r)
                if (cache[key] != null) soft += key
            }
        }
        val hard = HashSet<Key>((grid.c1 - grid.c0 + 1) * (grid.r1 - grid.r0 + 1))
        for (r in grid.r0..grid.r1) for (c in grid.c0..grid.c1) {
            val key = Key(i, grid.scale, c, r)
            hard += key
            cache[key]
        }
        if (pinnedByPage[i] != hard) {
            pinnedByPage[i] = hard
            rebuildPinned()
        }
        val changedSoft = if (soft.isEmpty()) softPinnedByPage.remove(i) != null
        else if (softPinnedByPage[i] != soft) { softPinnedByPage[i] = soft; true } else false
        if (changedSoft) rebuildSoftPinned()
    }

    /** Caller holds [lock]. */
    private fun rebuildPinned() {
        pinnedKeys.clear()
        for (keys in pinnedByPage.values) pinnedKeys += keys
    }

    /** Caller holds [lock]. */
    private fun rebuildSoftPinned() {
        softPinnedKeys.clear()
        for (keys in softPinnedByPage.values) softPinnedKeys += keys
    }

    /**
     * Drop the pins of pages that have left the viewport. Call once per frame with the pages being
     * drawn (matching [PdfPageCache.requestTiles]'s page numbering); without it a scroll would leave
     * every page it passed pinned and eviction would have nothing left to reclaim.
     */
    fun retain(pages: Set<Int>) {
        synchronized(lock) {
            if (pinnedByPage.keys.retainAll(pages)) rebuildPinned()
            if (softPinnedByPage.keys.retainAll(pages)) rebuildSoftPinned()
        }
    }

    /** Queue page [i] at [targetWidthPx] for background rasterisation if it isn't cached already. */
    fun prefetch(i: Int, targetWidthPx: Int) {
        if (targetWidthPx <= 0 || i < 0) return
        rasterSource.checkSource { synchronized(lock) { discardAll() } }
        if (closed || i >= pageCount) return
        if (budget.used() >= budget.totalBytes * PREFETCH_HEADROOM) return
        val (pw, ph) = pageSizePt(i)
        if (PdfTileGeometry.tileScale(pw, ph, budget, targetWidthPx) != null) return
        val key = Key(i, PdfTileGeometry.rasterWidth(pw, ph, budget, targetWidthPx))
        synchronized(lock) {
            if (cache.containsKey(key)) return
            if (budget.used() + estimatedBytes(key) > (budget.totalBytes * PREFETCH_HEADROOM).toLong()) return
            enqueue(key)
        }
    }

    /** Rasterise page [i] at [targetWidthPx] synchronously (used off the drawing path, e.g. tests). */
    fun render(i: Int, targetWidthPx: Int): Bitmap? {
        if (targetWidthPx <= 0 || i < 0) return null
        rasterSource.checkSource { synchronized(lock) { discardAll() } }
        if (closed || i >= pageCount) return null
        val (pw, ph) = pageSizePt(i)
        val key = Key(i, PdfTileGeometry.rasterWidth(pw, ph, budget, targetWidthPx))
        synchronized(lock) { cache[key]?.let { return it } }
        return produce(key)
    }

    /** Caller holds [lock]. Drop everything derived from the bytes we were rendering. */
    override fun onDiscard() {
        pageWidths.clear()
        tileScaleCounts.clear()
        tileScales.clear()
        tileMemo.clear()
        pinnedByPage.clear()
        pinnedKeys.clear()
        softPinnedByPage.clear()
        softPinnedKeys.clear()
        sizes.clear()
        latestPageWidth.clear()
        latestTileGrid.clear()
    }

    override fun stale(key: Key): Boolean {
        if (super.stale(key)) return true
        if (!key.tiled) {
            if (latestTileGrid.containsKey(key.page)) return true
            val wanted = latestPageWidth[key.page]
            return wanted != null && wanted != key.width
        }
        val grid = latestTileGrid[key.page] ?: return true
        return key.width != grid.scale ||
            key.col !in (grid.c0 - 1)..(grid.c1 + 1) ||
            key.row !in (grid.r0 - 1)..(grid.r1 + 1)
    }

    /** Caller holds [lock]. Approximate byte footprint of [key] for prefetch headroom gating. */
    private fun estimatedBytes(key: Key): Long {
        if (key.tiled) return PdfTileGeometry.TILE_BYTES_APPROX
        val (pw, ph) = sizes[key.page] ?: return budget.perEntryBytes(PdfTileGeometry.PAGE_SHARE)
        if (pw <= 0.0) return budget.perEntryBytes(PdfTileGeometry.PAGE_SHARE)
        val fullH = (key.width.toLong() * ph / pw).toInt().coerceAtLeast(1)
        return key.width.toLong() * fullH * 4L
    }

    override fun skipLowPriority(key: Key): Boolean =
        budget.used() + estimatedBytes(key) > (budget.totalBytes * PREFETCH_HEADROOM).toLong()

    /** Caller holds [lock]. Any answer memoised from the old contents is now suspect. */
    override fun onCacheChanged() {
        generation++
    }

    /** A cache entry: a whole page at a width bucket, or one cell of that width's tile grid. */
    data class Key(val page: Int, val width: Int, val col: Int = -1, val row: Int = -1) {
        val tiled get() = col >= 0
    }

    override fun announce() {
        onPageReady?.invoke()
    }

    override fun produce(key: Key): Bitmap? {
        if (closed || key.page >= pageCount) return null
        val (pw, ph) = pageSizePt(key.page)
        val fullW = key.width
        val fullH = (fullW.toLong() * ph / pw).toInt().coerceAtLeast(1)
        val bmp = if (!key.tiled) {
            rasterSource.rasterise(key.page, fullW, fullH)
        } else {
            rasterSource.rasterise(key.page, fullW, fullH, key.col, key.row)
        } ?: return null
        put(key, bmp) // takes the cache lock itself; must not be called holding it
        return bmp
    }

    /**
     * Caller holds [lock]. The cached *whole-page* bitmap for page [i] whose width is closest to
     * [w], if any. Tiles are never a stand-in — they cover only part of the page.
     */
    private fun nearest(i: Int, w: Int): Bitmap? = nearest(pageWidths[i], w) { Key(i, it) }

    /** Caller holds [lock]. The cached whole-page width closest to [w], if any. */
    private fun nearestWidth(i: Int, w: Int): Int? = closestIn(pageWidths[i], w)

    /** Caller holds [lock]. The nearest cached tile scale for page [i] other than [excludeScale]. */
    private fun nearestTileScale(i: Int, excludeScale: Int): Int? {
        val scales = tileScales[i] ?: return null
        val below = scales.lower(excludeScale)
        val above = scales.higher(excludeScale)
        return when {
            below == null -> above
            above == null -> below
            excludeScale - below <= above - excludeScale -> below
            else -> above
        }
    }

    private fun closestIn(set: java.util.TreeSet<Int>?, target: Int): Int? {
        if (set == null) return null
        val below = set.floor(target)
        val above = set.ceiling(target)
        return when {
            below == null -> above
            above == null -> below
            target - below <= above - target -> below
            else -> above
        }
    }

    /** Caller holds [lock]. Track a whole-page entry's width or a tile entry's scale. */
    override fun index(key: Key) {
        if (!key.tiled) {
            pageWidths.getOrPut(key.page) { java.util.TreeSet() }.add(key.width)
            return
        }
        val counts = tileScaleCounts.getOrPut(key.page) { HashMap() }
        val prev = counts[key.width] ?: 0
        counts[key.width] = prev + 1
        if (prev == 0) tileScales.getOrPut(key.page) { java.util.TreeSet() }.add(key.width)
    }

    /** Caller holds [lock]. Forget an evicted whole-page width or tile scale when its last cell leaves. */
    override fun unindex(key: Key) {
        if (!key.tiled) {
            val widths = pageWidths[key.page] ?: return
            widths.remove(key.width)
            if (widths.isEmpty()) pageWidths.remove(key.page)
            return
        }
        val counts = tileScaleCounts[key.page] ?: return
        val next = (counts[key.width] ?: 0) - 1
        if (next <= 0) {
            counts.remove(key.width)
            if (counts.isEmpty()) tileScaleCounts.remove(key.page)
            val scales = tileScales[key.page] ?: return
            scales.remove(key.width)
            if (scales.isEmpty()) tileScales.remove(key.page)
        } else {
            counts[key.width] = next
        }
    }

    /**
     * Caller holds [lock]. The tiles on screen right now survive eviction's first pass — see
     * [pinnedByPage] for what happens when they don't.
     */
    override fun spared(key: Key) = key in pinnedKeys

    /** Caller holds [lock]. Stand-ins and whole-page fallbacks yield before [spared] visible entries. */
    override fun softSpared(key: Key) = key in softPinnedKeys

    /**
     * How many holders this instance has, for the shared instances handed out by [shared]. Only
     * meaningful while [registered]; a directly constructed cache has exactly one owner and is torn
     * down by the first [close].
     */
    private var refs = 1
    private var registered = false

    /** True for the refcounted instances [shared] hands out, where [close] is "release one claim". */
    val isShared: Boolean get() = synchronized(registry) { registered }

    /**
     * Release this holder's claim. A shared instance is only really torn down by its **last** holder;
     * a directly constructed one closes at once. Idempotent per holder, so the existing
     * "set a new source, close the old one" flow needs no change.
     */
    override fun close() {
        synchronized(registry) {
            if (registered) {
                if (--refs > 0) return
                if (registry[source.absolutePath] === this) registry.remove(source.absolutePath)
            }
        }
        if (!shutdown()) return
        rasterSource.close()
    }

    companion object {
        /** Live shared caches by absolute PDF path — see [shared]. Guarded by its own monitor. */
        private val registry = HashMap<String, PdfPageCache>()

        /**
         * The one cache for [file], creating it on first use and refcounting it after.
         *
         * Mirroring a PDF-backed document opens the *same* file in both panes, and a cache per pane
         * means a second `PdfRenderer` and a second set of rasterised pages against one shared
         * bitmap budget. Both panes take this instance instead, and the last one to [close] it
         * releases the file.
         */
        fun shared(file: File): PdfPageCache = synchronized(registry) {
            val key = file.absolutePath
            registry[key]?.takeIf { it.refs > 0 }?.also { it.refs++ }
                ?: PdfPageCache(file).also { it.registered = true; registry[key] = it }
        }
    }
}
