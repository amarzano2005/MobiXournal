package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import kotlin.math.hypot

/**
 * Pure filtering and segment rules for Android visual-only stylus prediction.
 *
 * Predicted tip points never enter the stored stroke or undo history, and are clamped in both step
 * distance and total reach so a sharp reversal cannot overshoot across the sheet. Keeping this
 * logic Android-free lets [PredictedInkFilterTest] pin every rule on the JVM.
 */
internal object PredictedInkFilter {
    const val MAX_POINTS = 4
    const val MAX_STEP_DP = 48f
    const val MAX_TOTAL_DP = 64f
    const val MIN_STEP_PX = 0.5f

    /**
     * Convert raw predicted view-pixel candidates into bounded, guide-projected [StrokePoint]s
     * continuing from [lastPoint].
     */
    fun filter(
        lastPoint: StrokePoint,
        candidatesPx: List<Pair<Float, Float>>,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        density: Float,
        project: (Double, Double) -> Pair<Double, Double> = { x, y -> x to y },
    ): List<StrokePoint> {
        if (candidatesPx.isEmpty() || scale <= 0f || !scale.isFinite() || density <= 0f || !density.isFinite()) {
            return emptyList()
        }
        val maxStepPx = MAX_STEP_DP * density
        val maxTotalPx = MAX_TOTAL_DP * density
        var prevVx = offsetX + (lastPoint.x * scale).toFloat()
        var prevVy = offsetY + (lastPoint.y * scale).toFloat()
        if (!prevVx.isFinite() || !prevVy.isFinite()) return emptyList()
        var total = 0f
        val out = ArrayList<StrokePoint>(minOf(candidatesPx.size, MAX_POINTS))
        for ((vx, vy) in candidatesPx) {
            if (!vx.isFinite() || !vy.isFinite()) break
            val step = hypot(vx - prevVx, vy - prevVy)
            if (step < MIN_STEP_PX) continue
            if (step > maxStepPx) break
            if (total + step > maxTotalPx) break
            val ptX = (vx - offsetX) / scale.toDouble()
            val ptY = (vy - offsetY) / scale.toDouble()
            val (gx, gy) = project(ptX, ptY)
            if (!gx.isFinite() || !gy.isFinite()) break
            out += StrokePoint(gx, gy, lastPoint.width)
            prevVx = vx
            prevVy = vy
            total += step
            if (out.size >= MAX_POINTS) break
        }
        return out
    }

    /**
     * Split a live stroke into the real segment (expanding a stationary tap into a visible dot) and
     * the predicted continuation anchored at the last real sample.
     */
    fun buildRenderSegments(
        realPoints: List<StrokePoint>,
        predictedTail: List<StrokePoint>,
        tool: Tool,
    ): Pair<List<StrokePoint>, List<StrokePoint>> {
        val drawReal = if (realPoints.size == 1) InkGeometry.ensureDotPoints(realPoints, tool) else realPoints
        val drawTail = if (predictedTail.isNotEmpty() && realPoints.isNotEmpty()) {
            ArrayList<StrokePoint>(predictedTail.size + 1).apply {
                add(realPoints.last())
                addAll(predictedTail)
            }
        } else {
            emptyList()
        }
        return drawReal to drawTail
    }
}
