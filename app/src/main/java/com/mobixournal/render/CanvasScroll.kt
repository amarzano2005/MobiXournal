/**
 * The canvas's **scrolling**: the two-finger pan and its pinch, the glide a released pan leaves behind,
 * and the auto-scroll that keeps a dragged selection, resize, vertex, vertical-space reflow or marquee
 * moving when the pointer reaches an edge band.
 *
 * Edge auto-scroll arithmetic (quadratic ramp, chrome-safe viewport, diagonal speed normalization,
 * exponential ease-in/ease-out, overshoot boost, and arm delay) lives in the shared [EdgeAutoScroll]
 * engine in `mobix-core` so Android and Windows Desktop share one physical feel.
 */
package com.mobixournal.render

import kotlin.math.abs

/**
 * The four things scrolling asks of the momentum driver — an interface so that this object, and the
 * loop inside it, can be driven on the JVM with no `Context`, no choreographer and no glide.
 */
internal interface ScrollMomentum {
    /** Forget the release the previous gesture left behind. */
    fun clearRelease()

    /** Adopt a new position as the velocity sample's origin (a finger arrived or left). */
    fun rebaseline(timeMs: Long, x: Float, y: Float)

    /** Feed one frame's focus to the velocity estimate. */
    fun track(timeMs: Long, x: Float, y: Float)

    /** Start the glide with the tracked velocity and the pan gain. */
    fun launch(panSensitivity: Float)
}

internal class ScrollGesture(
    /** Move the viewport by a pan delta (view px); false when it is already pinned at a bound. */
    private val scrollBy: (Float, Float) -> Boolean,
    /** Zoom by [factor] about ([focusX], [focusY]) — the pinch. */
    private val zoomAbout: (Float, Float, Float) -> Unit,
    /** The glide a released pan leaves behind. */
    private val momentum: ScrollMomentum,
    /** The pan gain from Settings: 1 tracks the finger, <1 slower, >1 faster, 0 freezes the page. */
    private val panSensitivity: () -> Float,
    /** The platform touch slop (px) — how far a span must change to count as a pinch. */
    private val touchSlopPx: () -> Float,
    /** Legacy edge band hook kept for call-site clarity; [edgeConfig] owns the shared band width. */
    private val edgePx: () -> Float,
    /** Legacy per-frame step hook kept for call-site clarity; [edgeConfig] owns the shared speed. */
    private val stepPx: () -> Float,
    private val viewWidth: () -> Int,
    private val viewHeight: () -> Int,
    /** Re-apply the live drag at a view position, so it rides the scrolling sheet. */
    private val dragAt: (Float, Float) -> Unit,
    private val render: () -> Unit,
    /** Schedule [autoScrollFrame] for the next frame — the view's choreographer callback. */
    private val postFrame: () -> Unit,
    /** Drop a scheduled frame (the drag left the band, or the gesture ended). */
    private val removeFrame: () -> Unit,
    private val delayMs: Long = EdgeScrollConfig.DEFAULT_ARM_DELAY_MS,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val safeLeftPx: () -> Float = { 0f },
    private val safeTopPx: () -> Float = { 0f },
    private val safeRightPx: () -> Float = { 0f },
    private val safeBottomPx: () -> Float = { 0f },
    private val density: () -> Float = { 1f },
    private val edgeConfig: EdgeScrollConfig = EdgeScrollConfig(armDelayMs = delayMs),
    /** Optional per-axis scroll callback returning `(movedX, movedY)` so pinned axes stop independently. */
    private val scrollAxis: ((Float, Float) -> Pair<Boolean, Boolean>)? = null,
) {

    /**
     * True from the moment a pan begins until the gesture ends — what the overlays read to know a
     * two-finger gesture is in flight (a stroking pen and a panning hand never coexist).
     */
    var active = false
        set(value) {
            field = value
            if (!value) pinching = false
        }

    /** True once a two-finger gesture has changed span, so rasters/tiles hold a stand-in until lift. */
    var pinching = false
        private set

    /** Mean pointer position of the previous frame, in view px — the delta's origin. */
    var lastFocusX = 0f
        private set
    var lastFocusY = 0f
        private set

    /** Mean span of the previous frame (0 for one finger); its change is the pinch. */
    var lastSpan = 0f
        private set

    /** Where the active drag pointer was last seen, in view px — auto-scroll re-applies here. */
    var dragX = 0f
        private set
    var dragY = 0f
        private set

    private val edgeScroll = EdgeAutoScroll(edgeConfig)
    private var edgeActive = false
    private var posted = false
    private var lastFrameTimeMs = 0L

    /**
     * A pan has begun: take the baselines, and drop the release the momentum would otherwise carry from
     * the previous gesture (a new pan must not inherit the old one's velocity).
     */
    fun begin(focusX: Float, focusY: Float, span: Float, timeMs: Long) {
        active = true
        pinching = false
        lastFocusX = focusX
        lastFocusY = focusY
        lastSpan = span
        momentum.clearRelease()
        momentum.rebaseline(timeMs, focusX, focusY)
    }

    /**
     * One frame of the pan. [holdForGesture] is true while the gesture is still a candidate for a
     * two-/three-finger tap: nothing moves (only the baseline advances) unless a span change has already
     * made the gesture a pinch, in which case it never could have been a tap.
     */
    fun move(focusX: Float, focusY: Float, span: Float, timeMs: Long, holdForGesture: Boolean) {
        val spanChanged = lastSpan > 0f && abs(span - lastSpan) > touchSlopPx()
        if (holdForGesture && !spanChanged) {
            lastFocusX = focusX
            lastFocusY = focusY
            lastSpan = span
            return
        }
        val gain = panSensitivity()
        scrollBy((lastFocusX - focusX) * gain, (lastFocusY - focusY) * gain)
        lastFocusX = focusX
        lastFocusY = focusY
        if (lastSpan > DrawingSurfaceDefaults.PINCH_MIN_SPAN_PX &&
            span > DrawingSurfaceDefaults.PINCH_MIN_SPAN_PX
        ) {
            pinching = true
            zoomAbout(focusX, focusY, span / lastSpan)
        }
        lastSpan = span
        momentum.track(timeMs, focusX, focusY)
        render()
    }

    /** Hand the pan's velocity to the glide once the gesture is over. */
    fun glide() {
        momentum.launch(panSensitivity())
    }

    /** Re-baseline the span after a finger leaves, so the drop is not read as a pinch-out. */
    fun rebaseSpan() {
        lastSpan = 0f
        pinching = false
    }

    /** Adopt the remaining pointers' focus after one lifts, without treating the jump as a pan. */
    fun rebaseFocus(focusX: Float, focusY: Float, timeMs: Long) {
        lastFocusX = focusX
        lastFocusY = focusY
        momentum.rebaseline(timeMs, focusX, focusY)
    }

    // --- drag auto-scroll: shared EdgeAutoScroll driven by the view's choreographer --------------

    /** Record the start of a drag so the hold delay arms only when pressing already inside an edge band. */
    fun beginEdgeDrag(viewX: Float, viewY: Float) {
        dragX = viewX
        dragY = viewY
        lastFrameTimeMs = 0L
        edgeScroll.begin(viewX, viewY, edgeViewport())
    }

    /**
     * Update the active drag's pointer position ([viewX], [viewY]) in view px.
     * Auto-scroll starts when entering an edge band and keeps running through ease-out after leaving.
     */
    fun updateDrag(viewX: Float, viewY: Float) {
        dragX = viewX
        dragY = viewY
        val vp = edgeViewport()
        val inBand = edgeScroll.inTriggerBand(viewX, viewY, vp)
        if (inBand || edgeScroll.isMoving) {
            if (!edgeActive) {
                edgeActive = true
                lastFrameTimeMs = 0L
            }
            postAutoScroll()
        } else if (edgeActive) {
            stopAutoScroll()
        }
    }

    /** Stop the auto-scroll repeat and clear inertia (a released/cancelled gesture or settled brake). */
    fun stopAutoScroll() {
        edgeActive = false
        lastFrameTimeMs = 0L
        edgeScroll.reset()
        if (posted) {
            removeFrame()
            posted = false
        }
    }

    /**
     * One auto-scroll frame: advances the shared [EdgeAutoScroll] controller for elapsed `dt`,
     * scrolls the viewport, stops pinned axes cleanly, re-applies the active drag, and reposts while active.
     */
    fun autoScrollFrame() {
        posted = false
        if (!edgeActive) return
        val now = nowMs()
        val dtMs = if (lastFrameTimeMs == 0L) {
            16f
        } else {
            (now - lastFrameTimeMs).toFloat().coerceIn(edgeConfig.minTickMs, edgeConfig.maxTickMs)
        }
        lastFrameTimeMs = now
        val vp = edgeViewport()
        val delta = edgeScroll.step(dtMs, dragX, dragY, vp)
        if (delta.dxPx != 0f || delta.dyPx != 0f) {
            val (movedX, movedY) = scrollAxis?.invoke(delta.dxPx, delta.dyPx) ?: run {
                val moved = scrollBy(delta.dxPx, delta.dyPx)
                (moved && delta.dxPx != 0f) to (moved && delta.dyPx != 0f)
            }
            edgeScroll.notifyClamped(movedX, movedY)
            if (movedX || movedY) {
                dragAt(dragX, dragY)
            }
        }
        if (delta.active && (edgeScroll.isMoving || edgeScroll.inTriggerBand(dragX, dragY, vp))) {
            postAutoScroll()
        } else {
            stopAutoScroll()
        }
    }

    private fun edgeViewport(): EdgeScrollViewport {
        val left = safeLeftPx().coerceIn(0f, viewWidth().toFloat().coerceAtLeast(0f))
        val top = safeTopPx().coerceIn(0f, viewHeight().toFloat().coerceAtLeast(0f))
        val right = (viewWidth() - safeRightPx()).coerceAtLeast(left)
        val bottom = (viewHeight() - safeBottomPx()).coerceAtLeast(top)
        return EdgeScrollViewport(left, top, right, bottom, density())
    }

    private fun postAutoScroll() {
        if (posted) return
        posted = true
        postFrame()
    }
}
