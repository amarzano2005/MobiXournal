package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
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
 * Multi-stroke primitive composition: turns consecutive strokes into a single clean figure
 * when the latest stroke completes a recognised multi-stroke pattern (two-stroke straight or
 * curved arrows, straight arrow → bidirectional arrow, two-semicircle circles, or multi-stroke
 * closed polygons of 3..8 sides).
 */
object MultiStrokeRecognizer {

    private const val LINE_MAX_DET = 0.015
    private const val MIN_SHAFT_PT = 40.0
    private const val TIP_PROXIMITY_FRACTION = 0.22
    private const val MIN_BARB_FRACTION = 0.10
    private const val MAX_BARB_FRACTION = 0.55
    private const val MAX_BARB_RATIO = 2.5
    private const val BARB_BEYOND_MAX = 0.15
    private const val MIN_BARB_BACK_FRACTION = 0.06
    private const val MAX_CHEVRON_INTERIOR_DEG = 145.0
    private val BARB_ANGLE_RAD = 28.0 * PI / 180.0
    private const val SEMICIRCLE_MIN_SWEEP_DEG = 120.0
    private const val SEMICIRCLE_MAX_SWEEP_DEG = 230.0
    private const val CIRCLE_STEPS = 64

    /**
     * Checks whether [current] draws an arrowhead on either end of a straight [previous] stroke,
     * turns an existing single-headed straight arrow into a bidirectional arrow, or adds an
     * arrowhead to a circular arc to form a [FigureKind.CURVED_ARROW].
     */
    fun tryArrow(
        previous: Stroke,
        current: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext = RecognitionContext(),
    ): RecognisedFigure? {
        if (previous.points.size < 2 || current.size < 5) return null
        tryUpgradeToDoubleArrow(previous, current, widthPt, context)?.let { return it }
        tryStraightArrow(previous, current, widthPt, context)?.let { return it }
        return tryCurvedArrow(previous, current, widthPt, context)
    }

    /**
     * Composes two open semicircular arcs ([previous] + [current]) whose endpoints meet and whose
     * midpoints lie on opposite sides of the fitted centre into a closed [FigureKind.CIRCLE].
     */
    fun tryTwoSemicircleCircle(
        previous: Stroke,
        current: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext = RecognitionContext(),
    ): RecognisedFigure? {
        if (previous.points.size < 6 || current.size < 6) return null
        val scale = context.scale
        val minChord = context.minSize(35.0)
        val arc1 = CurvedArrowRecognizer.fitArcForArrow(
            previous.points, scale, minChordPt = minChord,
            minSweepDeg = SEMICIRCLE_MIN_SWEEP_DEG, maxSweepDeg = SEMICIRCLE_MAX_SWEEP_DEG,
        ) ?: return null
        val arc2 = CurvedArrowRecognizer.fitArcForArrow(
            current, scale, minChordPt = minChord,
            minSweepDeg = SEMICIRCLE_MIN_SWEEP_DEG, maxSweepDeg = SEMICIRCLE_MAX_SWEEP_DEG,
        ) ?: return null

        val avgR = 0.5 * (arc1.radius + arc2.radius)
        val joinTol = max(context.minSize(14.0), 0.25 * avgR * scale)
        val pStart = previous.points.first()
        val pEnd = previous.points.last()
        val cStart = current.first()
        val cEnd = current.last()
        val sameOrderGap = max(dist(pEnd, cStart), dist(cEnd, pStart))
        val revOrderGap = max(dist(pEnd, cEnd), dist(cStart, pStart))
        if (min(sameOrderGap, revOrderGap) > joinTol) return null

        val combined = ArrayList<StrokePoint>(previous.points.size + current.size).apply {
            addAll(previous.points)
            addAll(if (sameOrderGap <= revOrderGap) current else current.asReversed())
        }
        val uniform = StrokeResampler.resample(combined)
        val fit = ConicFit.fitCircleTaubin(uniform) ?: return null
        val r = fit.radius
        if (r < context.minSize(20.0) || !r.isFinite()) return null
        if (hypot(arc1.cx - fit.cx, arc1.cy - fit.cy) > 0.35 * r * scale) return null
        if (hypot(arc2.cx - fit.cx, arc2.cy - fit.cy) > 0.35 * r * scale) return null
        if (abs(arc1.radius - r) / r > 0.30 || abs(arc2.radius - r) / r > 0.30) return null

        val meanErr = uniform.sumOf { abs(hypot(it.x - fit.cx, it.y - fit.cy) - r) } / uniform.size / r
        if (meanErr > 0.10 * scale) return null

        val mid1 = previous.points[previous.points.size / 2]
        val mid2 = current[current.size / 2]
        val a1 = atan2(mid1.y - fit.cy, mid1.x - fit.cx)
        val a2 = atan2(mid2.y - fit.cy, mid2.x - fit.cx)
        var sep = abs(a1 - a2)
        if (sep > PI) sep = 2.0 * PI - sep
        if (sep * 180.0 / PI < 110.0) return null

        val circlePts = (0..CIRCLE_STEPS).map { i ->
            val a = 2.0 * PI * i / CIRCLE_STEPS
            StrokePoint(fit.cx + r * cos(a), fit.cy + r * sin(a), widthPt)
        }
        return RecognisedFigure(FigureKind.CIRCLE, circlePts)
    }

    /**
     * Checks whether [current] closes a polygon with 1..7 immediately preceding matching strokes
     * in [previousElements]. Returns the consumed stroke count and unified closed polygon figure.
     */
    fun tryPolygon(
        previousElements: List<Element>,
        current: List<StrokePoint>,
        widthPt: Double,
        color: Int,
        lineStyle: LineStyle,
        context: RecognitionContext = RecognitionContext(),
    ): MultiStrokePolygonMatch? = MultiStrokePolygon.tryPolygon(
        previousElements = previousElements,
        current = current,
        widthPt = widthPt,
        color = color,
        lineStyle = lineStyle,
        context = context,
    )

    private fun tryUpgradeToDoubleArrow(
        previous: Stroke,
        current: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext,
    ): RecognisedFigure? {
        val pts = previous.points
        if (pts.size != 5 || dist(pts[1], pts[3]) > 1e-2) return null
        val tail = pts[0]
        val tip = pts[1]
        val shaft = dist(tail, tip)
        if (shaft < context.minSize(MIN_SHAFT_PT)) return null
        val scale = context.scale
        val dTail = current.minOf { dist(it, tail) }
        if (dTail > TIP_PROXIMITY_FRACTION * shaft * scale) return null
        val ux = (tail.x - tip.x) / shaft
        val uy = (tail.y - tip.y) / shaft
        val chev = CurvedArrowRecognizer.validChevronAroundTip(
            current, tail, ux, uy, shaft, scale, requireReturn = false,
        ) ?: return null
        val existingBarb = 0.5 * (dist(pts[2], tip) + dist(pts[4], tip))
        val avgBarb = 0.5 * (existingBarb + chev.barbLength)
        return RecognisedFigure(
            FigureKind.DOUBLE_ARROW,
            CurvedArrowRecognizer.buildStraightDoubleArrowPoints(tail, tip, avgBarb, widthPt),
        )
    }

    private fun tryStraightArrow(
        previous: Stroke,
        current: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext,
    ): RecognisedFigure? {
        val scale = context.scale
        if (previous.points.size > 2) {
            val inertia = Inertia().also { it.calc(previous.points) }
            if (inertia.det >= LINE_MAX_DET * scale) return null
        }
        val firstEnd = previous.points.first()
        val lastEnd = previous.points.last()
        val shaft = dist(firstEnd, lastEnd)
        if (shaft < context.minSize(MIN_SHAFT_PT)) return null

        val dFirst = current.minOf { dist(it, firstEnd) }
        val dLast = current.minOf { dist(it, lastEnd) }
        val (tail, tip) = if (dLast <= dFirst) firstEnd to lastEnd else lastEnd to firstEnd
        if (minOf(dFirst, dLast) > TIP_PROXIMITY_FRACTION * shaft * scale) return null

        val ux = (tip.x - tail.x) / shaft
        val uy = (tip.y - tail.y) / shaft
        if (!validChevronHead(current, tip, ux, uy, shaft)) return null

        val barbAvg = 0.5 * (dist(current.first(), tip) + dist(current.last(), tip))
        val angle = atan2(tip.y - tail.y, tip.x - tail.x)
        val tailPt = StrokePoint(tail.x, tail.y, widthPt)
        val tipPt = StrokePoint(tip.x, tip.y, widthPt)
        val (barbA, barbB) = CurvedArrowRecognizer.barbPair(tipPt, angle, barbAvg, widthPt)
        return RecognisedFigure(FigureKind.ARROW, listOf(tailPt, tipPt, barbA, tipPt, barbB))
    }

    private fun tryCurvedArrow(
        previous: Stroke,
        current: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext,
    ): RecognisedFigure? {
        val scale = context.scale
        val fit = CurvedArrowRecognizer.fitArcForArrow(
            previous.points, scale, minChordPt = context.minSize(MIN_SHAFT_PT),
        ) ?: return null
        val refLen = fit.chord
        val startEnd = previous.points.first()
        val lastEnd = previous.points.last()
        val dStart = current.minOf { dist(it, startEnd) }
        val dEnd = current.minOf { dist(it, lastEnd) }
        val atEnd = dEnd <= dStart
        if (min(dStart, dEnd) > TIP_PROXIMITY_FRACTION * refLen * scale) return null

        val (dirX, dirY) = if (atEnd) {
            fit.endTangent
        } else {
            val (stx, sty) = fit.startTangent
            (-stx) to (-sty)
        }
        val tip = if (atEnd) lastEnd else startEnd
        val chev = CurvedArrowRecognizer.validChevronAroundTip(
            current, tip, dirX, dirY, refLen, scale, requireReturn = false,
        ) ?: return null
        val pts = if (atEnd) {
            CurvedArrowRecognizer.buildCurvedArrowPoints(fit, widthPt, startBarbLen = null, endBarbLen = chev.barbLength)
        } else {
            val reversedFit = fit.copy(startAngle = fit.startAngle + fit.sweep, sweep = -fit.sweep)
            CurvedArrowRecognizer.buildCurvedArrowPoints(reversedFit, widthPt, startBarbLen = null, endBarbLen = chev.barbLength)
        }
        return RecognisedFigure(FigureKind.CURVED_ARROW, pts)
    }

    private fun validChevronHead(
        head: List<StrokePoint>,
        tip: StrokePoint,
        ux: Double,
        uy: Double,
        shaft: Double,
    ): Boolean {
        val a = head.first()
        val b = head.last()
        val acrossA = -(a.x - tip.x) * uy + (a.y - tip.y) * ux
        val acrossB = -(b.x - tip.x) * uy + (b.y - tip.y) * ux
        if (acrossA * acrossB >= 0.0) return false

        val alongA = (a.x - tip.x) * ux + (a.y - tip.y) * uy
        val alongB = (b.x - tip.x) * ux + (b.y - tip.y) * uy
        if (alongA > BARB_BEYOND_MAX * shaft || alongB > BARB_BEYOND_MAX * shaft) return false
        // Require both barbs to genuinely sweep backward into a V so flat bars (T / I) stay ink.
        if (alongA > -MIN_BARB_BACK_FRACTION * shaft || alongB > -MIN_BARB_BACK_FRACTION * shaft) return false

        val lenA = dist(a, tip)
        val lenB = dist(b, tip)
        if (lenA < MIN_BARB_FRACTION * shaft || lenA > MAX_BARB_FRACTION * shaft) return false
        if (lenB < MIN_BARB_FRACTION * shaft || lenB > MAX_BARB_FRACTION * shaft) return false
        val dot = ((a.x - tip.x) * (b.x - tip.x) + (a.y - tip.y) * (b.y - tip.y)) / (lenA * lenB)
        if (Math.toDegrees(acos(dot.coerceIn(-1.0, 1.0))) > MAX_CHEVRON_INTERIOR_DEG) return false
        val ratio = lenA / lenB
        return ratio <= MAX_BARB_RATIO && ratio >= 1.0 / MAX_BARB_RATIO
    }

    private fun dist(a: StrokePoint, b: StrokePoint): Double = hypot(a.x - b.x, a.y - b.y)
}
