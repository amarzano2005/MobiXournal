package com.mobixournal.render

import java.util.IdentityHashMap

/**
 * Per-holder pinning, tile memoisation, and active-zoom tracking for a shared [PdfPageCache].
 *
 * When two Split View panes mirror the same PDF they share one [PdfPageCache], so flat per-page
 * maps would let one pane unpin or cancel the other pane's visible pages and zoom level. Every
 * holder keeps its own state here, and eviction sees the union of all holders' pins.
 *
 * Caller must hold the owning cache's lock.
 */
internal class PdfCacheHolders {

    private class HolderState {
        val pinnedByPage = HashMap<Int, Set<PdfPageCache.Key>>()
        val softPinnedByPage = HashMap<Int, Set<PdfPageCache.Key>>()
        val latestPageWidth = HashMap<Int, Int>()
        val latestTileGrid = HashMap<Int, TileGrid>()
        val tileMemo = HashMap<Int, TileMemo>()
    }

    private val holders = IdentityHashMap<Any, HolderState>()
    private val pinnedKeys = HashSet<PdfPageCache.Key>()
    private val softPinnedKeys = HashSet<PdfPageCache.Key>()

    private fun state(holder: Any): HolderState = holders.getOrPut(holder) { HolderState() }

    fun setPageWidth(holder: Any, page: Int, width: Int) {
        state(holder).latestPageWidth[page] = width
    }

    fun clearTileMode(holder: Any, page: Int) {
        val h = holders[holder] ?: return
        h.latestTileGrid.remove(page)
        if (h.softPinnedByPage.remove(page) != null) rebuildSoftPinned()
    }

    fun setTileGrid(holder: Any, page: Int, grid: TileGrid) {
        state(holder).latestTileGrid[page] = grid
    }

    fun getTileMemo(holder: Any, page: Int): TileMemo? = holders[holder]?.tileMemo?.get(page)

    fun putTileMemo(holder: Any, page: Int, memo: TileMemo) {
        state(holder).tileMemo[page] = memo
    }

    fun pinWholePage(holder: Any, page: Int, key: PdfPageCache.Key) {
        val h = state(holder)
        val keys = setOf(key)
        if (h.pinnedByPage[page] == keys) return
        h.pinnedByPage[page] = keys
        rebuildPinned()
    }

    fun pinTiles(
        holder: Any,
        page: Int,
        hard: Set<PdfPageCache.Key>,
        soft: Set<PdfPageCache.Key>,
    ) {
        val h = state(holder)
        if (h.pinnedByPage[page] != hard) {
            h.pinnedByPage[page] = hard
            rebuildPinned()
        }
        val changedSoft = if (soft.isEmpty()) {
            h.softPinnedByPage.remove(page) != null
        } else if (h.softPinnedByPage[page] != soft) {
            h.softPinnedByPage[page] = soft
            true
        } else {
            false
        }
        if (changedSoft) rebuildSoftPinned()
    }

    fun retain(holder: Any, pages: Set<Int>) {
        val h = holders[holder] ?: return
        if (h.pinnedByPage.keys.retainAll(pages)) rebuildPinned()
        if (h.softPinnedByPage.keys.retainAll(pages)) rebuildSoftPinned()
        h.latestPageWidth.keys.retainAll(pages)
        h.latestTileGrid.keys.retainAll(pages)
        h.tileMemo.keys.retainAll(pages)
    }

    fun clearHolder(holder: Any) {
        val removed = holders.remove(holder) ?: return
        if (removed.pinnedByPage.isNotEmpty()) rebuildPinned()
        if (removed.softPinnedByPage.isNotEmpty()) rebuildSoftPinned()
    }

    fun clearAll() {
        holders.clear()
        pinnedKeys.clear()
        softPinnedKeys.clear()
    }

    fun isPinned(key: PdfPageCache.Key): Boolean = key in pinnedKeys

    fun isSoftPinned(key: PdfPageCache.Key): Boolean = key in softPinnedKeys

    fun isStale(key: PdfPageCache.Key): Boolean {
        if (!key.tiled) {
            var tracked = false
            for (h in holders.values) {
                val hasTile = key.page in h.latestTileGrid
                val wanted = h.latestPageWidth[key.page]
                if (!hasTile && wanted == null) continue
                tracked = true
                if (!hasTile && wanted == key.width) return false
            }
            return tracked
        }
        for (h in holders.values) {
            val grid = h.latestTileGrid[key.page] ?: continue
            if (key.width == grid.scale &&
                key.col in (grid.c0 - 1)..(grid.c1 + 1) &&
                key.row in (grid.r0 - 1)..(grid.r1 + 1)
            ) {
                return false
            }
        }
        return true
    }

    private fun rebuildPinned() {
        pinnedKeys.clear()
        for (h in holders.values) {
            for (keys in h.pinnedByPage.values) pinnedKeys += keys
        }
    }

    private fun rebuildSoftPinned() {
        softPinnedKeys.clear()
        for (h in holders.values) {
            for (keys in h.softPinnedByPage.values) softPinnedKeys += keys
        }
    }
}
