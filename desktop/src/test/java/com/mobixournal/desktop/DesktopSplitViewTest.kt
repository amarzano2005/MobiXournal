package com.mobixournal.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.design.MirrorDocColors
import com.mobixournal.design.SplitLayoutMath
import com.mobixournal.desktop.ink.PenPacket
import com.mobixournal.desktop.ink.PenPacketPan
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.sheet.Viewport
import com.mobixournal.desktop.shell.DesktopMenuBar
import com.mobixournal.desktop.shell.DesktopMenuBarActions
import com.mobixournal.desktop.shell.DesktopMenuBarState
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.SplitWorkspace
import com.mobixournal.desktop.shell.requestCloseTabInPane
import com.mobixournal.desktop.shell.requestExit
import com.mobixournal.desktop.shell.shellCommand
import com.mobixournal.format.mobix.SyntheticNotebook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO

class DesktopSplitViewTest {

    private fun openTempNotebook(name: String): File {
        val file = File.createTempFile(name, ".mobix").apply { deleteOnExit() }
        SyntheticNotebook.write(file, SyntheticNotebook.pages(3))
        return file
    }

    @Test
    fun `split layout math clamps, snaps to thirds and half, and computes pane spans`() {
        assertEquals(0.5f, SplitLayoutMath.clampFraction(Float.NaN), 1e-4f)
        assertEquals(SplitLayoutMath.MIN_FRACTION, SplitLayoutMath.clampFraction(0.02f), 1e-4f)
        assertEquals(1f - SplitLayoutMath.MIN_FRACTION, SplitLayoutMath.clampFraction(0.99f), 1e-4f)

        assertEquals(0.5f, SplitLayoutMath.snapFraction(0.51f), 1e-4f)
        assertEquals(1f / 3f, SplitLayoutMath.snapFraction(0.34f), 1e-4f)
        assertEquals(2f / 3f, SplitLayoutMath.snapFraction(0.66f), 1e-4f)
        assertEquals(0.42f, SplitLayoutMath.snapFraction(0.42f), 1e-4f)

        val (left, right) = SplitLayoutMath.paneSpans(1006f, 0.5f, 6f)
        assertEquals(500f, left, 1e-2f)
        assertEquals(500f, right, 1e-2f)
        assertEquals(0.75f, SplitLayoutMath.fractionAfterDrag(0.5f, 250f, 1000f), 1e-4f)
    }

    @Test
    fun `mirror doc colors assign stable dots only to duplicated keys`() {
        val assigned = MirrorDocColors.assign(listOf("a", "b", "a", "c", "c"))
        assertEquals(setOf("a", "c"), assigned.keys)
        assertEquals(MirrorDocColors.PALETTE[0], assigned["a"])
        assertEquals(MirrorDocColors.PALETTE[1], assigned["c"])
        assertNull(assigned["b"])
    }

    @Test
    fun `split view shortcuts resolve cleanly`() {
        val defaults = ShortcutTable.defaults()
        assertEquals(ShellCommand.TOGGLE_SPLIT_VIEW, shellCommand(defaults, Key.Backslash, ctrl = true, shift = false))
        assertEquals(ShellCommand.MIRROR_TAB_IN_SPLIT, shellCommand(defaults, Key.Backslash, ctrl = true, shift = true))
        assertEquals(ShellCommand.SWITCH_SPLIT_PANE, shellCommand(defaults, Key.F6, ctrl = false, shift = false))
    }

    @Test
    fun `toggle split opens blank sheet for one tab and moves adjacent tab for two`() {
        val shell = DesktopShellState()
        shell.open(openTempNotebook("single-"))
        assertEquals(1, shell.panes.primary.size)
        assertFalse(shell.panes.splitActive)

        assertTrue(shell.apply(ShellCommand.TOGGLE_SPLIT_VIEW))
        assertTrue(shell.panes.splitActive)
        assertEquals(1, shell.panes.primary.size)
        assertEquals(1, shell.panes.secondary.size)
        assertEquals(1, shell.panes.activePane)
        assertTrue(shell.panes.secondary.active!!.unsaved)

        // Collapse back to single view and open a second real document
        shell.panes.exitSplit()
        assertFalse(shell.panes.splitActive)
        assertEquals(2, shell.panes.primary.size)

        shell.panes.primary.activate(0)
        assertTrue(shell.apply(ShellCommand.TOGGLE_SPLIT_VIEW))
        assertTrue(shell.panes.splitActive)
        assertEquals(1, shell.panes.primary.size)
        assertEquals(1, shell.panes.secondary.size)
        assertEquals(shell.panes.primary.active!!.key != shell.panes.secondary.active!!.key, true)

        shell.panes.closeAll()
    }

    @Test
    fun `mirroring shares session, undo, dirty state, and closes without prompting until last view`() {
        val shell = DesktopShellState()
        shell.open(openTempNotebook("mirror-"))
        val left = shell.panes.primary.active!!
        val before = left.document.snapshot()

        assertTrue(shell.apply(ShellCommand.MIRROR_TAB_IN_SPLIT))
        assertTrue(shell.panes.splitActive)
        val right = shell.panes.secondary.active!!
        assertSame(left.document, right.document)
        assertSame(left.session, right.session)
        assertEquals(2, left.session.viewCount)
        assertTrue(left.session.isMirrored)
        assertNotNull(shell.panes.mirrorDotColors()[left.key])

        // Independent viewports
        left.page = 0
        right.page = 2
        assertEquals(0, left.page)
        assertEquals(2, right.page)

        // Shared edit, dirty dot, and undo
        left.document.editPage(0) { it }
        left.record(before)
        assertTrue(left.isDirty)
        assertTrue(right.isDirty)
        assertTrue(right.canUndo)

        // Closing one mirrored view succeeds immediately without dirty prompt and returns to single view
        assertTrue(shell.requestCloseTabInPane(paneIndex = 1, index = 0))
        assertNull(shell.closeRequest)
        assertFalse(shell.panes.splitActive)
        assertEquals(1, left.session.viewCount)
        assertTrue(left.isDirty)

        // Closing the window now prompts once for the remaining dirty session
        assertFalse(shell.requestExit())
        assertSame(left, shell.closeRequest?.tab)

        shell.panes.closeAll()
    }

    @Test
    fun `closing last tab in left pane collapses surviving right pane into single view`() {
        val shell = DesktopShellState()
        val f1 = openTempNotebook("left-")
        val f2 = openTempNotebook("right-")
        shell.open(f1)
        shell.open(f2)
        shell.panes.primary.activate(0)
        shell.panes.toggleSplit(shell::createBlankTab)
        val rightKey = shell.panes.secondary.active!!.key

        assertTrue(shell.requestCloseTabInPane(paneIndex = 0, index = 0))
        assertFalse(shell.panes.splitActive)
        assertEquals(0, shell.panes.activePane)
        assertEquals(rightKey, shell.panes.primary.active!!.key)

        shell.panes.closeAll()
    }

    @Test
    fun `swap panes and move tab to other pane keep focus consistent`() {
        val shell = DesktopShellState()
        shell.open(openTempNotebook("swap1-"))
        shell.open(openTempNotebook("swap2-"))
        shell.panes.primary.activate(0)
        shell.panes.toggleSplit(shell::createBlankTab)
        val leftKey = shell.panes.primary.active!!.key
        val rightKey = shell.panes.secondary.active!!.key

        shell.panes.swapPanes()
        assertEquals(rightKey, shell.panes.primary.active!!.key)
        assertEquals(leftKey, shell.panes.secondary.active!!.key)
        assertEquals(0, shell.panes.activePane)

        // Move the only tab from left to right collapses back to single view
        shell.panes.moveTabToPane(fromPane = 0, tabIndex = 0, toPane = 1)
        assertFalse(shell.panes.splitActive)
        assertEquals(2, shell.panes.primary.size)

        shell.panes.closeAll()
    }

    @Test
    fun `pen packet pan ignores tip-down outside canvas bounds`() {
        var focused = false
        var panned = false
        val pan = PenPacketPan(
            viewport = { Viewport() },
            pageW = 600f,
            pageH = 800f,
            viewW = 400f,
            viewH = 600f,
            density = 1f,
            onViewport = { panned = true },
            origin = { Offset(500f, 0f) },
            size = { Size(400f, 600f) },
            onFocusPane = { focused = true },
        )

        // Tip-down & drag on left pane (x = 100..200) must be ignored by right pane (x = 500..900)
        fun pkt(x: Float, y: Float, tip: Boolean, p: Float, t: Long) =
            PenPacket(x = x, y = y, pressure = p, tiltRad = null, azimuthRad = null, rotationRad = null, tip = tip, eraser = false, atNanos = t)
        pan.packet(pkt(100f, 200f, true, 0.5f, 1_000_000L))
        pan.packet(pkt(200f, 260f, true, 0.5f, 2_000_000L))
        pan.packet(pkt(200f, 260f, false, 0f, 3_000_000L))
        pan.flush()
        assertFalse(focused)
        assertFalse(panned)

        // Tip-down inside right pane (x = 600..680) focuses and pans
        pan.packet(pkt(600f, 200f, true, 0.5f, 10_000_000L))
        pan.packet(pkt(680f, 240f, true, 0.5f, 15_000_000L))
        pan.flush()
        assertTrue(focused)
        assertTrue(panned)
    }

    @Test
    fun `split workspace and title bar render cleanly in dark and light themes`() {
        val shell = DesktopShellState()
        shell.open(openTempNotebook("render1-"))
        shell.apply(ShellCommand.MIRROR_TAB_IN_SPLIT)
        shell.panes.secondary.active!!.page = 1

        fun renderWindow(light: Boolean) {
            DesktopTheme.use(light)
            val barState = DesktopMenuBarState()
            val actions = DesktopMenuBarActions(hasTab = true, splitView = true, focusMode = false)
            val barScene = ImageComposeScene(1100, 32, Density(1f)) {
                DesktopTheme.Apply {
                    DesktopMenuBar(barState, actions, searchTab = shell.active)
                }
            }
            val splitScene = ImageComposeScene(1100, 620, Density(1f)) {
                DesktopTheme.Apply {
                    Box(Modifier.size(1100.dp, 620.dp)) {
                        SplitWorkspace(
                            state = shell,
                            tablet = null,
                            inFocusMode = false,
                            onSavePicker = {},
                            onExportPdfPicker = {},
                            onInsertImagePicker = {},
                        )
                    }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                val barImg = ImageIO.read(ByteArrayInputStream(barScene.render().encodeToData()!!.bytes))
                val splitImg = ImageIO.read(ByteArrayInputStream(splitScene.render().encodeToData()!!.bytes))
                assertEquals(32, barImg.height)
                assertEquals(620, splitImg.height)
            } finally {
                barScene.close()
                splitScene.close()
            }
        }

        try {
            renderWindow(light = false)
            renderWindow(light = true)
        } finally {
            DesktopTheme.use(false)
            shell.panes.closeAll()
        }
    }
}
