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
 * Conservative open **L-polyline / elbow connector** recogniser.
 *
 * Accepts only two straight segments meeting near 90° (within ±12°) where **each** segment is at
 * least `40 pt / zoom`, so handwritten letters such as `L`, `r`, `7`, and `V` remain raw ink.
 */
internal object OpenPolylineRecognizer {

    const val MIN_LEG_PT = 40.0
    const val RIGHT_ANGLE_TOL_DEG = 12.0
    private const val AXIS_SNAP_DEG = 6.0
    private const val ONE_LEG_AXIS_TOL_DEG = 15.0
    private const val LEG_MAX_DET = 0.025
    private const val MAX_LEG_DEVIATION = 0.08
    private const val MIN_BEND_FRACTION = 0.15
    private const val MIN_OPEN_CHORD_FRACTION = 0.55
    private const val MAX_LEG_RATIO = 6.0
    private const val EPS = 1e-6

    fun recognize(
        points: List<StrokePoint>,
        widthPt: Double,
        scale: Double = 1.0,
        minLegPt: Double = MIN_LEG_PT,
    ): RecognisedFigure? {
        if (points.size < 6) return null
        val start = points.first()
        val end = points.last()
        val chord = dist(start, end)
        if (chord < minLegPt) return null

        val cornerIdx = farthestFromChord(points, start, end) ?: return null
        if (cornerIdx < 2 || cornerIdx > points.lastIndex - 2) return null
        val rawCorner = points[cornerIdx]
        val bendDist = pointToSegmentDistance(rawCorner, start, end)
        if (bendDist < MIN_BEND_FRACTION * chord) return null

        val len1 = dist(start, rawCorner)
        val len2 = dist(rawCorner, end)
        if (len1 < minLegPt || len2 < minLegPt) return null
        if (chord < MIN_OPEN_CHORD_FRACTION * (len1 + len2)) return null
        val ratio = max(len1, len2) / min(len1, len2)
        if (ratio > MAX_LEG_RATIO) return null

        val inertia1 = Inertia().also { it.calc(points, 0, cornerIdx) }
        val inertia2 = Inertia().also { it.calc(points, cornerIdx, points.lastIndex) }
        if (inertia1.det >= LEG_MAX_DET * scale || inertia2.det >= LEG_MAX_DET * scale) return null

        if (!legIsStraight(points, 0, cornerIdx, start, rawCorner, len1, scale)) return null
        if (!legIsStraight(points, cornerIdx, points.lastIndex, rawCorner, end, len2, scale)) return null

        val angleDeg = interiorAngleDeg(start, rawCorner, end)
        if (abs(angleDeg - 90.0) > RIGHT_ANGLE_TOL_DEG) return null

        // Require at least one leg near the page axes so diagonal check marks (✓) stay ink.
        val leg1Deg = Math.toDegrees(atan2(rawCorner.y - start.y, rawCorner.x - start.x))
        val leg2Deg = Math.toDegrees(atan2(end.y - rawCorner.y, end.x - rawCorner.x))
        if (nearestCardinalDeg(leg1Deg, ONE_LEG_AXIS_TOL_DEG) == null &&
            nearestCardinalDeg(leg2Deg, ONE_LEG_AXIS_TOL_DEG) == null
        ) {
            return null
        }

        return RecognisedFigure(FigureKind.POLYLINE, rebuildElbow(start, rawCorner, end, widthPt))
    }

    private fun rebuildElbow(
        start: StrokePoint,
        corner: StrokePoint,
        end: StrokePoint,
        widthPt: Double,
    ): List<StrokePoint> {
        val len1 = dist(start, corner)
        val len2 = dist(corner, end)
        val rawAngle1 = Math.toDegrees(atan2(corner.y - start.y, corner.x - start.x))
        val snappedAxis = nearestCardinalDeg(rawAngle1, AXIS_SNAP_DEG)
        val baseAngle = Math.toRadians(snappedAxis ?: rawAngle1)
        val u1x = cos(baseAngle)
        val u1y = sin(baseAngle)

        // Choose the perpendicular turn direction that matches the drawn second leg.
        val d2x = end.x - corner.x
        val d2y = end.y - corner.y
        val cross = u1x * d2y - u1y * d2x
        val turn = if (cross >= 0.0) 1.0 else -1.0
        val u2x = -turn * u1y
        val u2y = turn * u1x

        val sPt = StrokePoint(start.x, start.y, widthPt)
        val cPt = StrokePoint(start.x + u1x * len1, start.y + u1y * len1, widthPt)
        val ePt = StrokePoint(cPt.x + u2x * len2, cPt.y + u2y * len2, widthPt)
        return listOf(sPt, cPt, ePt)
    }

    private fun farthestFromChord(points: List<StrokePoint>, a: StrokePoint, b: StrokePoint): Int? {
        var bestIdx = -1
        var bestDist = -1.0
        for (i in 1 until points.lastIndex) {
            val d = pointToSegmentDistance(points[i], a, b)
            if (d > bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx.takeIf { it > 0 }
    }

    private fun legIsStraight(
        points: List<StrokePoint>,
        from: Int,
        to: Int,
        a: StrokePoint,
        b: StrokePoint,
        len: Double,
        scale: Double,
    ): Boolean {
        val tol = MAX_LEG_DEVIATION * len * scale
        for (i in from + 1 until to) {
            if (pointToSegmentDistance(points[i], a, b) > tol) return false
        }
        return true
    }

    private fun pointToSegmentDistance(p: StrokePoint, a: StrokePoint, b: StrokePoint): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < EPS) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    private fun nearestCardinalDeg(deg: Double, tol: Double): Double? {
        val candidates = doubleArrayOf(0.0, 90.0, -90.0, 180.0, -180.0)
        for (c in candidates) {
            var d = (deg - c) % 360.0
            if (d > 180.0) d -= 360.0
            if (d <= -180.0) d += 360.0
            if (abs(d) <= tol) return c
        }
        return null
    }

    private fun interiorAngleDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double {
        val a = atan2(from.y - vertex.y, from.x - vertex.x)
        val b = atan2(to.y - vertex.y, to.x - vertex.x)
        val deg = Math.toDegrees(abs(a - b))
        return if (deg > 180.0) 360.0 - deg else deg
    }

    private fun dist(a: StrokePoint, b: StrokePoint): Double = hypot(a.x - b.x, a.y - b.y)
}
