package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Piecewise-linear polygonal fitting and primitive rebuilding extracted from [ShapeRecognizer].
 *
 * Keeps the segment splitter, knot optimiser, closed-polygon builders, rectangle squaring, and
 * single-line snapping beside [ShapeRecognizer] without changing any upstream threshold.
 */
internal object ShapePolygonFit {

    /** The interior angle at [vertex], in degrees, between the rays to [from] and [to]. */
    fun interiorAngleDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double {
        val a = atan2(from.y - vertex.y, from.x - vertex.x)
        val b = atan2(to.y - vertex.y, to.x - vertex.x)
        val degrees = Math.toDegrees(abs(a - b))
        return if (degrees > 180.0) 360.0 - degrees else degrees
    }

    /**
     * Fit at most [nsides] straight pieces to `points[start]..points[finish]`, writing the segment
     * boundaries into [breaks] and their inertia accumulators into [fits], both indexed from [base].
     * Returns how many pieces were found (`0` when the fit failed).
     */
    fun findPolygonal(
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

        var sides = nsides
        if (finish - start < 5) sides = 1

        var i1 = 0
        var i2 = 0
        val probe = Inertia()
        var k = 0
        val maxDet = ShapeRecognizer.SEGMENT_MAX_DET * scale
        while (k < sides) {
            i1 = start + (k * (finish - start)) / sides
            i2 = start + ((k + 1) * (finish - start)) / sides
            probe.calc(points, i1, i2)
            if (probe.det < maxDet) break
            k++
        }
        if (k == sides) return 0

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
     * squared `det` — the polygonal analogue of tightening a spline's knots.
     */
    fun optimizePolygonal(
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

            if (improved) continue

            s1 = fits[i - 1].copy()
            s2 = fits[i].copy()
            while (breaks[i] < breaks[i + 1] - 1) {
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

    /** A triangle, when the last three segments close up to one. */
    fun triangle(segments: List<RecoSegment>, widthPt: Double, scale: Double): List<StrokePoint>? {
        if (segments.size < 3) return null
        return closedPolygonFromTail(segments, sides = 3, widthPt = widthPt, scale = scale)
    }

    /** Any closed 4..6-gon (rhombus, trapezoid, pentagon, hexagon) that did not square into a rectangle. */
    fun generalPolygon(segments: List<RecoSegment>, widthPt: Double, scale: Double): List<StrokePoint>? {
        if (segments.size !in 4..6) return null
        if (segments.any { it.det >= ShapeRecognizer.SEGMENT_MAX_DET * scale }) return null
        val ring = closedPolygonFromTail(segments, sides = segments.size, widthPt = widthPt, scale = scale)
            ?: return null
        if (segments.size == 4) {
            if (scale < 0.85) return null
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
                ShapeRecognizer.TRIANGLE_LINEAR_TOLERANCE * scale * (r1.radius + r2.radius)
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

    /** A rectangle, when the last four segments close up to one. */
    fun rectangle(segments: List<RecoSegment>, widthPt: Double, scale: Double): List<StrokePoint>? {
        if (segments.size < 4) return null
        val base = segments.size - 4
        if (segments[base].startpt != 0) return null

        var avgAngle = 0.0
        for (i in 0..3) {
            val r1 = segments[base + i]
            val r2 = segments[base + (i + 1) % 4]
            if (abs(abs(r1.angle - r2.angle) - PI / 2) > ShapeRecognizer.RECTANGLE_ANGLE_TOLERANCE * scale) return null

            avgAngle += r1.angle
            avgAngle += if (r2.angle > r1.angle) (i + 1) * PI / 2 else -(i + 1) * PI / 2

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
            if (gap > ShapeRecognizer.RECTANGLE_LINEAR_TOLERANCE * scale * (r1.radius + r2.radius)) return null
        }

        avgAngle /= 4
        if (abs(avgAngle) < ShapeRecognizer.SLANT_TOLERANCE) avgAngle = 0.0
        if (abs(avgAngle) > PI / 2 - ShapeRecognizer.SLANT_TOLERANCE) avgAngle = PI / 2

        for (i in 0..3) segments[base + i].angle = avgAngle + i * PI / 2

        val corners = ArrayList<StrokePoint>(5)
        for (i in 0..3) {
            corners += segments[base + i].calcEdgeIsect(segments[base + (i + 1) % 4]) ?: return null
        }
        corners += corners[0]
        return corners.map { it.copy(width = widthPt) }
    }

    /** A single straight segment as a two-point line. */
    fun line(
        segment: RecoSegment,
        points: List<StrokePoint>,
        widthPt: Double,
    ): List<StrokePoint> {
        var aligned = true
        if (abs(segment.angle) < ShapeRecognizer.SLANT_TOLERANCE) {
            segment.angle = 0.0
            segment.y1 = segment.ycenter
            segment.y2 = segment.ycenter
        } else if (abs(segment.angle) > PI / 2 - ShapeRecognizer.SLANT_TOLERANCE) {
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

        if (perpendicularSq < ShapeRecognizer.LINE_POINT_DIST2_THRESHOLD) {
            out += StrokePoint(segment.x1, segment.y1, widthPt)
            out += StrokePoint(segment.x2, segment.y2, widthPt)
        } else {
            out += StrokePoint(points.first().x, points.first().y, widthPt)
            out += StrokePoint(last.x, last.y, widthPt)
        }
        return out
    }

    /**
     * Adaptive straightness check for short lines (`span < 80 pt / zoom`).
     *
     * `Inertia.det` grows quadratically as `(jitter / length)^2`, so normal hand tremor of ~1 pt
     * pushes short underlines over `LINE_MAX_DET`. This accepts monotonic, low-deviation short
     * strokes while rejecting hooks, arrows, elbows, and smooth curved arcs.
     */
    fun isStraightShortLine(
        points: List<StrokePoint>,
        minLinePt: Double,
        context: RecognitionContext,
        lineScale: Double,
    ): Boolean {
        if (points.size < 3) return false
        val first = points.first()
        val last = points.last()
        val dx = last.x - first.x
        val dy = last.y - first.y
        val chord = hypot(dx, dy)
        if (chord < context.minSize(minLinePt) * 0.9) return false

        var pathLen = 0.0
        for (i in 0 until points.lastIndex) {
            pathLen += hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
        }
        if (pathLen > chord * SHORT_LINE_PATH_RATIO_MAX) return false

        val ux = dx / chord
        val uy = dy / chord
        val nx = -uy
        val ny = ux
        val maxBackstep = maxOf(SHORT_LINE_BACKSTEP_PT * context.sizeScale, SHORT_LINE_BACKSTEP_FRACTION * chord)
        val maxPerpLimit = maxOf(SHORT_LINE_MAX_PERP_PT * context.sizeScale, SHORT_LINE_MAX_PERP_FRACTION * chord) * lineScale
        val meanPerpLimit = maxOf(SHORT_LINE_MEAN_PERP_PT * context.sizeScale, SHORT_LINE_MEAN_PERP_FRACTION * chord) * lineScale

        var maxProj = 0.0
        var sumAbsPerp = 0.0
        var maxAbsPerp = 0.0
        var posCount = 0
        var negCount = 0
        val interiorCount = (points.size - 2).coerceAtLeast(1)

        for (i in 1 until points.lastIndex) {
            val rx = points[i].x - first.x
            val ry = points[i].y - first.y
            val proj = rx * ux + ry * uy
            if (proj + maxBackstep < maxProj) return false
            if (proj > maxProj) maxProj = proj
            val perp = rx * nx + ry * ny
            val absPerp = abs(perp)
            if (absPerp > maxPerpLimit) return false
            if (absPerp > maxAbsPerp) maxAbsPerp = absPerp
            sumAbsPerp += absPerp
            if (perp > 0.0) posCount++ else if (perp < 0.0) negCount++
        }
        // Check the final point doesn't step back relative to max progress.
        if (chord + maxBackstep < maxProj) return false

        val meanAbsPerp = sumAbsPerp / interiorCount
        if (meanAbsPerp > meanPerpLimit) return false

        // Reject smooth single-sided bows (e.g. a small `C` or arc).
        val dominantSide = maxOf(posCount, negCount)
        if (chord >= context.minSize(SHORT_LINE_BOW_CHECK_MIN_PT) &&
            dominantSide >= interiorCount * SHORT_LINE_SAME_SIDE_RATIO &&
            maxAbsPerp > SHORT_LINE_BOW_MAX_FRACTION * chord
        ) {
            return false
        }
        return true
    }

    private const val SHORT_LINE_PATH_RATIO_MAX = 1.10
    private const val SHORT_LINE_BACKSTEP_PT = 2.0
    private const val SHORT_LINE_BACKSTEP_FRACTION = 0.08
    private const val SHORT_LINE_MAX_PERP_PT = 2.0
    private const val SHORT_LINE_MAX_PERP_FRACTION = 0.055
    private const val SHORT_LINE_MEAN_PERP_PT = 0.9
    private const val SHORT_LINE_MEAN_PERP_FRACTION = 0.025
    private const val SHORT_LINE_BOW_CHECK_MIN_PT = 20.0
    private const val SHORT_LINE_SAME_SIDE_RATIO = 0.80
    private const val SHORT_LINE_BOW_MAX_FRACTION = 0.10

    private fun dist2(x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }
}
