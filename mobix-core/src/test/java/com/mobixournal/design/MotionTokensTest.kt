package com.mobixournal.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTokensTest {

    @Test
    fun `easeOutCubic clamps and eases monotonically`() {
        assertEquals(0f, MotionTokens.easeOutCubic(-0.5f), 0.0001f)
        assertEquals(0f, MotionTokens.easeOutCubic(0f), 0.0001f)
        assertEquals(1f, MotionTokens.easeOutCubic(1f), 0.0001f)
        assertEquals(1f, MotionTokens.easeOutCubic(1.5f), 0.0001f)

        val q1 = MotionTokens.easeOutCubic(0.25f)
        val q2 = MotionTokens.easeOutCubic(0.50f)
        val q3 = MotionTokens.easeOutCubic(0.75f)
        assertTrue("ease-out must front-load progress: q2=$q2", q2 > 0.5f)
        assertTrue("ease-out must be strictly increasing", q1 < q2 && q2 < q3)
    }

    @Test
    fun `interpolateZoom hits endpoints and progresses geometrically`() {
        assertEquals(1f, MotionTokens.interpolateZoom(1f, 4f, 0f), 0.0001f)
        assertEquals(4f, MotionTokens.interpolateZoom(1f, 4f, 1f), 0.0001f)
        assertEquals(1f, MotionTokens.interpolateZoom(1f, 4f, -1f), 0.0001f)
        assertEquals(4f, MotionTokens.interpolateZoom(1f, 4f, 2f), 0.0001f)

        val mid = MotionTokens.interpolateZoom(1f, 4f, 0.5f)
        // Ease-out cubic(0.5) = 0.875, so geometric 4^0.875 ≈ 3.3636 > linear 2.5
        assertTrue("zoom must front-load geometrically: mid=$mid", mid in 3.0f..3.6f)

        val zoomingOut = MotionTokens.interpolateZoom(2f, 1f, 0.5f)
        assertTrue("zoom-out must stay strictly between target and start: $zoomingOut", zoomingOut in 1f..2f)
    }

    @Test
    fun `motion token invariants stay safe and non-clipping`() {
        assertTrue(MotionTokens.FocusBar.EDGE_EXIT_MS > 0)
        assertTrue(
            "FocusBar exit must finish inside DesignTokens.GlassMotion.EXIT_HOLD_MS",
            MotionTokens.FocusBar.EDGE_EXIT_MS < DesignTokens.GlassMotion.EXIT_HOLD_MS,
        )
        assertTrue(MotionTokens.Canvas.ZOOM_STEP_MS > 0)
        assertTrue(MotionTokens.Canvas.ZOOM_RESET_MS >= MotionTokens.Canvas.ZOOM_STEP_MS)
        assertTrue(MotionTokens.Canvas.RADIAL_HUD_OPEN_MS > 0)
        assertTrue(MotionTokens.Canvas.RADIAL_HUD_CLOSE_MS > 0)
        assertTrue(MotionTokens.Canvas.RADIAL_HUD_START_SCALE in 0.5f..0.99f)
        assertTrue(MotionTokens.Micro.PRESS_SCALE in 0.85f..0.99f)
    }
}
