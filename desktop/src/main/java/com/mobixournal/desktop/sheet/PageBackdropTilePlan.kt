package com.mobixournal.desktop.sheet

import kotlin.math.abs
import kotlin.math.floor

/** Grid cell coordinate for a 512 px PDF tile. */
internal data class TileCell(val col: Int, val row: Int)

/**
 * Pure tile-planning helpers for [PageBackdrop]: nearest stand-in scale choice, overlapping
 * stand-in grid cells, and bounded 1-cell prefetch ring around the visible tile window.
 */
internal object PageBackdropTilePlan {
    const val PREFETCH_MAX_PER_FRAME = 4
    const val PREFETCH_CACHE_HEADROOM = 0.75
    const val ZOOM_SETTLE_MS = 120L
    const val ZOOM_SETTLE_NANOS = ZOOM_SETTLE_MS * 1_000_000L

    /** Choose the nearest cached tile scale != [wantedScale], tie-breaking toward higher detail. */
    fun nearestStandInScale(cachedScales: Collection<Float>, wantedScale: Float): Float? =
        cachedScales
            .asSequence()
            .filter { it > 0f && it != wantedScale }
            .minWithOrNull(compareBy<Float> { abs(it - wantedScale) }.thenByDescending { it })

    /** Return all grid cells at [fullW]x[fullH] overlapping normalised bounds `[visL, visT, visR, visB]`. */
    fun overlappingCells(
        fullW: Int,
        fullH: Int,
        tilePx: Int,
        visL: Float,
        visT: Float,
        visR: Float,
        visB: Float,
    ): List<TileCell> {
        if (fullW <= 0 || fullH <= 0 || tilePx <= 0) return emptyList()
        val cols = (fullW + tilePx - 1) / tilePx
        val rows = (fullH + tilePx - 1) / tilePx
        val c0 = floor(visL.coerceIn(0f, 1f) * fullW / tilePx).toInt().coerceIn(0, cols - 1)
        val c1 = floor((visR.coerceIn(0f, 1f) * fullW - 1f).coerceAtLeast(0f) / tilePx).toInt().coerceIn(0, cols - 1)
        val r0 = floor(visT.coerceIn(0f, 1f) * fullH / tilePx).toInt().coerceIn(0, rows - 1)
        val r1 = floor((visB.coerceIn(0f, 1f) * fullH - 1f).coerceAtLeast(0f) / tilePx).toInt().coerceIn(0, rows - 1)
        if (c1 < c0 || r1 < r0) return emptyList()
        val out = ArrayList<TileCell>((c1 - c0 + 1) * (r1 - r0 + 1))
        for (r in r0..r1) {
            for (c in c0..c1) {
                out += TileCell(c, r)
            }
        }
        return out
    }

    /**
     * Bounded 1-cell ring around `[c0..c1] x [r0..r1]`, clamped to `[0..cols-1] x [0..rows-1]`,
     * excluding interior cells and capped at [maxCount].
     */
    fun prefetchRing(
        c0: Int,
        c1: Int,
        r0: Int,
        r1: Int,
        cols: Int,
        rows: Int,
        maxCount: Int = PREFETCH_MAX_PER_FRAME,
    ): List<TileCell> {
        if (cols <= 0 || rows <= 0 || maxCount <= 0 || c1 < c0 || r1 < r0) return emptyList()
        val out = ArrayList<TileCell>(maxCount)
        val rc0 = (c0 - 1).coerceAtLeast(0)
        val rc1 = (c1 + 1).coerceAtMost(cols - 1)
        val rr0 = (r0 - 1).coerceAtLeast(0)
        val rr1 = (r1 + 1).coerceAtMost(rows - 1)
        for (r in rr0..rr1) {
            for (c in rc0..rc1) {
                if (c in c0..c1 && r in r0..r1) continue
                out += TileCell(c, r)
                if (out.size >= maxCount) return out
            }
        }
        return out
    }

    /** True when prefetching is permitted under current cache occupancy and zoom-burst state. */
    fun canPrefetch(cacheBytes: Long, maxCacheBytes: Long, deferNewWork: Boolean): Boolean =
        !deferNewWork && cacheBytes < (maxCacheBytes * PREFETCH_CACHE_HEADROOM).toLong()

    /** True when a zoom event at [lastZoomNanos] is still within the 120 ms idle settle window. */
    fun isZoomBurstActive(lastZoomNanos: Long, nowNanos: Long): Boolean =
        lastZoomNanos > 0L && (nowNanos - lastZoomNanos) in 0L until ZOOM_SETTLE_NANOS
}
