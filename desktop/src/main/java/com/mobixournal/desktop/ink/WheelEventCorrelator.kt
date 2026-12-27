package com.mobixournal.desktop.ink

/** One Raw Input wheel event stamped immediately before Compose receives its matching scroll event. */
internal data class RawWheelStamp(
    val notches: Float,
    val horizontal: Boolean,
    val isDial: Boolean,
    val atNanos: Long,
)

/**
 * Fixed-capacity FIFO queue pairing Win32 `WM_INPUT` wheel stamps with Compose `PointerEventType.Scroll`.
 *
 * Replaces the heuristic global `recentDial(120)` boolean:
 * - Interleaved tablet-dial → mouse-wheel notches keep their exact originating device.
 * - Heavy-frame stalls (>120 ms) still attribute the tablet's notch correctly up to [maxAgeNanos].
 * - Zero heap growth at steady state (circular ring buffer of [capacity] slots).
 */
internal class WheelEventCorrelator(
    private val maxAgeNanos: Long = DEFAULT_MAX_AGE_NANOS,
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    private val ring = arrayOfNulls<RawWheelStamp>(capacity)
    private var head = 0
    private var count = 0

    @Synchronized
    fun record(
        notches: Float,
        horizontal: Boolean,
        isDial: Boolean,
        nowNanos: Long = System.nanoTime(),
    ) {
        if (notches == 0f) return
        pruneLocked(nowNanos)
        if (count == capacity) {
            ring[head] = null
            head = (head + 1) % capacity
            count--
        }
        val tail = (head + count) % capacity
        ring[tail] = RawWheelStamp(notches, horizontal, isDial, nowNanos)
        count++
    }

    @Synchronized
    fun consume(
        scrollDeltaX: Float,
        scrollDeltaY: Float,
        nowNanos: Long = System.nanoTime(),
    ): RawWheelStamp? {
        pruneLocked(nowNanos)
        if (count == 0) return null
        val wantHorizontal = scrollDeltaX != 0f && scrollDeltaY == 0f
        for (offset in 0 until count) {
            val index = (head + offset) % capacity
            val stamp = ring[index] ?: continue
            if (stamp.horizontal == wantHorizontal) {
                removeAtOffsetLocked(offset)
                return stamp
            }
        }
        // Fallback: Shift+Wheel or driver remapping may swap the reported axis between WM_INPUT and Compose.
        val first = ring[head]
        removeAtOffsetLocked(0)
        return first
    }

    @Synchronized
    fun clear() {
        ring.fill(null)
        head = 0
        count = 0
    }

    @Synchronized
    fun size(): Int = count

    private fun pruneLocked(nowNanos: Long) {
        while (count > 0) {
            val oldest = ring[head]
            if (oldest == null || nowNanos - oldest.atNanos > maxAgeNanos) {
                ring[head] = null
                head = (head + 1) % capacity
                count--
            } else {
                break
            }
        }
    }

    private fun removeAtOffsetLocked(offset: Int) {
        for (i in offset until count - 1) {
            ring[(head + i) % capacity] = ring[(head + i + 1) % capacity]
        }
        val last = (head + count - 1) % capacity
        ring[last] = null
        count--
    }

    companion object {
        const val DEFAULT_MAX_AGE_NANOS = 500_000_000L
        const val DEFAULT_CAPACITY = 16
    }
}
