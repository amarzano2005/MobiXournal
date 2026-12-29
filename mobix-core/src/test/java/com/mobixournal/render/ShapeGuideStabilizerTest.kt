package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShapeGuideStabilizerTest {

    private fun guide(label: String, x2: Double, y2: Double = 100.0): ShapeSnapGuide =
        ShapeSnapGuide(0.0, 100.0, x2, y2, label, -1, label, badgeX = x2, badgeY = y2)

    @Test
    fun `updates coordinates immediately for the same snap key`() {
        val s = ShapeGuideStabilizer()
        val first = s.update(guide("Parallel", 120.0), 1_000_000_000L)
        assertEquals(120.0, first!!.badgeX, 1e-6)

        val moved = s.update(guide("Parallel", 180.0), 1_010_000_000L)
        assertEquals(180.0, moved!!.badgeX, 1e-6)
        assertEquals("Parallel", moved.label)
    }

    @Test
    fun `holds previous label during 120 ms dwell before switching or dropping`() {
        val s = ShapeGuideStabilizer()
        s.update(guide("Parallel", 120.0), 1_000_000_000L)

        // 50 ms later: flickering to Normal or null must stay locked on Parallel.
        assertEquals("Parallel", s.update(guide("Normal", 125.0), 1_050_000_000L)?.label)
        assertEquals("Parallel", s.update(null, 1_080_000_000L)?.label)

        // 130 ms later: transition allowed.
        assertEquals("Normal", s.update(guide("Normal", 130.0), 1_130_000_000L)?.label)

        // After reset, next guide appears immediately.
        s.reset()
        assertNull(s.activeKey)
        assertEquals("Pin", s.update(guide("Pin", 90.0), 1_140_000_000L)?.label)
    }
}
