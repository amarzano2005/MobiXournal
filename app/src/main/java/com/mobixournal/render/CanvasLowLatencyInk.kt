package com.mobixournal.render

import android.graphics.Canvas
import android.view.MotionEvent
import android.view.SurfaceView
import androidx.input.motionprediction.MotionEventPredictor
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool

/**
 * Owns visual-only stylus motion prediction ([MotionEventPredictor]) for [DrawingSurfaceView].
 *
 * Predicted tip points paint directly onto the main hardware-accelerated `SurfaceView` canvas
 * alongside the real draft so stroke commit is a single atomic buffer swap — never a separate
 * child `SurfaceControl` whose hide/show toggles HWC or blinks between buffers.
 */
internal class CanvasLowLatencyInk(view: SurfaceView) {
    private val predictor: MotionEventPredictor? =
        runCatching { MotionEventPredictor.newInstance(view) }.getOrNull()

    /** Latest visual-only predicted tip continuation in page pt (never persisted). */
    var predictedTail: List<StrokePoint> = emptyList()
        private set

    /** Main-thread painter for the predicted tail (keeps draft `IncrementalTaper` intact). */
    val fallbackTailPainter = StrokePainter(pathCache = null)

    fun recordMotion(event: MotionEvent) {
        predictor?.record(event)
    }

    fun clearPrediction() {
        predictedTail = emptyList()
    }

    fun updatePrediction(
        pointerId: Int,
        lastPoint: StrokePoint,
        box: PageBox,
        scrollX: Float,
        scrollY: Float,
        density: Float,
        project: (Double, Double) -> Pair<Double, Double>,
    ) {
        val predicted = predictor?.predict() ?: run {
            predictedTail = emptyList()
            return
        }
        try {
            val idx = if (pointerId >= 0) predicted.findPointerIndex(pointerId) else 0
            if (idx < 0) {
                predictedTail = emptyList()
                return
            }
            val history = predicted.historySize
            val candidates = ArrayList<Pair<Float, Float>>(history + 1)
            for (h in 0 until history) {
                candidates += predicted.getHistoricalX(idx, h) to predicted.getHistoricalY(idx, h)
            }
            candidates += predicted.getX(idx) to predicted.getY(idx)
            predictedTail = PredictedInkFilter.filter(
                lastPoint = lastPoint,
                candidatesPx = candidates,
                scale = box.scale,
                offsetX = box.leftPx - scrollX,
                offsetY = box.topPx - scrollY,
                density = density,
                project = project,
            )
        } finally {
            predicted.recycle()
        }
    }
}

internal fun DrawingSurfaceView.onLowLatencyStrokeStart() {
    lowLatency.clearPrediction()
}

internal fun DrawingSurfaceView.onLowLatencyStrokeMove(box: PageBox, points: List<StrokePoint>) {
    if (holdSnap.preview(points.size) != null || holdSnap.guide(points.size) != null) {
        lowLatency.clearPrediction()
        render()
        return
    }
    val last = points.lastOrNull() ?: return
    lowLatency.updatePrediction(
        pointerId = session.pointerId,
        lastPoint = last,
        box = box,
        scrollX = scrollX,
        scrollY = scrollY,
        density = resources.displayMetrics.density,
        project = { x, y -> guided(box, x, y) },
    )
    render()
}

internal fun DrawingSurfaceView.drawLiveStrokeWithPrediction(
    canvas: Canvas,
    box: PageBox,
    pts: List<StrokePoint>,
    isPreview: Boolean,
) {
    val color = strokeColor()
    val ox = box.leftPx - scrollX
    val oy = box.topPx - scrollY
    val tail = if (!isPreview && !shapeDraft.active) lowLatency.predictedTail else emptyList()
    if (tail.isNotEmpty() && pts.isNotEmpty()) {
        // Keep translucent/multiply ink in a single pass so alpha never stacks at the join.
        if (tool == Tool.HIGHLIGHTER || (color ushr 24) != 0xFF) {
            val combined = ArrayList<StrokePoint>(pts.size + tail.size).apply {
                addAll(pts)
                addAll(tail)
            }
            draftStrokePainter.draw(canvas, combined, tool, color, box.scale, ox, oy, currentLineStyle, appendOnly = false)
        } else {
            draftStrokePainter.draw(canvas, pts, tool, color, box.scale, ox, oy, currentLineStyle, appendOnly = true)
            val tailSeg = ArrayList<StrokePoint>(tail.size + 1).apply {
                add(pts.last())
                addAll(tail)
            }
            lowLatency.fallbackTailPainter.draw(canvas, tailSeg, tool, color, box.scale, ox, oy, currentLineStyle, appendOnly = false)
        }
        return
    }
    draftStrokePainter.draw(canvas, pts, tool, color, box.scale, ox, oy, currentLineStyle, appendOnly = !isPreview)
}
