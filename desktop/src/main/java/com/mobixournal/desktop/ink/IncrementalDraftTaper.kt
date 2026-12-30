package com.mobixournal.desktop.ink

import androidx.compose.ui.graphics.Path
import com.mobixournal.desktop.sheet.PageInk
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.render.InkGeometry

/**
 * Incremental chunked Skia [Path] builder for live variable-width pressure drafts.
 *
 * Freezes completed chunks of [CHUNK_POINTS] points into immutable [Path] instances once they lie
 * inside [IncrementalSmoothing.stablePrefix], rebuilding only the short active tail each frame.
 * Every chunk overlaps its neighbour by one vertex so adjacent vertex discs cover the seam with
 * zero gaps for opaque ink.
 */
internal class IncrementalDraftTaper {

    private val frozenChunks = ArrayList<Path>()
    private var frozenEnd = 0
    private var cachedScale = Float.NaN

    /** Approximate point count held in this cache entry, for [StrokePathCache]'s LRU budget. */
    var pointCount: Int = 0
        private set

    /** Total points fed into tail rebuilds — read by unit tests to prove O(1) per-frame work. */
    var rebuiltTailPoints: Long = 0L
        private set

    /** Number of currently frozen immutable chunk paths. */
    val frozenChunkCount: Int get() = frozenChunks.size

    fun update(points: List<StrokePoint>, stablePrefix: Int, scale: Float): List<Path> {
        val size = points.size
        pointCount = size
        if (scale != cachedScale || stablePrefix < frozenEnd || size < frozenEnd) {
            frozenChunks.clear()
            frozenEnd = 0
            cachedScale = scale
        }
        // Freeze full chunks whose vertices will no longer be revised by IncrementalSmoothing.
        // Keep one extra vertex at the boundary so consecutive chunks share the joint disc.
        while (stablePrefix - frozenEnd >= CHUNK_POINTS && frozenEnd + CHUNK_POINTS < size) {
            val endExclusive = frozenEnd + CHUNK_POINTS + 1
            val shapes = InkGeometry.taperShapes(points.subList(frozenEnd, endExclusive), scale, 0f, 0f)
            frozenChunks += PageInk.taperShapesPath(shapes)
            frozenEnd += CHUNK_POINTS
        }
        val tailCount = size - frozenEnd
        val tailPath = if (tailCount >= 2) {
            rebuiltTailPoints += tailCount
            val shapes = InkGeometry.taperShapes(points.subList(frozenEnd, size), scale, 0f, 0f)
            PageInk.taperShapesPath(shapes)
        } else {
            null
        }
        return if (tailPath != null) {
            ArrayList<Path>(frozenChunks.size + 1).apply {
                addAll(frozenChunks)
                add(tailPath)
            }
        } else {
            frozenChunks.toList()
        }
    }

    companion object {
        const val CHUNK_POINTS = 64
    }
}
