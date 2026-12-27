package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The **ellipse** half of the shape recogniser: a closed stroke whose second moments are clearly
 * unequal becomes a clean ellipse of the same centre, axes and tilt.
 *
 * This is the class upstream deliberately does *not* have — desktop Xournal++ only rebuilds circles
 * — and the reason is the old hand-rolled recogniser's failure: fitting an ellipse to a bounding box
 * turns any scribbled loop into an oval. The fit here is not a bounding box. The principal axes come
 * from the stroke's own covariance, and the shape is then re-scored against the samples, so a
 * rounded rectangle or a squiggle that does not actually lie on an ellipse is rejected — the
 * polygon path has already taken the rectangles before this runs.
 *
 * Rejection is deliberate and tight, because a wrong snap destroys what the user drew:
 * - the stroke must **close** (last sample back near the first), or it is an *arc*, not an ellipse;
 * - the axes must differ enough to be an ellipse at all ([MIN_ASPECT]) — a round stroke belongs to
 *   [CircleRecognizer], which is stricter and already ran;
 * - and not so much that the shape is really a line ([MAX_ASPECT]);
 * - every sample must sit near the fitted ellipse ([MAX_MEAN_SCORE], [MAX_SCORE]).
 *
 * Pure and Android-free, so it unit-tests on the JVM.
 */
internal object EllipseRecognizer {

    /** Smallest long/short axis ratio accepted; 1.0 eliminates any dead zone with [CircleRecognizer]. */
    private const val MIN_ASPECT = 1.0

    /** Near-circular fits below this aspect ratio snap cleanly to a true circle. */
    private const val CIRCLE_SNAP_ASPECT = 1.12

    /** Largest long/short axis ratio accepted; above it the stroke is too flat to be an oval. */
    private const val MAX_ASPECT = 6.0

    /** Distance between the first and last sample, as a fraction of the bounding diagonal, that counts as closed. */
    private const val CLOSE_FRACTION = 0.30

    /**
     * Mean radial residual accepted, in units of the normalised radius (`(u/a)² + (v/b)²` = 1 on the
     * rim). 0.10 tolerates a hand-drawn oval; a box with rounded corners does not get in.
     */
    private const val MAX_MEAN_SCORE = 0.10

    /** Worst single-sample residual accepted, so one stray corner cannot be averaged away. */
    private const val MAX_SCORE = 0.45

    /** Fewest samples the rebuilt ellipse is drawn with, so a small one still looks smooth. */
    private const val MIN_SAMPLES = 32

    /**
     * A clean circle or ellipse standing in for [points], or **null** when the stroke is not a
     * closed, oval loop. Every emitted vertex carries [widthPt], and the list is closed by
     * repeating its first point.
     */
    fun recognize(points: List<StrokePoint>, widthPt: Double, scale: Double = 1.0): RecognisedFigure? {
        if (points.size < 8) return null
        val closedPoints = if (closed(points, scale)) {
            points
        } else {
            LoopTrim.trimOverdraw(points, CLOSE_FRACTION * scale) ?: return null
        }

        val resampled = StrokeResampler.resample(closedPoints)
        val uniform = if (resampled.size > 2) resampled.dropLast(1) else resampled

        ConicFit.fitEllipseDirect(uniform)?.let { fit ->
            val aspect = fit.a / fit.b
            if (aspect in MIN_ASPECT..MAX_ASPECT && onRim(uniform, fit.cx, fit.cy, fit.a, fit.b, fit.theta, scale)) {
                return buildFigure(fit.cx, fit.cy, fit.a, fit.b, fit.theta, aspect, widthPt)
            }
        }

        return recognizeByCovariance(uniform, widthPt, scale)
    }

    private fun recognizeByCovariance(
        uniform: List<StrokePoint>,
        widthPt: Double,
        scale: Double,
    ): RecognisedFigure? {
        val n = uniform.size.toDouble()
        val cx0 = uniform.sumOf { it.x } / n
        val cy0 = uniform.sumOf { it.y } / n

        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (p in uniform) {
            val dx = p.x - cx0
            val dy = p.y - cy0
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        sxx /= n
        syy /= n
        sxy /= n

        // Principal axes from covariance eigenvectors; exact semi-axes come from the projections along
        // those axes rather than E[u²]=a²/2 (which fails under uniform arc-length sampling at high aspect).
        var theta = 0.5 * atan2(2 * sxy, sxx - syy)
        val cosT = cos(theta)
        val sinT = sin(theta)
        var uMin = Double.MAX_VALUE
        var uMax = -Double.MAX_VALUE
        var vMin = Double.MAX_VALUE
        var vMax = -Double.MAX_VALUE
        for (p in uniform) {
            val dx = p.x - cx0
            val dy = p.y - cy0
            val u = dx * cosT + dy * sinT
            val v = -dx * sinT + dy * cosT
            if (u < uMin) uMin = u
            if (u > uMax) uMax = u
            if (v < vMin) vMin = v
            if (v > vMax) vMax = v
        }

        var a = (uMax - uMin) / 2.0
        var b = (vMax - vMin) / 2.0
        val uMid = (uMax + uMin) / 2.0
        val vMid = (vMax + vMin) / 2.0
        val cx = cx0 + uMid * cosT - vMid * sinT
        val cy = cy0 + uMid * sinT + vMid * cosT
        if (b > a) {
            val tmp = a
            a = b
            b = tmp
            theta += PI / 2
        }
        if (b <= 0.0 || a <= 0.0) return null

        val aspect = a / b
        if (aspect < MIN_ASPECT || aspect > MAX_ASPECT) return null

        if (!onRim(uniform, cx, cy, a, b, theta, scale)) return null
        return buildFigure(cx, cy, a, b, theta, aspect, widthPt)
    }

    private fun buildFigure(
        cx: Double,
        cy: Double,
        a: Double,
        b: Double,
        theta: Double,
        aspect: Double,
        widthPt: Double,
    ): RecognisedFigure {
        val kind = if (aspect < CIRCLE_SNAP_ASPECT) FigureKind.CIRCLE else FigureKind.ELLIPSE
        val rx = if (kind == FigureKind.CIRCLE) (a + b) / 2.0 else a
        val ry = if (kind == FigureKind.CIRCLE) rx else b
        return RecognisedFigure(kind, ellipse(cx, cy, rx, ry, theta, widthPt))
    }

    /** True when the last sample comes back near the first, relative to the stroke's own size. */
    private fun closed(points: List<StrokePoint>, scale: Double): Boolean {
        var minX = points[0].x
        var maxX = minX
        var minY = points[0].y
        var maxY = minY
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val diagonal = hypot(maxX - minX, maxY - minY)
        val gap = hypot(points.last().x - points.first().x, points.last().y - points.first().y)
        return gap <= CLOSE_FRACTION * diagonal * scale
    }

    /** True when every sample sits on the fitted rim: the mean deviation is small *and* none is wild. */
    private fun onRim(
        points: List<StrokePoint>,
        cx: Double,
        cy: Double,
        a: Double,
        b: Double,
        theta: Double,
        scale: Double,
    ): Boolean {
        val cosT = cos(theta)
        val sinT = sin(theta)
        var sum = 0.0
        var worst = 0.0
        for (p in points) {
            val dx = p.x - cx
            val dy = p.y - cy
            val u = dx * cosT + dy * sinT
            val v = -dx * sinT + dy * cosT
            val residual = abs((u / a) * (u / a) + (v / b) * (v / b) - 1)
            sum += residual
            if (residual > worst) worst = residual
        }
        return sum / points.size <= MAX_MEAN_SCORE * scale && worst <= MAX_SCORE * scale
    }

    /** The fitted ellipse, sampled all the way round and closed. */
    private fun ellipse(
        cx: Double,
        cy: Double,
        a: Double,
        b: Double,
        theta: Double,
        widthPt: Double,
    ): List<StrokePoint> {
        val samples = maxOf(MIN_SAMPLES, (2 * (a + b)).toInt())
        val cosT = cos(theta)
        val sinT = sin(theta)
        return (0..samples).map { i ->
            val t = 2 * PI * i / samples
            val u = a * cos(t)
            val v = b * sin(t)
            StrokePoint(cx + u * cosT - v * sinT, cy + u * sinT + v * cosT, widthPt)
        }
    }
}
