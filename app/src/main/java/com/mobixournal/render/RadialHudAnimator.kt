package com.mobixournal.render

import android.view.Choreographer
import com.mobixournal.design.MotionTokens
import java.util.WeakHashMap

/**
 * Choreographer-paced open/close scale & alpha animator for the pen-tip radial HUD.
 *
 * Keeps a snapshot of the closing [HudState] so releasing a slot commits immediately while the ring
 * fades cleanly back out over [MotionTokens.Canvas.RADIAL_HUD_CLOSE_MS]. Stored in a [WeakHashMap]
 * so [DrawingSurfaceView] stays at its recorded legacy line ceiling.
 */
internal class RadialHudAnimator(private val view: DrawingSurfaceView) {

    private var active = false
    private var opening = true
    private var startProgress = 0f
    private var startNanos = 0L
    private var durationNanos = 0L
    var progress: Float = 1f
        private set
    var closingHud: HudState? = null
        private set

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        onFrame(frameTimeNanos)
    }

    fun startOpen() {
        cancelCallback()
        closingHud = null
        if (isCanvasReducedMotion(view)) {
            active = false
            progress = 1f
            view.render()
            return
        }
        active = true
        opening = true
        startProgress = progress.coerceIn(0f, 1f).let { if (it >= 0.99f) 0f else it }
        progress = startProgress
        startNanos = 0L
        durationNanos = MotionTokens.Canvas.RADIAL_HUD_OPEN_MS * 1_000_000L
        view.choreographer.postFrameCallback(frameCallback)
        view.render()
    }

    fun startClose(snapshot: HudState) {
        cancelCallback()
        if (isCanvasReducedMotion(view)) {
            active = false
            closingHud = null
            progress = 0f
            view.render()
            return
        }
        active = true
        opening = false
        closingHud = snapshot
        startProgress = progress.coerceIn(0f, 1f)
        startNanos = 0L
        durationNanos = MotionTokens.Canvas.RADIAL_HUD_CLOSE_MS * 1_000_000L
        view.choreographer.postFrameCallback(frameCallback)
        view.render()
    }

    fun cancel() {
        cancelCallback()
        active = false
        closingHud = null
    }

    private fun cancelCallback() {
        if (!active) return
        view.choreographer.removeFrameCallback(frameCallback)
    }

    private fun onFrame(frameTimeNanos: Long) {
        if (!active) return
        if (startNanos == 0L) startNanos = frameTimeNanos
        val elapsed = (frameTimeNanos - startNanos).coerceAtLeast(0L)
        val fraction = (elapsed.toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
        val eased = MotionTokens.easeOutCubic(fraction)
        progress = if (opening) {
            startProgress + (1f - startProgress) * eased
        } else {
            startProgress * (1f - eased)
        }
        if (fraction >= 1f) {
            active = false
            if (!opening) closingHud = null
        } else {
            view.choreographer.postFrameCallback(frameCallback)
        }
        view.render()
    }
}

private val hudAnimators = WeakHashMap<DrawingSurfaceView, RadialHudAnimator>()

internal fun DrawingSurfaceView.radialHudAnimator(): RadialHudAnimator =
    hudAnimators.getOrPut(this) { RadialHudAnimator(this) }

internal fun DrawingSurfaceView.existingRadialHudAnimator(): RadialHudAnimator? =
    hudAnimators[this]

internal fun DrawingSurfaceView.clearRadialHudAnimator() {
    hudAnimators.remove(this)?.cancel()
}
