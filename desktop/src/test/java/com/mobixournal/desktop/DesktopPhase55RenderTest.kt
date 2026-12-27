package com.mobixournal.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.PropertyCheckboxRow
import com.mobixournal.desktop.sheet.FigureShape
import com.mobixournal.desktop.shell.DesktopSearch
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.Header
import com.mobixournal.desktop.shell.LayerMenuActions
import com.mobixournal.desktop.shell.LayerRowInfo
import com.mobixournal.desktop.shell.StatusBar
import com.mobixournal.desktop.shell.TitleBarSearchField
import com.mobixournal.desktop.tools.CircuitToolbarPicker
import com.mobixournal.desktop.tools.CloseConfirmDialog
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.DesktopToolbar
import com.mobixournal.desktop.tools.FigureStrip
import com.mobixournal.desktop.tools.InspectorPair
import com.mobixournal.desktop.tools.LineStyleToolbarButton
import com.mobixournal.desktop.tools.LinesToolbarPicker
import com.mobixournal.desktop.tools.ScaleneTrapezoidDialog
import com.mobixournal.desktop.tools.ScaleneTriangleDialog
import com.mobixournal.desktop.tools.SectionCard
import com.mobixournal.desktop.tools.ShapesToolbarPicker
import com.mobixournal.desktop.tools.SwitchRow
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.Bounds
import com.mobixournal.render.CircuitFamily
import com.mobixournal.render.SearchHit
import com.mobixournal.render.TriangleKind
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalComposeUiApi::class)
class DesktopPhase55RenderTest {

    @get:Rule val temp = TemporaryFolder()

    private fun renderPng(name: String, width: Int, height: Int, light: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        DesktopTheme.use(light)
        try {
            val scene = ImageComposeScene(width, height, Density(1f)) {
                DesktopTheme.Apply {
                    Box(Modifier.fillMaxSize().background(DesktopTheme.desk)) {
                        content()
                    }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                scene.render(0L)
                var timeNs = 0L
                repeat(12) {
                    timeNs += 50_000_000L
                    Snapshot.sendApplyNotifications()
                    scene.render(timeNs)
                }
                val bytes = requireNotNull(scene.render(timeNs + 50_000_000L).encodeToData()?.bytes)
                File("build/desktop-render/$name.png").apply { parentFile?.mkdirs() }.writeBytes(bytes)
                assertTrue(bytes.isNotEmpty())
            } finally {
                scene.close()
            }
        } finally {
            DesktopTheme.use(false)
        }
    }

    private fun sampleState(withRecents: Boolean = false): DesktopShellState {
        val settings = DesktopSettings(temp.newFile("p55-${System.nanoTime()}.properties"))
        if (withRecents) {
            val nb1 = temp.newFile("Lecture Notes 01.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(2)) }
            val nb2 = temp.newFile("Quantum Mechanics.xopp").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
            settings.recents.record(nb2)
            settings.recents.record(nb1)
        }
        return DesktopShellState(settings).also {
            it.prefs.chooseNewDocumentFormat(it.prefs.newDocumentFormat)
            it.start(null)
        }
    }

    @Test
    fun `renders all Phase 5_5 surfaces in dark and light`() {
        val entryDark = sampleState(withRecents = true)
        renderPng("p55-entry-dark", 1040, 620, light = false) {
            DesktopShell(state = entryDark, onOpenPicker = {})
        }
        renderPng("p55-entry-light", 1040, 620, light = true) {
            DesktopShell(state = entryDark, onOpenPicker = {})
        }

        renderPng("p55-close-dialog-dark", 520, 260, light = false) {
            CloseConfirmDialog("Untitled 2", onSave = {}, onDiscard = {}, onCancel = {})
        }
        renderPng("p55-close-dialog-light", 520, 260, light = true) {
            CloseConfirmDialog("Untitled 2", onSave = {}, onDiscard = {}, onCancel = {})
        }

        renderPng("p55-trapezoid-dark", 520, 540, light = false) {
            ScaleneTrapezoidDialog(75.0, 60.0, onConfirm = { _, _ -> }, onDismiss = {})
        }
        renderPng("p55-trapezoid-light", 520, 540, light = true) {
            ScaleneTrapezoidDialog(75.0, 60.0, onConfirm = { _, _ -> }, onDismiss = {})
        }
        renderPng("p55-triangle-dark", 520, 540, light = false) {
            ScaleneTriangleDialog(45.0, 60.0, 75.0, onConfirm = { _, _, _ -> }, onDismiss = {})
        }
        renderPng("p55-triangle-light", 520, 540, light = true) {
            ScaleneTriangleDialog(45.0, 60.0, 75.0, onConfirm = { _, _, _ -> }, onDismiss = {})
        }

        val stateWithTab = sampleState()
        val nb = temp.newFile("FindDemo.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(4)) }
        stateWithTab.open(nb)
        val tab = stateWithTab.active!!
        tab.searchOpen = true
        tab.searchQuery = "eigenvalue"
        val findHits = DesktopSearch(
            query = "eigenvalue",
            hits = listOf(
                SearchHit(0, listOf(Bounds(10.0, 10.0, 50.0, 20.0)), "eigenvalue one"),
                SearchHit(1, listOf(Bounds(10.0, 10.0, 50.0, 20.0)), "eigenvalue two"),
                SearchHit(2, listOf(Bounds(10.0, 10.0, 50.0, 20.0)), "eigenvalue three"),
            ),
        )
        tab.search = findHits
        renderPng("p55-shell-find-status-dark", 1100, 680, light = false) {
            DesktopShell(state = stateWithTab, onOpenPicker = {})
        }
        tab.search = findHits
        renderPng("p55-shell-find-status-light", 1100, 680, light = true) {
            DesktopShell(state = stateWithTab, onOpenPicker = {})
        }
        tab.search = findHits
        renderPng("p55-find-bar-dark", 320, 40, light = false) {
            Box(Modifier.background(DesktopTheme.headerBand).padding(horizontal = 12.dp, vertical = 9.dp)) {
                TitleBarSearchField(tab, onQuery = {}, onNext = {}, onPrevious = {}, onClose = {})
            }
        }
        val layers = LayerMenuActions(
            canManage = true,
            layers = listOf(LayerRowInfo(0, "Layer 1", visible = true, active = true)),
        )
        renderPng("p55-status-bar-dark", 960, 36, light = false) {
            StatusBar(tab = tab, frameTime = false, layers = layers)
        }
        renderPng("p55-status-bar-light", 960, 36, light = true) {
            StatusBar(tab = tab, frameTime = false, layers = layers)
        }
        renderPng("p55-inspector-checkbox-dark", 340, 120, light = false) {
            Box(Modifier.fillMaxWidth().background(DesktopTheme.sidebarBand).padding(8.dp)) {
                SectionCard("Display") {
                    InspectorPair(
                        left = { SwitchRow("Critical points", false) {} },
                        right = { SwitchRow("Derivative", true) {} },
                    )
                    InspectorPair(
                        left = { SwitchRow("Summary", false) {} },
                        right = { SwitchRow("Shade integral", false) {} },
                    )
                }
            }
        }
        renderPng("p55-checkbox-dark", 280, 90, light = false) {
            Column(Modifier.fillMaxWidth().background(DesktopTheme.sidebarBand).padding(12.dp)) {
                PropertyCheckboxRow("Header row", checked = true, onChange = {})
                PropertyCheckboxRow("Show grid", checked = false, onChange = {})
            }
        }
        val strip = FigureStrip(shape = FigureShape(triangleKind = TriangleKind.EQUILATERAL))
        renderPng("p55-shapes-rect-dark", 340, 180, light = false) {
            Box(Modifier.padding(12.dp)) {
                ShapesToolbarPicker(DesktopTool.RECTANGLE, strip, onSelect = {}, onDismiss = {})
            }
        }
        renderPng("p55-shapes-triangle-dark", 340, 290, light = false) {
            Box(Modifier.padding(12.dp)) {
                ShapesToolbarPicker(DesktopTool.TRIANGLE, strip, onSelect = {}, onDismiss = {})
            }
        }
        renderPng("p55-shapes-trapezoid-dark", 340, 270, light = false) {
            Box(Modifier.padding(12.dp)) {
                ShapesToolbarPicker(DesktopTool.TRAPEZOID, strip, onSelect = {}, onDismiss = {})
            }
        }
        renderPng("p55-shapes-polygon-dark", 340, 270, light = false) {
            Box(Modifier.padding(12.dp)) {
                ShapesToolbarPicker(DesktopTool.POLYGON, strip, onSelect = {}, onDismiss = {})
            }
        }
        renderPng("p55-lines-picker-dark", 260, 170, light = false) {
            Box(Modifier.padding(12.dp)) {
                LinesToolbarPicker(DesktopTool.ARROW, onSelect = {}, onDismiss = {})
            }
        }
        renderPng("p55-circuits-passive-dark", 500, 300, light = false) {
            Box(Modifier.padding(12.dp)) {
                CircuitToolbarPicker(CircuitFamily.PASSIVE, emptyMap(), onPickPart = { _, _ -> }, onDismiss = {})
            }
        }
        renderPng("p55-circuits-active-dark", 500, 300, light = false) {
            Box(Modifier.padding(12.dp)) {
                CircuitToolbarPicker(CircuitFamily.ACTIVE, emptyMap(), onPickPart = { _, _ -> }, onDismiss = {})
            }
        }
        renderPng("p55-circuits-logic-dark", 500, 300, light = false) {
            Box(Modifier.padding(12.dp)) {
                CircuitToolbarPicker(CircuitFamily.LOGIC, emptyMap(), onPickPart = { _, _ -> }, onDismiss = {})
            }
        }
        val toolbarFile = temp.newFile("toolbar-row2.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val toolbarState = DesktopShellState(DesktopSettings(temp.newFile("tb-render.properties")))
        toolbarState.open(toolbarFile)
        val toolbarTab = toolbarState.active!!
        renderPng("p55-toolbar-row2-dark", 1200, 64, light = false) {
            DesktopToolbar(
                state = toolbarState,
                activeTab = toolbarTab,
                onOpenPicker = {},
                onSavePicker = {},
                onExportPdfPicker = {},
                onInsertImagePicker = {},
            )
        }
        val secondTabFile = temp.newFile("Analisi-2.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        val thirdTabFile = temp.newFile("Circuiti.mobix").also { SyntheticNotebook.write(it, SyntheticNotebook.pages(1)) }
        toolbarTab.record(toolbarTab.document.snapshot())
        toolbarState.open(secondTabFile)
        toolbarState.open(thirdTabFile)
        toolbarState.active?.let { it.record(it.document.snapshot()) }
        toolbarState.tabs.activate(0)
        for ((suffix, isLight) in listOf("dark" to false, "light" to true)) {
            renderPng("p55-toolbar-and-tabs-$suffix", 1200, 140, light = isLight) {
                Column(Modifier.fillMaxSize().background(DesktopTheme.desk)) {
                    DesktopToolbar(
                        state = toolbarState,
                        activeTab = toolbarState.active!!,
                        onOpenPicker = {},
                        onSavePicker = {},
                        onExportPdfPicker = {},
                        onInsertImagePicker = {},
                    )
                    Header(
                        tabs = toolbarState.tabs,
                        onActivate = {},
                        onClose = {},
                        onMove = { _, _ -> },
                        onNew = {},
                    )
                }
            }
        }
        renderPng("p55-linestyle-dark", 120, 44, light = false) {
            Box(Modifier.padding(8.dp)) {
                LineStyleToolbarButton(selected = LineStyle.DASH_DOT, onSelect = {})
            }
        }
        toolbarState.tabs.closeAll()
    }
}
