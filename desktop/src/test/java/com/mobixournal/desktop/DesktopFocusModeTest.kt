package com.mobixournal.desktop

import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsBackup
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.FocusDeckDock
import com.mobixournal.desktop.settings.FocusDeckStyle
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.focusHudShowsPages
import com.mobixournal.desktop.shell.resolveFocusDockEdge
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopFocusModeTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(name: String = "focus.properties"): DesktopSettings =
        DesktopSettings(File(temp.root, name))

    @Test
    fun `focus defaults match balanced bottom-docked auto-fullscreen`() {
        val policy = DesktopSettingsState(store())
        assertFalse(policy.focusMode)
        assertTrue(policy.focus.autoFullScreen)
        assertEquals(FocusDeckDock.BOTTOM, policy.focus.dock)
        assertEquals(FocusDeckStyle.BALANCED, policy.focus.style)
        assertTrue(policy.focus.showHud)
        assertFalse(policy.focus.isModified)
    }

    @Test
    fun `focus preferences persist, reset, and round-trip through backup`() {
        val file = File(temp.root, "desktop.properties")
        val policy = DesktopSettingsState(DesktopSettings(file))
        policy.focus.chooseAutoFullScreen(false)
        policy.focus.chooseDock(FocusDeckDock.LEFT)
        policy.focus.chooseStyle(FocusDeckStyle.MINIMAL)
        policy.focus.chooseShowHud(false)
        assertTrue(policy.focus.isModified)

        val reopened = DesktopSettingsState(DesktopSettings(file))
        assertFalse(reopened.focus.autoFullScreen)
        assertEquals(FocusDeckDock.LEFT, reopened.focus.dock)
        assertEquals(FocusDeckStyle.MINIMAL, reopened.focus.style)
        assertFalse(reopened.focus.showHud)
        assertFalse("focusMode itself is session-only", reopened.focusMode)

        val backup = File(temp.root, "backup.properties")
        DesktopSettingsBackup.write(DesktopSettings(file), backup)
        reopened.focus.resetDefaults()
        assertFalse(reopened.focus.isModified)

        reopened.importBackup(backup)
        assertFalse(reopened.focus.autoFullScreen)
        assertEquals(FocusDeckDock.LEFT, reopened.focus.dock)
        assertEquals(FocusDeckStyle.MINIMAL, reopened.focus.style)
        assertFalse(reopened.focus.showHud)
    }

    @Test
    fun `auto full screen enters on focus and restores only when focus entered it`() {
        val policy = DesktopSettingsState(store())
        assertFalse(policy.fullScreen)

        policy.chooseFocusMode(true)
        assertTrue(policy.focusMode)
        assertTrue(policy.fullScreen)

        policy.focus.chooseCollapsed(true)
        policy.chooseFocusMode(false)
        assertFalse(policy.focusMode)
        assertFalse(policy.fullScreen)
        assertFalse("collapse resets on exit", policy.focus.collapsed)

        // Already in full screen before Focus mode: exiting keeps full screen.
        policy.toggleFullScreen()
        assertTrue(policy.fullScreen)
        policy.chooseFocusMode(true)
        policy.chooseFocusMode(false)
        assertTrue(policy.fullScreen)
        policy.toggleFullScreen()

        // Manual F11 inside Focus mode prevents exit from reverting full screen.
        policy.chooseFocusMode(true)
        assertTrue(policy.fullScreen)
        policy.toggleFullScreen() // user manually leaves full screen
        assertFalse(policy.fullScreen)
        policy.chooseFocusMode(false)
        assertFalse(policy.fullScreen)

        // autoFullScreen disabled leaves full screen untouched.
        policy.focus.chooseAutoFullScreen(false)
        policy.chooseFocusMode(true)
        assertTrue(policy.focusMode)
        assertFalse(policy.fullScreen)
    }

    @Test
    fun `toggle focus command requires an open document to enter`() {
        val state = DesktopShellState(store())
        assertTrue(state.active == null)
        state.apply(ShellCommand.TOGGLE_FOCUS_MODE)
        assertFalse("must not enter focus mode on EntryScreen", state.prefs.focusMode)

        state.newDocument()
        assertTrue(state.active != null)
        state.apply(ShellCommand.TOGGLE_FOCUS_MODE)
        assertTrue(state.prefs.focusMode)
        state.apply(ShellCommand.TOGGLE_FOCUS_MODE)
        assertFalse(state.prefs.focusMode)
    }

    @Test
    fun `dock edge resolver, cycling, and hud page visibility behave cleanly`() {
        assertEquals(FocusDeckDock.TOP, resolveFocusDockEdge(500f, 30f, 1000f, 600f))
        assertEquals(FocusDeckDock.BOTTOM, resolveFocusDockEdge(500f, 570f, 1000f, 600f))
        assertEquals(FocusDeckDock.LEFT, resolveFocusDockEdge(40f, 300f, 1000f, 600f))
        assertEquals(FocusDeckDock.RIGHT, resolveFocusDockEdge(960f, 300f, 1000f, 600f))

        assertEquals(FocusDeckDock.LEFT, FocusDeckDock.BOTTOM.next())
        assertEquals(FocusDeckDock.TOP, FocusDeckDock.LEFT.next())
        assertEquals(FocusDeckDock.RIGHT, FocusDeckDock.TOP.next())
        assertEquals(FocusDeckDock.BOTTOM, FocusDeckDock.RIGHT.next())

        assertFalse(focusHudShowsPages(0))
        assertFalse(focusHudShowsPages(1))
        assertTrue(focusHudShowsPages(2))
        assertTrue(focusHudShowsPages(12))
    }
}
