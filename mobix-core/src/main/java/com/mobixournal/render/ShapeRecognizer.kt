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
    private const val SEGMENT_MAX_DET = 0.045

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
    private const val LINE_POINT_DIST2_THRESHOLD = 15.0

    /** How far off square a rectangle's corners may be, in radians (upstream 15°). */
    private val RECTANGLE_ANGLE_TOLERANCE = 15.0 * PI / 180.0

    /**
     * A rectangle's sides are snapped to exactly square, but only once the average tilt is this
     * small a rotation from the page axes (upstream `SLANT_TOLERANCE`, 5°) — otherwise the
     * rectangle keeps its lean.
     */
    private val SLANT_TOLERANCE = 5.0 * PI / 180.0

    /** Gap allowance at a rectangle's vertices, as a fraction of the two pieces' radii. */
    private const val RECTANGLE_LINEAR_TOLERANCE = 0.20

    /** Gap allowance at a triangle's vertices, looser than a rectangle's (a triangle is floppier). */
    private const val TRIANGLE_LINEAR_TOLERANCE = 0.3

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

        val count = findPolygonal(filtered, 0, filtered.size - 1, MAX_POLYGON_SIDES, breaks, fits, 0, scale)
        if (count == 1 && fits[0].det < LINE_MAX_DET * scale) {
            val segment = segmentsOf(filtered, breaks, count).single()
            return ShapeRegularity.refine(RecognisedFigure(FigureKind.LINE, line(segment, filtered, widthPt)))
        }
        if (span < context.minSize(MIN_OTHER_FIGURE_SIZE_PT)) return null

        if (count > 0) {
            optimizePolygonal(filtered, count, breaks, fits)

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
            val generalRing = generalPolygon(segments, widthPt, scale) ?: continue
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
        return ArcRecognizer.recognize(filtered, widthPt, scale, minChordPt = context.minSize(60.0))
            ?.let { RecognisedFigure(FigureKind.ARC, it) }
    }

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
            FigureKind.TRIANGLE to triangle(segments, widthPt, scale),
            FigureKind.RECTANGLE to rectangle(segments, widthPt, scale),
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

    /** The interior angle at [vertex], in degrees, between the rays to [from] and [to]. */
    private fun interiorAngleDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double {
        val a = kotlin.math.atan2(from.y - vertex.y, from.x - vertex.x)
        val b = kotlin.math.atan2(to.y - vertex.y, to.x - vertex.x)
        val degrees = Math.toDegrees(abs(a - b))
        return if (degrees > 180.0) 360.0 - degrees else degrees
    }

    // ---------------------------------------------------------------- polygon fitting

    /**
     * Fit at most [nsides] straight pieces to `points[start]..points[finish]`, writing the segment
     * boundaries into [breaks] and their inertia accumulators into [fits], both indexed from [base].
     * Returns how many pieces were found (`0` when the fit failed).
     *
     * The strategy is: guess an even split, take the first piece of it that tests straight, then grow
     * that piece outwards one point at a time for as long as growing it *improves* (lower `det`)
     * either end. That yields one confirmed segment and two leftovers, which are recurred into with
     * a smaller side budget. Returns `0` as soon as any leftover can't be fitted, so a partially
     * straight scribble isn't half-recognised.
     */
    private fun findPolygonal(
        points: List<StrokePoint>,
        start: Int,
        finish: Int,
        nsides: Int,
        breaks: IntArray,
        fits: MutableList<Inertia>,
        base: Int,
        scale: Double,
    ): Int {
        if (finish == start) return 0
        if (nsides <= 0) return 0

        // Too few points to split usefully: look for a single straight piece instead.
        // The side count is a search budget, so lowering it here is what makes short strokes work.
        var sides = nsides
        if (finish - start < 5) sides = 1

        // Look for one linear piece that's big enough to start from.
        var i1 = 0
        var i2 = 0
        val probe = Inertia()
        var k = 0
        val maxDet = SEGMENT_MAX_DET * scale
        while (k < sides) {
            i1 = start + (k * (finish - start)) / sides
            i2 = start + ((k + 1) * (finish - start)) / sides
            probe.calc(points, i1, i2)
            if (probe.det < maxDet) break
            k++
        }
        if (k == sides) return 0

        // Grow the piece we found, outwards, while either end keeps looking straighter.
        var current = probe
        while (true) {
            var s1 = Inertia()
            var s2 = Inertia()
            val det1: Double
            val det2: Double
            if (i1 > start) {
                s1 = current.copy()
                s1.increase(points[i1 - 1], points[i1], 1)
                det1 = s1.det
            } else {
                det1 = 1.0
            }
            if (i2 < finish) {
                s2 = current.copy()
                s2.increase(points[i2], points[i2 + 1], 1)
                det2 = s2.det
            } else {
                det2 = 1.0
            }

            if (det1 < det2 && det1 < maxDet) {
                i1--
                current = s1
            } else if (det2 < det1 && det2 < maxDet) {
                i2++
                current = s2
            } else {
                break
            }
        }

        // Left leftovers (fewer sides left to spend if the piece ran to the end of the stroke).
        val n1 = if (i1 > start) {
            val found = findPolygonal(
                points, start, i1,
                if (i2 == finish) sides - 1 else sides - 2,
                breaks, fits, base, scale,
            )
            if (found == 0) return 0
            found
        } else {
            0
        }

        breaks[base + n1] = i1
        breaks[base + n1 + 1] = i2
        fits[base + n1] = current

        // Right leftovers, appended after the pieces the left recursion produced.
        val n2 = if (i2 < finish) {
            val found = findPolygonal(points, i2, finish, sides - n1 - 1, breaks, fits, base + n1 + 1, scale)
            if (found == 0) return 0
            found
        } else {
            0
        }

        return n1 + n2 + 1
    }

    /**
     * Nudge each interior break to the position that minimises the two adjacent pieces' combined
     * squared `det` — the polygonal analogue of tightening a spline's knots. Without this the
     * breaks land wherever the recursion's even split first guessed.
     */
    private fun optimizePolygonal(
        points: List<StrokePoint>,
        nsides: Int,
        breaks: IntArray,
        fits: MutableList<Inertia>,
    ) {
        for (i in 1 until nsides) {
            var cost = fits[i - 1].det * fits[i - 1].det + fits[i].det * fits[i].det
            var s1 = fits[i - 1].copy()
            var s2 = fits[i].copy()
            var improved = false

            while (breaks[i] > breaks[i - 1] + 1) {
                // Hand the point just before the break over to the right-hand piece.
                s1.increase(points[breaks[i] - 1], points[breaks[i] - 2], -1)
                s2.increase(points[breaks[i] - 1], points[breaks[i] - 2], 1)
                val newCost = s1.det * s1.det + s2.det * s2.det
                if (newCost >= cost) break
                improved = true
                cost = newCost
                breaks[i]--
                fits[i - 1] = s1
                fits[i] = s2
            }

            // Upstream only tries the other direction when moving left didn't help.
            if (improved) continue

            s1 = fits[i - 1].copy()
            s2 = fits[i].copy()
            while (breaks[i] < breaks[i + 1] - 1) {
                // Hand the point at the break over to the left-hand piece.
                s1.increase(points[breaks[i]], points[breaks[i] + 1], 1)
                s2.increase(points[breaks[i]], points[breaks[i] + 1], -1)
                val newCost = s1.det * s1.det + s2.det * s2.det
                if (newCost >= cost) break
                cost = newCost
                breaks[i]++
                fits[i - 1] = s1
                fits[i] = s2
            }
        }
    }

    // ---------------------------------------------------------------- shape rebuilding

    /**
     * A triangle, when the **last three** segments close up to one. The two orientation passes are
     * upstream's: the first picks which way each segment runs (whichever of its ends is nearer the
     * next segment's), the second measures the vertex gaps with the segments oriented.
     */
    private fun triangle(segments: List<RecoSegment>, widthPt: Double, scale: Double): List<StrokePoint>? {
        if (segments.size < 3) return null
        return closedPolygonFromTail(segments, sides = 3, widthPt = widthPt, scale = scale)
    }

    /** Any closed 4..6-gon (rhombus, trapezoid, pentagon, hexagon) that did not square into a rectangle. */
    private fun generalPolygon(segments: List<RecoSegment>, widthPt: Double, scale: Double): List<StrokePoint>? {
        if (segments.size !in 4..6) return null
        if (segments.any { it.det >= SEGMENT_MAX_DET * scale }) return null
        val ring = closedPolygonFromTail(segments, sides = segments.size, widthPt = widthPt, scale = scale)
            ?: return null
        if (segments.size == 4) {
            if (scale < 0.85) return null
            // Deliberately non-rectangular 4-gons (>18° off 90°), preserving low-sensitivity skewed-rectangle rejection.
            val hasNonRightCorner = (0 until 4).any { i ->
                val prev = ring[(i + 3) % 4]
                val curr = ring[i]
                val next = ring[(i + 1) % 4]
                abs(interiorAngleDeg(prev, curr, next) - 90.0) > 18.0
            }
            if (!hasNonRightCorner) return null
        }
        return ring
    }

    /** Shared orientation, gap check, and intersection builder for closed [sides]-gons. */
    private fun closedPolygonFromTail(
        segments: List<RecoSegment>,
        sides: Int,
        widthPt: Double,
        scale: Double,
    ): List<StrokePoint>? {
        val base = segments.size - sides
        if (segments[base].startpt != 0) return null

        for (i in 0 until sides) {
            val r1 = segments[base + i]
            val r2 = segments[base + (i + 1) % sides]
            val fromP = minOf(
                dist2(r1.x1, r1.y1, r2.x1, r2.y1),
                dist2(r1.x1, r1.y1, r2.x2, r2.y2),
            )
            val fromQ = minOf(
                dist2(r1.x2, r1.y2, r2.x1, r2.y1),
                dist2(r1.x2, r1.y2, r2.x2, r2.y2),
            )
            r1.reversed = fromP < fromQ
        }

        for (i in 0 until sides) {
            val r1 = segments[base + i]
            val r2 = segments[base + (i + 1) % sides]
            val endX = if (r1.reversed) r1.x1 else r1.x2
            val endY = if (r1.reversed) r1.y1 else r1.y2
            val startX = if (r2.reversed) r2.x2 else r2.x1
            val startY = if (r2.reversed) r2.y2 else r2.y1
            if (hypot(endX - startX, endY - startY) >
                TRIANGLE_LINEAR_TOLERANCE * scale * (r1.radius + r2.radius)
            ) {
                return null
            }
        }

        val corners = ArrayList<StrokePoint>(sides + 1)
        for (i in 0 until sides) {
            corners += segments[base + i].calcEdgeIsect(segments[base + (i + 1) % sides]) ?: return null
        }
        corners += corners[0]
        return corners.map { it.copy(width = widthPt) }
    }

    /**
     * A rectangle, when the **last four** segments close up to one. Every corner must be within
     * [RECTANGLE_ANGLE_TOLERANCE] of square and every vertex gap within tolerance; the four fitted
     * lines are then rotated to one shared angle (so the emitted sides are exactly square) and
     * intersected. A tilt under [SLANT_TOLERANCE] is dropped to 0, which is what makes a
     * roughly axis-aligned hand rectangle come out properly axis-aligned.
     */
    private fun rectangle(segments: List<RecoSegment>, widthPt: Double, scale: Double): List<StrokePoint>? {
        if (segments.size < 4) return null
        val base = segments.size - 4
        if (segments[base].startpt != 0) return null

        var avgAngle = 0.0
        for (i in 0..3) {
            val r1 = segments[base + i]
            val r2 = segments[base + (i + 1) % 4]
            if (abs(abs(r1.angle - r2.angle) - PI / 2) > RECTANGLE_ANGLE_TOLERANCE * scale) return null

            avgAngle += r1.angle
            // Accumulate the ring's winding: each corner adds or subtracts another quarter turn
            // depending on which way the direction of travel crossed the branch cut.
            avgAngle += if (r2.angle > r1.angle) (i + 1) * PI / 2 else -(i + 1) * PI / 2

            // Point r1 away from r2 rather than at it.
            r1.reversed = (r1.x2 - r1.x1) * (r2.xcenter - r1.xcenter) +
                (r1.y2 - r1.y1) * (r2.ycenter - r1.ycenter) < 0
        }

        for (i in 0..3) {
            val r1 = segments[base + i]
            val r2 = segments[base + (i + 1) % 4]
            val gap = hypot(
                (if (r1.reversed) r1.x1 else r1.x2) - (if (r2.reversed) r2.x2 else r2.x1),
                (if (r1.reversed) r1.y1 else r1.y2) - (if (r2.reversed) r2.y2 else r2.y1),
            )
            if (gap > RECTANGLE_LINEAR_TOLERANCE * scale * (r1.radius + r2.radius)) return null
        }

        avgAngle /= 4
        if (abs(avgAngle) < SLANT_TOLERANCE) avgAngle = 0.0
        if (abs(avgAngle) > PI / 2 - SLANT_TOLERANCE) avgAngle = PI / 2

        for (i in 0..3) segments[base + i].angle = avgAngle + i * PI / 2

        val corners = ArrayList<StrokePoint>(5)
        for (i in 0..3) {
            corners += segments[base + i].calcEdgeIsect(segments[base + (i + 1) % 4]) ?: return null
        }
        corners += corners[0]
        return corners.map { it.copy(width = widthPt) }
    }

    /**
     * A single straight segment as a two-point line. A nearly horizontal or vertical fit is snapped
     * flat to the axis, which is the recognizer's most visible convenience; a diagonal one is left
     * at its fitted extent, *unless* the stroke's last sample strays more than
     * [LINE_POINT_DIST2_THRESHOLD] from the fitted line, in which case the drawn endpoints win.
     */
    private fun line(
        segment: RecoSegment,
        points: List<StrokePoint>,
        widthPt: Double,
    ): List<StrokePoint> {
        var aligned = true
        if (abs(segment.angle) < SLANT_TOLERANCE) {
            segment.angle = 0.0
            segment.y1 = segment.ycenter
            segment.y2 = segment.ycenter
        } else if (abs(segment.angle) > PI / 2 - SLANT_TOLERANCE) {
            segment.angle = if (segment.angle > 0) PI / 2 else -PI / 2
            segment.x1 = segment.xcenter
            segment.x2 = segment.xcenter
        } else {
            aligned = false
        }

        val out = ArrayList<StrokePoint>(2)
        if (aligned) {
            out += StrokePoint(segment.x1, segment.y1, widthPt)
            out += StrokePoint(segment.x2, segment.y2, widthPt)
            return out
        }

        val dx = segment.x2 - segment.x1
        val dy = segment.y2 - segment.y1
        val last = points.last()
        val num = dy * last.x - dx * last.y + segment.x2 * segment.y1 - segment.y2 * segment.x1
        val perpendicularSq = num * num / (dy * dy + dx * dx)

        if (perpendicularSq < LINE_POINT_DIST2_THRESHOLD) {
            out += StrokePoint(segment.x1, segment.y1, widthPt)
            out += StrokePoint(segment.x2, segment.y2, widthPt)
        } else {
            out += StrokePoint(points.first().x, points.first().y, widthPt)
            out += StrokePoint(last.x, last.y, widthPt)
        }
        return out
    }

    /** Squared distance between two points — the vertex-gap test's unit. */
    private fun dist2(x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }
}
