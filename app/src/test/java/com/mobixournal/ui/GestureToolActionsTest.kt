package com.mobixournal.ui

import com.mobixournal.render.BarrelAction
import com.mobixournal.render.EraserMode
import com.mobixournal.render.QuickAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureToolActionsTest {
    @Test
    fun `gesture menus offer one action per expandable family`() {
        val actions = gestureActionOptions(allowRing = true)
        assertTrue(actions.contains(QuickAction.TOGGLE_ERASER))
        assertTrue(actions.contains(QuickAction.TOGGLE_SELECT))
        assertFalse(actions.contains(QuickAction.TOGGLE_SELECT_LASSO))
        assertFalse(actions.contains(QuickAction.TOGGLE_ERASER_PARTIAL))
        assertFalse(gestureActionOptions(allowRing = false).contains(QuickAction.HUD))
    }

    @Test
    fun `each gesture remembers both variants through action swaps and backups`() {
        val trigger = GestureTrigger.TWO_FINGERS
        val settings = AppSettings(twoFingerTapAction = QuickAction.TOGGLE_SELECT_LASSO)
            .chooseQuickGesture(trigger, QuickAction.TOGGLE_ERASER_PARTIAL)
            .chooseQuickGesture(trigger, QuickAction.UNDO)
            .chooseHeldSelection(lasso = true)
            .chooseHeldGesture(BarrelAction.ERASE)
        val restored = AppSettingsBackup.fromJson(AppSettingsBackup.toJson(settings))

        assertEquals(QuickAction.UNDO, restored.twoFingerTapAction)
        assertEquals(QuickAction.TOGGLE_SELECT_LASSO, restored.chooseQuickGesture(trigger, QuickAction.TOGGLE_SELECT).twoFingerTapAction)
        assertEquals(QuickAction.TOGGLE_ERASER_PARTIAL, restored.chooseQuickGesture(trigger, QuickAction.TOGGLE_ERASER).twoFingerTapAction)
        assertEquals(QuickAction.TOGGLE_SELECT, restored.chooseQuickGesture(GestureTrigger.THREE_FINGERS, QuickAction.TOGGLE_SELECT).threeFingerTapAction)
        assertEquals(BarrelAction.SELECT_LASSO, restored.chooseHeldGesture(BarrelAction.SELECT).barrelAction)
        assertEquals(emptyMap<GestureTrigger, GestureVariants>(), restored.factoryDefaults().gestureVariants)
    }

    @Test
    fun `held feedback identifies the actual configured variant`() {
        assertEquals(EditorTool.LASSO_SELECT, heldGestureTool(BarrelAction.SELECT_LASSO, EraserMode.STANDARD))
        assertEquals(EditorTool.SELECT, heldGestureTool(BarrelAction.SELECT, EraserMode.WHOLE_STROKE))
        assertEquals(EditorTool.ERASER_WHOLE, heldGestureTool(BarrelAction.ERASE, EraserMode.WHOLE_STROKE))
        assertEquals(null, heldGestureTool(BarrelAction.NONE, EraserMode.STANDARD))
    }

    @Test
    fun `explicit variants round trip through backup`() {
        val settings = AppSettings(
            barrelAction = BarrelAction.SELECT_LASSO,
            barrelDoubleAction = QuickAction.TOGGLE_ERASER_PARTIAL,
            twoFingerTapAction = QuickAction.TOGGLE_SELECT_MARQUEE,
            threeFingerTapAction = QuickAction.TOGGLE_SELECT_LASSO,
        )
        val restored = AppSettingsBackup.fromJson(AppSettingsBackup.toJson(settings))
        assertEquals(settings.barrelAction, restored.barrelAction)
        assertEquals(settings.barrelDoubleAction, restored.barrelDoubleAction)
        assertEquals(settings.twoFingerTapAction, restored.twoFingerTapAction)
        assertEquals(settings.threeFingerTapAction, restored.threeFingerTapAction)
    }
}
