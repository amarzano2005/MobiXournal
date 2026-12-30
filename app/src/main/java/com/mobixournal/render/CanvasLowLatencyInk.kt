package com.mobixournal.render

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.view.MotionEvent
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import androidx.input.motionprediction.MotionEventPredictor
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Immutable snapshot handed to the front-buffered render thread for one live stroke frame. */
internal data class FrontInkFrame(
    val strokeKey: Any,
    val realPoints: List<StrokePoint>,
    val predictedTail: List<StrokePoint>,
    val tool: Tool,
    val colorArgb: Int,
    val lineStyle: LineStyle,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
)

/**
 * API 29+ transparent front-buffered overlay backed by [CanvasFrontBufferedRenderer].
 *
 * Only transient live opaque freehand pen strokes are painted here; `onDrawMultiBufferedLayer`
 * always clears to transparent because [DrawingSurfaceView]'s own `SurfaceHolder` and [InkCache]
 * own all committed document rendering underneath.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private class FrontBufferedInkOverlay(surfaceView: SurfaceView) {
    private val latestFrame = AtomicReference<FrontInkFrame?>(null)
    private val generation = AtomicInteger(0)
    private val strokePainter = StrokePainter(pathCache = null)
    private val tailPainter = StrokePainter(pathCache = null)

    private val callback = object : CanvasFrontBufferedRenderer.Callback<Int> {
        override fun onDrawFrontBufferedLayer(
            canvas: Canvas,
            bufferWidth: Int,
            bufferHeight: Int,
            param: Int,
        ) {
            canvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
            val frame = latestFrame.get() ?: return
            val (drawReal, drawTail) = PredictedInkFilter.buildRenderSegments(
                frame.realPoints,
                frame.predictedTail,
                frame.tool,
            )
            if (drawReal.size >= 2) {
                strokePainter.draw(
                    canvas,
                    drawReal,
                    frame.tool,
                    frame.colorArgb,
                    frame.scale,
                    frame.offsetX,
                    frame.offsetY,
                    frame.lineStyle,
                    appendOnly = true,
                    draftKey = frame.strokeKey,
                )
            }
            if (drawTail.size >= 2) {
                tailPainter.draw(
                    canvas,
                    drawTail,
                    frame.tool,
                    frame.colorArgb,
                    frame.scale,
                    frame.offsetX,
                    frame.offsetY,
                    frame.lineStyle,
                    appendOnly = false,
                )
            }
        }

        override fun onDrawMultiBufferedLayer(
            canvas: Canvas,
            bufferWidth: Int,
            bufferHeight: Int,
            params: Collection<Int>,
        ) {
            canvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
        }
    }

    private val renderer = CanvasFrontBufferedRenderer(surfaceView, callback)

    fun isValid(): Boolean = renderer.isValid()

    fun render(frame: FrontInkFrame) {
        if (!renderer.isValid()) return
        latestFrame.set(frame)
        renderer.renderFrontBufferedLayer(generation.incrementAndGet())
    }

    fun cancel() {
        latestFrame.set(null)
        if (renderer.isValid()) renderer.cancel()
    }

    fun release() {
        latestFrame.set(null)
        if (renderer.isValid()) renderer.release(cancelPending = true)
    }
}

/**
 * Owns visual-only motion prediction ([MotionEventPredictor]) and optional API 29+ front-buffered
 * rendering for [DrawingSurfaceView]. Falls back cleanly on API 26–28, highlighters, translucent
 * ink, shapes, splines, and hold-to-snap previews.
 */
internal class CanvasLowLatencyInk(view: SurfaceView) {
    private val predictor: MotionEventPredictor? =
        runCatching { MotionEventPredictor.newInstance(view) }.getOrNull()

    private val frontOverlay: FrontBufferedInkOverlay? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { FrontBufferedInkOverlay(view) }.getOrNull()
        } else {
            null
        }

    private val handoff = LowLatencyHandoffState()
    private var strokeKey: Any = Any()

    /** Latest visual-only predicted tip continuation in page pt (never persisted). */
    var predictedTail: List<StrokePoint> = emptyList()
        private set

    /** Main-thread painter for the predicted tail on the fallback path (keeps draft taper intact). */
    val fallbackTailPainter = StrokePainter(pathCache = null)

    val frontActive: Boolean get() = handoff.frontActive

    fun recordMotion(event: MotionEvent) {
        predictor?.record(event)
    }

    fun beginStroke(
        tool: Tool,
        colorArgb: Int,
        shapeActive: Boolean,
        splineMode: Boolean,
        points: List<StrokePoint>?,
        box: PageBox,
        scrollX: Float,
        scrollY: Float,
        lineStyle: LineStyle,
    ) {
        predictedTail = emptyList()
        strokeKey = Any()
        val overlay = frontOverlay?.takeIf { it.isValid() }
        val useFront = PredictedInkFilter.canUseFrontBuffer(
            tool = tool,
            colorArgb = colorArgb,
            shapeActive = shapeActive,
            splineMode = splineMode,
            holdSnapped = false,
            rendererReady = overlay != null,
        )
        if (handoff.onStrokeStart(useFront)) overlay?.cancel()
        if (useFront && overlay != null && !points.isNullOrEmpty()) {
            overlay.render(
                FrontInkFrame(
                    strokeKey = strokeKey,
                    realPoints = ArrayList(points),
                    predictedTail = emptyList(),
                    tool = tool,
                    colorArgb = colorArgb,
                    lineStyle = lineStyle,
                    scale = box.scale,
                    offsetX = box.leftPx - scrollX,
                    offsetY = box.topPx - scrollY,
                ),
            )
        }
    }

    /**
     * Update the active stroke with a visual-only predicted tail.
     * Returns true when rendered to the front buffer (main surface repaint is not needed).
     */
    fun updateStroke(
        pointerId: Int,
        lastPoint: StrokePoint,
        points: List<StrokePoint>,
        tool: Tool,
        colorArgb: Int,
        lineStyle: LineStyle,
        box: PageBox,
        scrollX: Float,
        scrollY: Float,
        density: Float,
        project: (Double, Double) -> Pair<Double, Double>,
    ): Boolean {
        val tail = predictTail(pointerId, lastPoint, box, scrollX, scrollY, density, project)
        predictedTail = tail
        if (!handoff.frontActive) return false
        val overlay = frontOverlay?.takeIf { it.isValid() }
        if (overlay == null) {
            handoff.onCancelFront()
            return false
        }
        overlay.render(
            FrontInkFrame(
                strokeKey = strokeKey,
                realPoints = ArrayList(points),
                predictedTail = tail,
                tool = tool,
                colorArgb = colorArgb,
                lineStyle = lineStyle,
                scale = box.scale,
                offsetX = box.leftPx - scrollX,
                offsetY = box.topPx - scrollY,
            ),
        )
        return true
    }

    fun deferDismissUntilPaint() {
        predictedTail = emptyList()
        handoff.onCommitStroke()
    }

    fun onMainFramePosted() {
        if (handoff.onMainFramePosted()) {
            frontOverlay?.cancel()
        }
    }

    fun cancelFront() {
        predictedTail = emptyList()
        if (handoff.onCancelFront()) {
            frontOverlay?.cancel()
        }
    }

    fun release() {
        predictedTail = emptyList()
        handoff.onCancelFront()
        frontOverlay?.release()
    }

    private fun predictTail(
        pointerId: Int,
        lastPoint: StrokePoint,
        box: PageBox,
        scrollX: Float,
        scrollY: Float,
        density: Float,
        project: (Double, Double) -> Pair<Double, Double>,
    ): List<StrokePoint> {
        val predicted = predictor?.predict() ?: return emptyList()
        try {
            val idx = if (pointerId >= 0) predicted.findPointerIndex(pointerId) else 0
            if (idx < 0) return emptyList()
            val history = predicted.historySize
            val candidates = ArrayList<Pair<Float, Float>>(history + 1)
            for (h in 0 until history) {
                candidates += predicted.getHistoricalX(idx, h) to predicted.getHistoricalY(idx, h)
            }
            candidates += predicted.getX(idx) to predicted.getY(idx)
            return PredictedInkFilter.filter(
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

internal fun DrawingSurfaceView.onLowLatencyStrokeStart(box: PageBox) {
    lowLatency.beginStroke(
        tool = tool,
        colorArgb = strokeColor(),
        shapeActive = shapeDraft.active,
        splineMode = splineMode,
        points = ink.current,
        box = box,
        scrollX = scrollX,
        scrollY = scrollY,
        lineStyle = currentLineStyle,
    )
}

internal fun DrawingSurfaceView.onLowLatencyStrokeMove(box: PageBox, points: List<StrokePoint>) {
    if (holdSnap.preview(points.size) != null || holdSnap.guide(points.size) != null) {
        lowLatency.cancelFront()
        render()
        return
    }
    val last = points.lastOrNull() ?: return
    val handled = lowLatency.updateStroke(
        pointerId = session.pointerId,
        lastPoint = last,
        points = points,
        tool = tool,
        colorArgb = strokeColor(),
        lineStyle = currentLineStyle,
        box = box,
        scrollX = scrollX,
        scrollY = scrollY,
        density = resources.displayMetrics.density,
        project = { x, y -> guided(box, x, y) },
    )
    if (!handled) render()
}

internal fun DrawingSurfaceView.drawLiveStrokeWithPrediction(
    canvas: Canvas,
    box: PageBox,
    pts: List<StrokePoint>,
    isPreview: Boolean,
) {
    if (!isPreview && lowLatency.frontActive) return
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
