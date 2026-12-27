package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import com.mobixournal.desktop.settings.DesktopDialState
import com.mobixournal.desktop.settings.DesktopDialStore
import com.mobixournal.desktop.settings.DesktopSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopDialSettingsTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `dial settings persist across reload, clamp sensitivity, and reset to defaults`() {
        val file = temp.newFile("dial-prefs.properties")
        val settings = DesktopSettings(file)
        val state = DesktopDialState(settings)

        assertTrue(state.isDefault)
        assertEquals(DialMode.ZOOM, state.defaultMode)
        assertEquals(DialClickAction.FIT_PAGE, state.clickAction)
        assertEquals(DialZoomAnchor.CURSOR, state.zoomAnchor)
        assertFalse(state.invertRotation)
        assertEquals(1.0f, state.sensitivity, 1e-5f)
        assertTrue(state.hapticDetents)

        state.chooseDefaultMode(DialMode.PEN_SIZE)
        state.chooseClickAction(DialClickAction.CYCLE_MODE)
        state.chooseZoomAnchor(DialZoomAnchor.PAGE_CENTER)
        state.chooseInvertRotation(true)
        state.chooseSensitivity(9.9f)
        state.chooseHapticDetents(false)

        assertFalse(state.isDefault)
        assertEquals(DesktopDialStore.SENSITIVITY_MAX, state.sensitivity, 1e-5f)

        val reloaded = DesktopDialState(DesktopSettings(file))
        assertEquals(DialMode.PEN_SIZE, reloaded.defaultMode)
        assertEquals(DialClickAction.CYCLE_MODE, reloaded.clickAction)
        assertEquals(DialZoomAnchor.PAGE_CENTER, reloaded.zoomAnchor)
        assertTrue(reloaded.invertRotation)
        assertEquals(DesktopDialStore.SENSITIVITY_MAX, reloaded.sensitivity, 1e-5f)
        assertFalse(reloaded.hapticDetents)

        reloaded.resetToDefaults()
        assertTrue(reloaded.isDefault)
        assertEquals(DialMode.ZOOM, reloaded.defaultMode)
        assertEquals(DialClickAction.FIT_PAGE, reloaded.clickAction)
        assertEquals(DialZoomAnchor.CURSOR, reloaded.zoomAnchor)
        assertFalse(reloaded.invertRotation)
        assertEquals(1.0f, reloaded.sensitivity, 1e-5f)
        assertTrue(reloaded.hapticDetents)
    }

    @Test
    fun `changing default mode applies live only for non-radial or raw input channels`() {
        assertTrue(DesktopTablet.defaultModeAppliesLive(dialAttached = false, dialChannel = null))
        assertTrue(DesktopTablet.defaultModeAppliesLive(dialAttached = true, dialChannel = "Raw Input"))
        assertFalse(DesktopTablet.defaultModeAppliesLive(dialAttached = true, dialChannel = null))
        assertFalse(DesktopTablet.defaultModeAppliesLive(dialAttached = true, dialChannel = "Radial Controller"))

        val tablet = DesktopTablet()
        tablet.onDefaultModeChanged(DialMode.SCROLL)
        assertEquals(DialMode.SCROLL, tablet.dialActiveMode)
        assertEquals(DialMode.SCROLL, tablet.dialEngine.activeMode)
    }
}
