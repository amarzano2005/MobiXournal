package com.mobixournal.render

/**
 * Pure temporal stabilizer preventing rapid flickering of [ShapeSnapGuide] badges during live
 * post-snap drag adjustment.
 *
 * - Updates coordinates immediately whenever the same [ShapeSnapGuide.snapKey] stays active so the
 *   badge tracks the moving stylus tip with zero lag.
 * - Requires a [MIN_HOLD_NANOS] dwell (120 ms) before switching to a different constraint label or
 *   dropping to `null`, eliminating single-frame flashes near angular or pin boundaries.
 */
class ShapeGuideStabilizer(
    private val minHoldNanos: Long = MIN_HOLD_NANOS,
) {
    private var current: ShapeSnapGuide? = null
    private var lastChangeNanos: Long = 0L

    val activeKey: String? get() = current?.snapKey

    fun update(candidate: ShapeSnapGuide?, nowNanos: Long): ShapeSnapGuide? {
        val prev = current
        if (prev == null) {
            if (candidate != null) {
                current = candidate
                lastChangeNanos = nowNanos
            }
            return current
        }
        if (candidate != null && candidate.snapKey == prev.snapKey) {
            current = candidate
            return current
        }
        if (nowNanos - lastChangeNanos >= minHoldNanos) {
            current = candidate
            lastChangeNanos = nowNanos
        }
        return current
    }

    fun reset() {
        current = null
        lastChangeNanos = 0L
    }

    companion object {
        const val MIN_HOLD_NANOS = 120_000_000L
    }
}
