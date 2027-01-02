package com.mobixournal.ui.theme

import com.mobixournal.design.MotionTokens
import com.mobixournal.ui.hasTransientEditorBackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMotionTest {

    @Test
    fun `isReducedMotionScale triggers at zero and negative animator scales`() {
        assertTrue(isReducedMotionScale(0f))
        assertTrue(isReducedMotionScale(-0.1f))
        assertFalse(isReducedMotionScale(0.5f))
        assertFalse(isReducedMotionScale(1f))
    }

    @Test
    fun `predictiveBack helpers clamp and attenuate symmetrically`() {
        assertEquals(1f, predictiveBackScale(0f), 0.0001f)
        assertEquals(1f - MotionTokens.PredictiveBack.MAX_SCALE_REDUCTION, predictiveBackScale(1f), 0.0001f)
        assertEquals(1f - MotionTokens.PredictiveBack.MAX_SCALE_REDUCTION, predictiveBackScale(2f), 0.0001f)

        assertEquals(0f, predictiveBackShiftDp(0f, swipeEdge = 0), 0.0001f)
        assertEquals(MotionTokens.PredictiveBack.MAX_SHIFT_DP, predictiveBackShiftDp(1f, swipeEdge = 0), 0.0001f)
        assertEquals(-MotionTokens.PredictiveBack.MAX_SHIFT_DP, predictiveBackShiftDp(1f, swipeEdge = 1), 0.0001f)

        assertEquals(1f, predictiveBackAlpha(0f), 0.0001f)
        assertEquals(1f - MotionTokens.PredictiveBack.MAX_ALPHA_REDUCTION, predictiveBackAlpha(1f), 0.0001f)
    }

    @Test
    fun `hasTransientEditorBackState stays false when idle for native predictive back`() {
        assertFalse(hasTransientEditorBackState())
        assertTrue(hasTransientEditorBackState(splineDraftActive = true))
        assertTrue(hasTransientEditorBackState(hasElementSelection = true))
        assertTrue(hasTransientEditorBackState(hasPdfTextSelection = true))
        assertTrue(hasTransientEditorBackState(fullPage = true))
        assertTrue(hasTransientEditorBackState(editingMathBlock = true))
    }
}
