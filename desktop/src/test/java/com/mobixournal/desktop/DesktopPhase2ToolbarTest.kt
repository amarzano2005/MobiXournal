package com.mobixournal.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.ink.withElement
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.MenuBarMetrics
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.confirmCloseDiscard
import com.mobixournal.desktop.shell.requestCloseOtherTabs
import com.mobixournal.desktop.shell.shellCommand
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.DesktopToolbar
import com.mobixournal.desktop.tools.TOOLBAR_TWO_ROW_HEIGHT
import com.mobixournal.desktop.tools.selectTool
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalComposeUiApi::class)
class DesktopPhase2ToolbarTest {

    @get:Rule
    val temp = TemporaryFolder()

    @After
    fun resetTheme() {
        DesktopTheme.use(false)
    }

    private fun newState(): DesktopShellState =
        DesktopShellState(DesktopSettings(temp.newFile("p2-${System.nanoTime()}.properties"))).also {
            it.prefs.chooseNewDocumentFormat(DesktopNewDocumentFormat.MOBIX)
        }

    private fun notebook(name: String): File = temp.newFile(name).also {
        SyntheticNotebook.write(it, SyntheticNotebook.pages(2))
    }

    private fun DesktopTab.markDirty() {
        record(document.snapshot())
        document.editPage(0) { page ->
            page.withElement(
                Stroke(Tool.PEN, 0xFF000000.toInt(), "round", listOf(StrokePoint(10.0, 10.0, 2.0), StrokePoint(40.0, 40.0, 2.0)), true),
            )
        }
    }

    @Test
    fun `ctrl N opens a new document with nothing open and with a tab open`() {
        val state = newState()
        assertEquals(ShellCommand.NEW, shellCommand(ShortcutTable.defaults(), Key.N, ctrl = true, shift = false))
        assertEquals(ShellCommand.OPEN, shellCommand(ShortcutTable.defaults(), Key.O, ctrl = true, shift = false))
        assertEquals(ShellCommand.TOGGLE_SIDEBAR, shellCommand(ShortcutTable.defaults(), Key.F12, ctrl = false, shift = false))

        assertTrue(state.apply(ShellCommand.NEW))
        assertEquals(1, state.tabs.size)
        assertTrue(state.apply(ShellCommand.NEW))
        assertEquals(2, state.tabs.size)
        state.tabs.closeAll()
    }

    @Test
    fun `close others queues multiple dirty tabs and returns to the kept tab`() {
        val state = newState()
        try {
            state.open(notebook("keep.mobix"))
            state.open(notebook("clean.mobix"))
            state.open(notebook("dirty1.mobix"))
            state.open(notebook("dirty2.mobix"))
            state.tabs.all[2].markDirty()
            state.tabs.all[3].markDirty()

            assertFalse(state.requestCloseOtherTabs(keepIndex = 0))
            // Clean tab closed immediately; dirty1 is prompted first.
            assertEquals(listOf("keep.mobix", "dirty1.mobix", "dirty2.mobix"), state.tabs.all.map { it.title })
            assertEquals("dirty1.mobix", state.closeRequest?.tab?.title)

            state.confirmCloseDiscard()
            assertEquals(listOf("keep.mobix", "dirty2.mobix"), state.tabs.all.map { it.title })
            assertEquals("dirty2.mobix", state.closeRequest?.tab?.title)

            state.confirmCloseDiscard()
            assertNull(state.closeRequest)
            assertEquals(listOf("keep.mobix"), state.tabs.all.map { it.title })
            assertEquals("keep.mobix", state.active?.title)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `toolbar keeps constant 64dp height when switching between pen and text and updates defaults`() {
        val state = newState()
        val tab = state.tabs.open(DocumentLoader.load(notebook("tb.mobix")))
        try {
            state.textBox.toggleBold()
            state.textBox.setFontSize(22.0)
            assertTrue(state.textBox.defaultBold)
            assertEquals(22.0, state.textBox.defaultSizePt ?: 0.0, 0.001)

            fun renderFor(tool: DesktopTool, light: Boolean): ByteArray {
                DesktopTheme.use(light)
                state.selectTool(tool)
                val scene = ImageComposeScene(1100, TOOLBAR_TWO_ROW_HEIGHT.value.toInt(), Density(1f)) {
                    DesktopTheme.Apply {
                        DesktopToolbar(
                            state = state,
                            activeTab = tab,
                            onOpenPicker = {},
                            onSavePicker = {},
                            onExportPdfPicker = {},
                            onInsertImagePicker = {},
                        )
                    }
                }
                return try {
                    Snapshot.sendApplyNotifications()
                    requireNotNull(scene.render().encodeToData()?.bytes)
                } finally {
                    scene.close()
                }
            }

            val penDark = renderFor(DesktopTool.PEN, light = false)
            val textDark = renderFor(DesktopTool.TEXT, light = false)
            val penLight = renderFor(DesktopTool.PEN, light = true)
            assertTrue(penDark.isNotEmpty() && textDark.isNotEmpty() && penLight.isNotEmpty())
            assertFalse("switching Pen -> Text transforms Row 2 controls", penDark.contentEquals(textDark))
            assertFalse("Classic Light repaints toolbar", penDark.contentEquals(penLight))
            assertEquals(TOOLBAR_TWO_ROW_HEIGHT.value.toInt(), ImageIO.read(ByteArrayInputStream(textDark)).height)
        } finally {
            state.tabs.closeAll()
        }
    }

    @Test
    fun `entry screen hides toolbars and tab bar when no document is open`() {
        val state = newState()
        state.start(null)
        assertNull(state.active)
        val scene = ImageComposeScene(1100, 720, Density(1f)) {
            DesktopTheme.Apply {
                DesktopShell(state = state, onOpenPicker = {})
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            val bytes = requireNotNull(scene.render().encodeToData()?.bytes)
            assertNotNull(bytes)
            val img = ImageIO.read(ByteArrayInputStream(bytes))
            // Directly below the 24 dp MenuBar sits the EntryScreen background (glass), NOT a toolbar divider/tab bar.
            val belowMenuY = MenuBarMetrics.height.value.toInt() + 18
            assertEquals(
                DesktopTheme.glass.toArgb() and 0xFFFFFF,
                img.getRGB(500, belowMenuY) and 0xFFFFFF,
            )
        } finally {
            scene.close()
        }
    }
}
