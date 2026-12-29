package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Turns a just-finished freehand stroke into a clean primitive when it clearly *is* one.
 *
 * This is a direct port of **desktop Xournal++'s shape recognizer**
 * (`src/core/control/shaperecognizer/`, GPL-2.0-or-later, © the Xournal++ authors), which is the
 * whole point: a stroke drawn here is classified by the same algorithm, with the same thresholds,
 * that classifies it on the desktop. The previous hand-rolled recognizer produced visibly different
 * results (it fitted ellipses to a bounding box, guessed arrows, and read rounded corners as extra
 * vertices); this one replaces it rather than being tuned to agree with it.
 *
 * The method, as upstream: the stroke is not simplified and its points are not inspected for
 * corners. Instead the whole point list is fitted by **piecewise straight segments** with the
 * least-squares-to-a-line test of [Inertia] (recursive splitting in [findPolygonal], then each break
 * nudged to its local optimum in [optimizePolygonal]). The resulting segment list is tried against
 * the known shapes — 3 segments within tolerance of a closed triangle, 4 of a rectangle, a single
 * straight segment of a line — each rebuilt from the *intersections* of the fitted lines, so the
 * emitted geometry is cleaner than anything the recognizer could have read off the samples.
 *
 * One thing is **not** upstream: a rebuilt polygon has to agree with the ink that produced it
 * ([agreement]), and when the fit comes up a side short [PolygonCorners] offers a corner set found by
 * simplification instead. Upstream trusts the topology of its own fit, so a squat rectangle fitted as
 * three sides snapped into a wrong triangle; see `docs/shape-perfection-engine.md`.
 *
 * When no polygon fits, the stroke is tried as an **arrow** ([ArrowRecognizer]), a **circle**
 * ([CircleRecognizer]), an **ellipse** ([EllipseRecognizer]) and finally an **arc**
 * ([ArcRecognizer]) — strictest first, and each one rejects rather than guesses. The last three are
 * additions to the upstream set: desktop Xournal++ rebuilds only lines, triangles, rectangles and
 * circles ([CircleRecognizer] notes that it refuses ovals). They are additions, not tunings, and
 * each documents the false positives its thresholds exist to keep out — a handwritten `C` is an
 * arc, a scribbled loop is not an ellipse.
 *
 * Before any of that the samples go through [StrokeSmoothing], a tremor filter with a displacement
 * clamp. The straightness test below reads stylus jitter as curvature, so without it a drawn line
 * can sit above the line threshold; the clamp is what keeps a corner where the user put it. Only the
 * recogniser ever sees the filtered copy — the committed stroke is either the geometry a fit emits
 * or the raw samples.
 *
 * Everything is measured relative to the stroke's own size ([RecoSegment.radius], the inertia
 * radius) rather than in absolute pt, so the same wobble tolerance applies to a small circle and a
 * page-sized one.
 *
 * Output is an ordinary constant-width point list, so nothing new touches the `.xopp` format.
 * Android-free and pure ([ShapeRecognizerTest]).
 */
object ShapeRecognizer {

    /**
     * Most sides the segment fitter will look for (upstream `MAX_POLYGON_SIDES`). Four covers the
     * only polygons that get rebuilt (triangle, rectangle); the count also doubles as the recursion's
     * search budget, so raising it changes which strokes fit at all.
     */
    private const val MAX_POLYGON_SIDES = 4

    /**
     * Largest inertia `det` a piece may have and still count as straight (upstream
     * `SEGMENT_MAX_DET`); 0 is a perfect line. This is the recognizer's corner detector — there is
     * no angle test anywhere.
     */
    internal const val SEGMENT_MAX_DET = 0.045

    /**
     * Stricter straightness for the *whole* stroke to be accepted as a line (upstream
     * `LINE_MAX_DET`). A one-segment fit that merely clears [SEGMENT_MAX_DET] is a shallow arc, not
     * a line, and is left as drawn.
     */
    private const val LINE_MAX_DET = 0.015

    /**
     * Squared distance (pt²) the stroke's last sample may sit from the fitted line before the line
     * is rejected in favour of the drawn endpoints (upstream `LINE_POINT_DIST2_THRESHOLD`). Guards
     * the diagonal case, where the fitted line's direction is trusted but its extent is not.
     */
    internal const val LINE_POINT_DIST2_THRESHOLD = 15.0

    /** How far off square a rectangle's corners may be, in radians (upstream 15°). */
    internal val RECTANGLE_ANGLE_TOLERANCE = 15.0 * PI / 180.0

    /**
     * A rectangle's sides are snapped to exactly square, but only once the average tilt is this
     * small a rotation from the page axes (upstream `SLANT_TOLERANCE`, 5°) — otherwise the
     * rectangle keeps its lean.
     */
    internal val SLANT_TOLERANCE = 5.0 * PI / 180.0

    /** Gap allowance at a rectangle's vertices, as a fraction of the two pieces' radii. */
    internal const val RECTANGLE_LINEAR_TOLERANCE = 0.20

    /** Gap allowance at a triangle's vertices, looser than a rectangle's (a triangle is floppier). */
    internal const val TRIANGLE_LINEAR_TOLERANCE = 0.3

    /**
     * Minimum bounding-box diagonal for figures other than lines, in page points. This follows
     * upstream's `strokeRecognizerMinSize` default.
     */
    private const val MIN_OTHER_FIGURE_SIZE_PT = 40.0

    /** A short straight stroke can snap while smaller marks stay as ink. */
    private const val MIN_LINE_SIZE_PT = 20.0

    // ---------------------------------------------------------------- polygon agreement
    //
    // A polygon rebuilt from fitted lines is only worth emitting if the ink actually *is* that
    // polygon. Upstream trusts the topology of the fit instead: three segments that close are a
    // triangle. That is the recogniser's worst failure on a tablet — a squat rectangle drawn in one
    // stroke is often fitted as three sides, and its fourth side then becomes a chord, so the user
    // watches their rectangle become a wrong triangle. The tests below measure the emitted polygon
    // against the stroke that produced it, which rejects that fit and lets the corner fallback
    // ([PolygonCorners]) find the fourth corner instead.

    /** Mean distance the ink may stray from the polygon, as a fraction of the polygon's diagonal. */
    private const val POLYGON_MEAN_STRAY = 0.03

    /**
     * The 90th-percentile distance, as a fraction of the diagonal. A percentile rather than a
     * maximum on purpose: a hand-drawn rectangle usually overshoots its corners, and those few
     * samples must not veto the fit — a *whole missing side* moves far more than a tenth of them.
     */
    private const val POLYGON_STRAY_P90 = 0.06

    /** Sharpest corner a rebuilt polygon may have; below it the figure is a sliver of the ink. */
    private const val MIN_CORNER_DEG = 12.0

    /** Shortest side, as a fraction of the diagonal: a sliver's short side is what it is made of. */
    private const val MIN_SIDE_FRACTION = 0.05

    const val DEFAULT_SENSITIVITY = 1.0f
    const val MIN_SENSITIVITY = 0.6f
    const val MAX_SENSITIVITY = 1.4f

    fun clampSensitivity(value: Float): Float =
        if (value.isFinite()) value.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY) else DEFAULT_SENSITIVITY

    /**
     * The cleaned-up replacement for [points], or **null** when the stroke doesn't fit any primitive
     * (the caller then keeps the freehand stroke exactly as drawn). [widthPt] is the constant width
     * every emitted vertex carries, and [sensitivity] scales geometric tolerances around `1.0f`.
     */
    fun recognize(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
    ): List<StrokePoint>? = classify(points, widthPt, sensitivity, zoom)?.points

    /**
     * The same recognition as [recognize], keeping **which** primitive was matched ([FigureKind]) —
     * what a caller needs to decide that a closed polygon should be kept as a living shape rather
     * than as the stroke it would otherwise flatten into ([ParametricShapes]).
     */
    fun classify(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
    ): RecognisedFigure? {
        if (points.size < 3) return null
        val context = RecognitionContext(sensitivity, zoom)
        val span = diagonal(points)
        if (span < context.minSize(MIN_LINE_SIZE_PT)) return null
        val scale = context.scale
        // Jitter out, corners kept: every test below reads this copy, and nothing but the recogniser
        // ever sees it.
        val filtered = StrokeSmoothing.smooth(points)

        val breaks = IntArray(MAX_POLYGON_SIDES + 1)
        val fits = MutableList(MAX_POLYGON_SIDES) { Inertia() }

        val count = ShapePolygonFit.findPolygonal(filtered, 0, filtered.size - 1, MAX_POLYGON_SIDES, breaks, fits, 0, scale)
        if (count == 1 && fits[0].det < LINE_MAX_DET * scale) {
            val segment = segmentsOf(filtered, breaks, count).single()
            return ShapeRegularity.refine(RecognisedFigure(FigureKind.LINE, ShapePolygonFit.line(segment, filtered, widthPt)))
        }
        if (span < context.minSize(MIN_OTHER_FIGURE_SIZE_PT)) return null

        if (count > 0) {
            ShapePolygonFit.optimizePolygonal(filtered, count, breaks, fits)

            val segments = segmentsOf(filtered, breaks, count)
            bestStrictPolygon(filtered, widthPt, segments, scale)?.let { return ShapeRegularity.refine(it) }
        }

        // The fit was one side short (or its ring was rejected): ask the corner detector for a ring.
        val cornerRings = PolygonCorners.rings(filtered, minEpsilonPt = context.minSize(1.5), scale = scale)
        for (ring in cornerRings) {
            val segments = segmentsOf(ring.points, ring.breaks, ring.sides)
            bestStrictPolygon(ring.points, widthPt, segments, scale)?.let { return ShapeRegularity.refine(it) }
        }
        var bestPoly: Pair<List<StrokePoint>, Double>? = null
        for (ring in cornerRings) {
            val segments = segmentsOf(ring.points, ring.breaks, ring.sides)
            val generalRing = ShapePolygonFit.generalPolygon(segments, widthPt, scale) ?: continue
            val polyError = agreement(ring.points, generalRing, scale) ?: continue
            if (bestPoly == null || polyError < bestPoly.second) {
                bestPoly = generalRing to polyError
            }
        }
        if (bestPoly != null) {
            val conic = EllipseRecognizer.recognize(filtered, widthPt, scale)
            if (conic != null) {
                val conicError = meanOutlineError(filtered, conic.points)
                if (conicError != null && conicError < bestPoly.second) return conic
            }
            return RecognisedFigure(FigureKind.POLYGON, bestPoly.first)
        }

        // The arrow reads the *raw* samples: its point is a corner, and the filter's clamp would
        // round it enough to hand the "furthest sample" to a barb instead of the point itself.
        ArrowRecognizer.recognize(points, widthPt, scale, minShaftPt = context.minSize(60.0))
            ?.let { return RecognisedFigure(FigureKind.ARROW, it) }
        CircleRecognizer.recognize(filtered, widthPt, scale)?.let { return RecognisedFigure(FigureKind.CIRCLE, it) }
        EllipseRecognizer.recognize(filtered, widthPt, scale)?.let { return it }
        ArcRecognizer.recognize(filtered, widthPt, scale, minChordPt = context.minSize(60.0))
            ?.let { return RecognisedFigure(FigureKind.ARC, it) }
        CurvedArrowRecognizer.recognizeDoubleStraight(points, widthPt, scale, minShaftPt = context.minSize(60.0))
            ?.let { return it }
        CurvedArrowRecognizer.recognizeCurvedDouble(points, widthPt, scale, minChordPt = context.minSize(60.0))
            ?.let { return it }
        CurvedArrowRecognizer.recognizeCurved(points, widthPt, scale, minChordPt = context.minSize(60.0))
            ?.let { return it }
        return OpenPolylineRecognizer.recognize(filtered, widthPt, scale, minLegPt = context.minSize(40.0))
    }

    /**
     * Ranked multi-hypothesis classification backing the candidate pill and Surface Dial cycling.
     * Guarantees `classifyAll(...).firstOrNull()?.figure == classify(...)` when non-empty.
     */
    fun classifyAll(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
    ): List<ShapeCandidate> = ShapeCandidates.classifyAll(points, widthPt, sensitivity, zoom)

    /** Internal access to piecewise segment construction for [ShapeCandidates]. */
    internal fun segmentsOfInternal(points: List<StrokePoint>, breaks: IntArray, count: Int): List<RecoSegment> =
        segmentsOf(points, breaks, count)

    /**
     * One straight piece per break range, fitted from the samples it spans — upstream's segment.
     * The inertia is accumulated from the range itself, so the same helper serves the fit's own
     * breaks and the corner fallback's without either reading the other's accumulators.
     */
    private fun segmentsOf(points: List<StrokePoint>, breaks: IntArray, count: Int): List<RecoSegment> =
        List(count) { i ->
            RecoSegment().also {
                it.startpt = breaks[i]
                it.endpt = breaks[i + 1]
                val inertia = Inertia().also { s -> s.calc(points, breaks[i], breaks[i + 1]) }
                it.calcSegmentGeometry(points, breaks[i], breaks[i + 1], inertia)
            }
        }

    /**
     * The polygon [segments] describes that also **agrees with [points]**, or null when neither a
     * triangle nor a rectangle does. When both do, the closer one wins — a four-sided figure fitted
     * as three sides is exactly the case the agreement test exists to settle.
     */
    /** Strict polygon match (triangle or rectangle) that agrees with [points]. */
    private fun bestStrictPolygon(
        points: List<StrokePoint>,
        widthPt: Double,
        segments: List<RecoSegment>,
        scale: Double,
    ): RecognisedFigure? {
        var best: RecognisedFigure? = null
        var bestError = Double.MAX_VALUE
        for ((kind, ring) in listOf(
            FigureKind.TRIANGLE to ShapePolygonFit.triangle(segments, widthPt, scale),
            FigureKind.RECTANGLE to ShapePolygonFit.rectangle(segments, widthPt, scale),
        )) {
            if (ring == null) continue
            val error = agreement(points, ring, scale) ?: continue
            if (error < bestError) {
                bestError = error
                best = RecognisedFigure(kind, ring)
            }
        }
        return best
    }

    /**
     * How closely the stroke [points] follows the closed [ring]: the mean distance from each sample
     * to the polygon's outline, as a fraction of the polygon's own diagonal — or null when the
     * polygon is not a plausible reading of the ink at all (a sliver corner, a side too short to be
     * a side, ink that strays too far from any of the edges).
     */
    private fun agreement(points: List<StrokePoint>, ring: List<StrokePoint>, scale: Double): Double? {
        // A rebuilt polygon is already closed: its last point repeats the first.
        if (ring.size < 4) return null
        val closed = ring
        if (!plausibleCorners(closed)) return null
        val diagonal = diagonal(closed)
        if (diagonal <= 0.0) return null
        val distances = DoubleArray(points.size) { i -> distanceToOutline(points[i], closed) }
        distances.sort()
        val mean = distances.average() / diagonal
        val p90 = distances[(distances.size * 9) / 10] / diagonal
        if (mean > POLYGON_MEAN_STRAY * scale || p90 > POLYGON_STRAY_P90 * scale) return null
        return mean
    }

    /** No sliver corner and no sliver side: the two ways a fit can close a ring that is not one. */
    private fun plausibleCorners(closed: List<StrokePoint>): Boolean {
        val diagonal = diagonal(closed)
        if (diagonal <= 0.0) return false
        val sides = closed.size - 1
        for (i in 0 until sides) {
            val from = closed[i]
            val vertex = closed[i + 1]
            val to = closed[(i + 2) % sides]
            if (hypot(to.x - vertex.x, to.y - vertex.y) < MIN_SIDE_FRACTION * diagonal) return false
            if (interiorAngleDeg(from, vertex, to) < MIN_CORNER_DEG) return false
        }
        return true
    }

    /** Mean normalised sample distance from [points] to closed [outline], or null if degenerate. */
    private fun meanOutlineError(points: List<StrokePoint>, outline: List<StrokePoint>): Double? {
        if (outline.size < 4 || points.isEmpty()) return null
        val diag = diagonal(outline)
        if (diag <= 0.0) return null
        var sum = 0.0
        for (p in points) sum += distanceToOutline(p, outline)
        return (sum / points.size) / diag
    }

    /** The distance from [p] to the nearest of the closed outline's edges, in pt. */
    private fun distanceToOutline(p: StrokePoint, closed: List<StrokePoint>): Double {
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

    /** Bounding-box diagonal in page points. */
    private fun diagonal(points: List<StrokePoint>): Double {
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

    /** The interior angle at [vertex], in degrees, delegated to [ShapePolygonFit]. */
    private fun interiorAngleDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double =
        ShapePolygonFit.interiorAngleDeg(from, vertex, to)
}
