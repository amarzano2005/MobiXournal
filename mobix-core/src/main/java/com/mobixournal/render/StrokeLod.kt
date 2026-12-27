package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure zoom-aware level-of-detail simplification for dense committed strokes.
 *
 * Never mutates stored [StrokePoint] lists or changes pressure rules (`docs/stylus.md`). Above
 * [NO_SIMPLIFY_SCALE] or for short strokes (`<= 3` points), returns the exact input list unchanged.
 * Below that threshold, retains endpoints, sharp corners (turn angle >= 35 deg), meaningful width
 * transitions, and points spaced at least [minStepPx] screen pixels apart.
 */
object StrokeLod {

    /** Scale at or above which strokes are rendered with every original point untouched. */
    const val NO_SIMPLIFY_SCALE: Float = 2.0f

    /**
     * Return a simplified view of [points] suitable for rendering at [scale] screen px/pt.
     *
     * @param minStepPx minimum screen-space distance from the last kept point to retain a sample.
     * @param maxWidthDeltaPx minimum screen-space width delta from the last kept point to retain.
     * @param cornerCosThreshold cosine of the minimum turn angle (`cos(35 deg) ≈ 0.82`).
     */
    fun simplifyForScale(
        points: List<StrokePoint>,
        scale: Float,
        minStepPx: Float = 0.75f,
        maxWidthDeltaPx: Float = 0.25f,
        cornerCosThreshold: Double = 0.82,
    ): List<StrokePoint> {
        val n = points.size
        if (n <= 3 || !scale.isFinite() || scale <= 0f || scale >= NO_SIMPLIFY_SCALE) {
            return points
        }
        val out = ArrayList<StrokePoint>(n)
        var lastKept = points[0]
        out.add(lastKept)
        val scaleD = scale.toDouble()
        val minStepD = minStepPx.toDouble()
        val maxWidthD = maxWidthDeltaPx.toDouble()

        for (i in 1 until n - 1) {
            val curr = points[i]
            val distPx = hypot(curr.x - lastKept.x, curr.y - lastKept.y) * scaleD
            val widthDeltaPx = abs(curr.width - lastKept.width) * scaleD
            val keep = distPx >= minStepD ||
                widthDeltaPx >= maxWidthD ||
                isSharpCorner(lastKept, curr, points[i + 1], cornerCosThreshold)
            if (keep) {
                out.add(curr)
                lastKept = curr
            }
        }
        out.add(points[n - 1])
        return if (out.size == n) points else out
    }

    private fun isSharpCorner(
        prev: StrokePoint,
        curr: StrokePoint,
        next: StrokePoint,
        cosThreshold: Double,
    ): Boolean {
        val dx1 = curr.x - prev.x
        val dy1 = curr.y - prev.y
        val dx2 = next.x - curr.x
        val dy2 = next.y - curr.y
        val len1 = hypot(dx1, dy1)
        val len2 = hypot(dx2, dy2)
        if (len1 == 0.0 || len2 == 0.0) return false
        val dot = (dx1 * dx2 + dy1 * dy2) / (len1 * len2)
        return dot <= cosThreshold
    }
}
