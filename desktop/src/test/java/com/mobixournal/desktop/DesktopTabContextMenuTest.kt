package com.mobixournal.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.MenuBarEntry
import com.mobixournal.desktop.shell.MenuMetrics
import com.mobixournal.desktop.shell.TabContextActions
import com.mobixournal.desktop.shell.TabContextMenuPanel
import com.mobixournal.desktop.shell.buildTabContextItems
import com.mobixournal.desktop.shell.requestCloseOtherTabs
import com.mobixournal.format.mobix.SyntheticNotebook
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalComposeUiApi::class)
class DesktopTabContextMenuTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `tab context items enable actions based on tab count, dirty state and backing file`() {
        val file = temp.newFile("notes.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val savedTab = DesktopTab(DocumentLoader.load(file))
        val single = buildTabContextItems(savedTab, tabCount = 1, actions = TabContextActions())
            .filterIsInstance<MenuBarEntry.Item>().associateBy { it.id }

        assertTrue(single.getValue("close").enabled)
        assertFalse(single.getValue("close_others").enabled)
        assertTrue(single.getValue("rename").enabled)
        assertFalse(single.getValue("save").enabled)
        assertTrue(single.getValue("save_as").enabled)
        assertTrue(single.getValue("export_pdf").enabled)
        assertTrue(single.getValue("copy_path").enabled)

        val unsavedTab = DesktopTab(DocumentLoader.load(file), unsaved = true)
        val multi = buildTabContextItems(unsavedTab, tabCount = 2, actions = TabContextActions())
            .filterIsInstance<MenuBarEntry.Item>().associateBy { it.id }
        assertTrue(multi.getValue("close_others").enabled)
        assertTrue(multi.getValue("save").enabled)
        assertFalse(multi.getValue("copy_path").enabled)
    }

    @Test
    fun `requestCloseOtherTabs closes clean tabs and prompts on dirty tab`() {
        val state = DesktopShellState()
        val f1 = temp.newFile("a.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val f2 = temp.newFile("b.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val f3 = temp.newFile("c.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val keep = state.tabs.open(DocumentLoader.load(f1))
        val clean = state.tabs.open(DocumentLoader.load(f2))
        val dirty = state.tabs.open(DocumentLoader.load(f3))
        dirty.record(dirty.document.snapshot())

        assertFalse(state.requestCloseOtherTabs(0))
        // Clean tab was closed, dirty tab opened the Save/Discard/Cancel prompt.
        assertEquals(listOf(keep, dirty), state.tabs.all)
        assertEquals(dirty, state.closeRequest?.tab)
        assertFalse(state.tabs.all.contains(clean))
    }

    @Test
    fun `tab context menu panel renders and invokes rename`() {
        val file = temp.newFile("panel.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val tab = DesktopTab(DocumentLoader.load(file))
        var renamed = 0
        var dismissed = 0
        val scene = ImageComposeScene(MenuMetrics.width.value.toInt(), 260, Density(1f)) {
            Box(Modifier.size(MenuMetrics.width, 260.dp).background(DesktopTheme.desk)) {
                TabContextMenuPanel(
                    tab = tab,
                    tabCount = 2,
                    actions = TabContextActions(onRename = { renamed++ }),
                    onDismiss = { dismissed++ },
                )
            }
        }
        try {
            Snapshot.sendApplyNotifications()
            val bytes = requireNotNull(scene.render().encodeToData()?.bytes)
            File("build/desktop-render/desktop-tab-context-menu.png").apply { parentFile?.mkdirs() }.writeBytes(bytes)
            // Close (0), Close others (1), Divider, Rename (2)
            val renameY = MenuMetrics.inset.value + MenuMetrics.rowHeight.value * 2 + MenuMetrics.dividerHeight.value + MenuMetrics.rowHeight.value / 2f
            scene.sendPointerEvent(
                PointerEventType.Press,
                listOf(ComposeScenePointer(PointerId(1), Offset(60f, renameY), true, PointerType.Mouse, 1f)),
                buttons = PointerButtons(isPrimaryPressed = true),
                timeMillis = 1000L,
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                listOf(ComposeScenePointer(PointerId(1), Offset(60f, renameY), false, PointerType.Mouse, 1f)),
                buttons = PointerButtons(),
                timeMillis = 1032L,
            )
            Snapshot.sendApplyNotifications()
            scene.render()
            assertEquals(1, renamed)
            assertEquals(1, dismissed)
        } finally {
            scene.close()
        }
    }
}
