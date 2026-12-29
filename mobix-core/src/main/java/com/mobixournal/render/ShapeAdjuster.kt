package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Visual guide emitted when [ShapeAdjuster.adjustWithGuide] snaps a line/arrow endpoint or a
 * closed-shape rotation onto an angular detent (0°, 15°, 30°, 45°, …).
 */
data class ShapeSnapGuide(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val label: String,
    val angleDeg: Int = -1,
    val snapKey: String = label,
    val badgeX: Double = x2,
    val badgeY: Double = y2,
)

/** Result of a live post-snap adjustment: the updated geometry plus any active detent guide. */
data class AdjustResult(
    val figure: RecognisedFigure,
    val guide: ShapeSnapGuide?,
)

/**
 * Interactive post-snap geometry adjustment for **hold-to-snap** previews.
 *
 * Once [ShapeDwell] snaps a resting stroke into a [RecognisedFigure], keeping the pen down
 * and dragging the tip scales and rotates the figure (or moves the endpoint of a line/arrow)
 * in real time before lift-off, with angular detents every 15° (wider pull on cardinal axes).
 */
object ShapeAdjuster {

    private const val MIN_RADIUS = 1e-3
    private const val MIN_SCALE = 0.25
    private const val MAX_SCALE = 4.0
    private const val DETENT_STEP_DEG = 15
    private const val CARDINAL_TOL_DEG = 5.0
    private const val DIAGONAL_TOL_DEG = 3.5
    private const val INTERMEDIATE_TOL_DEG = 2.0
    private val BARB_ANGLE_RAD = 28.0 * PI / 180.0
    private const val BARB_FRACTION = 0.22
    private const val MIN_BARB_PT = 8.0
    private const val MAX_BARB_PT = 28.0

    /**
     * Adjusts [base] when the stylus moves from the dwell anchor ([anchorX], [anchorY])
     * to ([tipX], [tipY]) while still pressed, returning only the updated figure.
     */
    fun adjust(
        base: RecognisedFigure,
        anchorX: Double,
        anchorY: Double,
        tipX: Double,
        tipY: Double,
    ): RecognisedFigure = adjustWithGuide(base, anchorX, anchorY, tipX, tipY).figure

    /**
     * Adjusts [base] and also returns a [ShapeSnapGuide] when the drag locks onto a 15°/45°/90°
     * detent — or a nearby neighbour geometry relation when [context] is supplied — so both
     * shells can render matching live feedback and trigger haptics.
     */
    fun adjustWithGuide(
        base: RecognisedFigure,
        anchorX: Double,
        anchorY: Double,
        tipX: Double,
        tipY: Double,
        context: PageContextSnap? = null,
    ): AdjustResult {
        if (base.points.size < 2) return AdjustResult(base, null)
        val widthPt = base.points.first().width
        val raw = when (base.kind) {
            FigureKind.LINE -> adjustLine(base, tipX, tipY, widthPt)
            FigureKind.ARROW -> adjustArrow(base, tipX, tipY, widthPt)
            FigureKind.DOUBLE_ARROW -> adjustDoubleArrow(base, anchorX, anchorY, tipX, tipY, widthPt)
            FigureKind.CURVED_ARROW -> adjustCurvedArrow(base, tipX, tipY)
            FigureKind.POLYLINE -> adjustPolyline(base, tipX, tipY, widthPt)
            FigureKind.TRIANGLE,
            FigureKind.RECTANGLE,
            FigureKind.POLYGON,
            FigureKind.CIRCLE,
            FigureKind.ELLIPSE,
            FigureKind.ARC -> adjustAboutCentroid(base, anchorX, anchorY, tipX, tipY)
        }
        if (context != null) {
            val contextual = ContextShapeSnap.snap(raw.figure, context)
            if (contextual.guide != null) return contextual
        }
        return raw
    }

    private fun adjustLine(base: RecognisedFigure, tipX: Double, tipY: Double, widthPt: Double): AdjustResult {
        val start = base.points.first()
        val (endX, endY, snappedDeg) = snapEndpointToDetents(start.x, start.y, tipX, tipY)
        val fig = base.copy(points = listOf(start, StrokePoint(endX, endY, widthPt)))
        val guide = snappedDeg?.let {
            ShapeSnapGuide(start.x, start.y, endX, endY, "${it}\u00B0", it)
        }
        return AdjustResult(fig, guide)
    }

    private fun adjustArrow(base: RecognisedFigure, tipX: Double, tipY: Double, widthPt: Double): AdjustResult {
        val tail = base.points.first()
        val (endX, endY, snappedDeg) = snapEndpointToDetents(tail.x, tail.y, tipX, tipY)
        val dx = endX - tail.x
        val dy = endY - tail.y
        val shaft = hypot(dx, dy)
        if (shaft < MIN_RADIUS) return AdjustResult(base, null)
        val angle = atan2(dy, dx)
        val barbLen = (shaft * BARB_FRACTION).coerceIn(MIN_BARB_PT, MAX_BARB_PT)
        val a1 = angle + PI - BARB_ANGLE_RAD
        val a2 = angle + PI + BARB_ANGLE_RAD
        val tip = StrokePoint(endX, endY, widthPt)
        val barbA = StrokePoint(endX + barbLen * cos(a1), endY + barbLen * sin(a1), widthPt)
        val barbB = StrokePoint(endX + barbLen * cos(a2), endY + barbLen * sin(a2), widthPt)
        val fig = base.copy(points = listOf(tail, tip, barbA, tip, barbB))
        val guide = snappedDeg?.let {
            ShapeSnapGuide(tail.x, tail.y, endX, endY, "${it}\u00B0", it)
        }
        return AdjustResult(fig, guide)
    }

    private fun adjustDoubleArrow(
        base: RecognisedFigure,
        anchorX: Double,
        anchorY: Double,
        tipX: Double,
        tipY: Double,
        widthPt: Double,
    ): AdjustResult {
        if (base.points.size != 8) return adjustAboutCentroid(base, anchorX, anchorY, tipX, tipY)
        val tail = base.points[1]
        val (endX, endY, snappedDeg) = snapEndpointToDetents(tail.x, tail.y, tipX, tipY)
        val shaft = hypot(endX - tail.x, endY - tail.y)
        if (shaft < MIN_RADIUS) return AdjustResult(base, null)
        val barbLen = (shaft * BARB_FRACTION).coerceIn(MIN_BARB_PT, MAX_BARB_PT)
        val pts = CurvedArrowRecognizer.buildStraightDoubleArrowPoints(
            tail, StrokePoint(endX, endY, widthPt), barbLen, widthPt,
        )
        val guide = snappedDeg?.let { ShapeSnapGuide(tail.x, tail.y, endX, endY, "${it}\u00B0", it) }
        return AdjustResult(base.copy(points = pts), guide)
    }

    private fun adjustCurvedArrow(base: RecognisedFigure, tipX: Double, tipY: Double): AdjustResult {
        if (base.points.size < 6) return AdjustResult(base, null)
        val start = base.points.first()
        val oldTip = base.points[base.points.size - 2]
        val oldDx = oldTip.x - start.x
        val oldDy = oldTip.y - start.y
        val oldLen = hypot(oldDx, oldDy)
        if (oldLen < MIN_RADIUS) return AdjustResult(base, null)
        val (endX, endY, snappedDeg) = snapEndpointToDetents(start.x, start.y, tipX, tipY)
        val newDx = endX - start.x
        val newDy = endY - start.y
        val newLen = hypot(newDx, newDy)
        if (newLen < MIN_RADIUS) return AdjustResult(base, null)
        val scale = (newLen / oldLen).coerceIn(MIN_SCALE, MAX_SCALE)
        val dTheta = atan2(newDy, newDx) - atan2(oldDy, oldDx)
        val cosA = cos(dTheta)
        val sinA = sin(dTheta)
        val transformed = base.points.map { p ->
            val dx = (p.x - start.x) * scale
            val dy = (p.y - start.y) * scale
            StrokePoint(start.x + dx * cosA - dy * sinA, start.y + dx * sinA + dy * cosA, p.width)
        }
        val guide = snappedDeg?.let { ShapeSnapGuide(start.x, start.y, endX, endY, "${it}\u00B0", it) }
        return AdjustResult(base.copy(points = transformed), guide)
    }

    private fun adjustPolyline(base: RecognisedFigure, tipX: Double, tipY: Double, widthPt: Double): AdjustResult {
        if (base.points.size != 3) return AdjustResult(base, null)
        val p0 = base.points[0]
        val c0 = base.points[1]
        val legDx = c0.x - p0.x
        val legDy = c0.y - p0.y
        val legLen = hypot(legDx, legDy)
        if (legLen < MIN_RADIUS) return AdjustResult(base, null)
        val ux = legDx / legLen
        val uy = legDy / legLen
        val proj = (tipX - p0.x) * ux + (tipY - p0.y) * uy
        val corner = StrokePoint(p0.x + ux * proj, p0.y + uy * proj, widthPt)
        val end = StrokePoint(tipX, tipY, widthPt)
        return AdjustResult(base.copy(points = listOf(p0, corner, end)), null)
    }

    private fun snapEndpointToDetents(sx: Double, sy: Double, ex: Double, ey: Double): Triple<Double, Double, Int?> {
        val dx = ex - sx
        val dy = ey - sy
        val len = hypot(dx, dy)
        if (len < MIN_RADIUS) return Triple(ex, ey, null)
        val rawDeg = Math.toDegrees(atan2(dy, dx))
        val snappedDeg = snapAngleDeg(rawDeg) ?: return Triple(ex, ey, null)
        val rad = Math.toRadians(snappedDeg.toDouble())
        val nx = when (snappedDeg) {
            0, 180 -> ex
            90, 270 -> sx
            else -> sx + len * cos(rad)
        }
        val ny = when (snappedDeg) {
            0, 180 -> sy
            90, 270 -> ey
            else -> sy + len * sin(rad)
        }
        return Triple(nx, ny, snappedDeg)
    }

    private fun adjustAboutCentroid(
        base: RecognisedFigure,
        anchorX: Double,
        anchorY: Double,
        tipX: Double,
        tipY: Double,
    ): AdjustResult {
        val closed = isClosedRing(base.points)
        val unique = if (closed && base.points.size > 3) base.points.dropLast(1) else base.points
        val cx = unique.sumOf { it.x } / unique.size
        val cy = unique.sumOf { it.y } / unique.size
        val r0 = hypot(anchorX - cx, anchorY - cy)
        val r1 = hypot(tipX - cx, tipY - cy)
        if (r0 < MIN_RADIUS || r1 < MIN_RADIUS) return AdjustResult(base, null)

        val scale = (r1 / r0).coerceIn(MIN_SCALE, MAX_SCALE)
        val rawDTheta = atan2(tipY - cy, tipX - cx) - atan2(anchorY - cy, anchorX - cx)
        val rawDeg = Math.toDegrees(rawDTheta)
        val snappedDeg = snapAngleDeg(rawDeg)
        val dTheta = if (snappedDeg != null) Math.toRadians(snappedDeg.toDouble()) else rawDTheta
        val cosA = cos(dTheta)
        val sinA = sin(dTheta)

        val transformed = base.points.map { p ->
            val dx = (p.x - cx) * scale
            val dy = (p.y - cy) * scale
            StrokePoint(cx + dx * cosA - dy * sinA, cy + dx * sinA + dy * cosA, p.width)
        }
        val guide = snappedDeg?.takeIf { hypot(tipX - anchorX, tipY - anchorY) > MIN_RADIUS }?.let {
            ShapeSnapGuide(cx, cy, tipX, tipY, "${it}\u00B0", it)
        }
        return AdjustResult(base.copy(points = transformed), guide)
    }

    private fun snapAngleDeg(rawDeg: Double): Int? {
        val norm = ((rawDeg % 360.0) + 360.0) % 360.0
        val nearestStep = (norm / DETENT_STEP_DEG).roundToInt() * DETENT_STEP_DEG
        val canonical = nearestStep % 360
        val tol = when {
            canonical % 90 == 0 -> CARDINAL_TOL_DEG
            canonical % 45 == 0 -> DIAGONAL_TOL_DEG
            else -> INTERMEDIATE_TOL_DEG
        }
        return if (abs(norm - nearestStep) <= tol) canonical else null
    }

    private fun isClosedRing(points: List<StrokePoint>): Boolean {
        val first = points.first()
        val last = points.last()
        return hypot(last.x - first.x, last.y - first.y) < 1e-3
    }
}
