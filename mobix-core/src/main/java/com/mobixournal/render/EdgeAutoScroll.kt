package com.mobixournal.render

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Tuning parameters for [EdgeAutoScroll], expressed in density-independent units (`dp`, `dp/s`, `ms`)
 * so both Android and Windows Desktop deliver the same physical feel across screen sizes and HiDPI scales.
 */
data class EdgeScrollConfig(
    val bandDp: Float = DEFAULT_BAND_DP,
    val bandMaxFraction: Float = DEFAULT_BAND_MAX_FRACTION,
    val speedMultiplier: Float = DEFAULT_SPEED_MULTIPLIER,
    val minSpeedDpPerSec: Float = DEFAULT_MIN_SPEED_DP_PER_SEC,
    val maxSpeedDpPerSec: Float = DEFAULT_MAX_SPEED_DP_PER_SEC,
    val overshootMaxBoost: Float = DEFAULT_OVERSHOOT_MAX_BOOST,
    val overshootSpanDp: Float = DEFAULT_OVERSHOOT_SPAN_DP,
    val easeInMs: Float = DEFAULT_EASE_IN_MS,
    val easeOutMs: Float = DEFAULT_EASE_OUT_MS,
    val armDelayMs: Long = DEFAULT_ARM_DELAY_MS,
    val minTickMs: Float = DEFAULT_MIN_TICK_MS,
    val maxTickMs: Float = DEFAULT_MAX_TICK_MS,
    val restSpeedDpPerSec: Float = DEFAULT_REST_SPEED_DP_PER_SEC,
) {
    companion object {
        const val DEFAULT_BAND_DP = 44f
        const val DEFAULT_BAND_MAX_FRACTION = 0.12f
        const val DEFAULT_SPEED_MULTIPLIER = 0.9f
        const val DEFAULT_MIN_SPEED_DP_PER_SEC = 420f
        const val DEFAULT_MAX_SPEED_DP_PER_SEC = 900f
        const val DEFAULT_OVERSHOOT_MAX_BOOST = 1.5f
        const val DEFAULT_OVERSHOOT_SPAN_DP = 100f
        const val DEFAULT_EASE_IN_MS = 110f
        const val DEFAULT_EASE_OUT_MS = 40f
        const val DEFAULT_ARM_DELAY_MS = 80L
        const val DEFAULT_MIN_TICK_MS = 1f
        const val DEFAULT_MAX_TICK_MS = 50f
        const val DEFAULT_REST_SPEED_DP_PER_SEC = 2f
    }
}

/**
 * Visible safe canvas area in **screen pixels** (already inset by floating toolbars/chrome), paired
 * with the display [density] (px per dp) so [EdgeAutoScroll] never mixes dp and px.
 */
data class EdgeScrollViewport(
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float,
    val density: Float = 1f,
) {
    val safeDensity: Float get() = density.coerceAtLeast(0.5f)
    val widthDp: Float get() = ((rightPx - leftPx).coerceAtLeast(0f)) / safeDensity
    val heightDp: Float get() = ((bottomPx - topPx).coerceAtLeast(0f)) / safeDensity

    companion object {
        /** Build a viewport from `dp` edges and display [density], converting once into screen pixels. */
        fun fromDp(
            leftDp: Float,
            topDp: Float,
            rightDp: Float,
            bottomDp: Float,
            density: Float,
        ): EdgeScrollViewport {
            val d = density.coerceAtLeast(0.5f)
            return EdgeScrollViewport(leftDp * d, topDp * d, rightDp * d, bottomDp * d, d)
        }
    }
}

/**
 * One frame's scroll displacement in **screen pixels** using scroll-offset sign:
 * positive [dxPx] scrolls right (revealing content to the right), positive [dyPx] scrolls down.
 * [active] is true while the ticker must keep running (velocity, target, or pending arm delay).
 */
data class EdgeScrollDelta(
    val dxPx: Float,
    val dyPx: Float,
    val active: Boolean,
)

/**
 * Computes the signed normalized factor along one axis:
 * zero inside the safe interior, quadratic ramp `t²` across the edge band, and an optional
 * controlled boost up to [EdgeScrollConfig.overshootMaxBoost] when the pointer moves past the border.
 */
internal fun computeEdgeAxisFactor(
    pointerDp: Float,
    minDp: Float,
    maxDp: Float,
    config: EdgeScrollConfig = EdgeScrollConfig(),
): Float {
    val visibleDp = (maxDp - minDp).coerceAtLeast(0f)
    if (visibleDp <= 0f) return 0f
    val reachDp = minOf(config.bandDp, visibleDp * config.bandMaxFraction, visibleDp / 2f)
    if (reachDp <= 0f) return 0f
    val dir: Int
    val depthDp: Float
    val overshootDp: Float
    when {
        pointerDp < minDp + reachDp -> {
            dir = -1
            depthDp = (minDp + reachDp) - pointerDp
            overshootDp = (minDp - pointerDp).coerceAtLeast(0f)
        }
        pointerDp > maxDp - reachDp -> {
            dir = 1
            depthDp = pointerDp - (maxDp - reachDp)
            overshootDp = (pointerDp - maxDp).coerceAtLeast(0f)
        }
        else -> return 0f
    }
    val inside = (depthDp / reachDp).coerceIn(0f, 1f)
    val base = inside * inside
    val boost = if (overshootDp > 0f && config.overshootSpanDp > 0f && config.overshootMaxBoost > 1f) {
        (overshootDp / config.overshootSpanDp).coerceIn(0f, 1f) * (config.overshootMaxBoost - 1f)
    } else {
        0f
    }
    return dir * (base + boost)
}

/**
 * Pure target velocity in `dp/s` for a pointer in screen pixels inside [viewport].
 * Diagonal vectors are normalized so corner drags do not accelerate by `sqrt(2)` over straight edges.
 */
fun computeEdgeTargetVelocityDp(
    pointerXPx: Float,
    pointerYPx: Float,
    viewport: EdgeScrollViewport,
    config: EdgeScrollConfig = EdgeScrollConfig(),
): Pair<Float, Float> {
    val d = viewport.safeDensity
    val minX = viewport.leftPx / d
    val maxX = viewport.rightPx / d
    val minY = viewport.topPx / d
    val maxY = viewport.bottomPx / d
    val fxRaw = computeEdgeAxisFactor(pointerXPx / d, minX, maxX, config)
    val fyRaw = computeEdgeAxisFactor(pointerYPx / d, minY, maxY, config)
    if (fxRaw == 0f && fyRaw == 0f) return 0f to 0f
    val norm = hypot(fxRaw, fyRaw)
    val dominant = maxOf(abs(fxRaw), abs(fyRaw))
    val scale = if (norm > dominant && norm > 0f) dominant / norm else 1f
    val maxSpeedX = ((maxX - minX) * config.speedMultiplier)
        .coerceIn(config.minSpeedDpPerSec, config.maxSpeedDpPerSec)
    val maxSpeedY = ((maxY - minY) * config.speedMultiplier)
        .coerceIn(config.minSpeedDpPerSec, config.maxSpeedDpPerSec)
    return (fxRaw * scale * maxSpeedX) to (fyRaw * scale * maxSpeedY)
}

/**
 * Shared frame-rate-independent edge auto-scroll controller for both Android and Windows Desktop.
 *
 * Uses pointer-only targeting inside a chrome-safe viewport, quadratic ramp entry, optional controlled
 * overshoot boost, diagonal speed normalization, exponential ease-in/ease-out inertia, and a short
 * arm delay only when a drag begins already inside an edge band.
 */
class EdgeAutoScroll(
    val config: EdgeScrollConfig = EdgeScrollConfig(),
) {
    var vxDpPerSec: Float = 0f
        private set
    var vyDpPerSec: Float = 0f
        private set

    private var startedInBand: Boolean = false
    private var armElapsedMs: Float = 0f

    val isMoving: Boolean get() = vxDpPerSec != 0f || vyDpPerSec != 0f

    /** Return to rest so the next gesture never inherits leftover velocity or arm state. */
    fun reset() {
        vxDpPerSec = 0f
        vyDpPerSec = 0f
        startedInBand = false
        armElapsedMs = 0f
    }

    /** Start a drag session at ([pointerXPx], [pointerYPx]), arming the hold delay if already in a band. */
    fun begin(pointerXPx: Float, pointerYPx: Float, viewport: EdgeScrollViewport) {
        reset()
        startedInBand = config.armDelayMs > 0L && inTriggerBand(pointerXPx, pointerYPx, viewport)
    }

    /** True when ([pointerXPx], [pointerYPx]) currently sits inside any active edge band. */
    fun inTriggerBand(pointerXPx: Float, pointerYPx: Float, viewport: EdgeScrollViewport): Boolean {
        val (tx, ty) = computeEdgeTargetVelocityDp(pointerXPx, pointerYPx, viewport, config)
        return tx != 0f || ty != 0f
    }

    /**
     * Advance one frame by [dtMs] and return the pixel scroll delta to apply.
     * Call [notifyClamped] when the viewport cannot scroll along an axis so speed stops immediately.
     */
    fun step(
        dtMs: Float,
        pointerXPx: Float,
        pointerYPx: Float,
        viewport: EdgeScrollViewport,
    ): EdgeScrollDelta {
        val dt = dtMs.coerceIn(config.minTickMs, config.maxTickMs)
        val (rawTx, rawTy) = computeEdgeTargetVelocityDp(pointerXPx, pointerYPx, viewport, config)
        val targetActive = rawTx != 0f || rawTy != 0f
        var effTx = rawTx
        var effTy = rawTy
        if (startedInBand) {
            if (!targetActive) {
                startedInBand = false
            } else {
                armElapsedMs += dt
                if (armElapsedMs < config.armDelayMs) {
                    return EdgeScrollDelta(0f, 0f, active = true)
                }
                startedInBand = false
            }
        }
        val easeX = if (effTx == 0f) config.easeOutMs else config.easeInMs
        val easeY = if (effTy == 0f) config.easeOutMs else config.easeInMs
        vxDpPerSec = easeToward(vxDpPerSec, effTx, dt, easeX, config.restSpeedDpPerSec)
        vyDpPerSec = easeToward(vyDpPerSec, effTy, dt, easeY, config.restSpeedDpPerSec)
        val dtSec = dt / 1000f
        val d = viewport.safeDensity
        val active = vxDpPerSec != 0f || vyDpPerSec != 0f || targetActive
        return EdgeScrollDelta(vxDpPerSec * dtSec * d, vyDpPerSec * dtSec * d, active)
    }

    /** Zero velocity on any axis where the viewport hit a document boundary. */
    fun notifyClamped(movedX: Boolean, movedY: Boolean) {
        if (!movedX) vxDpPerSec = 0f
        if (!movedY) vyDpPerSec = 0f
    }

    private fun easeToward(current: Float, target: Float, dtMs: Float, easeMs: Float, rest: Float): Float {
        if (easeMs <= 0f) return if (abs(target) < rest) 0f else target
        val next = current + (target - current) * (1f - exp(-dtMs / easeMs))
        return if (target == 0f && abs(next) < rest) 0f else next
    }
}
