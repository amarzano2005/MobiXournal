package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.shapeKind
import com.mobixournal.desktop.ink.shapeStrokesFromDrag
import com.mobixournal.desktop.io.DesktopDocuments
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.sheet.DesktopDimensionLabel
import com.mobixournal.desktop.sheet.commitDimensionShape
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.WindowEscape
import com.mobixournal.desktop.tools.DESKTOP_TOOLS_THAT_ACT
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.toolNamed
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TextElement
import com.mobixournal.render.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopParityToolsTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `dimension tool commits two strokes and measurement label in one undo step`() {
        assertEquals(ShapeKind.DIMENSION, DesktopTool.DIMENSION.shapeKind())
        assertTrue(DesktopTool.DIMENSION in DESKTOP_TOOLS_THAT_ACT)
        val halves = shapeStrokesFromDrag(ShapeKind.DIMENSION, 100.0, 100.0, 200.0, 100.0, 1.5f, false)
        assertEquals(2, halves.size)

        val doc = DesktopDocuments.blank(temp.newFile("dim.mobix"), widthPt = 595.0, heightPt = 842.0)
        val tab = DesktopTab(doc)
        commitDimensionShape(100.0, 100.0, 200.0, 100.0, tab, DesktopInk(), onEdited = {})
        val committed = tab.document.page(0).layers.first().elements
        assertEquals(3, committed.size)
        assertTrue(committed[0] is Stroke)
        assertTrue(committed[1] is Stroke)
        val label = committed[2] as TextElement
        assertEquals(DesktopDimensionLabel.textElement(100.0, 100.0, 200.0, 100.0, DesktopInk().colour)?.content, label.content)
        assertTrue(tab.canUndo)
        assertTrue(tab.undo())
        assertTrue(tab.document.page(0).layers.first().elements.isEmpty())
    }

    @Test
    fun `retired background flatten tool migrates to marquee and is absent from entries`() {
        assertTrue(DesktopTool.entries.none { it.name == "BG_SELECT" })
        assertEquals(DesktopTool.MARQUEE, toolNamed("BG_SELECT", DesktopTool.PEN))
    }

    @Test
    fun `focus mode is session-only, preferences persist, and escape exits cleanly`() {
        val file = temp.newFile("desktop.properties")
        val settings = DesktopSettings(file)
        assertTrue(settings.focus.autoFullScreen)
        settings.focus.autoFullScreen = false
        assertFalse(DesktopSettings(file).focus.autoFullScreen)

        val state = DesktopShellState(settings)
        assertFalse(state.prefs.focusMode)
        state.prefs.chooseFocusMode(true)
        assertTrue(state.prefs.focusMode)
        assertTrue(WindowEscape.keys(state))
        assertFalse(state.prefs.focusMode)
    }
}
