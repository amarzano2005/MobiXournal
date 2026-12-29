package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Recognises **curved single arrows**, **straight bidirectional arrows**, and **curved
 * bidirectional arrows** from raw stroke samples (before tremor clamping softens barb corners).
 *
 * Also exposes shared Taubin-arc fitting and chevron validation helpers reused by
 * [MultiStrokeRecognizer] for two-stroke curved arrows and two-semicircle circle composition.
 */
internal object CurvedArrowRecognizer {

    const val MIN_SHAFT_PT = 60.0
    const val MIN_CHORD_PT = 60.0
    const val MIN_CURVED_SWEEP_DEG = 45.0
    const val MAX_CURVED_SWEEP_DEG = 300.0
    const val MIN_CURVE_BOW_FRACTION = 0.10
    const val MAX_ARC_RESIDUAL = 0.08
    const val MAX_RADIUS_SPREAD = 0.35
    const val MAX_BACKTRACK_DEG = 18.0
    const val MIN_BARB_FRACTION = 0.10
    const val MAX_BARB_FRACTION = 0.55
    const val MAX_BARB_RATIO = 2.5
    const val BARB_BEYOND_MAX = 0.15
    private const val MIN_BARB_BACK_FRACTION = 0.06
    private const val MAX_CHEVRON_INTERIOR_DEG = 145.0
    const val RETURN_TO_TIP = 0.14
    private const val CURVED_RETURN_TO_TIP = 0.24
    private const val TIP_REVISIT_TOL = 0.06
    val BARB_ANGLE_RAD = 28.0 * PI / 180.0
    private const val MAX_SHAFT_BOW = 0.10
    private const val MIN_HEAD_SAMPLES = 4
    private const val MIN_ARC_SAMPLES = 16
    private const val EPS = 1e-6

    data class FittedArc(
        val cx: Double,
        val cy: Double,
        val radius: Double,
        val startAngle: Double,
        val sweep: Double,
        val chord: Double,
        val arcLength: Double,
        val meanResidual: Double,
    ) {
        val startTip: Pair<Double, Double>
            get() = (cx + radius * cos(startAngle)) to (cy + radius * sin(startAngle))

        val endTip: Pair<Double, Double>
            get() {
                val endA = startAngle + sweep
                return (cx + radius * cos(endA)) to (cy + radius * sin(endA))
            }

        /** Unit tangent pointing forward along the drawn arc at the start point. */
        val startTangent: Pair<Double, Double>
            get() = tangentAt(startAngle, sweep)

        /** Unit tangent pointing forward along the drawn arc at the end point. */
        val endTangent: Pair<Double, Double>
            get() = tangentAt(startAngle + sweep, sweep)
    }

    data class ChevronStats(
        val barbLength: Double,
    )

    /**
     * Recognises a single-stroke straight **bidirectional arrow** with matching barb pairs on both
     * ends. Emits the canonical 8-point layout matching `FigurePins.endIndices(DOUBLE_ARROW, ...)`:
     * `[startBarbA, startTip, startBarbB, startTip, endTip, endBarbA, endTip, endBarbB]`.
     */
    fun recognizeDoubleStraight(
        points: List<StrokePoint>,
        widthPt: Double,
        scale: Double = 1.0,
        minShaftPt: Double = MIN_SHAFT_PT,
    ): RecognisedFigure? {
        if (points.size < 12) return null
        val (rawA, rawB, rawDist) = farthestPair(points)
        if (rawDist < minShaftPt) return null

        val tipARef = points[rawA]
        val tipBRef = points[rawB]
        val revisitTol = TIP_REVISIT_TOL * rawDist * scale
        // Take the last departure from tip A before tip B and the first arrival at tip B after it,
        // so return barbs never leak into the shaft regardless of barb vs shaft sampling density.
        var startIdx = rawA
        for (i in rawA + 1 until rawB) {
            if (dist(points[i], tipARef) <= revisitTol) startIdx = i
        }
        var endIdx = rawB
        for (i in startIdx + 1..rawB) {
            if (dist(points[i], tipBRef) <= revisitTol) {
                endIdx = i
                break
            }
        }
        if (startIdx >= endIdx || startIdx < MIN_HEAD_SAMPLES || points.lastIndex - endIdx < MIN_HEAD_SAMPLES) {
            return null
        }

        val start = points[startIdx]
        val end = points[endIdx]
        val shaft = dist(start, end)
        if (shaft < minShaftPt) return null
        val ux = (end.x - start.x) / shaft
        val uy = (end.y - start.y) / shaft
        if (!straightBetween(points, startIdx, endIdx, start, ux, uy, shaft, scale)) return null

        val headStart = points.subList(0, startIdx + 1)
        val headEnd = points.subList(endIdx, points.size)
        val chevStart = validChevronAroundTip(headStart, start, -ux, -uy, shaft, scale, requireReturn = true)
            ?: return null
        val chevEnd = validChevronAroundTip(headEnd, end, ux, uy, shaft, scale, requireReturn = true)
            ?: return null

        val avgBarb = 0.5 * (chevStart.barbLength + chevEnd.barbLength)
        val angle = atan2(uy, ux)
        // Preserve the user's outermost tip vertices so revisit tolerance never shortens the shaft.
        val sPt = StrokePoint(tipARef.x, tipARef.y, widthPt)
        val ePt = StrokePoint(tipBRef.x, tipBRef.y, widthPt)
        val (sA, sB) = barbPair(sPt, angle + PI, avgBarb, widthPt)
        val (eA, eB) = barbPair(ePt, angle, avgBarb, widthPt)
        return RecognisedFigure(
            FigureKind.DOUBLE_ARROW,
            listOf(sA, sPt, sB, sPt, ePt, eA, ePt, eB),
        )
    }

    /** Recognises a single-stroke **curved arrow** (Taubin arc body + tangent-aligned end chevron). */
    fun recognizeCurved(
        points: List<StrokePoint>,
        widthPt: Double,
        scale: Double = 1.0,
        minChordPt: Double = MIN_CHORD_PT,
    ): RecognisedFigure? {
        if (points.size < 12) return null
        val candidates = reversalIndices(points, from = max(5, points.size / 2), to = points.lastIndex - MIN_HEAD_SAMPLES)
        for (tipIdx in candidates) {
            val body = points.subList(0, tipIdx + 1)
            val fit = fitArcForArrow(body, scale, minChordPt) ?: continue
            val tip = points[tipIdx]
            val (tx, ty) = fit.endTangent
            val refLen = fit.chord
            val head = points.subList(tipIdx, points.size)
            val chev = validChevronAroundTip(
                head, tip, tx, ty, refLen, scale, requireReturn = true, returnTolFraction = CURVED_RETURN_TO_TIP,
            ) ?: continue
            val pts = buildCurvedArrowPoints(fit, widthPt, startBarbLen = null, endBarbLen = chev.barbLength)
            return RecognisedFigure(FigureKind.CURVED_ARROW, pts)
        }
        return null
    }

    /** Recognises a single-stroke **curved bidirectional arrow** (chevron at both arc ends). */
    fun recognizeCurvedDouble(
        points: List<StrokePoint>,
        widthPt: Double,
        scale: Double = 1.0,
        minChordPt: Double = MIN_CHORD_PT,
    ): RecognisedFigure? {
        if (points.size < 16) return null
        val startCandidates = reversalIndices(points, from = MIN_HEAD_SAMPLES, to = min(points.lastIndex - 10, (points.size * 45) / 100))
        val endCandidates = reversalIndices(points, from = max(10, (points.size * 55) / 100), to = points.lastIndex - MIN_HEAD_SAMPLES)
        for (startIdx in startCandidates) {
            val headStart = points.subList(0, startIdx + 1)
            for (endIdx in endCandidates) {
                if (endIdx - startIdx < 6) continue
                val body = points.subList(startIdx, endIdx + 1)
                val fit = fitArcForArrow(body, scale, minChordPt) ?: continue
                val refLen = fit.chord
                val (stx, sty) = fit.startTangent
                val (etx, ety) = fit.endTangent
                val chevStart = validChevronAroundTip(
                    headStart, points[startIdx], -stx, -sty, refLen, scale,
                    requireReturn = true, returnTolFraction = CURVED_RETURN_TO_TIP,
                ) ?: continue
                val chevEnd = validChevronAroundTip(
                    points.subList(endIdx, points.size), points[endIdx], etx, ety, refLen, scale,
                    requireReturn = true, returnTolFraction = CURVED_RETURN_TO_TIP,
                ) ?: continue
                val avgBarb = 0.5 * (chevStart.barbLength + chevEnd.barbLength)
                val pts = buildCurvedArrowPoints(fit, widthPt, startBarbLen = avgBarb, endBarbLen = avgBarb)
                return RecognisedFigure(FigureKind.DOUBLE_ARROW, pts)
            }
        }
        return null
    }

    /**
     * Fits a circular arc with Taubin's unbiased solver for curved-arrow / semicircle checks.
     */
    fun fitArcForArrow(
        points: List<StrokePoint>,
        scale: Double = 1.0,
        minChordPt: Double = MIN_CHORD_PT,
        minSweepDeg: Double = MIN_CURVED_SWEEP_DEG,
        maxSweepDeg: Double = MAX_CURVED_SWEEP_DEG,
        minBowFraction: Double = MIN_CURVE_BOW_FRACTION,
    ): FittedArc? {
        if (points.size < 6) return null
        val chord = dist(points.first(), points.last())
        if (chord < minChordPt) return null
        val uniform = StrokeResampler.resample(points)
        val fit = ConicFit.fitCircleTaubin(uniform) ?: return null
        val r = fit.radius
        if (r <= EPS || !r.isFinite()) return null

        var sum = 0.0
        var minD = Double.MAX_VALUE
        var maxD = 0.0
        for (p in uniform) {
            val d = hypot(p.x - fit.cx, p.y - fit.cy)
            sum += abs(d - r)
            if (d < minD) minD = d
            if (d > maxD) maxD = d
        }
        val meanResidual = (sum / uniform.size) / r
        if (meanResidual > MAX_ARC_RESIDUAL * scale) return null
        if ((maxD - minD) / r > MAX_RADIUS_SPREAD * scale) return null

        val sweep = monotonicSweep(uniform, fit.cx, fit.cy) ?: return null
        val sweepDeg = abs(sweep) * 180.0 / PI
        if (sweepDeg < minSweepDeg || sweepDeg > maxSweepDeg) return null

        val bow = maxBowFromChord(uniform)
        if (bow < minBowFraction * chord) return null

        val startAngle = atan2(uniform.first().y - fit.cy, uniform.first().x - fit.cx)
        return FittedArc(fit.cx, fit.cy, r, startAngle, sweep, chord, abs(sweep) * r, meanResidual)
    }

    /**
     * Validates a chevron arrowhead around [tip] given the unit direction ([ux], [uy]) pointing
     * into the tip (opposite the direction barbs sweep back).
     */
    fun validChevronAroundTip(
        head: List<StrokePoint>,
        tip: StrokePoint,
        ux: Double,
        uy: Double,
        refLen: Double,
        scale: Double,
        requireReturn: Boolean,
        returnTolFraction: Double = RETURN_TO_TIP,
    ): ChevronStats? {
        if (head.size < 3 || refLen < EPS) return null
        var plus: StrokePoint? = null
        var minus: StrokePoint? = null
        var plusDist = 0.0
        var minusDist = 0.0
        var plusIdx = -1
        var minusIdx = -1

        for (i in head.indices) {
            val p = head[i]
            val dx = p.x - tip.x
            val dy = p.y - tip.y
            val along = dx * ux + dy * uy
            if (along > BARB_BEYOND_MAX * refLen) continue
            val across = -dx * uy + dy * ux
            if (across > plusDist) {
                plusDist = across
                plus = p
                plusIdx = i
            }
            if (-across > minusDist) {
                minusDist = -across
                minus = p
                minusIdx = i
            }
        }
        val barbA = plus ?: return null
        val barbB = minus ?: return null
        if (plusDist <= EPS || minusDist <= EPS) return null

        if (requireReturn) {
            val lo = min(plusIdx, minusIdx)
            val hi = max(plusIdx, minusIdx)
            val tol = returnTolFraction * refLen * scale
            val returned = (lo..hi).any { dist(head[it], tip) <= tol }
            if (!returned) return null
        }

        val lenA = dist(barbA, tip)
        val lenB = dist(barbB, tip)
        if (lenA < MIN_BARB_FRACTION * refLen || lenA > MAX_BARB_FRACTION * refLen) return null
        if (lenB < MIN_BARB_FRACTION * refLen || lenB > MAX_BARB_FRACTION * refLen) return null
        // Require both barbs to sweep genuinely backward in a V so flat crossbars (T / I) stay ink.
        val alongA = (barbA.x - tip.x) * ux + (barbA.y - tip.y) * uy
        val alongB = (barbB.x - tip.x) * ux + (barbB.y - tip.y) * uy
        if (alongA > -MIN_BARB_BACK_FRACTION * refLen || alongB > -MIN_BARB_BACK_FRACTION * refLen) return null
        val dot = ((barbA.x - tip.x) * (barbB.x - tip.x) + (barbA.y - tip.y) * (barbB.y - tip.y)) / (lenA * lenB)
        if (Math.toDegrees(acos(dot.coerceIn(-1.0, 1.0))) > MAX_CHEVRON_INTERIOR_DEG) return null
        val ratio = lenA / lenB
        if (ratio > MAX_BARB_RATIO || ratio < 1.0 / MAX_BARB_RATIO) return null
        return ChevronStats(0.5 * (lenA + lenB))
    }

    /** Builds sampled arc points with optional tangent-aligned start and/or end barb pairs. */
    fun buildCurvedArrowPoints(
        fit: FittedArc,
        widthPt: Double,
        startBarbLen: Double?,
        endBarbLen: Double?,
    ): List<StrokePoint> {
        val samples = max(MIN_ARC_SAMPLES, (fit.arcLength / 3.0).toInt())
        val arcPts = (0..samples).map { i ->
            val a = fit.startAngle + fit.sweep * i / samples
            StrokePoint(fit.cx + fit.radius * cos(a), fit.cy + fit.radius * sin(a), widthPt)
        }
        val out = ArrayList<StrokePoint>(arcPts.size + 6)
        if (startBarbLen != null) {
            val sTip = arcPts.first()
            val (stx, sty) = fit.startTangent
            val (a, b) = barbPair(sTip, atan2(-sty, -stx), startBarbLen, widthPt)
            out += a; out += sTip; out += b
        }
        out.addAll(arcPts)
        if (endBarbLen != null) {
            val eTip = arcPts.last()
            val (etx, ety) = fit.endTangent
            val (a, b) = barbPair(eTip, atan2(ety, etx), endBarbLen, widthPt)
            out += a; out += eTip; out += b
        }
        return out
    }

    /** Builds canonical 8-point straight double arrow between [start] and [end]. */
    fun buildStraightDoubleArrowPoints(
        start: StrokePoint,
        end: StrokePoint,
        barbLen: Double,
        widthPt: Double,
    ): List<StrokePoint> {
        val angle = atan2(end.y - start.y, end.x - start.x)
        val sPt = StrokePoint(start.x, start.y, widthPt)
        val ePt = StrokePoint(end.x, end.y, widthPt)
        val (sA, sB) = barbPair(sPt, angle + PI, barbLen, widthPt)
        val (eA, eB) = barbPair(ePt, angle, barbLen, widthPt)
        return listOf(sA, sPt, sB, sPt, ePt, eA, ePt, eB)
    }

    /** Computes the two chevron barb endpoints sweeping back from [tip] along [forwardAngle]. */
    fun barbPair(tip: StrokePoint, forwardAngle: Double, barbLen: Double, widthPt: Double): Pair<StrokePoint, StrokePoint> {
        val a = StrokePoint(
            tip.x + barbLen * cos(forwardAngle + PI - BARB_ANGLE_RAD),
            tip.y + barbLen * sin(forwardAngle + PI - BARB_ANGLE_RAD),
            widthPt,
        )
        val b = StrokePoint(
            tip.x + barbLen * cos(forwardAngle + PI + BARB_ANGLE_RAD),
            tip.y + barbLen * sin(forwardAngle + PI + BARB_ANGLE_RAD),
            widthPt,
        )
        return a to b
    }

    private fun tangentAt(angle: Double, sweep: Double): Pair<Double, Double> {
        val rx = cos(angle)
        val ry = sin(angle)
        return if (sweep >= 0.0) (-ry to rx) else (ry to -rx)
    }

    private fun monotonicSweep(points: List<StrokePoint>, cx: Double, cy: Double): Double? {
        var total = 0.0
        var pos = 0.0
        var neg = 0.0
        var prev = atan2(points[0].y - cy, points[0].x - cx)
        for (i in 1 until points.size) {
            val a = atan2(points[i].y - cy, points[i].x - cx)
            var d = a - prev
            while (d > PI) d -= 2.0 * PI
            while (d < -PI) d += 2.0 * PI
            total += d
            if (d > 0.0) pos += d else neg -= d
            prev = a
        }
        if (min(pos, neg) * 180.0 / PI > MAX_BACKTRACK_DEG) return null
        return total
    }

    private fun reversalIndices(points: List<StrokePoint>, from: Int, to: Int): List<Int> {
        if (to < from) return emptyList()
        val window = max(2, min(4, points.size / 12))
        val scored = ArrayList<Pair<Int, Double>>()
        for (i in from..to) {
            val prev = points[max(0, i - window)]
            val cur = points[i]
            val next = points[min(points.lastIndex, i + window)]
            val d1x = cur.x - prev.x
            val d1y = cur.y - prev.y
            val d2x = next.x - cur.x
            val d2y = next.y - cur.y
            val l1 = hypot(d1x, d1y)
            val l2 = hypot(d2x, d2y)
            if (l1 < EPS || l2 < EPS) continue
            val dot = (d1x * d2x + d1y * d2y) / (l1 * l2)
            if (dot < 0.15) scored += i to dot
        }
        return scored.sortedBy { it.second }.map { it.first }
    }

    private fun farthestPair(points: List<StrokePoint>): Triple<Int, Int, Double> {
        var bestA = 0
        var bestB = points.lastIndex
        var bestSq = -1.0
        for (i in points.indices) {
            val pi = points[i]
            for (j in i + 1 until points.size) {
                val dx = points[j].x - pi.x
                val dy = points[j].y - pi.y
                val dSq = dx * dx + dy * dy
                if (dSq > bestSq) {
                    bestSq = dSq
                    bestA = i
                    bestB = j
                }
            }
        }
        return Triple(bestA, bestB, kotlin.math.sqrt(bestSq.coerceAtLeast(0.0)))
    }

    private fun straightBetween(
        points: List<StrokePoint>,
        startIdx: Int,
        endIdx: Int,
        start: StrokePoint,
        ux: Double,
        uy: Double,
        shaft: Double,
        scale: Double,
    ): Boolean {
        val tol = MAX_SHAFT_BOW * shaft * scale
        for (i in startIdx + 1 until endIdx) {
            val dx = points[i].x - start.x
            val dy = points[i].y - start.y
            if (abs(-dx * uy + dy * ux) > tol) return false
        }
        return true
    }

    private fun maxBowFromChord(points: List<StrokePoint>): Double {
        val a = points.first()
        val b = points.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < EPS) return 0.0
        var best = 0.0
        for (p in points) {
            val d = abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len
            if (d > best) best = d
        }
        return best
    }

    private fun dist(a: StrokePoint, b: StrokePoint): Double = hypot(a.x - b.x, a.y - b.y)
}
