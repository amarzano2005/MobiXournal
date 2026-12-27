package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ShapeRegularityTest {

    @Test
    fun `near 45 degree line snaps to exact 45 degrees`() {
        val len = 100.0
        val rad = Math.toRadians(42.5)
        val line = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(100.0, 100.0, 1.5), StrokePoint(100.0 + len * cos(rad), 100.0 + len * sin(rad), 1.5)),
        )
        val refined = ShapeRegularity.refine(line)
        val dx = refined.points[1].x - refined.points[0].x
        val dy = refined.points[1].y - refined.points[0].y
        assertEquals(45.0, Math.toDegrees(atan2(dy, dx)), 1e-4)
        assertEquals(len, hypot(dx, dy), 1e-4)
    }

    @Test
    fun `near square rectangle equalises sides while wider rectangle stays unchanged`() {
        val nearSquare = RecognisedFigure(
            FigureKind.RECTANGLE,
            listOf(
                StrokePoint(100.0, 100.0, 1.5),
                StrokePoint(205.0, 100.0, 1.5),
                StrokePoint(205.0, 200.0, 1.5),
                StrokePoint(100.0, 200.0, 1.5),
                StrokePoint(100.0, 100.0, 1.5),
            ),
        )
        val sq = ShapeRegularity.refine(nearSquare)
        val w = hypot(sq.points[1].x - sq.points[0].x, sq.points[1].y - sq.points[0].y)
        val h = hypot(sq.points[2].x - sq.points[1].x, sq.points[2].y - sq.points[1].y)
        assertEquals(w, h, 1e-4)

        val wideRect = RecognisedFigure(
            FigureKind.RECTANGLE,
            listOf(
                StrokePoint(100.0, 100.0, 1.5),
                StrokePoint(233.0, 100.0, 1.5),
                StrokePoint(233.0, 200.0, 1.5),
                StrokePoint(100.0, 200.0, 1.5),
                StrokePoint(100.0, 100.0, 1.5),
            ),
        )
        val unchanged = ShapeRegularity.refine(wideRect)
        assertEquals(133.0, hypot(unchanged.points[1].x - unchanged.points[0].x, unchanged.points[1].y - unchanged.points[0].y), 1e-4)
    }

    @Test
    fun `near equilateral triangle equalises all three sides`() {
        val r = 80.0
        val cx = 200.0
        val cy = 200.0
        val p0 = StrokePoint(cx + r * cos(-PI / 2), cy + r * sin(-PI / 2), 1.5)
        val p1 = StrokePoint(cx + (r * 1.03) * cos(-PI / 2 + 2 * PI / 3), cy + (r * 1.03) * sin(-PI / 2 + 2 * PI / 3), 1.5)
        val p2 = StrokePoint(cx + (r * 0.98) * cos(-PI / 2 + 4 * PI / 3), cy + (r * 0.98) * sin(-PI / 2 + 4 * PI / 3), 1.5)
        val eq = ShapeRegularity.refine(RecognisedFigure(FigureKind.TRIANGLE, listOf(p0, p1, p2, p0)))
        val s0 = hypot(eq.points[1].x - eq.points[0].x, eq.points[1].y - eq.points[0].y)
        val s1 = hypot(eq.points[2].x - eq.points[1].x, eq.points[2].y - eq.points[1].y)
        val s2 = hypot(eq.points[0].x - eq.points[2].x, eq.points[0].y - eq.points[2].y)
        assertEquals(s0, s1, 1e-4)
        assertEquals(s1, s2, 1e-4)
    }

    @Test
    fun `near right triangle snaps vertex onto hypotenuse Thales circle`() {
        val a = StrokePoint(100.0, 200.0, 1.5)
        val b = StrokePoint(220.0, 200.0, 1.5)
        // Angle at `a` is ~86.4° (within 4° of 90°).
        val p = StrokePoint(105.0, 120.0, 1.5)
        val nearRight = RecognisedFigure(FigureKind.TRIANGLE, listOf(p, b, a, p))
        val refined = ShapeRegularity.refine(nearRight)
        val ang = interiorDeg(refined.points[1], refined.points[2], refined.points[0])
        assertEquals(90.0, ang, 1e-3)
    }

    @Test
    fun `scalene triangle stays untouched`() {
        val a = StrokePoint(100.0, 200.0, 1.5)
        val b = StrokePoint(260.0, 200.0, 1.5)
        val far = StrokePoint(200.0, 165.0, 1.5) // sides ~160, ~106, ~69; angles ≈ 19°, 30°, 131°
        val tri = RecognisedFigure(FigureKind.TRIANGLE, listOf(a, b, far, a))
        val refined = ShapeRegularity.refine(tri)
        assertEquals(far.x, refined.points[2].x, 1e-6)
        assertEquals(far.y, refined.points[2].y, 1e-6)
    }

    private fun interiorDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double {
        val a = atan2(from.y - vertex.y, from.x - vertex.x)
        val b = atan2(to.y - vertex.y, to.x - vertex.x)
        val deg = Math.toDegrees(abs(a - b))
        return if (deg > 180.0) 360.0 - deg else deg
    }
}
