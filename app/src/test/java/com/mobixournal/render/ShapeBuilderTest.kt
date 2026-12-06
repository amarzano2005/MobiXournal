package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Pure geometry tests for the shape tools (line / arrow / rectangle / ellipse). */
class ShapeBuilderTest {

    @Test fun lineIsTwoPointsAtTheConstantWidth() {
        val pts = ShapeBuilder.build(ShapeKind.LINE, 1.0, 2.0, 5.0, 8.0, widthPt = 3.0)
        assertEquals(2, pts.size)
        assertEquals(1.0, pts[0].x, 1e-9); assertEquals(2.0, pts[0].y, 1e-9)
        assertEquals(5.0, pts[1].x, 1e-9); assertEquals(8.0, pts[1].y, 1e-9)
        assertTrue(pts.all { it.width == 3.0 })
    }

    @Test fun rectangleIsAClosedBoundingBox() {
        // Drag from bottom-right to top-left still yields the normalised box.
        val pts = ShapeBuilder.build(ShapeKind.RECTANGLE, 10.0, 20.0, 0.0, 0.0, widthPt = 1.0)
        assertEquals(5, pts.size)
        assertEquals(pts.first().x, pts.last().x, 1e-9)
        assertEquals(pts.first().y, pts.last().y, 1e-9)
        val xs = pts.map { it.x }.toSet()
        val ys = pts.map { it.y }.toSet()
        assertEquals(setOf(0.0, 10.0), xs)
        assertEquals(setOf(0.0, 20.0), ys)
    }

    @Test fun arrowHasShaftTipAndTwoBarbs() {
        val pts = ShapeBuilder.build(ShapeKind.ARROW, 0.0, 0.0, 10.0, 0.0, widthPt = 1.0)
        assertEquals(5, pts.size)          // start, tip, barb, tip, barb
        assertEquals(0.0, pts[0].x, 1e-9)  // shaft start
        assertEquals(10.0, pts[1].x, 1e-9) // tip
        assertEquals(10.0, pts[3].x, 1e-9) // tip repeated to trace the second barb
        // Barbs sit behind the tip (smaller x) for a rightward arrow.
        assertTrue(pts[2].x < 10.0)
        assertTrue(pts[4].x < 10.0)
    }

    @Test fun ellipseIsClosedAndCircumscribedAroundDragCorners() {
        val pts = ShapeBuilder.build(ShapeKind.ELLIPSE, 0.0, 0.0, 20.0, 10.0, widthPt = 1.0)
        assertTrue(pts.size >= 24)
        assertEquals(pts.first().x, pts.last().x, 1e-9) // closed
        assertEquals(pts.first().y, pts.last().y, 1e-9)
        // Every vertex lies on the circumscribed ellipse: ((x-cx)/rx)^2 + ((y-cy)/ry)^2 == 1.
        val cx = 10.0; val cy = 5.0
        val rx = 10.0 * kotlin.math.sqrt(2.0); val ry = 5.0 * kotlin.math.sqrt(2.0)
        for (p in pts) {
            val v = hypot((p.x - cx) / rx, (p.y - cy) / ry)
            assertEquals(1.0, v, 1e-6)
        }
        // Both drag corners (0,0) and (20,10) lie directly on the rim.
        assertEquals(1.0, hypot((0.0 - cx) / rx, (0.0 - cy) / ry), 1e-9)
        assertEquals(1.0, hypot((20.0 - cx) / rx, (10.0 - cy) / ry), 1e-9)
    }

    @Test fun doubleArrowHasAHeadAtBothEnds() {
        val pts = ShapeBuilder.build(ShapeKind.DOUBLE_ARROW, 0.0, 0.0, 10.0, 0.0, widthPt = 1.0)
        assertEquals(8, pts.size) // barb, tail, barb, tail | tip, barb, tip, barb
        assertEquals(0.0, pts[3].x, 1e-9)  // shaft leaves the tail tip…
        assertEquals(10.0, pts[4].x, 1e-9) // …and arrives at the head tip
        // Tail barbs sit ahead of the tail; head barbs sit behind the tip.
        assertTrue(pts[0].x > 0.0 && pts[2].x > 0.0)
        assertTrue(pts[5].x < 10.0 && pts[7].x < 10.0)
    }

    @Test fun coordinateAxisMeetsAtTheDragStartWithArrowedAxes() {
        // Drag up-and-right: origin at (0,0), y axis to y=-10, x axis to x=20.
        val pts = ShapeBuilder.build(ShapeKind.COORDINATE_AXIS, 0.0, 0.0, 20.0, -10.0, widthPt = 1.0)
        assertEquals(9, pts.size) // y head (4) + origin + x head (4)
        assertEquals(0.0, pts[3].x, 1e-9)    // y-axis tip sits above the origin
        assertEquals(-10.0, pts[3].y, 1e-9)
        assertEquals(0.0, pts[4].x, 1e-9)    // the origin
        assertEquals(0.0, pts[4].y, 1e-9)
        assertEquals(20.0, pts[5].x, 1e-9)   // x-axis tip sits right of the origin
        assertEquals(0.0, pts[5].y, 1e-9)
    }

    @Test fun zeroLengthArrowFallsBackToALine() {
        val pts = ShapeBuilder.build(ShapeKind.ARROW, 4.0, 4.0, 4.0, 4.0, widthPt = 1.0)
        assertEquals(2, pts.size)
    }

    @Test fun theStemFiguresAreClosedAndKeepTheConstantWidth() {
        for (kind in listOf(
            ShapeKind.TRIANGLE, ShapeKind.SQUARE, ShapeKind.TRAPEZOID, ShapeKind.POLYGON,
        )) {
            val pts = ShapeBuilder.build(kind, 0.0, 0.0, 20.0, 10.0, widthPt = 1.5)
            assertTrue("$kind has vertices", pts.size >= 4)
            assertEquals("$kind is closed", pts.first().x, pts.last().x, 1e-9)
            assertEquals("$kind is closed", pts.first().y, pts.last().y, 1e-9)
            assertTrue("$kind keeps the constant width", pts.all { it.width == 1.5 })
        }
    }

    @Test fun theInscribedFiguresStayInsideTheirBox() {
        // Box-fitted stem figures stay inside their downward drag box; polygons rotate around the
        // drag midpoint to put vertex 0 directly under the pen tip.
        for (kind in listOf(
            ShapeKind.TRIANGLE, ShapeKind.TRAPEZOID,
        )) {
            val pts = ShapeBuilder.build(kind, 0.0, 0.0, 20.0, 10.0, widthPt = 1.5)
            assertTrue(
                "$kind stays inside the drag box",
                pts.all { it.x >= -1e-6 && it.x <= 20.0 + 1e-6 && it.y >= -1e-6 && it.y <= 10.0 + 1e-6 },
            )
        }
    }

    @Test fun squareSquaresOffTheLongerSide() {
        // A 20x5 drag still yields four equal sides of 20.
        val pts = ShapeBuilder.build(ShapeKind.SQUARE, 0.0, 0.0, 20.0, 5.0, widthPt = 1.0)
        val xs = pts.map { it.x }
        val ys = pts.map { it.y }
        assertEquals(20.0, xs.max() - xs.min(), 1e-9)
        assertEquals(20.0, ys.max() - ys.min(), 1e-9)
    }

    @Test fun theRegularFiguresHaveTheExpectedVertexCount() {
        fun count(kind: ShapeKind, sides: Int = ShapeBuilder.DEFAULT_POLYGON_SIDES): Int =
            ShapeBuilder.build(kind, 0.0, 0.0, 20.0, 20.0, 1.0, polygonSides = sides).size
        assertEquals(4, count(ShapeKind.TRIANGLE))            // 3 vertices + the closing repeat
        assertEquals(5, count(ShapeKind.TRAPEZOID))           // 4 + closing repeat
        assertEquals(6, count(ShapeKind.POLYGON, sides = 5))  // 5 + closing repeat
        assertEquals(7, count(ShapeKind.POLYGON, sides = 6))  // 6 + closing repeat
    }

    @Test fun thePolygonDrawsTheSideCountItIsGiven() {
        fun count(sides: Int): Int =
            ShapeBuilder.build(ShapeKind.POLYGON, 0.0, 0.0, 20.0, 20.0, 1.0, polygonSides = sides).size
        // One vertex per side, plus the first repeated to close the outline.
        assertEquals(4, count(3))
        assertEquals(8, count(7))
        assertEquals(13, count(ShapeBuilder.MAX_POLYGON_SIDES))
        // Out of range is clamped rather than rejected: a hand-edited preference still draws a figure.
        assertEquals(4, count(2))
        assertEquals(13, count(40))
    }

    @Test fun thePolygonIsCentredOnItsDrag() {
        // Regular polygons centre on the drag midpoint and anchor vertex 0 directly under (endX, endY).
        val hexagon = ShapeBuilder.build(ShapeKind.POLYGON, 4.0, 6.0, 24.0, 26.0, 1.0, polygonSides = 6)
        assertEquals("vertex 0 sits on endX", 24.0, hexagon.first().x, 1e-9)
        assertEquals("vertex 0 sits on endY", 26.0, hexagon.first().y, 1e-9)
        assertEquals("opposite vertex sits on startX for even sides", 4.0, hexagon[3].x, 1e-9)
        assertEquals("opposite vertex sits on startY for even sides", 6.0, hexagon[3].y, 1e-9)
        val unique = hexagon.dropLast(1)
        assertEquals("horizontally centred", 14.0, unique.sumOf { it.x } / unique.size, 1e-6)
        assertEquals("vertically centred", 16.0, unique.sumOf { it.y } / unique.size, 1e-6)
    }

    @Test fun everyClosedFigureTouchesTheDragEndpointUnderPen() {
        fun minDistToOutline(pts: List<StrokePoint>, px: Double, py: Double): Double {
            var best = Double.MAX_VALUE
            for (i in 0 until pts.lastIndex) {
                val a = pts[i]; val b = pts[i + 1]
                val dx = b.x - a.x; val dy = b.y - a.y
                val lenSq = dx * dx + dy * dy
                val t = if (lenSq == 0.0) 0.0 else (((px - a.x) * dx + (py - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
                best = minOf(best, hypot(px - (a.x + t * dx), py - (a.y + t * dy)))
            }
            return best
        }

        // General guard across every single-stroke PinFamily.FIGURE kind (present and future):
        // dragging downward or upward must place real outline geometry directly under (endX, endY).
        for (kind in ShapeKind.entries) {
            if (FigurePins.familyOf(kind) != PinFamily.FIGURE || ShapeBuilder.isMultiStroke(kind)) continue
            val down = ShapeBuilder.build(kind, 10.0, 20.0, 110.0, 100.0, widthPt = 1.5)
            assertTrue(
                "$kind downward drag must touch (endX, endY)",
                minDistToOutline(down, 110.0, 100.0) < 0.5,
            )
            val up = ShapeBuilder.build(kind, 10.0, 100.0, 110.0, 20.0, widthPt = 1.5)
            assertTrue(
                "$kind upward drag must touch (endX, endY)",
                minDistToOutline(up, 110.0, 20.0) < 0.5,
            )
        }

        // Regular POLYGON puts vertex 0 directly on (ex, ey) for every side count.
        for (sides in ShapeBuilder.MIN_POLYGON_SIDES..ShapeBuilder.MAX_POLYGON_SIDES) {
            val poly = ShapeBuilder.build(ShapeKind.POLYGON, 20.0, 30.0, 140.0, 110.0, widthPt = 1.5, polygonSides = sides)
            assertTrue(
                "polygon ($sides sides) must place a vertex on drag endpoint",
                poly.any { hypot(it.x - 140.0, it.y - 110.0) < 1e-6 },
            )
        }

        // Every TriangleKind touches (ex, ey) both when dragging downward and when dragging upward.
        for (kind in TriangleKind.entries) {
            val down = ShapeBuilder.build(ShapeKind.TRIANGLE, 10.0, 20.0, 110.0, 100.0, widthPt = 1.5, triangleKind = kind)
            assertTrue(
                "$kind downward drag must put a vertex on (endX, endY)",
                down.any { hypot(it.x - 110.0, it.y - 100.0) < 1e-6 },
            )
            val up = ShapeBuilder.build(ShapeKind.TRIANGLE, 10.0, 100.0, 110.0, 20.0, widthPt = 1.5, triangleKind = kind)
            assertTrue(
                "$kind upward drag must put a vertex on (endX, endY)",
                up.any { hypot(it.x - 110.0, it.y - 20.0) < 1e-6 },
            )
        }
    }

    @Test fun tableStaysInsideBoundingBoxAndMaintainsConstantWidth() {
        val pts = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 30.0, 20.0, widthPt = 2.0, rows = 3, cols = 4)
        assertTrue("table has points", pts.isNotEmpty())
        assertTrue("all points maintain constant width", pts.all { it.width == 2.0 })
        assertTrue("all points stay inside bounding box", pts.all {
            it.x >= -1e-6 && it.x <= 30.0 + 1e-6 && it.y >= -1e-6 && it.y <= 20.0 + 1e-6
        })
        // Check that all segments are axis-aligned (either dx == 0 or dy == 0)
        for (i in 0 until pts.size - 1) {
            val p1 = pts[i]
            val p2 = pts[i + 1]
            val dx = kotlin.math.abs(p2.x - p1.x)
            val dy = kotlin.math.abs(p2.y - p1.y)
            assertTrue("segment $i is axis-aligned", dx < 1e-6 || dy < 1e-6)
        }
    }

    @Test fun tableWithHeaderIncludesDoubleSeparatorLineAndStaysAxisAligned() {
        val normal = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 30.0, 30.0, widthPt = 2.0, rows = 3, cols = 3, hasHeader = false)
        val withHeader = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 30.0, 30.0, widthPt = 2.0, rows = 3, cols = 3, hasHeader = true)
        assertTrue("table with header has more points for double separator line", withHeader.size > normal.size)
        assertTrue("all points maintain constant width", withHeader.all { it.width == 2.0 })
        assertTrue("all points stay inside bounding box", withHeader.all {
            it.x >= -1e-6 && it.x <= 30.0 + 1e-6 && it.y >= -1e-6 && it.y <= 30.0 + 1e-6
        })
        for (i in 0 until withHeader.size - 1) {
            val p1 = withHeader[i]
            val p2 = withHeader[i + 1]
            val dx = kotlin.math.abs(p2.x - p1.x)
            val dy = kotlin.math.abs(p2.y - p1.y)
            assertTrue("segment $i is axis-aligned", dx < 1e-6 || dy < 1e-6)
        }
    }

    @Test fun tableHeaderAddsAnExtraRowRatherThanConsumingOne() {
        // [rows] counts **data** rows only: a header stacks one extra row above them, so asking for
        // 2 data rows with a header lays out the same horizontal grid as 3 plain rows.
        fun horizontalYs(pts: List<StrokePoint>): Set<Double> =
            (0 until pts.size - 1)
                .filter { kotlin.math.abs(pts[it].y - pts[it + 1].y) < 1e-9 }
                .map { pts[it].y }
                .toSet()
        val plain = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 60.0, 60.0, widthPt = 1.0, rows = 3, cols = 2)
        val withHeader = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 60.0, 60.0, widthPt = 1.0, rows = 2, cols = 2, hasHeader = true)
        val expected = setOf(0.0, 20.0, 40.0, 60.0)
        assertTrue("3 plain rows divide at y = 20 and 40", horizontalYs(plain).containsAll(expected))
        assertTrue(
            "2 data rows + header divide at the same y as 3 plain rows",
            horizontalYs(withHeader).containsAll(expected),
        )
    }

    @Test fun tableWithOneRowOneColIsClosedRectangle() {
        val pts = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 10.0, 10.0, widthPt = 1.0, rows = 1, cols = 1)
        assertEquals(5, pts.size)
        assertEquals(pts.first().x, pts.last().x, 1e-9)
        assertEquals(pts.first().y, pts.last().y, 1e-9)
    }

    @Test fun zeroLengthTableFallsBackToLine() {
        val pts = ShapeBuilder.build(ShapeKind.TABLE, 5.0, 5.0, 5.0, 5.0, widthPt = 1.0)
        assertEquals(2, pts.size)
    }

    @Test fun tinyTableDimensionsDoNotThrowException() {
        // Tapping or clicking on screen can produce sub-pixel or near-zero heights
        val pts1 = ShapeBuilder.build(ShapeKind.TABLE, 10.0, 10.0, 10.5, 10.2, widthPt = 1.0, hasHeader = true)
        assertTrue(pts1.isNotEmpty())
        val pts2 = ShapeBuilder.build(ShapeKind.TABLE, 10.0, 10.0, 10.0, 10.0, widthPt = 1.0, hasHeader = true)
        assertEquals(2, pts2.size)
    }

    @Test fun relationalTableHeaderDividesAllColumnsAndHasDoubleLine() {
        // Two data rows plus a header from (0,0) to (60,60): three rows total, so each is 20pt high.
        // The header row (y=0..20) must be divided into 3 columns just like the data rows, and the
        // header row is separated by a double line.
        val pts = ShapeBuilder.build(ShapeKind.TABLE, 0.0, 0.0, 60.0, 60.0, widthPt = 1.0, rows = 2, cols = 3, hasHeader = true)

        // Verify vertical dividers at x=20 and x=40 span from y=0 to y=60 (entering the header row)
        val vertical20 = pts.filter { kotlin.math.abs(it.x - 20.0) < 1e-6 }
        val vertical40 = pts.filter { kotlin.math.abs(it.x - 40.0) < 1e-6 }
        assertTrue("vertical divider at x=20 exists", vertical20.isNotEmpty())
        assertTrue("vertical divider at x=40 exists", vertical40.isNotEmpty())
        assertTrue("vertical divider at x=20 reaches top header (y=0)", vertical20.any { kotlin.math.abs(it.y - 0.0) < 1e-6 })
        assertTrue("vertical divider at x=20 reaches bottom (y=60)", vertical20.any { kotlin.math.abs(it.y - 60.0) < 1e-6 })
        assertTrue("vertical divider at x=40 reaches top header (y=0)", vertical40.any { kotlin.math.abs(it.y - 0.0) < 1e-6 })
        assertTrue("vertical divider at x=40 reaches bottom (y=60)", vertical40.any { kotlin.math.abs(it.y - 60.0) < 1e-6 })

        // Verify the double line under the header row: horizontal segments near y=20 and y=22.5
        val y20Segments = (0 until pts.size - 1).filter {
            kotlin.math.abs(pts[it].y - 20.0) < 1e-6 && kotlin.math.abs(pts[it + 1].y - 20.0) < 1e-6
        }
        val doubleLineSegments = (0 until pts.size - 1).filter {
            val y = pts[it].y
            y > 20.5 && y < 25.0 && kotlin.math.abs(pts[it].y - pts[it + 1].y) < 1e-6
        }
        assertTrue("horizontal divider at row 1 (y=20) exists", y20Segments.isNotEmpty())
        assertTrue("double line separator below header row exists", doubleLineSegments.isNotEmpty())
    }

    @Test fun equilateralTriangleProducesThreeEqualSides() {
        val pts = ShapeBuilder.build(
            ShapeKind.TRIANGLE, 0.0, 0.0, 100.0, 100.0, widthPt = 1.0,
            triangleKind = TriangleKind.EQUILATERAL,
        )
        assertEquals(4, pts.size) // 3 vertices + closing
        val d01 = hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y)
        val d12 = hypot(pts[2].x - pts[1].x, pts[2].y - pts[1].y)
        val d20 = hypot(pts[0].x - pts[2].x, pts[0].y - pts[2].y)
        assertEquals(d01, d12, 1e-4)
        assertEquals(d12, d20, 1e-4)
    }

    @Test fun rightTriangleHasRightAngleAtCorner() {
        val pts = ShapeBuilder.build(
            ShapeKind.TRIANGLE, 10.0, 20.0, 70.0, 80.0, widthPt = 1.0,
            triangleKind = TriangleKind.RIGHT,
        )
        assertEquals(4, pts.size)
        // Vertex 0: (10, 20), Vertex 1: (10, 80), Vertex 2: (70, 80)
        assertEquals(10.0, pts[0].x, 1e-9)
        assertEquals(20.0, pts[0].y, 1e-9)
        assertEquals(10.0, pts[1].x, 1e-9)
        assertEquals(80.0, pts[1].y, 1e-9)
        assertEquals(70.0, pts[2].x, 1e-9)
        assertEquals(80.0, pts[2].y, 1e-9)
        // Angle at vertex 1 is 90 degrees
        val v01x = pts[0].x - pts[1].x
        val v01y = pts[0].y - pts[1].y
        val v21x = pts[2].x - pts[1].x
        val v21y = pts[2].y - pts[1].y
        val dot = v01x * v21x + v01y * v21y
        assertEquals(0.0, dot, 1e-9)
    }

    @Test fun isoscelesTriangleApexIsCenteredBetweenBaseVertices() {
        val pts = ShapeBuilder.build(
            ShapeKind.TRIANGLE, 0.0, 0.0, 100.0, 80.0, widthPt = 1.0,
            triangleKind = TriangleKind.ISOSCELES,
        )
        assertEquals(4, pts.size)
        // Vertex 0 (apex) should have x centered at 50.0
        assertEquals(50.0, pts[0].x, 1e-9)
        assertEquals(0.0, pts[0].y, 1e-9)
        // Base vertices
        assertEquals(100.0, pts[1].x, 1e-9)
        assertEquals(80.0, pts[1].y, 1e-9)
        assertEquals(0.0, pts[2].x, 1e-9)
        assertEquals(80.0, pts[2].y, 1e-9)
    }

    @Test fun scaleneTrianglePreservesInteriorAngles() {
        val pts = ShapeBuilder.build(
            ShapeKind.TRIANGLE, 0.0, 0.0, 200.0, 150.0, widthPt = 1.0,
            triangleKind = TriangleKind.SCALENE,
            angleA = 30.0, angleB = 60.0, angleC = 90.0,
        )
        assertEquals(4, pts.size)
        // Vertices are C, B, A, C (with closing point)
        val vC = pts[0]
        val vB = pts[1]
        val vA = pts[2]

        fun angleAt(vPrev: StrokePoint, vCurr: StrokePoint, vNext: StrokePoint): Double {
            val ux = vPrev.x - vCurr.x
            val uy = vPrev.y - vCurr.y
            val vx = vNext.x - vCurr.x
            val vy = vNext.y - vCurr.y
            val dot = ux * vx + uy * vy
            val magU = hypot(ux, uy)
            val magV = hypot(vx, vy)
            val cosTheta = (dot / (magU * magV)).coerceIn(-1.0, 1.0)
            return Math.toDegrees(kotlin.math.acos(cosTheta))
        }

        val calculatedAngleA = angleAt(vC, vA, vB)
        val calculatedAngleB = angleAt(vA, vB, vC)
        val calculatedAngleC = angleAt(vB, vC, vA)

        assertEquals(30.0, calculatedAngleA, 0.5)
        assertEquals(60.0, calculatedAngleB, 0.5)
        assertEquals(90.0, calculatedAngleC, 0.5)
    }

    // --- the trapezoid ------------------------------------------------------------------------

    @Test fun isoscelesTrapezoidSpansTheDragBaseWithAHalfWidthTopCentredOverIt() {
        val pts = ShapeBuilder.build(ShapeKind.TRAPEZOID, 0.0, 0.0, 100.0, 80.0, widthPt = 2.0)
        assertEquals("four corners plus the closing point", 5, pts.size)
        assertEquals(pts.first().x, pts.last().x, 1e-9)
        assertEquals(pts.first().y, pts.last().y, 1e-9)
        // The longer (bottom) base is the drag's whole width...
        assertEquals(0.0, pts[0].x, 1e-9); assertEquals(80.0, pts[0].y, 1e-9)
        assertEquals(100.0, pts[1].x, 1e-9); assertEquals(80.0, pts[1].y, 1e-9)
        // ...and the shorter one half of it, centred, so the two legs are equal (isosceles).
        assertEquals(75.0, pts[2].x, 1e-9); assertEquals(0.0, pts[2].y, 1e-9)
        assertEquals(25.0, pts[3].x, 1e-9); assertEquals(0.0, pts[3].y, 1e-9)
        assertTrue("every point carries the width setting", pts.all { it.width == 2.0 })
    }

    @Test fun rightTrapezoidHasAVerticalLeftLeg() {
        val pts = ShapeBuilder.build(
            ShapeKind.TRAPEZOID, 0.0, 0.0, 100.0, 80.0, widthPt = 1.0,
            trapezoidKind = TrapezoidKind.RIGHT,
        )
        assertEquals(5, pts.size)
        // The left leg joins (0,80) to (0,0): a right angle at each end of it.
        assertEquals(0.0, pts[0].x, 1e-9)
        assertEquals(0.0, pts[3].x, 1e-9)
        assertEquals(
            "the bottom-left corner is square",
            90.0,
            angleAtDegrees(vPrev = pts[3], vertex = pts[0], vNext = pts[1]),
            1e-6,
        )
        assertEquals(
            "the top-left corner is square",
            90.0,
            angleAtDegrees(vPrev = pts[2], vertex = pts[3], vNext = pts[0]),
            1e-6,
        )
        // Half-width shorter base, so it is a trapezoid and not a rectangle.
        assertEquals(50.0, pts[2].x, 1e-9)
    }

    @Test fun scaleneTrapezoidKeepsTheConfiguredBaseAngles() {
        val pts = ShapeBuilder.build(
            ShapeKind.TRAPEZOID, 0.0, 0.0, 200.0, 120.0, widthPt = 1.0,
            trapezoidKind = TrapezoidKind.SCALENE,
            trapezoidAngleA = 70.0, trapezoidAngleB = 55.0,
        )
        assertEquals(5, pts.size)
        val bl = pts[0]; val br = pts[1]; val tr = pts[2]; val tl = pts[3]
        assertEquals("left base angle", 70.0, angleAtDegrees(vPrev = tl, vertex = bl, vNext = br), 0.5)
        assertEquals("right base angle", 55.0, angleAtDegrees(vPrev = tr, vertex = br, vNext = bl), 0.5)
        // Unequal base angles mean unequal legs: four different sides, a genuine scalene trapezoid.
        assertNotEquals("the legs differ", hypot(tl.x - bl.x, tl.y - bl.y), hypot(tr.x - br.x, tr.y - br.y))
        // Both parallel sides stay horizontal, which is what makes it a trapezoid.
        assertEquals(bl.y, br.y, 1e-9)
        assertEquals(tl.y, tr.y, 1e-9)
    }

    @Test fun scaleneTrapezoidStaysInsideItsDragEvenWithObtuseBaseAngles() {
        // 150/160 degrees make legs that lean far outward: the figure must be fitted, not spilled.
        val pts = ShapeBuilder.build(
            ShapeKind.TRAPEZOID, 10.0, 20.0, 110.0, 120.0, widthPt = 1.0,
            trapezoidKind = TrapezoidKind.SCALENE,
            trapezoidAngleA = 150.0, trapezoidAngleB = 160.0,
        )
        assertTrue("x stays inside the drag", pts.all { it.x >= 10.0 - 1e-6 && it.x <= 110.0 + 1e-6 })
        assertTrue("y stays inside the drag", pts.all { it.y >= 20.0 - 1e-6 && it.y <= 120.0 + 1e-6 })
        assertEquals(
            "left base angle survives the fit",
            150.0,
            angleAtDegrees(vPrev = pts[3], vertex = pts[0], vNext = pts[1]),
            0.5,
        )
        assertEquals(
            "right base angle survives the fit",
            160.0,
            angleAtDegrees(vPrev = pts[2], vertex = pts[1], vNext = pts[0]),
            0.5,
        )
    }

    @Test fun aTrapezoidDraggedUpwardsKeepsBaseAtBottomAndAnchorsTopCornerUnderPen() {
        val upward = ShapeBuilder.build(ShapeKind.TRAPEZOID, 100.0, 80.0, 0.0, 0.0, widthPt = 1.0)
        assertEquals(5, upward.size)
        // Top shorter base stays at y=0 and its left corner lands directly on (0, 0) under the pen.
        assertTrue("top corner sits on (endX, endY)", upward.any { hypot(it.x - 0.0, it.y - 0.0) < 1e-6 })
        assertEquals("bottom base stays at y=80", 80.0, upward.maxOf { it.y }, 1e-9)
    }

    @Test fun upwardDragKeepsTriangleApexOnTopForAllKinds() {
        for (kind in TriangleKind.entries) {
            val pts = ShapeBuilder.build(
                ShapeKind.TRIANGLE,
                startX = 10.0,
                startY = 100.0,
                endX = 110.0,
                endY = 20.0,
                widthPt = 1.5,
                triangleKind = kind,
            )
            assertEquals("$kind stays closed", 4, pts.size)
            val unique = pts.dropLast(1)
            val minY = unique.minOf { it.y }
            val maxY = unique.maxOf { it.y }
            val topCount = unique.count { kotlin.math.abs(it.y - minY) < 1e-6 }
            val botCount = unique.count { kotlin.math.abs(it.y - maxY) < 1e-6 }
            assertEquals("$kind must keep one apex at the top", 1, topCount)
            assertEquals("$kind must keep two base vertices at the bottom", 2, botCount)
        }
    }

    @Test fun aDegenerateDragFallsBackToALine() {
        val pts = ShapeBuilder.build(ShapeKind.TRAPEZOID, 5.0, 5.0, 5.0, 5.0, widthPt = 1.0)
        assertEquals(2, pts.size)
    }

    /** The interior angle at [vertex], in degrees, from the two neighbours. */
    private fun angleAtDegrees(vPrev: StrokePoint, vertex: StrokePoint, vNext: StrokePoint): Double {
        val ux = vPrev.x - vertex.x; val uy = vPrev.y - vertex.y
        val vx = vNext.x - vertex.x; val vy = vNext.y - vertex.y
        val cosTheta = ((ux * vx + uy * vy) / (hypot(ux, uy) * hypot(vx, vy))).coerceIn(-1.0, 1.0)
        return Math.toDegrees(kotlin.math.acos(cosTheta))
    }
}
