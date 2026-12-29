package com.mobixournal.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsBackup
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.FocusDeckDock
import com.mobixournal.desktop.settings.FocusDeckStyle
import com.mobixournal.desktop.shell.DesktopFocusOverlay
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.focusHudShowsPages
import com.mobixournal.desktop.shell.resolveFocusDockEdge
import java.io.File
import javax.imageio.ImageIO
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

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `focus deck renders at the configured dock edge and not stuck at top-left`() {
        val state = DesktopShellState(store("dock-render.properties"))
        state.newDocument()
        val tab = requireNotNull(state.active)
        state.prefs.focus.chooseShowHud(false)
        state.prefs.chooseFocusMode(true)

        fun renderDeckCentroid(dock: FocusDeckDock): Pair<Double, Double> {
            state.prefs.focus.chooseDock(dock)
            val scene = ImageComposeScene(width = 1000, height = 600, density = Density(1f)) {
                DesktopFocusOverlay(state = state, tab = tab, onSavePicker = {}, onInsertImagePicker = {})
            }
            val bytes = try {
                // Pump frames at 16 ms steps so desktopSurfaceFade() reaches alpha 1f (matches DesktopDialogContractTest).
                var nanos = 0L
                repeat(15) {
                    nanos += 16_000_000L
                    scene.render(nanos)
                }
                scene.render(nanos).encodeToData()?.bytes
            } finally {
                scene.close()
            }
            val image = ImageIO.read(requireNotNull(bytes).inputStream())
            var sumX = 0.0
            var sumY = 0.0
            var count = 0
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    if ((image.getRGB(x, y) ushr 24) > 0) {
                        sumX += x
                        sumY += y
                        count++
                    }
                }
            }
            assertTrue("expected non-empty rendered Focus deck pixels for $dock", count > 200)
            return (sumX / count) to (sumY / count)
        }

        val (bx, by) = renderDeckCentroid(FocusDeckDock.BOTTOM)
        assertTrue("BOTTOM deck must sit horizontally centered (x=$bx)", bx in 350.0..650.0)
        assertTrue("BOTTOM deck must sit near bottom edge (y=$by)", by > 500.0)

        val (tx, ty) = renderDeckCentroid(FocusDeckDock.TOP)
        assertTrue("TOP deck must sit horizontally centered (x=$tx)", tx in 350.0..650.0)
        assertTrue("TOP deck must sit near top edge (y=$ty)", ty < 100.0)

        val (lx, ly) = renderDeckCentroid(FocusDeckDock.LEFT)
        assertTrue("LEFT deck must sit near left edge (x=$lx)", lx < 100.0)
        assertTrue("LEFT deck must sit vertically centered (y=$ly)", ly in 200.0..400.0)

        val (rx, ry) = renderDeckCentroid(FocusDeckDock.RIGHT)
        assertTrue("RIGHT deck must sit near right edge (x=$rx)", rx > 900.0)
        assertTrue("RIGHT deck must sit vertically centered (y=$ry)", ry in 200.0..400.0)
    }
}
