package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Interactive post-snap geometry adjustment for **hold-to-snap** previews.
 *
 * Once [ShapeDwell] snaps a resting stroke into a [RecognisedFigure], keeping the pen down
 * and dragging the tip scales and rotates the figure (or moves the endpoint of a line/arrow)
 * in real time before lift-off.
 */
object ShapeAdjuster {

    private const val MIN_RADIUS = 1e-3
    private const val MIN_SCALE = 0.25
    private const val MAX_SCALE = 4.0
    private val AXIS_SNAP_RAD = 5.0 * PI / 180.0
    private val BARB_ANGLE_RAD = 28.0 * PI / 180.0
    private const val BARB_FRACTION = 0.22
    private const val MIN_BARB_PT = 8.0
    private const val MAX_BARB_PT = 28.0

    /**
     * Adjusts [base] when the stylus moves from the dwell anchor ([anchorX], [anchorY])
     * to ([tipX], [tipY]) while still pressed.
     */
    fun adjust(
        base: RecognisedFigure,
        anchorX: Double,
        anchorY: Double,
        tipX: Double,
        tipY: Double,
    ): RecognisedFigure {
        if (base.points.size < 2) return base
        val widthPt = base.points.first().width
        return when (base.kind) {
            FigureKind.LINE -> adjustLine(base, tipX, tipY, widthPt)
            FigureKind.ARROW -> adjustArrow(base, tipX, tipY, widthPt)
            FigureKind.TRIANGLE,
            FigureKind.RECTANGLE,
            FigureKind.POLYGON,
            FigureKind.CIRCLE,
            FigureKind.ELLIPSE,
            FigureKind.ARC -> adjustAboutCentroid(base, anchorX, anchorY, tipX, tipY)
        }
    }

    private fun adjustLine(base: RecognisedFigure, tipX: Double, tipY: Double, widthPt: Double): RecognisedFigure {
        val start = base.points.first()
        val (endX, endY) = snapEndpointToAxes(start.x, start.y, tipX, tipY)
        return base.copy(points = listOf(start, StrokePoint(endX, endY, widthPt)))
    }

    private fun adjustArrow(base: RecognisedFigure, tipX: Double, tipY: Double, widthPt: Double): RecognisedFigure {
        val tail = base.points.first()
        val (endX, endY) = snapEndpointToAxes(tail.x, tail.y, tipX, tipY)
        val dx = endX - tail.x
        val dy = endY - tail.y
        val shaft = hypot(dx, dy)
        if (shaft < MIN_RADIUS) return base
        val angle = atan2(dy, dx)
        val barbLen = (shaft * BARB_FRACTION).coerceIn(MIN_BARB_PT, MAX_BARB_PT)
        val a1 = angle + PI - BARB_ANGLE_RAD
        val a2 = angle + PI + BARB_ANGLE_RAD
        val tip = StrokePoint(endX, endY, widthPt)
        val barbA = StrokePoint(endX + barbLen * cos(a1), endY + barbLen * sin(a1), widthPt)
        val barbB = StrokePoint(endX + barbLen * cos(a2), endY + barbLen * sin(a2), widthPt)
        return base.copy(points = listOf(tail, tip, barbA, tip, barbB))
    }

    private fun snapEndpointToAxes(sx: Double, sy: Double, ex: Double, ey: Double): Pair<Double, Double> {
        val dx = ex - sx
        val dy = ey - sy
        val len = hypot(dx, dy)
        if (len < MIN_RADIUS) return ex to ey
        val angle = atan2(abs(dy), abs(dx))
        return when {
            angle < AXIS_SNAP_RAD -> ex to sy
            abs(PI / 2 - angle) < AXIS_SNAP_RAD -> sx to ey
            else -> ex to ey
        }
    }

    private fun adjustAboutCentroid(
        base: RecognisedFigure,
        anchorX: Double,
        anchorY: Double,
        tipX: Double,
        tipY: Double,
    ): RecognisedFigure {
        val closed = isClosedRing(base.points)
        val unique = if (closed && base.points.size > 3) base.points.dropLast(1) else base.points
        val cx = unique.sumOf { it.x } / unique.size
        val cy = unique.sumOf { it.y } / unique.size
        val r0 = hypot(anchorX - cx, anchorY - cy)
        val r1 = hypot(tipX - cx, tipY - cy)
        if (r0 < MIN_RADIUS || r1 < MIN_RADIUS) return base

        val scale = (r1 / r0).coerceIn(MIN_SCALE, MAX_SCALE)
        val dTheta = atan2(tipY - cy, tipX - cx) - atan2(anchorY - cy, anchorX - cx)
        val cosA = cos(dTheta)
        val sinA = sin(dTheta)

        val transformed = base.points.map { p ->
            val dx = (p.x - cx) * scale
            val dy = (p.y - cy) * scale
            StrokePoint(cx + dx * cosA - dy * sinA, cy + dx * sinA + dy * cosA, p.width)
        }
        return base.copy(points = transformed)
    }

    private fun isClosedRing(points: List<StrokePoint>): Boolean {
        val first = points.first()
        val last = points.last()
        return hypot(last.x - first.x, last.y - first.y) < 1e-3
    }
}
