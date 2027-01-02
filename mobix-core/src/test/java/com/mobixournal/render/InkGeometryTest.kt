package com.mobixournal.render

import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules every painter shares: what colour a stroke is painted in, how wide a highlighter's band
 * is, and what pattern a dashed line uses. They are pinned here because both shells depend on them —
 * a change that makes the pen look right on the desktop must not make it look wrong on the tablet.
 */
class InkGeometryTest {

    private fun point(x: Double, y: Double, w: Double) = StrokePoint(x, y, w)

    @Test
    fun `a highlighter is forced to the desktop render alpha and keeps its rgb`() {
        val stored = 0xFFFF0000.toInt()
        val out = InkGeometry.renderColor(Tool.HIGHLIGHTER, stored)
        assertEquals(InkGeometry.HIGHLIGHTER_RENDER_ALPHA, out ushr 24)
        assertEquals(0xFF0000, out and 0xFFFFFF)
        assertEquals(0x78, InkGeometry.HIGHLIGHTER_RENDER_ALPHA)
    }

    @Test
    fun `a pen keeps the alpha the file stored`() {
        val stored = 0x8000FF00.toInt()
        assertEquals(stored, InkGeometry.renderColor(Tool.PEN, stored))
    }

    @Test
    fun `the band width is the mean of the point widths`() {
        val pts = listOf(point(0.0, 0.0, 6.0), point(1.0, 0.0, 10.0), point(2.0, 0.0, 14.0))
        assertEquals(10.0, InkGeometry.bandWidth(pts), 1e-9)
        assertEquals(0.0, InkGeometry.bandWidth(emptyList()), 1e-9)
    }

    @Test
    fun `uniform width means every point carries the same width`() {
        assertTrue(InkGeometry.uniformWidth(emptyList()))
        assertTrue(InkGeometry.uniformWidth(listOf(point(0.0, 0.0, 4.0), point(1.0, 1.0, 4.0))))
        assertFalse(InkGeometry.uniformWidth(listOf(point(0.0, 0.0, 4.0), point(1.0, 1.0, 5.0))))
    }

    @Test
    fun `dash intervals scale with the stroke width and plain has none`() {
        assertNull(InkGeometry.dashIntervalsPt(LineStyle.PLAIN, 4.0))
        assertArrayEquals(floatArrayOf(8f, 6f), InkGeometry.dashIntervalsPt(LineStyle.DASHED, 2.0), 1e-6f)
        // A hairline width is floored at 0.5 pt, so the pattern never collapses to nothing.
        assertArrayEquals(floatArrayOf(2f, 1.5f), InkGeometry.dashIntervalsPt(LineStyle.DASHED, 0.1), 1e-6f)
        assertEquals(4, InkGeometry.dashIntervalsPt(LineStyle.DASH_DOT, 1.0)!!.size)
        assertEquals(2, InkGeometry.dashIntervalsPt(LineStyle.DOTTED, 1.0)!!.size)
    }

    @Test
    fun `the render mode follows the line style before the tool`() {
        assertEquals(InkGeometry.RenderMode.Styled, InkGeometry.renderMode(Tool.HIGHLIGHTER, LineStyle.DASHED))
        assertEquals(InkGeometry.RenderMode.Band, InkGeometry.renderMode(Tool.HIGHLIGHTER, LineStyle.PLAIN))
        assertEquals(InkGeometry.RenderMode.Pressure, InkGeometry.renderMode(Tool.PEN, LineStyle.PLAIN))
    }

    @Test
    fun `bandShapes round emits disc per deduplicated vertex and CCW quad per segment`() {
        val pts = listOf(point(10.0, 20.0, 12.0), point(30.0, 20.0, 12.0), point(50.0, 40.0, 12.0))
        val shapes = InkGeometry.bandShapes(pts, widthPt = 12.0, scale = 1f, capStyle = "round")
        assertEquals(3 * 3, shapes.discs.size)
        assertEquals(2 * 8, shapes.quads.size)
        // First horizontal segment right: (10,26) -> (30,26) -> (30,14) -> (10,14)
        assertArrayEquals(
            floatArrayOf(10f, 26f, 30f, 26f, 30f, 14f, 10f, 14f),
            shapes.quads.copyOfRange(0, 8),
            1e-4f,
        )
    }

    @Test
    fun `bandShapes butt emits flush rectangle on two points and interior join disc on three`() {
        val two = listOf(point(10.0, 20.0, 10.0), point(50.0, 20.0, 10.0))
        val straight = InkGeometry.bandShapes(two, widthPt = 10.0, scale = 1f, capStyle = "butt")
        assertEquals(0, straight.discs.size)
        assertArrayEquals(
            floatArrayOf(10f, 25f, 50f, 25f, 50f, 15f, 10f, 15f),
            straight.quads,
            1e-4f,
        )
        val three = listOf(point(10.0, 20.0, 10.0), point(30.0, 20.0, 10.0), point(30.0, 40.0, 10.0))
        val bent = InkGeometry.bandShapes(three, widthPt = 10.0, scale = 1f, capStyle = "butt")
        assertEquals(3, bent.discs.size)
        assertEquals(30f, bent.discs[0], 1e-4f)
        assertEquals(20f, bent.discs[1], 1e-4f)
        assertEquals(5f, bent.discs[2], 1e-4f)
        assertEquals(2 * 8, bent.quads.size)
    }

    @Test
    fun `bandShapes square extends endpoints by half width and omits end discs`() {
        val two = listOf(point(10.0, 20.0, 10.0), point(50.0, 20.0, 10.0))
        val shapes = InkGeometry.bandShapes(two, widthPt = 10.0, scale = 1f, capStyle = "square")
        assertEquals(0, shapes.discs.size)
        assertArrayEquals(
            floatArrayOf(5f, 25f, 55f, 25f, 55f, 15f, 5f, 15f),
            shapes.quads,
            1e-4f,
        )
    }

    @Test
    fun `bandShapes deduplicates coincident points without NaN`() {
        val pts = listOf(point(10.0, 20.0, 8.0), point(10.0, 20.0, 8.0), point(40.0, 20.0, 8.0))
        val shapes = InkGeometry.bandShapes(pts, widthPt = 8.0, scale = 1f, capStyle = "round")
        assertEquals(2 * 3, shapes.discs.size)
        assertEquals(8, shapes.quads.size)
        assertTrue(shapes.quads.all { it.isFinite() })

        val zero = listOf(point(10.0, 20.0, 8.0), point(10.0, 20.0, 8.0))
        assertEquals(0, InkGeometry.bandShapes(zero, 8.0, 1f, "butt").discs.size)
        assertEquals(0, InkGeometry.bandShapes(zero, 8.0, 1f, "butt").quads.size)
        assertEquals(3, InkGeometry.bandShapes(zero, 8.0, 1f, "round").discs.size)
        assertEquals(8, InkGeometry.bandShapes(zero, 8.0, 1f, "square").quads.size)
    }
}
