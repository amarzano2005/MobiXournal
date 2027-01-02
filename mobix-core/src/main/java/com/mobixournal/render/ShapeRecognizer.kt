package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.hypot

/**
 * Turns a just-finished freehand stroke into a clean primitive when it clearly *is* one.
 *
 * This is a direct port of **desktop Xournal++'s shape recognizer**
 * (`src/core/control/shaperecognizer/`, GPL-2.0-or-later, © the Xournal++ authors), extended with
 * agreement-gated polygon fallbacks, conic/arc/arrow/elbow recognisers, and a unified error-scored
 * multi-hypothesis ranker in [ShapeCandidates].
 *
 * [classify] delegates directly to the top candidate of [classifyAll] so the chosen figure and the
 * live candidate pill can never disagree.
 *
 * Output is an ordinary constant-width point list, so nothing new touches the `.xopp` format.
 * Android-free and pure ([ShapeRecognizerTest]).
 */
object ShapeRecognizer {

    internal const val MAX_POLYGON_SIDES = 4
    internal const val SEGMENT_MAX_DET = 0.045
    internal const val LINE_MAX_DET = 0.015
    internal const val LINE_POINT_DIST2_THRESHOLD = 15.0
    internal val RECTANGLE_ANGLE_TOLERANCE = 15.0 * PI / 180.0
    internal val SLANT_TOLERANCE = 5.0 * PI / 180.0
    internal const val RECTANGLE_LINEAR_TOLERANCE = 0.20
    internal const val TRIANGLE_LINEAR_TOLERANCE = 0.3

    internal const val MIN_OTHER_FIGURE_SIZE_PT = 40.0
    const val MIN_LINE_SIZE_PT = 12.0
    const val AUTO_MIN_LINE_SIZE_PT = 24.0

    private const val POLYGON_MEAN_STRAY = 0.03
    private const val POLYGON_STRAY_P90 = 0.06
    private const val MIN_CORNER_DEG = 12.0
    private const val MIN_SIDE_FRACTION = 0.05

    const val DEFAULT_SENSITIVITY = 1.0f
    const val MIN_SENSITIVITY = 0.6f
    const val MAX_SENSITIVITY = 1.4f

    fun clampSensitivity(value: Float): Float =
        if (value.isFinite()) value.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY) else DEFAULT_SENSITIVITY

    fun recognize(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
        minLinePt: Double = MIN_LINE_SIZE_PT,
        calibration: ShapeCalibration = ShapeCalibration.EMPTY,
    ): List<StrokePoint>? = classify(points, widthPt, sensitivity, zoom, minLinePt, calibration)?.points

    fun classify(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
        minLinePt: Double = MIN_LINE_SIZE_PT,
        calibration: ShapeCalibration = ShapeCalibration.EMPTY,
    ): RecognisedFigure? =
        ShapeCandidates.classifyAll(points, widthPt, sensitivity, zoom, minLinePt, calibration)
            .firstOrNull()?.figure

    /**
     * Ranked multi-hypothesis classification backing the candidate pill and Surface Dial cycling.
     * Guarantees `classifyAll(...).firstOrNull()?.figure == classify(...)` by construction.
     */
    fun classifyAll(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
        minLinePt: Double = MIN_LINE_SIZE_PT,
        calibration: ShapeCalibration = ShapeCalibration.EMPTY,
    ): List<ShapeCandidate> =
        ShapeCandidates.classifyAll(points, widthPt, sensitivity, zoom, minLinePt, calibration)

    internal fun segmentsOfInternal(points: List<StrokePoint>, breaks: IntArray, count: Int): List<RecoSegment> =
        List(count) { i ->
            RecoSegment().also {
                it.startpt = breaks[i]
                it.endpt = breaks[i + 1]
                val inertia = Inertia().also { s -> s.calc(points, breaks[i], breaks[i + 1]) }
                it.calcSegmentGeometry(points, breaks[i], breaks[i + 1], inertia)
            }
        }

    internal fun strictPolygonCandidates(
        points: List<StrokePoint>,
        widthPt: Double,
        segments: List<RecoSegment>,
        triScale: Double,
        rectScale: Double,
    ): List<RecognisedFigure> {
        val out = ArrayList<RecognisedFigure>(2)
        ShapePolygonFit.triangle(segments, widthPt, triScale)?.let { ring ->
            if (agreement(points, ring, triScale) != null) out += RecognisedFigure(FigureKind.TRIANGLE, ring)
        }
        ShapePolygonFit.rectangle(segments, widthPt, rectScale)?.let { ring ->
            if (agreement(points, ring, rectScale) != null) out += RecognisedFigure(FigureKind.RECTANGLE, ring)
        }
        return out
    }

    internal fun agreement(points: List<StrokePoint>, ring: List<StrokePoint>, scale: Double): Double? {
        if (ring.size < 4) return null
        if (!plausibleCorners(ring)) return null
        val diag = diagonal(ring)
        if (diag <= 0.0) return null
        val distances = DoubleArray(points.size) { i -> distanceToOutline(points[i], ring) }
        distances.sort()
        val mean = distances.average() / diag
        val p90 = distances[(distances.size * 9) / 10] / diag
        if (mean > POLYGON_MEAN_STRAY * scale || p90 > POLYGON_STRAY_P90 * scale) return null
        return mean
    }

    private fun plausibleCorners(closed: List<StrokePoint>): Boolean {
        val diag = diagonal(closed)
        if (diag <= 0.0) return false
        val sides = closed.size - 1
        for (i in 0 until sides) {
            val from = closed[i]
            val vertex = closed[i + 1]
            val to = closed[(i + 2) % sides]
            if (hypot(to.x - vertex.x, to.y - vertex.y) < MIN_SIDE_FRACTION * diag) return false
            if (ShapePolygonFit.interiorAngleDeg(from, vertex, to) < MIN_CORNER_DEG) return false
        }
        return true
    }

    internal fun distanceToOutline(p: StrokePoint, closed: List<StrokePoint>): Double {
        var best = Double.MAX_VALUE
        for (i in 0 until closed.size - 1) {
            val a = closed[i]
            val b = closed[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lengthSq = dx * dx + dy * dy
            val t = if (lengthSq == 0.0) 0.0 else
                (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSq).coerceIn(0.0, 1.0)
            val d = hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
            if (d < best) best = d
        }
        return best
    }

    internal fun diagonal(points: List<StrokePoint>): Double {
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
