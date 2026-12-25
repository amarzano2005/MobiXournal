package com.mobixournal.desktop

import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.strokeOf
import com.mobixournal.format.model.Tool
import com.mobixournal.render.InkGeometry
import com.mobixournal.render.InkPointer
import com.mobixournal.render.InkPointerPhase
import com.mobixournal.render.PointerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DotTapStrokeTest {

    @Test
    fun `single-sample pen and highlighter taps emit 2-point coincident round-cap strokes`() {
        val pointer = InkPointer(
            id = 1,
            x = 120f,
            y = 240f,
            pressure = 0.7f,
            timeMs = 1000L,
            tool = PointerKind.STYLUS,
            phase = InkPointerPhase.DOWN,
        )
        val sample = InkSample(x = 120.0, y = 240.0, factor = 0.8f, pointer = pointer)

        val pen = strokeOf(Tool.PEN, 0xFF000000.toInt(), 2.0f, listOf(sample))
        assertNotNull(pen)
        assertEquals(2, pen!!.points.size)
        assertEquals("round", pen.capStyle)
        assertTrue(InkGeometry.isZeroLength(pen.points))

        val hl = strokeOf(Tool.HIGHLIGHTER, 0xFFFFFF00.toInt(), 8.5f, listOf(sample))
        assertNotNull(hl)
        assertEquals(2, hl!!.points.size)
        assertTrue(hl.uniformWidth)
        assertTrue(InkGeometry.isZeroLength(hl.points))
    }
}
