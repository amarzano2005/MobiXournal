package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InkCachePolicyTest {

    private fun job(index: Int, prefetch: Boolean = false) = InkCachePolicy.JobKey(index, prefetch)

    private fun stroke(id: Double): Stroke = Stroke(
        points = listOf(StrokePoint(id, 10.0, 2.0), StrokePoint(id + 20.0, 15.0, 2.0)),
        color = 0xFF000000.toInt(),
        tool = Tool.PEN,
        capStyle = "round",
        uniformWidth = true,
    )

    private fun page(vararg layers: Layer, w: Double = 612.0, h: Double = 792.0): Page = Page(
        width = w,
        height = h,
        background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
        layers = layers.toList(),
    )

    @Test
    fun `visible non-prefetch job wins over retained and prefetch jobs, nearest to center first`() {
        val jobs = listOf(
            job(0, prefetch = true),
            job(1, prefetch = false),
            job(3, prefetch = false),
            job(4, prefetch = false),
            job(5, prefetch = true),
        )
        // Visible pages are [3, 4, 5] -> center = 4.0 -> non-prefetch page 4 wins over page 3 and prefetch 5.
        val picked = InkCachePolicy.pickNextIndex(
            jobs = jobs,
            visiblePages = setOf(3, 4, 5),
            retained = setOf(1, 2, 3, 4, 5, 6),
        )
        assertEquals(4, picked)
    }

    @Test
    fun `non-prefetch retained job wins over visible prefetch when no visible non-prefetch exists`() {
        val jobs = listOf(
            job(5, prefetch = true),
            job(2, prefetch = false),
        )
        val picked = InkCachePolicy.pickNextIndex(
            jobs = jobs,
            visiblePages = setOf(4, 5),
            retained = setOf(2, 3, 4, 5, 6),
        )
        assertEquals(2, picked)
    }

    @Test
    fun `prefetch job outside retained is ignored`() {
        val picked = InkCachePolicy.pickNextIndex(
            jobs = listOf(job(99, prefetch = true)),
            visiblePages = setOf(3, 4),
            retained = setOf(1, 2, 3, 4, 5, 6),
        )
        assertNull(picked)
    }

    @Test
    fun `retained prefetch job runs when no higher-priority jobs remain`() {
        val jobs = listOf(
            job(1, prefetch = true),
            job(5, prefetch = true),
        )
        val picked = InkCachePolicy.pickNextIndex(
            jobs = jobs,
            visiblePages = setOf(3, 4),
            retained = setOf(1, 2, 3, 4, 5, 6),
        )
        // center = 3.5 -> |5 - 3.5| = 1.5 < |1 - 3.5| = 2.5 -> page 5 picked first.
        assertEquals(5, picked)
    }

    @Test
    fun `ink retain margin is 2 pages either side`() {
        assertEquals(2, INK_RETAIN_MARGIN)
    }

    @Test
    fun `appendedElements returns single and multi stroke top-layer appends`() {
        val s1 = stroke(1.0)
        val s2 = stroke(2.0)
        val s3 = stroke(3.0)
        val prev = page(Layer(listOf(s1), "Base"))
        val nextOne = page(Layer(listOf(s1, s2), "Base"))
        val nextTwo = page(Layer(listOf(s1, s2, s3), "Base"))
        assertEquals(listOf(s2), InkCachePolicy.appendedElements(prev, nextOne, emptySet()))
        assertEquals(listOf(s2, s3), InkCachePolicy.appendedElements(prev, nextTwo, emptySet()))
    }

    @Test
    fun `appendedElements handles lower-layer appends only when upper layers are hidden or empty`() {
        val s1 = stroke(1.0)
        val s2 = stroke(2.0)
        val top = stroke(9.0)
        val prevHiddenTop = page(Layer(listOf(s1), "L0"), Layer(listOf(top), "L1"))
        val nextHiddenTop = page(Layer(listOf(s1, s2), "L0"), Layer(listOf(top), "L1"))
        assertEquals(listOf(s2), InkCachePolicy.appendedElements(prevHiddenTop, nextHiddenTop, setOf(1)))
        assertNull(InkCachePolicy.appendedElements(prevHiddenTop, nextHiddenTop, emptySet()))

        val prevEmptyTop = page(Layer(listOf(s1), "L0"), Layer(emptyList(), "L1"))
        val nextEmptyTop = page(Layer(listOf(s1, s2), "L0"), Layer(emptyList(), "L1"))
        assertEquals(listOf(s2), InkCachePolicy.appendedElements(prevEmptyTop, nextEmptyTop, emptySet()))
    }

    @Test
    fun `appendedElements rejects erase, insert, replace, reorder, resize, layer change, and hidden edits`() {
        val s1 = stroke(1.0)
        val s2 = stroke(2.0)
        val s3 = stroke(3.0)
        val base = page(Layer(listOf(s1, s2), "L0"))
        assertNull(InkCachePolicy.appendedElements(base, base, emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s1), "L0")), emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s1, s3, s2), "L0")), emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s1, s3), "L0")), emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s2, s1), "L0")), emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s1, s2, s3), "L0"), w = 500.0), emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s1, s2, s3), "L0"), h = 500.0), emptySet()))
        assertNull(InkCachePolicy.appendedElements(base, page(Layer(listOf(s1, s2), "L0"), Layer(listOf(s3), "L1")), emptySet()))
        val hiddenEditPrev = page(Layer(listOf(s1), "L0"), Layer(listOf(s2), "L1"))
        val hiddenEditNext = page(Layer(listOf(s1), "L0"), Layer(listOf(s2, s3), "L1"))
        assertNull(InkCachePolicy.appendedElements(hiddenEditPrev, hiddenEditNext, setOf(1)))
    }
}
