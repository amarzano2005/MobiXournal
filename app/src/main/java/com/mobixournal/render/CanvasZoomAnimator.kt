package com.mobixournal.render

import android.provider.Settings
import android.view.Choreographer
import com.mobixournal.design.MotionTokens
import java.util.WeakHashMap

/**
 * Choreographer-paced smooth animator for discrete canvas zoom commands (`+`, `-`, `100%`).
 *
 * Kept in a [WeakHashMap] registry so [DrawingSurfaceView] stays at its recorded legacy line ceiling
 * while zoom animations pace through [DrawingSurfaceView.render] (never `paint()` directly).
 */
internal class CanvasZoomAnimator(private val view: DrawingSurfaceView) {

    private var active = false
    private var startZoom = 1f
    private var targetZoom = 1f
    private var startNanos = 0L
    private var durationNanos = 0L

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        onFrame(frameTimeNanos)
    }

    val pendingTargetZoom: Float
        get() = if (active) targetZoom else view.zoom

    fun animateTo(target: Float, durationMs: Int) {
        val clamped = target.coerceIn(DrawingSurfaceDefaults.MIN_ZOOM, DrawingSurfaceDefaults.MAX_ZOOM)
        val reducedMotion = isCanvasReducedMotion(view)
        if (reducedMotion || durationMs <= 0) {
            cancel()
            applyImmediate(clamped)
            return
        }
        val current = view.zoom
        if (kotlin.math.abs(current - clamped) < 0.0005f) {
            cancel()
            return
        }
        if (active) {
            view.choreographer.removeFrameCallback(frameCallback)
        }
        active = true
        startZoom = current
        targetZoom = clamped
        startNanos = 0L
        durationNanos = durationMs * 1_000_000L
        view.choreographer.postFrameCallback(frameCallback)
    }

    fun cancel() {
        if (!active) return
        active = false
        view.choreographer.removeFrameCallback(frameCallback)
    }

    private fun applyImmediate(target: Float) {
        if (!view.viewport.zoomTo(target) { view.relayout() }) return
        view.render()
        view.reportZoom(force = true)
    }

    private fun onFrame(frameTimeNanos: Long) {
        if (!active) return
        if (startNanos == 0L) startNanos = frameTimeNanos
        val elapsed = (frameTimeNanos - startNanos).coerceAtLeast(0L)
        val fraction = (elapsed.toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
        val nextZoom = if (fraction >= 1f) {
            targetZoom
        } else {
            MotionTokens.interpolateZoom(startZoom, targetZoom, fraction)
        }
        val done = fraction >= 1f
        val moved = view.viewport.zoomTo(nextZoom) { view.relayout() }
        if (moved) {
            view.render()
            view.reportZoom(force = done)
        }
        if (done || (!moved && fraction > 0f)) {
            active = false
        } else {
            view.choreographer.postFrameCallback(frameCallback)
        }
    }
}

private val zoomAnimators = WeakHashMap<DrawingSurfaceView, CanvasZoomAnimator>()

internal fun DrawingSurfaceView.zoomAnimator(): CanvasZoomAnimator =
    zoomAnimators.getOrPut(this) { CanvasZoomAnimator(this) }

internal fun DrawingSurfaceView.cancelZoomAnimation() {
    zoomAnimators[this]?.cancel()
}

internal fun DrawingSurfaceView.clearZoomAnimator() {
    zoomAnimators.remove(this)?.cancel()
}

internal fun isCanvasReducedMotion(view: DrawingSurfaceView): Boolean =
    runCatching {
        Settings.Global.getFloat(
            view.context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) <= 0f
    }.getOrDefault(false)
