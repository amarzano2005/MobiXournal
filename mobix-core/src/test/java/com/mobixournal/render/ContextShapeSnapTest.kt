package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextShapeSnapTest {

    private val width = 1.5

    private fun circle(cx: Double, cy: Double, r: Double, steps: Int = 36): RecognisedFigure {
        val pts = (0..steps).map { i ->
            val a = 2.0 * PI * i / steps
            StrokePoint(cx + r * cos(a), cy + r * sin(a), width)
        }
        return RecognisedFigure(FigureKind.CIRCLE, pts)
    }

    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double): RecognisedFigure =
        RecognisedFigure(
            FigureKind.RECTANGLE,
            listOf(
                StrokePoint(x0, y0, width),
                StrokePoint(x1, y0, width),
                StrokePoint(x1, y1, width),
                StrokePoint(x0, y1, width),
                StrokePoint(x0, y0, width),
            ),
        )

    @Test
    fun `snaps line parallel and perpendicular to an inclined plane within 5 degrees`() {
        val plane = ContextSegment(0.0, 200.0, 200.0, 100.0) // angle = atan2(-100, 200) ≈ -26.565°
        val planeDeg = Math.toDegrees(atan2(-100.0, 200.0))
        val ctx = PageContextSnap(segments = listOf(plane))

        // Line drawn 3° off parallel -> snaps Parallel.
        val nearParRad = Math.toRadians(planeDeg + 3.0)
        val parLine = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(50.0, 240.0, width), StrokePoint(50.0 + 120.0 * cos(nearParRad), 240.0 + 120.0 * sin(nearParRad), width)),
        )
        val parRes = ContextShapeSnap.snap(parLine, ctx)
        assertEquals("Parallel", parRes.guide?.label)
        val gotParDeg = Math.toDegrees(atan2(parRes.figure.points[1].y - parRes.figure.points[0].y, parRes.figure.points[1].x - parRes.figure.points[0].x))
        assertEquals(planeDeg, gotParDeg, 0.2)

        // Line drawn 3.5° off normal -> snaps Normal.
        val nearNormRad = Math.toRadians(planeDeg - 90.0 + 3.5)
        val normLine = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(100.0, 150.0, width), StrokePoint(100.0 + 90.0 * cos(nearNormRad), 150.0 + 90.0 * sin(nearNormRad), width)),
        )
        val normRes = ContextShapeSnap.snap(normLine, ctx)
        assertEquals("Normal", normRes.guide?.label)
        val gotNormDeg = Math.toDegrees(atan2(normRes.figure.points[1].y - normRes.figure.points[0].y, normRes.figure.points[1].x - normRes.figure.points[0].x))
        assertEquals(planeDeg - 90.0, gotNormDeg, 0.2)

        // Line drawn 10° off parallel -> untouched.
        val farRad = Math.toRadians(planeDeg + 10.0)
        val farLine = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(50.0, 240.0, width), StrokePoint(50.0 + 120.0 * cos(farRad), 240.0 + 120.0 * sin(farRad), width)),
        )
        assertNull("10° off must not snap", ContextShapeSnap.snap(farLine, ctx).guide)
    }

    @Test
    fun `snaps circle concentric to nearby circle`() {
        val ctx = PageContextSnap(circles = listOf(ContextCircle(200.0, 200.0, 50.0)))
        val res = ContextShapeSnap.snap(circle(208.0, 194.0, 80.0), ctx)
        assertEquals("Concentric", res.guide?.label)
        val unique = res.figure.points.dropLast(1)
        assertEquals(200.0, unique.sumOf { it.x } / unique.size, 0.5)
        assertEquals(200.0, unique.sumOf { it.y } / unique.size, 0.5)
    }

    @Test
    fun `snaps circle tangent to nearby segment`() {
        val ctx = PageContextSnap(segments = listOf(ContextSegment(0.0, 200.0, 400.0, 200.0)))
        // Center at y=150, line at y=200 (exact distance = 50), circle radius = 45 -> snaps to 50.
        val res = ContextShapeSnap.snap(circle(200.0, 150.0, 45.0), ctx)
        assertEquals("Tangent", res.guide?.label)
        val avgR = res.figure.points.dropLast(1).map { hypot(it.x - 200.0, it.y - 150.0) }.average()
        assertEquals(50.0, avgR, 0.5)
    }

    @Test
    fun `snaps line endpoint to pin and respects snapToGrid`() {
        val pinCtx = PageContextSnap(pins = listOf(Vec2(100.0, 100.0)))
        val line = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(106.0, 95.0, width), StrokePoint(240.0, 100.0, width)),
        )
        val pinRes = ContextShapeSnap.snap(line, pinCtx)
        assertEquals("Pin", pinRes.guide?.label)
        assertEquals(100.0, pinRes.figure.points[0].x, 0.01)
        assertEquals(100.0, pinRes.figure.points[0].y, 0.01)

        val lattice = Snapping.lattice(Background.Solid(0xFFFFFFFF.toInt(), style = "graph", config = "r1=20,m1=0"), 595.0)
        val gridOn = PageContextSnap(gridLattice = lattice, snapToGrid = true)
        val gridOff = PageContextSnap(gridLattice = lattice, snapToGrid = false)
        val nearNode = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(104.0, 97.0, width), StrokePoint(203.0, 102.0, width)),
        )
        val onRes = ContextShapeSnap.snap(nearNode, gridOn)
        assertEquals("Grid", onRes.guide?.label)
        assertEquals(100.0, onRes.figure.points[0].x, 0.01)
        assertEquals(100.0, onRes.figure.points[0].y, 0.01)
        assertEquals(200.0, onRes.figure.points[1].x, 0.01)
        assertEquals(100.0, onRes.figure.points[1].y, 0.01)
        assertNull("grid off must not snap to lattice", ContextShapeSnap.snap(nearNode, gridOff).guide)
    }

    @Test
    fun `snaps rectangle center alignment with nearby box`() {
        val ctx = PageContextSnap(boxes = listOf(Bounds(100.0, 100.0, 200.0, 180.0))) // cx=150, cy=140, w=100, h=80
        val drawn = rect(106.0, 240.0, 204.0, 318.0) // cx=155 (5 pt off), w=98 (2 pt off)
        val res = ContextShapeSnap.snap(drawn, ctx)
        assertNotNull(res.guide)
        assertEquals("Aligned", res.guide!!.label)
        val cx = 0.5 * (res.figure.points.minOf { it.x } + res.figure.points.maxOf { it.x })
        assertEquals(150.0, cx, 0.5)
    }

    @Test
    fun `shape adjuster surfaces context snap label over raw angular detent`() {
        val ctx = PageContextSnap(segments = listOf(ContextSegment(0.0, 0.0, 100.0, 100.0))) // 45°
        val line = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(50.0, 200.0, width), StrokePoint(150.0, 200.0, width)),
        )
        // Drag near 43° relative to start -> parallel to 45° plane!
        val rad = Math.toRadians(43.0)
        val res = ShapeAdjuster.adjustWithGuide(line, 150.0, 200.0, 50.0 + 100.0 * cos(rad), 200.0 + 100.0 * sin(rad), context = ctx)
        assertEquals("Parallel", res.guide?.label)
        assertTrue(res.guide?.snapKey?.isNotEmpty() == true)
    }

    @Test
    fun `short automatic strokes like capital I never snap to pins or collapse`() {
        // Vertical stem of a capital I with top/bottom endpoints exposed as pins.
        val pinCtx = PageContextSnap(
            pins = listOf(Vec2(100.0, 100.0), Vec2(100.0, 150.0)),
            isHold = false,
        )
        // Short 24 pt top horizontal bar centered over (100, 100): both ends lie inside old 14 pt pin radius!
        val topBar = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(88.0, 101.0, width), StrokePoint(112.0, 101.0, width)),
        )
        val res = ContextShapeSnap.snap(topBar, pinCtx)
        assertNull("short stroke (< 60 pt) in Automatic mode must not snap to pins", res.guide)
        val len = hypot(res.figure.points[1].x - res.figure.points[0].x, res.figure.points[1].y - res.figure.points[0].y)
        assertEquals(24.0, len, 0.1)
    }

    @Test
    fun `large automatic line snaps within 8 pt and never collapses onto one pin`() {
        val pinCtx = PageContextSnap(pins = listOf(Vec2(100.0, 100.0)), isHold = false)
        // 80 pt line with start 6 pt from pin -> snaps.
        val line = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(106.0, 100.0, width), StrokePoint(186.0, 100.0, width)),
        )
        val res = ContextShapeSnap.snap(line, pinCtx)
        assertEquals("Pin", res.guide?.label)
        assertEquals(100.0, res.figure.points[0].x, 0.01)
        assertEquals(186.0, res.figure.points[1].x, 0.01)

        // Start 11 pt away (> 8 pt Automatic radius) -> must NOT snap.
        val farLine = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(111.0, 100.0, width), StrokePoint(191.0, 100.0, width)),
        )
        assertNull(ContextShapeSnap.snap(farLine, pinCtx).guide)
    }

    @Test
    fun `circle tangency refuses extreme radius collapse`() {
        val ctx = PageContextSnap(segments = listOf(ContextSegment(0.0, 200.0, 400.0, 200.0)))
        // Center 5 pt from segment while radius is 15 pt (would shrink to 33% < 60%) -> rejected.
        val res = ContextShapeSnap.snap(circle(200.0, 195.0, 15.0), ctx)
        assertNull("extreme tangency collapse must be rejected", res.guide)
    }

    @Test
    fun `polyline snaps endpoints to pins while keeping right-angle elbow`() {
        val ctx = PageContextSnap(pins = listOf(Vec2(100.0, 100.0), Vec2(220.0, 220.0)), isHold = true)
        val elbow = RecognisedFigure(
            FigureKind.POLYLINE,
            listOf(StrokePoint(106.0, 100.0, width), StrokePoint(214.0, 100.0, width), StrokePoint(214.0, 215.0, width)),
        )
        val res = ContextShapeSnap.snap(elbow, ctx)
        assertEquals("Pin", res.guide?.label)
        assertEquals(100.0, res.figure.points[0].x, 0.01)
        assertEquals(100.0, res.figure.points[0].y, 0.01)
        assertEquals(220.0, res.figure.points[2].x, 0.01)
        assertEquals(220.0, res.figure.points[2].y, 0.01)
        assertEquals(220.0, res.figure.points[1].x, 0.01)
        assertEquals(100.0, res.figure.points[1].y, 0.01)
    }

    @Test
    fun `curved arrow snaps tip to pin via similarity transform`() {
        val fit = CurvedArrowRecognizer.FittedArc(
            cx = 200.0, cy = 200.0, radius = 80.0,
            startAngle = Math.PI, sweep = Math.PI / 2.0,
            chord = kotlin.math.hypot(80.0, 80.0), arcLength = 40.0 * Math.PI, meanResidual = 0.0,
        )
        val arrow = RecognisedFigure(
            FigureKind.CURVED_ARROW,
            CurvedArrowRecognizer.buildCurvedArrowPoints(fit, width, startBarbLen = null, endBarbLen = 18.0),
        )
        val oldTip = arrow.points[arrow.points.size - 2]
        val pinX = oldTip.x + 6.0
        val pinY = oldTip.y - 3.0
        val ctx = PageContextSnap(pins = listOf(Vec2(pinX, pinY)), isHold = true)
        val res = ContextShapeSnap.snap(arrow, ctx)
        assertEquals("Pin", res.guide?.label)
        val newTip = res.figure.points[res.figure.points.size - 2]
        assertEquals(pinX, newTip.x, 0.05)
        assertEquals(pinY, newTip.y, 0.05)
    }

    @Test
    fun `parallel guide applies hysteresis and anchors badge on drawn line endpoint`() {
        val ref = ContextSegment(0.0, 50.0, 200.0, 50.0)
        // Drawn line 6° off parallel: outside enter threshold (4.5°), inside exit threshold (7.5°).
        val rad = Math.toRadians(6.0)
        val ex = 100.0 + 140.0 * cos(rad)
        val ey = 200.0 + 140.0 * sin(rad)
        val line = RecognisedFigure(FigureKind.LINE, listOf(StrokePoint(100.0, 200.0, width), StrokePoint(ex, ey, width)))

        val cold = ContextShapeSnap.snap(line, PageContextSnap(segments = listOf(ref), activeSnapKey = null))
        assertNull("6° off must not enter Parallel cold", cold.guide)

        val warm = ContextShapeSnap.snap(line, PageContextSnap(segments = listOf(ref), activeSnapKey = "Parallel"))
        assertEquals("Parallel", warm.guide?.label)
        // Badge stays anchored at the drawn line's active endpoint (y ≈ 200), not the reference line (y = 50).
        assertEquals(200.0, warm.guide!!.badgeY, 0.5)
        assertEquals(warm.figure.points.last().x, warm.guide!!.badgeX, 0.5)
    }
}
