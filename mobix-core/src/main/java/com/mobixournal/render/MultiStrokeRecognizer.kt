package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Multi-stroke primitive composition: turns consecutive strokes into a single clean figure
 * when the latest stroke completes a recognised multi-stroke pattern (two-stroke arrows or
 * multi-stroke closed polygons of 3..8 sides).
 */
object MultiStrokeRecognizer {

    private const val LINE_MAX_DET = 0.015
    private const val MIN_SHAFT_PT = 40.0
    private const val TIP_PROXIMITY_FRACTION = 0.22
    private const val MIN_BARB_FRACTION = 0.10
    private const val MAX_BARB_FRACTION = 0.55
    private const val MAX_BARB_RATIO = 2.5
    private const val BARB_BEYOND_MAX = 0.15
    private val BARB_ANGLE_RAD = 28.0 * PI / 180.0

    /**
     * Checks whether [current] draws an arrowhead on either end of a straight [previous] stroke.
     * Returns the unified [FigureKind.ARROW] figure, or `null` when the pair is not an arrow.
     */
    fun tryArrow(
        previous: Stroke,
        current: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext = RecognitionContext(),
    ): RecognisedFigure? {
        if (previous.points.size < 2 || current.size < 5) return null
        val scale = context.scale
        if (previous.points.size > 2) {
            val inertia = Inertia().also { it.calc(previous.points) }
            if (inertia.det >= LINE_MAX_DET * scale) return null
        }
        val firstEnd = previous.points.first()
        val lastEnd = previous.points.last()
        val shaft = hypot(lastEnd.x - firstEnd.x, lastEnd.y - firstEnd.y)
        if (shaft < context.minSize(MIN_SHAFT_PT)) return null

        val dFirst = current.minOf { hypot(it.x - firstEnd.x, it.y - firstEnd.y) }
        val dLast = current.minOf { hypot(it.x - lastEnd.x, it.y - lastEnd.y) }
        val (tail, tip) = if (dLast <= dFirst) firstEnd to lastEnd else lastEnd to firstEnd
        if (minOf(dFirst, dLast) > TIP_PROXIMITY_FRACTION * shaft * scale) return null

        val ux = (tip.x - tail.x) / shaft
        val uy = (tip.y - tail.y) / shaft
        if (!validChevronHead(current, tip, ux, uy, shaft, scale)) return null

        val barbAvg = 0.5 * (hypot(current.first().x - tip.x, current.first().y - tip.y) +
            hypot(current.last().x - tip.x, current.last().y - tip.y))
        val angle = atan2(tip.y - tail.y, tip.x - tail.x)
        val tailPt = StrokePoint(tail.x, tail.y, widthPt)
        val tipPt = StrokePoint(tip.x, tip.y, widthPt)
        val barbA = StrokePoint(
            tip.x + barbAvg * cos(angle + PI - BARB_ANGLE_RAD),
            tip.y + barbAvg * sin(angle + PI - BARB_ANGLE_RAD),
            widthPt,
        )
        val barbB = StrokePoint(
            tip.x + barbAvg * cos(angle + PI + BARB_ANGLE_RAD),
            tip.y + barbAvg * sin(angle + PI + BARB_ANGLE_RAD),
            widthPt,
        )
        return RecognisedFigure(FigureKind.ARROW, listOf(tailPt, tipPt, barbA, tipPt, barbB))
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

    private fun validChevronHead(
        head: List<StrokePoint>,
        tip: StrokePoint,
        ux: Double,
        uy: Double,
        shaft: Double,
        scale: Double,
    ): Boolean {
        val a = head.first()
        val b = head.last()
        val acrossA = -(a.x - tip.x) * uy + (a.y - tip.y) * ux
        val acrossB = -(b.x - tip.x) * uy + (b.y - tip.y) * ux
        if (acrossA * acrossB >= 0.0) return false

        val alongA = (a.x - tip.x) * ux + (a.y - tip.y) * uy
        val alongB = (b.x - tip.x) * ux + (b.y - tip.y) * uy
        if (alongA > BARB_BEYOND_MAX * shaft || alongB > BARB_BEYOND_MAX * shaft) return false

        val lenA = hypot(a.x - tip.x, a.y - tip.y)
        val lenB = hypot(b.x - tip.x, b.y - tip.y)
        if (lenA < MIN_BARB_FRACTION * shaft || lenA > MAX_BARB_FRACTION * shaft) return false
        if (lenB < MIN_BARB_FRACTION * shaft || lenB > MAX_BARB_FRACTION * shaft) return false
        val ratio = lenA / lenB
        return ratio <= MAX_BARB_RATIO && ratio >= 1.0 / MAX_BARB_RATIO
    }
}
