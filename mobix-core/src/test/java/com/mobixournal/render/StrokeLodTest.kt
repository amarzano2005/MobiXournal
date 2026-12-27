package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeLodTest {

    @Test
    fun `short strokes and high zoom return the exact same list instance`() {
        val tiny = listOf(
            StrokePoint(0.0, 0.0, 1.0),
            StrokePoint(1.0, 0.0, 1.0),
            StrokePoint(2.0, 0.0, 1.0),
        )
        assertSame(tiny, StrokeLod.simplifyForScale(tiny, scale = 0.25f))

        val dense = List(100) { i -> StrokePoint(i * 0.2, 0.0, 1.0) }
        assertSame(dense, StrokeLod.simplifyForScale(dense, scale = 2.0f))
        assertSame(dense, StrokeLod.simplifyForScale(dense, scale = 4.0f))
    }

    @Test
    fun `low zoom reduces dense collinear points while keeping endpoints`() {
        val dense = List(200) { i -> StrokePoint(i * 0.2, 0.0, 1.0) }
        val simplified = StrokeLod.simplifyForScale(dense, scale = 0.5f)
        assertEquals(dense.first(), simplified.first())
        assertEquals(dense.last(), simplified.last())
        assertTrue("expected vertex reduction: ${simplified.size} < ${dense.size}", simplified.size < dense.size / 2)
    }

    @Test
    fun `sharp corners and width deltas are preserved even inside sub-pixel spacing`() {
        val corner = StrokePoint(0.5, 0.0, 1.0)
        val widthSpike = StrokePoint(0.5, 0.5, 3.0)
        val pts = listOf(
            StrokePoint(0.0, 0.0, 1.0),
            StrokePoint(0.25, 0.0, 1.0),
            corner,
            widthSpike,
            StrokePoint(0.5, 1.0, 3.0),
        )
        val simplified = StrokeLod.simplifyForScale(pts, scale = 0.5f)
        assertEquals(pts.first(), simplified.first())
        assertEquals(pts.last(), simplified.last())
        assertTrue("sharp 90-degree corner kept", simplified.contains(corner))
        assertTrue("width jump kept", simplified.contains(widthSpike))
    }
}
