package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.hypot

/**
 * Over-drawing tail trimmer for closed-shape recognisers.
 *
 * A hand-drawn circle, ellipse or polygon frequently overshoots its start point (e.g. 380°–440°),
 * leaving `dist(first, last)` outside the closure budget even though the body clearly forms a
 * closed loop. [trimOverdraw] looks only in the head and tail margins for a self-intersection (or
 * close pass) whose enclosed sub-loop accounts for at least 60% of total arc length, so figure-8s,
 * letters with small loops (`e`, `d`), and tiny hooks are left untouched.
 */
internal object LoopTrim {

    private const val MIN_POINTS = 10
    private const val MIN_LOOP_POINTS = 8
    private const val MARGIN_FRACTION = 0.35
    private const val MIN_LOOP_ARC_FRACTION = 0.60
    private const val PROXIMITY_CLOSE_FRACTION = 0.14
    private const val MAX_OVERDRAW_EXCURSION = 0.25
    private const val EPS = 1e-9

    /**
     * Returns the trimmed closed sub-loop of [points] when the stroke over-drew past its start,
     * or `null` when it is too short, already closed within [closeFraction] of its diagonal, or
     * shows no qualifying head-to-tail intersection / close pass.
     */
    fun trimOverdraw(points: List<StrokePoint>, closeFraction: Double = 0.25): List<StrokePoint>? {
        if (points.size < MIN_POINTS) return null
        val diag = boundingDiagonal(points)
        if (diag <= 0.0) return null
        if (hypot(points.last().x - points.first().x, points.last().y - points.first().y) <= closeFraction * diag) {
            return null
        }

        val cum = DoubleArray(points.size)
        for (i in 1 until points.size) {
            cum[i] = cum[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        val totalLen = cum.last()
        if (totalLen <= EPS) return null

        val headLimitArc = totalLen * MARGIN_FRACTION
        val tailStartArc = totalLen * (1.0 - MARGIN_FRACTION)
        val minLoopArc = totalLen * MIN_LOOP_ARC_FRACTION

        findBestIntersection(points, cum, headLimitArc, tailStartArc, minLoopArc)?.let { return it }
        return findClosestPair(points, cum, headLimitArc, tailStartArc, minLoopArc, diag * PROXIMITY_CLOSE_FRACTION)
    }

    private fun findBestIntersection(
        points: List<StrokePoint>,
        cum: DoubleArray,
        headLimitArc: Double,
        tailStartArc: Double,
        minLoopArc: Double,
    ): List<StrokePoint>? {
        var bestI = -1
        var bestJ = -1
        var bestPt: StrokePoint? = null
        var bestArc = -1.0

        val nSeg = points.size - 1
        for (i in 0 until nSeg) {
            if (cum[i] > headLimitArc) break
            val a1 = points[i]
            val a2 = points[i + 1]
            for (j in nSeg - 1 downTo i + 2) {
                if (cum[j + 1] < tailStartArc) break
                val loopCount = j - i + 2
                if (loopCount < MIN_LOOP_POINTS) continue
                val loopArc = cum[j] - cum[i + 1]
                if (loopArc < minLoopArc || loopArc <= bestArc) continue
                val hit = segmentIntersection(a1, a2, points[j], points[j + 1]) ?: continue
                if (!withinOverdrawEnvelope(points, i + 1, j)) continue
                bestArc = loopArc
                bestI = i
                bestJ = j
                bestPt = hit
            }
        }

        val intersection = bestPt ?: return null
        val out = ArrayList<StrokePoint>(bestJ - bestI + 2)
        out += intersection
        for (k in (bestI + 1)..bestJ) out += points[k]
        out += intersection
        return out
    }

    private fun findClosestPair(
        points: List<StrokePoint>,
        cum: DoubleArray,
        headLimitArc: Double,
        tailStartArc: Double,
        minLoopArc: Double,
        maxDist: Double,
    ): List<StrokePoint>? {
        var bestI = -1
        var bestJ = -1
        var bestDist = maxDist
        val last = points.lastIndex
        for (i in 0 until last) {
            if (cum[i] > headLimitArc) break
            for (j in last downTo i + MIN_LOOP_POINTS - 1) {
                if (cum[j] < tailStartArc) break
                if (cum[j] - cum[i] < minLoopArc) continue
                val d = hypot(points[j].x - points[i].x, points[j].y - points[i].y)
                if (d <= bestDist && withinOverdrawEnvelope(points, i, j)) {
                    bestDist = d
                    bestI = i
                    bestJ = j
                }
            }
        }
        if (bestI < 0 || bestJ - bestI + 1 < MIN_LOOP_POINTS) return null
        return points.subList(bestI, bestJ + 1).toList()
    }

    private fun segmentIntersection(
        a1: StrokePoint,
        a2: StrokePoint,
        b1: StrokePoint,
        b2: StrokePoint,
    ): StrokePoint? {
        val dax = a2.x - a1.x
        val day = a2.y - a1.y
        val dbx = b2.x - b1.x
        val dby = b2.y - b1.y
        val denom = dax * dby - day * dbx
        if (kotlin.math.abs(denom) <= EPS) return null
        val qpx = b1.x - a1.x
        val qpy = b1.y - a1.y
        val t = (qpx * dby - qpy * dbx) / denom
        val u = (qpx * day - qpy * dax) / denom
        if (t !in 0.0..1.0 || u !in 0.0..1.0) return null
        val width = 0.5 * (a1.width + (a2.width - a1.width) * t + b1.width + (b2.width - b1.width) * u)
        return StrokePoint(a1.x + t * dax, a1.y + t * day, width)
    }

    private fun withinOverdrawEnvelope(points: List<StrokePoint>, loopStart: Int, loopEnd: Int): Boolean {
        if (loopStart > loopEnd) return false
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (k in loopStart..loopEnd) {
            val p = points[k]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val diag = hypot(maxX - minX, maxY - minY)
        if (diag <= EPS) return false
        val pad = MAX_OVERDRAW_EXCURSION * diag
        for (k in 0 until loopStart) {
            val p = points[k]
            if (p.x < minX - pad || p.x > maxX + pad || p.y < minY - pad || p.y > maxY + pad) return false
        }
        for (k in (loopEnd + 1) until points.size) {
            val p = points[k]
            if (p.x < minX - pad || p.x > maxX + pad || p.y < minY - pad || p.y > maxY + pad) return false
        }
        return true
    }

    private fun boundingDiagonal(points: List<StrokePoint>): Double {
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        return hypot(maxX - minX, maxY - minY)
    }
}
