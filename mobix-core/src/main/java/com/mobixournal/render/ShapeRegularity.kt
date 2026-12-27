package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Conservative post-fit regularity snapping applied to recognised primitives.
 *
 * - Diagonal [FigureKind.LINE] within 4° of ±45° snaps to exact ±45° (midpoint & length kept).
 * - [FigureKind.RECTANGLE] with aspect ratio `<= 1.07` equalises its sides to a true square.
 * - [FigureKind.TRIANGLE] snaps near-equilateral triangles (side spread `<= 6%`) to exact
 *   equilateral, or single near-right angles (within 4° of 90°) onto the hypotenuse Thales circle.
 */
internal object ShapeRegularity {

    private const val DIAG_SNAP_DEG = 4.0
    private const val SQUARE_ASPECT_MAX = 1.07
    private const val EQUILATERAL_SPREAD_MAX = 0.06
    private const val RIGHT_ANGLE_SNAP_DEG = 4.0
    private const val EPS = 1e-6

    fun refine(figure: RecognisedFigure): RecognisedFigure = when (figure.kind) {
        FigureKind.LINE -> refineLine(figure)
        FigureKind.RECTANGLE -> refineRectangle(figure)
        FigureKind.TRIANGLE -> refineTriangle(figure)
        else -> figure
    }

    private fun refineLine(figure: RecognisedFigure): RecognisedFigure {
        if (figure.points.size != 2) return figure
        val a = figure.points[0]
        val b = figure.points[1]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < EPS) return figure
        val deg = Math.toDegrees(atan2(dy, dx))
        val target = listOf(45.0, -45.0, 135.0, -135.0).minByOrNull { abs(angleDeltaDeg(deg, it)) } ?: return figure
        if (abs(angleDeltaDeg(deg, target)) > DIAG_SNAP_DEG) return figure
        val mx = 0.5 * (a.x + b.x)
        val my = 0.5 * (a.y + b.y)
        val rad = Math.toRadians(target)
        val hx = 0.5 * len * cos(rad)
        val hy = 0.5 * len * sin(rad)
        return figure.copy(
            points = listOf(
                StrokePoint(mx - hx, my - hy, a.width),
                StrokePoint(mx + hx, my + hy, b.width),
            ),
        )
    }

    private fun refineRectangle(figure: RecognisedFigure): RecognisedFigure {
        if (figure.points.size != 5) return figure
        val p0 = figure.points[0]
        val p1 = figure.points[1]
        val p2 = figure.points[2]
        val p3 = figure.points[3]
        val w1 = hypot(p1.x - p0.x, p1.y - p0.y)
        val w2 = hypot(p2.x - p3.x, p2.y - p3.y)
        val h1 = hypot(p2.x - p1.x, p2.y - p1.y)
        val h2 = hypot(p3.x - p0.x, p3.y - p0.y)
        val w = 0.5 * (w1 + w2)
        val h = 0.5 * (h1 + h2)
        val lo = min(w, h)
        val hi = max(w, h)
        if (lo < EPS || hi / lo > SQUARE_ASPECT_MAX) return figure

        val half = 0.25 * (w + h)
        val cx = 0.25 * (p0.x + p1.x + p2.x + p3.x)
        val cy = 0.25 * (p0.y + p1.y + p2.y + p3.y)
        val ux = (p1.x - p0.x) / w1.coerceAtLeast(EPS)
        val uy = (p1.y - p0.y) / w1.coerceAtLeast(EPS)
        val crossSign = if (ux * (p2.y - p1.y) - uy * (p2.x - p1.x) >= 0.0) 1.0 else -1.0
        val vx = -crossSign * uy
        val vy = crossSign * ux
        val widthPt = p0.width
        val q0 = StrokePoint(cx - half * ux - half * vx, cy - half * uy - half * vy, widthPt)
        val q1 = StrokePoint(cx + half * ux - half * vx, cy + half * uy - half * vy, widthPt)
        val q2 = StrokePoint(cx + half * ux + half * vx, cy + half * uy + half * vy, widthPt)
        val q3 = StrokePoint(cx - half * ux + half * vx, cy - half * uy + half * vy, widthPt)
        return figure.copy(points = listOf(q0, q1, q2, q3, q0))
    }

    private fun refineTriangle(figure: RecognisedFigure): RecognisedFigure {
        if (figure.points.size != 4) return figure
        val v = figure.points.subList(0, 3)
        val widthPt = v[0].width
        val s0 = hypot(v[1].x - v[0].x, v[1].y - v[0].y)
        val s1 = hypot(v[2].x - v[1].x, v[2].y - v[1].y)
        val s2 = hypot(v[0].x - v[2].x, v[0].y - v[2].y)
        val meanSide = (s0 + s1 + s2) / 3.0
        if (meanSide < EPS) return figure

        val spread = (max(s0, max(s1, s2)) - min(s0, min(s1, s2))) / meanSide
        if (spread <= EQUILATERAL_SPREAD_MAX) {
            val cx = (v[0].x + v[1].x + v[2].x) / 3.0
            val cy = (v[0].y + v[1].y + v[2].y) / 3.0
            val rMean = v.sumOf { hypot(it.x - cx, it.y - cy) } / 3.0
            val baseAngle = atan2(v[0].y - cy, v[0].x - cx)
            val areaSign = if ((v[1].x - v[0].x) * (v[2].y - v[0].y) - (v[1].y - v[0].y) * (v[2].x - v[0].x) >= 0.0) {
                1.0
            } else {
                -1.0
            }
            val q0 = StrokePoint(cx + rMean * cos(baseAngle), cy + rMean * sin(baseAngle), widthPt)
            val q1 = StrokePoint(
                cx + rMean * cos(baseAngle + areaSign * 2.0 * PI / 3.0),
                cy + rMean * sin(baseAngle + areaSign * 2.0 * PI / 3.0),
                widthPt,
            )
            val q2 = StrokePoint(
                cx + rMean * cos(baseAngle + areaSign * 4.0 * PI / 3.0),
                cy + rMean * sin(baseAngle + areaSign * 4.0 * PI / 3.0),
                widthPt,
            )
            return figure.copy(points = listOf(q0, q1, q2, q0))
        }

        val rightCandidates = (0..2).filter { i ->
            val deg = interiorAngleDeg(v[(i + 2) % 3], v[i], v[(i + 1) % 3])
            abs(deg - 90.0) <= RIGHT_ANGLE_SNAP_DEG
        }
        if (rightCandidates.size == 1) {
            val idx = rightCandidates.single()
            val a = v[(idx + 1) % 3]
            val b = v[(idx + 2) % 3]
            val p = v[idx]
            val mx = 0.5 * (a.x + b.x)
            val my = 0.5 * (a.y + b.y)
            val r = 0.5 * hypot(b.x - a.x, b.y - a.y)
            val dx = p.x - mx
            val dy = p.y - my
            val d = hypot(dx, dy)
            if (d > EPS && r > EPS) {
                val snapped = StrokePoint(mx + dx * (r / d), my + dy * (r / d), widthPt)
                val out = v.toMutableList()
                out[idx] = snapped
                return figure.copy(points = out + out.first())
            }
        }
        return figure
    }

    private fun interiorAngleDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double {
        val a = atan2(from.y - vertex.y, from.x - vertex.x)
        val b = atan2(to.y - vertex.y, to.x - vertex.x)
        val deg = Math.toDegrees(abs(a - b))
        return if (deg > 180.0) 360.0 - deg else deg
    }

    private fun angleDeltaDeg(a: Double, b: Double): Double {
        var d = (a - b) % 360.0
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }
}
