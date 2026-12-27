package com.mobixournal.render

import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ShapePerfectionRulesTest {

    @Test
    fun `resampling keeps ellipse centered even when samples pile up on one side`() {
        val pts = mutableListOf<StrokePoint>()
        // Dense cluster on right arc (0..pi/4), sparse around the rest of the ellipse.
        for (i in 0..80) {
            val t = (PI / 4) * i / 80.0
            pts += StrokePoint(200.0 + 90.0 * cos(t), 200.0 + 45.0 * sin(t), 1.5)
        }
        for (i in 1..20) {
            val t = (PI / 4) + (7 * PI / 4) * i / 20.0
            pts += StrokePoint(200.0 + 90.0 * cos(t), 200.0 + 45.0 * sin(t), 1.5)
        }
        val fig = ShapeRecognizer.classify(pts, 1.5)
        assertNotNull("velocity-biased ellipse must still recognise", fig)
        assertEquals(FigureKind.ELLIPSE, fig!!.kind)
        val unique = fig.points.dropLast(1)
        val cx = unique.sumOf { it.x } / unique.size
        val cy = unique.sumOf { it.y } / unique.size
        assertEquals(200.0, cx, 4.0)
        assertEquals(200.0, cy, 4.0)
    }

    @Test
    fun `conic dead zone between circle and ellipse is eliminated`() {
        val nearCircle = ovalPoints(cx = 200.0, cy = 200.0, a = 55.0, b = 50.0, count = 48)
        val mildOval = ovalPoints(cx = 200.0, cy = 200.0, a = 80.0, b = 50.0, count = 48)

        val circleFig = ShapeRecognizer.classify(nearCircle, 1.5)
        assertNotNull("aspect 1.10 must snap instead of falling in a dead zone", circleFig)
        assertEquals(FigureKind.CIRCLE, circleFig!!.kind)

        val ovalFig = ShapeRecognizer.classify(mildOval, 1.5)
        assertNotNull("aspect 1.60 must snap as ellipse", ovalFig)
        assertEquals(FigureKind.ELLIPSE, ovalFig!!.kind)
    }

    @Test
    fun `general polygons recognise rhombus, trapezoid, pentagon and hexagon as living shapes`() {
        val rhombus = closedPolygonStroke(
            listOf(200.0 to 100.0, 258.0 to 200.0, 200.0 to 300.0, 142.0 to 200.0),
        )
        val trapezoid = closedPolygonStroke(
            listOf(150.0 to 100.0, 250.0 to 100.0, 310.0 to 200.0, 90.0 to 200.0),
        )
        val pentagon = closedPolygonStroke(regularVertices(sides = 5, cx = 200.0, cy = 200.0, r = 70.0))
        val hexagon = closedPolygonStroke(regularVertices(sides = 6, cx = 200.0, cy = 200.0, r = 70.0))

        for ((name, stroke) in listOf(
            "rhombus" to rhombus,
            "trapezoid" to trapezoid,
            "pentagon" to pentagon,
            "hexagon" to hexagon,
        )) {
            val fig = ShapeRecognizer.classify(stroke, 1.5)
            assertNotNull("$name should be recognised", fig)
            assertEquals("$name should classify as POLYGON", FigureKind.POLYGON, fig!!.kind)
            assertTrue("$name should be a living closed polygon", fig.isClosedPolygon)
            assertNotNull("$name should build ParametricShapeElement", ParametricShapes.elementFor(fig, 0xFF000000.toInt(), 1.5))
        }
    }

    @Test
    fun `zoom-aware context allows small strokes when zoomed in`() {
        val smallLine = (0..10).map { i -> StrokePoint(100.0 + i * 1.4, 100.0, 1.5) }
        assertNull("14 pt line stays ink at 1x zoom", ShapeRecognizer.classify(smallLine, 1.5, zoom = 1.0f))
        val zoomed = ShapeRecognizer.classify(smallLine, 1.5, zoom = 3.0f)
        assertNotNull("14 pt line snaps at 3x zoom", zoomed)
        assertEquals(FigureKind.LINE, zoomed!!.kind)
        assertEquals(1.5, ShapeDwell.slopPt(zoom = 2.0f), 1e-6)
    }

    @Test
    fun `shape adjuster moves line endpoints and scales or rotates closed polygons`() {
        val line = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(100.0, 100.0, 1.5), StrokePoint(200.0, 100.0, 1.5)),
        )
        val adjustedLine = ShapeAdjuster.adjust(line, anchorX = 200.0, anchorY = 100.0, tipX = 260.0, tipY = 103.0)
        assertEquals(100.0, adjustedLine.points.last().y, 1e-6)
        assertEquals(260.0, adjustedLine.points.last().x, 1e-6)

        val square = RecognisedFigure(
            FigureKind.RECTANGLE,
            listOf(
                StrokePoint(100.0, 100.0, 1.5),
                StrokePoint(200.0, 100.0, 1.5),
                StrokePoint(200.0, 200.0, 1.5),
                StrokePoint(100.0, 200.0, 1.5),
                StrokePoint(100.0, 100.0, 1.5),
            ),
        )
        val doubled = ShapeAdjuster.adjust(square, anchorX = 200.0, anchorY = 150.0, tipX = 250.0, tipY = 150.0)
        val width = hypot(doubled.points[1].x - doubled.points[0].x, doubled.points[1].y - doubled.points[0].y)
        assertEquals(200.0, width, 1.0)
    }

    @Test
    fun `multi-stroke recognizer composes straight line plus chevron arrowhead into arrow`() {
        val shaft = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = "round",
            points = listOf(StrokePoint(100.0, 200.0, 1.5), StrokePoint(240.0, 200.0, 1.5)),
            uniformWidth = true,
        )
        val chevron = listOf(
            StrokePoint(220.0, 184.0, 1.5),
            StrokePoint(230.0, 192.0, 1.5),
            StrokePoint(240.0, 200.0, 1.5),
            StrokePoint(230.0, 208.0, 1.5),
            StrokePoint(220.0, 216.0, 1.5),
        )
        val arrow = MultiStrokeRecognizer.tryArrow(shaft, chevron, 1.5)
        assertNotNull("shaft + chevron head should compose into an arrow", arrow)
        assertEquals(FigureKind.ARROW, arrow!!.kind)
        assertEquals(5, arrow.points.size)

        val unrelated = listOf(
            StrokePoint(300.0, 300.0, 1.5),
            StrokePoint(310.0, 310.0, 1.5),
            StrokePoint(320.0, 315.0, 1.5),
            StrokePoint(330.0, 310.0, 1.5),
            StrokePoint(340.0, 300.0, 1.5),
        )
        assertNull("far stroke must not compose into an arrow", MultiStrokeRecognizer.tryArrow(shaft, unrelated, 1.5))
    }

    @Test
    fun `hand-drawn polygons with realistic closing gap and side bow are recognised`() {
        val rhombus = handDrawnPolygonStroke(
            listOf(200.0 to 100.0, 268.0 to 200.0, 200.0 to 300.0, 132.0 to 200.0),
        )
        val trapezoid = handDrawnPolygonStroke(
            listOf(150.0 to 100.0, 250.0 to 100.0, 310.0 to 210.0, 90.0 to 210.0),
        )
        val pentagon = handDrawnPolygonStroke(regularVertices(sides = 5, cx = 200.0, cy = 200.0, r = 80.0))
        val hexagon = handDrawnPolygonStroke(regularVertices(sides = 6, cx = 200.0, cy = 200.0, r = 80.0))

        for ((name, stroke) in listOf(
            "hand rhombus" to rhombus,
            "hand trapezoid" to trapezoid,
            "hand pentagon" to pentagon,
            "hand hexagon" to hexagon,
        )) {
            val fig = ShapeRecognizer.classify(stroke, 1.5)
            assertNotNull("$name should be recognised despite closing gap and bow", fig)
            assertEquals("$name should classify as POLYGON", FigureKind.POLYGON, fig!!.kind)
            assertTrue("$name should be a living closed polygon", fig.isClosedPolygon)
        }
    }

    @Test
    fun `tilted ellipse preserves rotation and semi-axes in parametric element`() {
        val tiltRad = 35.0 * PI / 180.0
        val cosT = cos(tiltRad)
        val sinT = sin(tiltRad)
        val cx = 240.0
        val cy = 220.0
        val major = 100.0
        val minor = 45.0
        val pts = (0..56).map { i ->
            val t = 2 * PI * i / 56
            val u = major * cos(t)
            val v = minor * sin(t)
            StrokePoint(cx + u * cosT - v * sinT, cy + u * sinT + v * cosT, 1.5)
        }
        val fig = ShapeRecognizer.classify(pts, 1.5)
        assertNotNull("tilted oval must be recognised", fig)
        assertEquals(FigureKind.ELLIPSE, fig!!.kind)

        val element = ParametricShapes.elementFor(fig, 0xFF000000.toInt(), 1.5)
        assertNotNull("tilted ellipse must convert to parametric element", element)
        assertEquals(ParametricShapes.ELLIPSE, element!!.shape)
        val frame = ParametricShapes.conicFrame(element)!!
        assertEquals(major, kotlin.math.max(frame.rx, frame.ry), 3.0)
        assertEquals(minor, kotlin.math.min(frame.rx, frame.ry), 3.0)
        val majorVecX = if (frame.rx >= frame.ry) frame.ux else frame.vx
        val majorVecY = if (frame.rx >= frame.ry) frame.uy else frame.vy
        val rawDeg = Math.toDegrees(kotlin.math.atan2(majorVecY, majorVecX))
        val diffDeg = kotlin.math.abs(((rawDeg - 35.0) % 180.0 + 270.0) % 180.0 - 90.0)
        assertTrue("expected ~35 deg tilt, got $rawDeg", diffDeg < 3.0)
    }

    @Test
    fun `shape adjuster emits 15 and 45 and 90 degree detent guides`() {
        val line = RecognisedFigure(
            FigureKind.LINE,
            listOf(StrokePoint(100.0, 100.0, 1.5), StrokePoint(200.0, 100.0, 1.5)),
        )
        val at45 = ShapeAdjuster.adjustWithGuide(line, 200.0, 100.0, 200.0, 195.0)
        assertNotNull("45 deg detent guide expected", at45.guide)
        assertEquals(45, at45.guide!!.angleDeg)
        assertEquals("45\u00B0", at45.guide!!.label)

        val at15 = ShapeAdjuster.adjustWithGuide(
            line,
            200.0,
            100.0,
            100.0 + 100.0 * cos(Math.toRadians(16.5)),
            100.0 + 100.0 * sin(Math.toRadians(16.5)),
        )
        assertNotNull("15 deg detent guide expected", at15.guide)
        assertEquals(15, at15.guide!!.angleDeg)

        val at90 = ShapeAdjuster.adjustWithGuide(line, 200.0, 100.0, 104.0, 220.0)
        assertNotNull("90 deg detent guide expected", at90.guide)
        assertEquals(90, at90.guide!!.angleDeg)
        assertEquals(100.0, at90.figure.points.last().x, 1e-6)
    }

    private fun ovalPoints(cx: Double, cy: Double, a: Double, b: Double, count: Int): List<StrokePoint> =
        (0..count).map { i ->
            val t = 2 * PI * i / count
            StrokePoint(cx + a * cos(t), cy + b * sin(t), 1.5)
        }

    private fun regularVertices(sides: Int, cx: Double, cy: Double, r: Double): List<Pair<Double, Double>> =
        (0 until sides).map { i ->
            val angle = -PI / 2 + 2 * PI * i / sides
            (cx + r * cos(angle)) to (cy + r * sin(angle))
        }

    private fun closedPolygonStroke(vertices: List<Pair<Double, Double>>, stepsPerSide: Int = 10): List<StrokePoint> {
        val pts = mutableListOf<StrokePoint>()
        for (i in vertices.indices) {
            val (ax, ay) = vertices[i]
            val (bx, by) = vertices[(i + 1) % vertices.size]
            for (s in 0 until stepsPerSide) {
                val t = s.toDouble() / stepsPerSide
                pts += StrokePoint(ax + (bx - ax) * t, ay + (by - ay) * t, 1.5)
            }
        }
        pts += StrokePoint(vertices[0].first, vertices[0].second, 1.5)
        return pts
    }

    private fun handDrawnPolygonStroke(vertices: List<Pair<Double, Double>>, stepsPerSide: Int = 14): List<StrokePoint> {
        val pts = mutableListOf<StrokePoint>()
        for (i in vertices.indices) {
            val (ax, ay) = vertices[i]
            val (bx, by) = vertices[(i + 1) % vertices.size]
            val dx = bx - ax
            val dy = by - ay
            val len = hypot(dx, dy)
            val nx = -dy / len
            val ny = dx / len
            // Leave the final closing edge slightly short (~10% gap) like real human input.
            val endStep = if (i == vertices.lastIndex) stepsPerSide - 2 else stepsPerSide
            for (s in 0 until endStep) {
                val t = s.toDouble() / stepsPerSide
                val bow = 2.5 * kotlin.math.sin(PI * t)
                val jitter = if (s % 2 == 0) 0.7 else -0.7
                pts += StrokePoint(ax + dx * t + nx * (bow + jitter), ay + dy * t + ny * (bow + jitter), 1.5)
            }
        }
        return pts
    }
}
