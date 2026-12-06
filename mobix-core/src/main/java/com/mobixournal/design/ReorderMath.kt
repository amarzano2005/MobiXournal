package com.mobixournal.design

import kotlin.math.abs

/**
 * Pure, JVM-testable geometry and list arithmetic for drag-to-reorder across Android and Desktop.
 *
 * Unifies target resolution (uniform pitch, variable item sizes, center-crossing, and virtualized
 * viewport spans), neighbor gap-opening shifts, edge auto-scroll speed, and immutable list moves.
 */
object ReorderMath {

    /** A visible item's span in viewport pixels (used by virtualized `LazyColumn` hosts). */
    data class Span(val index: Int, val start: Float, val size: Float)

    /**
     * Resolves the destination index when item [from] has travelled [offsetPx] in a list whose
     * items have variable [sizes] (falling back to [fallbackPx] for unmeasured items).
     *
     * Places the carried item's leading edge among item leading edges and picks the nearest one
     * (ties resolve to the later index). Clamps to `0 until count`; returns [from] if invalid.
     */
    fun dropTarget(
        from: Int,
        offsetPx: Float,
        sizes: List<Int>,
        fallbackPx: Int,
        count: Int,
    ): Int {
        if (from !in 0 until count) return from
        val fallback = fallbackPx.takeIf { it > 0 } ?: sizes.firstOrNull { it > 0 } ?: return from
        fun sizeAt(index: Int): Int = sizes.getOrNull(index)?.takeIf { it > 0 } ?: fallback
        var start = 0f
        for (i in 0 until from) start += sizeAt(i)
        val lifted = start + offsetPx
        var best = from
        var bestDist = Float.MAX_VALUE
        var edge = 0f
        for (i in 0 until count) {
            val dist = abs(lifted - edge)
            if (dist <= bestDist) {
                bestDist = dist
                best = i
            }
            edge += sizeAt(i)
        }
        return best
    }

    /** Uniform-pitch overload of [dropTarget] for fixed-size rows or chips. */
    fun dropTarget(from: Int, offsetPx: Float, pitchPx: Int, count: Int): Int =
        dropTarget(from, offsetPx, emptyList(), pitchPx, count)

    /**
     * Resolves the destination index by comparing the carried item's center against its stationary
     * neighbors' centers (used when rows have significantly different heights).
     */
    fun centerCrossTarget(from: Int, travelPx: Float, sizes: List<Int>): Int {
        if (from !in sizes.indices || sizes.any { it <= 0 }) return from
        val direction = if (travelPx < 0f) -1 else 1
        val distance = abs(travelPx)
        var edge = sizes[from] / 2f
        var target = from
        var neighbor = from + direction
        while (neighbor in sizes.indices) {
            val size = sizes[neighbor]
            if (distance < edge + size / 2f) break
            target = neighbor
            edge += size
            neighbor += direction
        }
        return target
    }

    /**
     * How far stationary item [index] should shift (in px) to open the gap at [landing] while
     * [from] (of size [carriedSizePx]) is being carried.
     */
    fun neighborShift(index: Int, from: Int, landing: Int, carriedSizePx: Float): Float {
        if (from < 0 || carriedSizePx <= 0f || index == from) return 0f
        return when {
            from < landing && index in (from + 1)..landing -> -carriedSizePx
            landing < from && index in landing until from -> carriedSizePx
            else -> 0f
        }
    }

    /**
     * Target index for the first item of [picked] when dragging [from] to [landing], keeping the
     * grabbed item ([from]) aligned with [landing] wherever [count] has room for the block.
     */
    fun groupDragTarget(picked: Set<Int>, from: Int, landing: Int, count: Int): Int? {
        val run = picked.filter { it in 0 until count }.sorted()
        if (run.isEmpty()) return null
        val runIndex = run.indexOf(from).takeIf { it >= 0 } ?: return null
        val room = (count - run.size).coerceAtLeast(0)
        return (landing - runIndex).coerceIn(0, room)
    }

    /**
     * How far stationary item [index] should shift (in px) to open a [picked.size]-row gap at
     * [target] while [picked] items (each of size [rowSizePx]) are being carried together.
     * Matches the stationary permutation of [moveGroup].
     */
    fun groupNeighborShift(
        index: Int,
        picked: Set<Int>,
        target: Int,
        count: Int,
        rowSizePx: Float,
    ): Float {
        if (rowSizePx <= 0f || index !in 0 until count) return 0f
        val lift = picked.filter { it in 0 until count }.toSet()
        if (lift.isEmpty() || lift.size >= count || index in lift) return 0f
        val clampedTarget = target.coerceIn(0, count - lift.size)
        val restPos = index - lift.count { it < index }
        val newIndex = if (restPos < clampedTarget) restPos else restPos + lift.size
        return (newIndex - index) * rowSizePx
    }

    /**
     * Residual displacement in px to start the drop-settle spring from so the dropped item keeps
     * exact visual continuity across index commit (`from -> to`), then eases smoothly to `0f`.
     */
    fun settleResidual(
        from: Int,
        to: Int,
        releaseOffsetPx: Float,
        sizes: List<Int>,
        fallbackPx: Int = 0,
    ): Float {
        if (from < 0 || to < 0) return 0f
        if (from == to) return releaseOffsetPx
        val fallback = fallbackPx.takeIf { it > 0 } ?: sizes.firstOrNull { it > 0 } ?: 0
        fun sizeAt(index: Int): Int = sizes.getOrNull(index)?.takeIf { it > 0 } ?: fallback
        val slotDelta = when {
            to > from -> ((from + 1)..to).sumOf { sizeAt(it) }.toFloat()
            else -> -((to until from).sumOf { sizeAt(it) }.toFloat())
        }
        return releaseOffsetPx - slotDelta
    }

    /**
     * Returns the index permutation (`newIndex -> oldIndex`) after lifting the contiguous range
     * `first..last` so its first item lands at [target] (matching `PageOps.moveRange`).
     */
    fun moveRange(count: Int, first: Int, last: Int, target: Int): List<Int> {
        if (count <= 0) return emptyList()
        val from = first.coerceIn(0, count - 1)
        val to = last.coerceIn(from, count - 1)
        val at = target.coerceIn(0, count - 1)
        val indices = (0 until count).toList()
        if (at in from..to) return indices
        val block = indices.subList(from, to + 1)
        val rest = indices.filterNot { it in from..to }.toMutableList()
        return rest.apply { addAll(at.coerceAtMost(size), block) }
    }

    /**
     * Returns the index permutation (`newIndex -> oldIndex`) after lifting [picked] in document
     * order so its first item lands at [target] (matching `PageOps.moveAll`).
     */
    fun moveGroup(count: Int, picked: Set<Int>, target: Int): List<Int> {
        if (count <= 0) return emptyList()
        val lift = picked.filter { it in 0 until count }.toSet()
        val indices = (0 until count).toList()
        if (lift.isEmpty() || lift.size >= count) return indices
        val ordered = lift.sorted()
        val rest = indices.filterNot { it in lift }.toMutableList()
        val at = target.coerceIn(0, rest.size)
        return rest.apply { addAll(at, ordered) }
    }

    /**
     * Returns a copy of [items] with the element at [from] moved to [to], or the exact [items]
     * reference unchanged when indices are out of range or `from == to`.
     */
    fun <T> moveItem(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        return items.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    /**
     * Resolves the row index under [pointerPx] among visible [spans], clamping above the first
     * span to the first index and below the last span to the last index.
     */
    fun spanTarget(spans: List<Span>, pointerPx: Float, fallback: Int): Int {
        if (spans.isEmpty()) return fallback
        spans.firstOrNull { pointerPx >= it.start && pointerPx <= it.start + it.size }?.let {
            return it.index
        }
        return if (pointerPx < spans.first().start) spans.first().index else spans.last().index
    }

    /**
     * Computes edge auto-scroll speed (negative near leading edge, positive near trailing edge,
     * zero in the middle band) as a linear ramp inside `[0, edgePx)` and `(viewportPx - edgePx, viewportPx]`.
     */
    fun edgeScrollSpeed(
        posPx: Float,
        itemSizePx: Float,
        viewportPx: Float,
        edgePx: Float,
        maxSpeedPx: Float,
    ): Float {
        if (viewportPx <= 0f || edgePx <= 0f) return 0f
        val endPos = posPx + itemSizePx
        return when {
            posPx < edgePx -> -maxSpeedPx * ((edgePx - posPx) / edgePx).coerceIn(0f, 1f)
            endPos > viewportPx - edgePx ->
                maxSpeedPx * ((endPos - viewportPx + edgePx) / edgePx).coerceIn(0f, 1f)
            else -> 0f
        }
    }
}
