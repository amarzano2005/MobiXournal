package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class AndroidStrokePathCacheTest {

    private fun points(count: Int): List<StrokePoint> =
        List(count) { i -> StrokePoint(i.toDouble(), i.toDouble(), 1.0) }

    @Test
    fun `same list identity hits cache and distinct equal list misses`() {
        val cache = PointPathLru<Any>(maxEntries = 8, maxWeightedPoints = 100)
        val a = points(5)
        val b = points(5)
        val first = cache.getOrBuild(a, PointPathLru.Kind.POLYLINE) { Any() }
        val second = cache.getOrBuild(a, PointPathLru.Kind.POLYLINE) { Any() }
        val third = cache.getOrBuild(b, PointPathLru.Kind.POLYLINE) { Any() }

        assertSame(first, second)
        assertNotSame(first, third)
        assertEquals(2, cache.builds)
        assertEquals(2, cache.size)
        assertEquals(10L, cache.weightedPoints)
    }

    @Test
    fun `pressure outlines are weighted 2x and evict oldest entries under point cap`() {
        val cache = PointPathLru<Any>(maxEntries = 10, maxWeightedPoints = 30, maxSingleWeight = 25)
        val p1 = points(10) // pressure weight = 20
        val p2 = points(10) // pressure weight = 20 -> evicts p1
        assertEquals(20L, PointPathLru.weightOf(10, PointPathLru.Kind.PRESSURE_OUTLINE))
        assertEquals(10L, PointPathLru.weightOf(10, PointPathLru.Kind.POLYLINE))

        cache.getOrBuild(p1, PointPathLru.Kind.PRESSURE_OUTLINE) { Any() }
        assertEquals(20L, cache.weightedPoints)
        cache.getOrBuild(p2, PointPathLru.Kind.PRESSURE_OUTLINE) { Any() }
        assertEquals(1, cache.size)
        assertEquals(20L, cache.weightedPoints)
    }

    @Test
    fun `oversized strokes bypass the cache without evicting existing entries`() {
        val cache = PointPathLru<Any>(maxEntries = 8, maxWeightedPoints = 100, maxSingleWeight = 20)
        val normal = points(5)
        val huge = points(15) // pressure weight = 30 > maxSingleWeight

        val kept = cache.getOrBuild(normal, PointPathLru.Kind.POLYLINE) { Any() }
        cache.getOrBuild(huge, PointPathLru.Kind.PRESSURE_OUTLINE) { Any() }

        assertEquals(1, cache.size)
        assertSame(kept, cache.getOrBuild(normal, PointPathLru.Kind.POLYLINE) { Any() })
        assertEquals(2, cache.builds)
    }

    @Test
    fun `entry count cap evicts oldest identity`() {
        val cache = PointPathLru<Any>(maxEntries = 2, maxWeightedPoints = 1_000)
        val p1 = points(2)
        val p2 = points(2)
        val p3 = points(2)
        cache.getOrBuild(p1, PointPathLru.Kind.POLYLINE) { Any() }
        cache.getOrBuild(p2, PointPathLru.Kind.POLYLINE) { Any() }
        cache.getOrBuild(p3, PointPathLru.Kind.POLYLINE) { Any() }
        assertEquals(2, cache.size)
        // p1 evicted, so rebuilding p1 increments build count.
        cache.getOrBuild(p1, PointPathLru.Kind.POLYLINE) { Any() }
        assertEquals(4, cache.builds)
    }
}
