package com.mobixournal.render

import android.graphics.Path
import com.mobixournal.collections.IdentityLruCache
import com.mobixournal.format.model.StrokePoint
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure identity-keyed LRU store behind [AndroidStrokePathCache].
 *
 * Parameterised over [P] so eviction, 2× pressure weighting, and oversized-stroke bypass are
 * unit-tested directly on the JVM without Robolectric.
 */
internal class PointPathLru<P : Any>(
    maxEntries: Int = AndroidStrokePathCache.MAX_ENTRIES,
    private val maxWeightedPoints: Long = AndroidStrokePathCache.MAX_WEIGHTED_POINTS,
    private val maxSingleWeight: Long = AndroidStrokePathCache.MAX_SINGLE_STROKE_WEIGHT,
) {
    /** Distinguishes filled pressure outlines from stroked polylines sharing the same point list. */
    enum class Kind { POLYLINE, PRESSURE_OUTLINE }

    private class Cached<P : Any>(val path: P, val kind: Kind, val weight: Long)

    private val entries = IdentityLruCache<List<StrokePoint>, Cached<P>>(
        capacity = maxEntries,
        maxWeight = maxWeightedPoints,
        weigh = { it.weight },
    )
    private val builtCount = AtomicInteger(0)

    /** Number of distinct point-list identities currently cached. */
    val size: Int get() = entries.size

    /** Total weighted point count retained in the LRU. */
    val weightedPoints: Long get() = entries.cachedWeight

    /** Total paths constructed since creation or last [clear]. */
    val builds: Int get() = builtCount.get()

    /**
     * Return a cached unit-scale path for [points] matching [kind], or build and cache it when
     * within budget. Oversized strokes are built and returned without entering the cache.
     */
    fun getOrBuild(
        points: List<StrokePoint>,
        kind: Kind,
        build: () -> P,
    ): P {
        val weight = weightOf(points.size, kind)
        if (weight > maxSingleWeight || weight > maxWeightedPoints) {
            builtCount.incrementAndGet()
            return build()
        }
        entries[points]?.takeIf { it.kind == kind }?.let { return it.path }
        val created = build()
        builtCount.incrementAndGet()
        entries.put(points, Cached(created, kind, weight))
        return created
    }

    /** Drop all cached entries and reset build telemetry. */
    fun clear() {
        entries.clear()
        builtCount.set(0)
    }

    companion object {
        /** Pressure outlines store discs + quads, weighted 2× relative to plain polylines. */
        fun weightOf(pointCount: Int, kind: Kind): Long =
            pointCount.toLong() * if (kind == Kind.PRESSURE_OUTLINE) 2L else 1L
    }
}

/**
 * Bounded identity-keyed LRU cache of unit-scale (`scale = 1f, offset = 0f`) [Path] objects for
 * committed Android strokes.
 *
 * Pan and zoom direct draws replay cached paths via `canvas.save(); canvas.translate(offsetX,
 * offsetY); canvas.scale(scale, scale); canvas.drawPath(cached, paint); canvas.restore()` without
 * rebuilding [InkGeometry.taperShapes] on every frame.
 */
class AndroidStrokePathCache(
    maxEntries: Int = MAX_ENTRIES,
    maxWeightedPoints: Long = MAX_WEIGHTED_POINTS,
) {
    private val store = PointPathLru<Path>(maxEntries, maxWeightedPoints)

    val size: Int get() = store.size
    val weightedPoints: Long get() = store.weightedPoints
    val builds: Int get() = store.builds

    /** Return or build the unit-scale polyline [Path] for [points]. */
    fun polyline(points: List<StrokePoint>, close: Boolean = false): Path =
        store.getOrBuild(points, PointPathLru.Kind.POLYLINE) {
            Path().apply {
                moveTo(points[0].x.toFloat(), points[0].y.toFloat())
                for (i in 1 until points.size) {
                    lineTo(points[i].x.toFloat(), points[i].y.toFloat())
                }
                if (close) close()
            }
        }

    /** Return or build the unit-scale filled pressure outline [Path] for [points]. */
    fun pressureOutline(points: List<StrokePoint>): Path =
        store.getOrBuild(points, PointPathLru.Kind.PRESSURE_OUTLINE) {
            val shapes = InkGeometry.taperShapes(points, 1f, 0f, 0f)
            val path = Path()
            val discs = shapes.discs
            var i = 0
            while (i < discs.size) {
                path.addCircle(discs[i], discs[i + 1], discs[i + 2], Path.Direction.CCW)
                i += 3
            }
            val quads = shapes.quads
            var j = 0
            while (j < quads.size) {
                path.moveTo(quads[j], quads[j + 1])
                path.lineTo(quads[j + 2], quads[j + 3])
                path.lineTo(quads[j + 4], quads[j + 5])
                path.lineTo(quads[j + 6], quads[j + 7])
                path.close()
                j += 8
            }
            path
        }

    /** Release all retained paths. */
    fun clear() = store.clear()

    companion object {
        const val MAX_ENTRIES: Int = 8_192
        const val MAX_WEIGHTED_POINTS: Long = 500_000L
        const val MAX_SINGLE_STROKE_WEIGHT: Long = 40_000L
    }
}
