package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeCalibrationTest {

    @Test
    fun `rejections damp monotonically and stay clamped within 0_75 to 1_25`() {
        var cal = ShapeCalibration.EMPTY
        var prev = cal.multiplierFor(FigureKind.ARC)
        assertEquals(1.0f, prev, 1e-6f)

        repeat(50) {
            cal = cal.record(FigureKind.ARC, accepted = false)
            val next = cal.multiplierFor(FigureKind.ARC)
            assertTrue("expected monotonic damping: next=$next <= prev=$prev", next <= prev + 1e-6f)
            assertTrue("expected hard lower clamp: $next >= 0.75", next >= ShapeCalibration.MIN_MULTIPLIER)
            assertTrue("expected hard upper clamp: $next <= 1.25", next <= ShapeCalibration.MAX_MULTIPLIER)
            prev = next
        }
        assertTrue("after repeated rejections multiplier should be damped well below 1.0", prev < 0.85f)
    }

    @Test
    fun `accepted snaps gently recover damped class without affecting other classes`() {
        var cal = ShapeCalibration.EMPTY
        repeat(6) { cal = cal.record(FigureKind.ARC, accepted = false) }
        val damped = cal.multiplierFor(FigureKind.ARC)
        assertEquals(1.0f, cal.multiplierFor(FigureKind.LINE), 1e-6f)
        assertEquals(1.0f, cal.multiplierFor(FigureKind.RECTANGLE), 1e-6f)

        repeat(5) { cal = cal.record(FigureKind.ARC, accepted = true) }
        val recovered = cal.multiplierFor(FigureKind.ARC)
        assertTrue("accepted snaps should nudge back toward 1.0 ($recovered > $damped)", recovered > damped)
        assertTrue(recovered <= 1.0f)
    }

    @Test
    fun `encode decode round-trips and reset restores default`() {
        val cal = ShapeCalibration.EMPTY
            .record(FigureKind.ARC, accepted = false)
            .record(FigureKind.ARC, accepted = false)
            .record(FigureKind.LINE, accepted = true)
        assertFalse(cal.isDefault())
        val encoded = cal.encode()
        assertEquals(cal, ShapeCalibration.decode(encoded))
        assertTrue(ShapeCalibration.decode("").isDefault())
        assertTrue(ShapeCalibration.decode("INVALID:x,y").isDefault())

        val reset = cal.reset()
        assertTrue(reset.isDefault())
        assertEquals(1.0f, reset.multiplierFor(FigureKind.ARC), 1e-6f)
        assertEquals(1.0, RecognitionContext(calibration = reset).scaleFor(FigureKind.ARC), 1e-6)
    }
}
