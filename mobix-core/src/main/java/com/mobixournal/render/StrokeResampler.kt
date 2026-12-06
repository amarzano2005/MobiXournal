package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.hypot

/**
 * Uniform arc-length resampler for curve and conic recognisers.
 *
 * Raw stylus input accumulates samples wherever the hand pauses or slows down, biasing
 * covariance-based ellipse and algebraic circle fits toward slow segments. Resampling
 * by cumulative arc length guarantees that every geometric fit sees the **shape** of the
 * ink rather than the speed of the hand.
 */
internal object StrokeResampler {

    /** Target sample count used by conic and arc recognisers. */
    const val DEFAULT_SAMPLES = 64

    private const val MIN_SAMPLES = 16
    private const val MAX_SAMPLES = 128
    private const val MIN_ARC_LENGTH = 1e-9

    /**
     * Returns [count] points (clamped to [MIN_SAMPLES]..[MAX_SAMPLES]) spaced uniformly along
     * the polyline arc length of [points], preserving the original endpoints exactly.
     */
    fun resample(points: List<StrokePoint>, count: Int = DEFAULT_SAMPLES): List<StrokePoint> {
        if (points.size < 2) return points
        val cum = DoubleArray(points.size)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            cum[i] = cum[i - 1] + hypot(curr.x - prev.x, curr.y - prev.y)
        }
        val total = cum.last()
        if (total <= MIN_ARC_LENGTH) return points

        val target = count.coerceIn(MIN_SAMPLES, MAX_SAMPLES)
        val out = ArrayList<StrokePoint>(target)
        out += points.first()
        var seg = 0
        for (k in 1 until target - 1) {
            val dist = total * k / (target - 1)
            while (seg < cum.size - 2 && cum[seg + 1] < dist) seg++
            val a = points[seg]
            val b = points[seg + 1]
            val span = cum[seg + 1] - cum[seg]
            val t = if (span <= MIN_ARC_LENGTH) 0.0 else ((dist - cum[seg]) / span).coerceIn(0.0, 1.0)
            out += StrokePoint(
                x = a.x + (b.x - a.x) * t,
                y = a.y + (b.y - a.y) * t,
                width = a.width + (b.width - a.width) * t,
            )
        }
        out += points.last()
        return out
    }
}
