package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.hypot

/** Timestamped ink sample in page coordinates for kinematic tip prediction. */
data class TimedInkSample(
    val x: Double,
    val y: Double,
    val width: Double,
    val timeMs: Long,
)

/**
 * Pure, visual-only kinematic stylus predictor for shells without a platform motion predictor.
 *
 * Uses only relative timestamp deltas between recent samples (never wall-clock time) so mixed
 * input clocks cannot skew or stale-lock velocity. Sharp turns, slow motion, equal-timestamp
 * synthetic dwell vertices, and pauses suppress prediction cleanly.
 */
object StrokePredictor {
    const val HORIZON_MS = 12.0
    const val MAX_WINDOW_MS = 32L
    const val MIN_DT_MS = 1L
    const val MAX_GAP_MS = 45L
    const val MIN_SPEED_DP_PER_S = 40.0
    const val MIN_COS_ANGLE = 0.70
    const val FULL_COS_ANGLE = 0.95
    const val MAX_STEP_DP = 16.0
    const val MAX_TOTAL_DP = 24.0
    const val DAMPING = 0.85

    /**
     * Predict up to two damped visual-only tip points continuing from [samples].last().
     * Returns an empty list whenever motion is insufficient, stale, curved too sharply, or invalid.
     */
    fun predict(
        samples: List<TimedInkSample>,
        pxPerPt: Float,
        density: Float,
        horizonMs: Double = HORIZON_MS,
    ): List<StrokePoint> {
        if (samples.size < 3 || !pxPerPt.isFinite() || pxPerPt <= 0f ||
            !density.isFinite() || density <= 0f || !horizonMs.isFinite() || horizonMs <= 0.0
        ) {
            return emptyList()
        }
        val last = samples.last()
        val prev = samples[samples.lastIndex - 1]
        val lastDt = last.timeMs - prev.timeMs
        if (lastDt < MIN_DT_MS || lastDt > MAX_GAP_MS) return emptyList()

        val turnCos = turnCosine(samples) ?: return emptyList()
        if (turnCos < MIN_COS_ANGLE) return emptyList()
        val angleScale = ((turnCos - MIN_COS_ANGLE) / (FULL_COS_ANGLE - MIN_COS_ANGLE)).coerceIn(0.0, 1.0)
        val effectiveHorizon = horizonMs * angleScale
        if (effectiveHorizon <= 0.0) return emptyList()

        val (vx, vy) = weightedVelocity(samples) ?: return emptyList()
        val speedPtPerMs = hypot(vx, vy)
        val speedDpPerS = speedPtPerMs * pxPerPt / density * 1000.0
        if (!speedDpPerS.isFinite() || speedDpPerS < MIN_SPEED_DP_PER_S) return emptyList()

        val maxStepPt = MAX_STEP_DP * density / pxPerPt
        val maxTotalPt = MAX_TOTAL_DP * density / pxPerPt
        val step1Dt = effectiveHorizon * 0.5
        val step2Dt = step1Dt * DAMPING

        val out = ArrayList<StrokePoint>(2)
        var curX = last.x
        var curY = last.y
        var total = 0.0
        for (dt in doubleArrayOf(step1Dt, step2Dt)) {
            var dx = vx * dt
            var dy = vy * dt
            var step = hypot(dx, dy)
            if (!step.isFinite() || step <= 0.0) break
            if (step > maxStepPt) {
                val s = maxStepPt / step
                dx *= s
                dy *= s
                step = maxStepPt
            }
            if (total + step > maxTotalPt) {
                val remain = maxTotalPt - total
                if (remain <= 0.0) break
                val s = remain / step
                dx *= s
                dy *= s
                step = remain
            }
            curX += dx
            curY += dy
            total += step
            if (!curX.isFinite() || !curY.isFinite()) break
            out.add(StrokePoint(curX, curY, last.width))
        }
        return out
    }

    private fun turnCosine(samples: List<TimedInkSample>): Double? {
        val last = samples.last()
        val prev = samples[samples.lastIndex - 1]
        val dx2 = last.x - prev.x
        val dy2 = last.y - prev.y
        val len2 = hypot(dx2, dy2)
        if (!len2.isFinite() || len2 <= 1e-6) return null
        for (i in samples.lastIndex - 1 downTo 1) {
            val b = samples[i]
            val a = samples[i - 1]
            val dx1 = b.x - a.x
            val dy1 = b.y - a.y
            val len1 = hypot(dx1, dy1)
            if (len1.isFinite() && len1 > 1e-6) {
                return ((dx1 * dx2 + dy1 * dy2) / (len1 * len2)).coerceIn(-1.0, 1.0)
            }
        }
        return null
    }

    private fun weightedVelocity(samples: List<TimedInkSample>): Pair<Double, Double>? {
        val last = samples.last()
        val floor = maxOf(0, samples.size - 4)
        var sumWx = 0.0
        var sumWy = 0.0
        var sumW = 0.0
        var weight = 1.0
        for (i in samples.lastIndex downTo floor + 1) {
            val cur = samples[i]
            val prv = samples[i - 1]
            if (last.timeMs - prv.timeMs > MAX_WINDOW_MS && sumW > 0.0) break
            val dt = cur.timeMs - prv.timeMs
            if (dt < MIN_DT_MS || dt > MAX_GAP_MS) {
                if (sumW > 0.0) break
                return null
            }
            val vx = (cur.x - prv.x) / dt.toDouble()
            val vy = (cur.y - prv.y) / dt.toDouble()
            if (!vx.isFinite() || !vy.isFinite()) return null
            sumWx += vx * weight
            sumWy += vy * weight
            sumW += weight
            weight *= 0.6
        }
        if (sumW <= 0.0) return null
        return (sumWx / sumW) to (sumWy / sumW)
    }
}
