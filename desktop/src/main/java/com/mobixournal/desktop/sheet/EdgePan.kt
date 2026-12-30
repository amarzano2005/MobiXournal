package com.mobixournal.desktop.sheet

import com.mobixournal.render.EdgeAutoScroll
import com.mobixournal.render.EdgeScrollConfig
import com.mobixournal.render.EdgeScrollViewport
import com.mobixournal.render.computeEdgeTargetVelocityDp
import kotlin.math.abs

/**
 * Desktop adapter around the shared [EdgeAutoScroll] engine in `mobix-core`.
 *
 * All viewport dimensions and [ChromeInset] values enter in `dp` and are converted once into screen
 * pixels via [EdgeScrollViewport.fromDp] so HiDPI scaling can never shift the right or bottom trigger
 * band inside the window. The returned viewport offset deltas invert the shared scroll-offset sign:
 * positive `offsetX` shifts the sheet right, whereas positive scroll reveals content to the right.
 */

internal const val EDGE_PAN_BAND_DP = EdgeScrollConfig.DEFAULT_BAND_DP
internal const val EDGE_PAN_UNIT_MS = 16f

/**
 * Screen-pixel viewport offset velocity per [EDGE_PAN_UNIT_MS] for a pointer at ([xPx], [yPx]) inside
 * a [viewWDp] × [viewHDp] canvas with display [density] and floating-toolbar [chrome] insets.
 */
internal fun edgePanDelta(
    xPx: Float,
    yPx: Float,
    viewWDp: Float,
    viewHDp: Float,
    density: Float = 1f,
    chrome: ChromeInset = ChromeInset.NONE,
    config: EdgeScrollConfig = EdgeScrollConfig(),
): Pair<Float, Float> {
    val safe = edgeViewportOf(viewWDp, viewHDp, density, chrome)
    val (vxDp, vyDp) = computeEdgeTargetVelocityDp(xPx, yPx, safe, config)
    val unitSec = EDGE_PAN_UNIT_MS / 1000f
    val d = safe.safeDensity
    return (-vxDp * unitSec * d) to (-vyDp * unitSec * d)
}

/** Build the shared pixel-space safe viewport from desktop `dp` layout measurements. */
internal fun edgeViewportOf(
    viewWDp: Float,
    viewHDp: Float,
    density: Float,
    chrome: ChromeInset = ChromeInset.NONE,
): EdgeScrollViewport {
    val left = chrome.left.coerceIn(0f, viewWDp.coerceAtLeast(0f))
    val top = chrome.top.coerceIn(0f, viewHDp.coerceAtLeast(0f))
    val right = (viewWDp - chrome.right).coerceAtLeast(left)
    val bottom = viewHDp.coerceAtLeast(top)
    return EdgeScrollViewport.fromDp(left, top, right, bottom, density)
}

/**
 * Desktop inertia wrapper around [EdgeAutoScroll], returning viewport offset deltas in screen pixels.
 */
internal class EdgeScroll(
    private val config: EdgeScrollConfig = EdgeScrollConfig(),
) {
    private val engine = EdgeAutoScroll(config)

    fun reset() = engine.reset()

    fun begin(xPx: Float, yPx: Float, viewWDp: Float, viewHDp: Float, density: Float = 1f, chrome: ChromeInset = ChromeInset.NONE) {
        engine.begin(xPx, yPx, edgeViewportOf(viewWDp, viewHDp, density, chrome))
    }

    fun step(
        dtMs: Float,
        xPx: Float,
        yPx: Float,
        viewWDp: Float,
        viewHDp: Float,
        density: Float = 1f,
        chrome: ChromeInset = ChromeInset.NONE,
    ): Pair<Float, Float> {
        val delta = engine.step(dtMs, xPx, yPx, edgeViewportOf(viewWDp, viewHDp, density, chrome))
        return (-delta.dxPx) to (-delta.dyPx)
    }

    fun notifyClamped(movedX: Boolean, movedY: Boolean) = engine.notifyClamped(movedX, movedY)
}

/**
 * The live view a canvas drag operates in: always reads the current [Viewport], and drives eased,
 * frame-synced edge scrolling through the shared [EdgeAutoScroll] controller.
 */
internal class DragView(
    private val viewport: () -> Viewport,
    val pageW: Float,
    val pageH: Float,
    private val viewW: Float,
    private val viewH: Float,
    private val density: Float,
    private val onViewport: (Viewport) -> Unit,
    private val chrome: ChromeInset = ChromeInset.NONE,
    private val scroll: EdgeAutoScroll = EdgeAutoScroll(),
) {
    private var lastTickNanos = 0L
    private var session: Session? = null
    private val safeViewport = edgeViewportOf(viewW, viewH, density, chrome)
    private val activeWake = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    private class Session(var x: Float, var y: Float, val onScrolled: (Float, Float) -> Unit)

    val active: Boolean get() = session != null

    suspend fun awaitActive() {
        while (session == null) activeWake.receive()
    }

    fun current(): Viewport = viewport()

    fun beginDrag(x: Float, y: Float, onScrolled: (Float, Float) -> Unit) {
        scroll.begin(x, y, safeViewport)
        lastTickNanos = 0L
        session = Session(x, y, onScrolled)
        activeWake.trySend(Unit)
    }

    fun moved(x: Float, y: Float) {
        session?.let {
            it.x = x
            it.y = y
        }
    }

    fun endDrag() {
        session = null
        scroll.reset()
    }

    fun tick(nowNanos: Long = System.nanoTime()) {
        val live = session ?: return
        if (!panAtEdge(live.x, live.y, nowNanos)) return
        live.onScrolled(live.x, live.y)
    }

    private fun panAtEdge(x: Float, y: Float, nowNanos: Long): Boolean {
        val cfg = scroll.config
        val elapsedMs = if (lastTickNanos == 0L) {
            EDGE_PAN_UNIT_MS
        } else {
            ((nowNanos - lastTickNanos) / 1_000_000.0).toFloat()
                .coerceIn(cfg.minTickMs, cfg.maxTickMs)
        }
        lastTickNanos = nowNanos
        val delta = scroll.step(elapsedMs, x, y, safeViewport)
        if (delta.dxPx == 0f && delta.dyPx == 0f) return false
        val d = safeViewport.safeDensity
        val before = current()
        val next = before.pannedBy(-delta.dxPx / d, -delta.dyPx / d, pageW, pageH, viewW, viewH, margin = PAGE_MARGIN_DP)
        val movedX = abs(next.offsetX - before.offsetX) > 1e-4f
        val movedY = abs(next.offsetY - before.offsetY) > 1e-4f
        scroll.notifyClamped(movedX, movedY)
        if (!movedX && !movedY) return false
        onViewport(next)
        return true
    }
}
