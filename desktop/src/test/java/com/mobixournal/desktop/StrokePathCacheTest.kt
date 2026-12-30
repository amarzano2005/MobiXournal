package com.mobixournal.desktop

import com.mobixournal.desktop.ink.StrokePathCache
import com.mobixournal.desktop.ink.of

import com.mobixournal.format.model.Stroke
import org.junit.Assert.assertTrue
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/**
 * The live preview's cache, which is what makes a frame that only redraws cost nothing.
 *
 * Its key has to change whenever the draft's **geometry** does. That is easy for a pen (the stroke
 * grows) and for an open figure (its far end follows the pointer), and it is where a closed figure used
 * to go wrong: a rectangle's and an ellipse's last vertex is their first one — the corner the press
 * landed on — so a key reading the last sample matched every frame of the drag and the preview was the
 * first frame's few points wide until the lift. These tests drive the cache the way the canvas does and
 * ask for a rebuild on each drag.
 */
class StrokePathCacheTest {

    @Before
    fun reset() {
        StrokePathCache.clear()
    }

    /** A draft's shapes, asked for the way `PageCanvasOverlay` asks. */
    private fun shapes(points: List<StrokePoint>) = StrokePathCache.draft(
        identity = DRAFT,
        tool = Tool.PEN,
        lineStyle = LineStyle.PLAIN,
        points = points,
        scale = 1f,
        smooth = false,
    )

    private fun rectangle(toX: Double, toY: Double): List<StrokePoint> =
        ShapeBuilder.build(ShapeKind.RECTANGLE, 10.0, 10.0, toX, toY, widthPt = 2.0)

    @Test
    fun `a rectangle being dragged is rebuilt on every frame`() {
        val small = rectangle(60.0, 40.0)
        val large = rectangle(300.0, 200.0)
        assertEquals("the same length, so a length-only key would hit", small.size, large.size)

        shapes(small)
        val first = shapes(small)
        val second = shapes(large)

        assertSame("an unchanged draft is the same geometry", first, shapes(small))
        assertNotSame("a dragged rectangle is a new outline", first, second)
        assertEquals("two geometries built: the first frame and the drag", 2, StrokePathCache.builds)
    }

    @Test
    fun `an ellipse being dragged is rebuilt too`() {
        val first = shapes(ShapeBuilder.build(ShapeKind.ELLIPSE, 10.0, 10.0, 110.0, 70.0, widthPt = 2.0))
        val second = shapes(ShapeBuilder.build(ShapeKind.ELLIPSE, 10.0, 10.0, 400.0, 70.0, widthPt = 2.0))
        assertNotSame("an ellipse is closed on its first vertex as well", first, second)
    }

    @Test
    fun `an open figure follows its far end`() {
        val first = shapes(ShapeBuilder.build(ShapeKind.LINE, 10.0, 10.0, 100.0, 10.0, widthPt = 2.0))
        val second = shapes(ShapeBuilder.build(ShapeKind.LINE, 10.0, 10.0, 260.0, 10.0, widthPt = 2.0))
        assertNotSame(first, second)
    }

    @Test
    fun `opposite diagonals with the same bounds draw different previews`() {
        val first = shapes(ShapeBuilder.build(ShapeKind.LINE, 10.0, 10.0, 100.0, 80.0, widthPt = 2.0))
        val second = shapes(ShapeBuilder.build(ShapeKind.LINE, 10.0, 80.0, 100.0, 10.0, widthPt = 2.0))
        assertNotSame(first, second)
    }

    @Test
    fun `global identity retention is bounded across many documents`() {
        repeat(20_000) { index ->
            val stroke = Stroke(Tool.PEN, 0, null, listOf(StrokePoint(index.toDouble(), 0.0, 1.0)), true)
            StrokePathCache.of(stroke, 1f)
        }
        assertTrue(StrokePathCache.cachedIdentities <= 16_384)
        assertTrue(StrokePathCache.cachedGeometryPoints <= 1_000_000L)
    }

    @Test
    fun `uncached build does not evict or populate global cache`() {
        val before = StrokePathCache.cachedIdentities
        val stroke = Stroke(Tool.PEN, 0, null, listOf(StrokePoint(0.0, 0.0, 1.0), StrokePoint(10.0, 10.0, 1.0)), true)
        StrokePathCache.uncached(stroke, 0.25f)
        assertEquals(before, StrokePathCache.cachedIdentities)
    }

    @Test
    fun `pressure stroke skips polyline build unless needsPolyline is requested`() {
        val stroke = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(0.0, 0.0, 1.0), StrokePoint(20.0, 5.0, 3.0), StrokePoint(40.0, 0.0, 1.5)),
            uniformWidth = false,
        )
        val withoutPoly = StrokePathCache.of(stroke, 1f)
        assertEquals(null, withoutPoly.polyline)
        assertTrue(withoutPoly.taper != null)
        val withPoly = StrokePathCache.of(stroke, 1f, needsPolyline = true)
        assertTrue(withPoly.polyline != null)
    }

    @Test
    fun `freehand highlighter with zero dtMs is not classified as a figure`() {
        val hl = Stroke(
            Tool.HIGHLIGHTER, 0x7FFFFF00, "round",
            listOf(
                StrokePoint(10.0, 20.0, 12.0, dtMs = 0),
                StrokePoint(30.0, 24.0, 12.0, dtMs = 0),
                StrokePoint(50.0, 20.0, 12.0, dtMs = 0),
            ),
            uniformWidth = true,
        )
        assertEquals(false, StrokePathCache.isFigure(hl))

        val markedFigure = hl.copy(extraAttrs = com.mobixournal.render.FigurePins.FIGURE_ATTRS)
        assertTrue(StrokePathCache.isFigure(markedFigure))
    }

    private companion object {
        /** The identity a draft lives in — the canvas's own state list, in the window. */
        val DRAFT = Any()
    }
}
