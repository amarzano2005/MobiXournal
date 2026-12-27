package com.mobixournal.desktop

import com.mobixournal.desktop.ink.WheelEventCorrelator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WheelEventCorrelatorTest {

    @Test
    fun `matches interleaved tablet dial and mouse wheel stamps in exact FIFO order`() {
        val correlator = WheelEventCorrelator(maxAgeNanos = 500_000_000L)
        correlator.record(notches = 1f, horizontal = false, isDial = true, nowNanos = 1_000L)
        correlator.record(notches = -1f, horizontal = false, isDial = false, nowNanos = 2_000L)

        val first = correlator.consume(0f, -1f, nowNanos = 3_000L)
        assertNotNull(first)
        assertTrue(first!!.isDial)
        assertEquals(1f, first.notches, 1e-6f)

        val second = correlator.consume(0f, 1f, nowNanos = 4_000L)
        assertNotNull(second)
        assertFalse(second!!.isDial)
        assertEquals(-1f, second.notches, 1e-6f)

        assertNull(correlator.consume(0f, 1f, nowNanos = 5_000L))
    }

    @Test
    fun `preserves tablet dial attribution across frame stalls longer than 120 ms`() {
        val correlator = WheelEventCorrelator(maxAgeNanos = 500_000_000L)
        correlator.record(notches = 0.25f, horizontal = false, isDial = true, nowNanos = 1_000_000_000L)

        val delayed = correlator.consume(0f, -0.25f, nowNanos = 1_250_000_000L)
        assertNotNull(delayed)
        assertTrue(delayed!!.isDial)
        assertEquals(0.25f, delayed.notches, 1e-6f)
    }

    @Test
    fun `prunes expired stamps and matches horizontal wheel events separately`() {
        val correlator = WheelEventCorrelator(maxAgeNanos = 500_000_000L)
        correlator.record(notches = 1f, horizontal = false, isDial = true, nowNanos = 0L)
        assertNull(correlator.consume(0f, -1f, nowNanos = 600_000_000L))

        correlator.record(notches = 1f, horizontal = false, isDial = false, nowNanos = 1_000_000_000L)
        correlator.record(notches = 0.5f, horizontal = true, isDial = true, nowNanos = 1_001_000_000L)

        val horiz = correlator.consume(0.5f, 0f, nowNanos = 1_002_000_000L)
        assertNotNull(horiz)
        assertTrue(horiz!!.horizontal)
        assertTrue(horiz.isDial)

        val vert = correlator.consume(0f, -1f, nowNanos = 1_003_000_000L)
        assertNotNull(vert)
        assertFalse(vert!!.horizontal)
        assertFalse(vert.isDial)
    }

    @Test
    fun `ring buffer drops oldest entry when capacity is exceeded`() {
        val correlator = WheelEventCorrelator(maxAgeNanos = 500_000_000L, capacity = 2)
        correlator.record(notches = 1f, horizontal = false, isDial = true, nowNanos = 10L)
        correlator.record(notches = 2f, horizontal = false, isDial = false, nowNanos = 20L)
        correlator.record(notches = 3f, horizontal = false, isDial = true, nowNanos = 30L)
        assertEquals(2, correlator.size())

        val first = correlator.consume(0f, -2f, nowNanos = 40L)
        assertEquals(2f, first!!.notches, 1e-6f)
        val second = correlator.consume(0f, -3f, nowNanos = 50L)
        assertEquals(3f, second!!.notches, 1e-6f)
    }
}
