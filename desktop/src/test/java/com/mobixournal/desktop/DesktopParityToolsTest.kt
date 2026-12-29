package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.shapeKind
import com.mobixournal.desktop.ink.shapeStrokesFromDrag
import com.mobixournal.desktop.io.DesktopDocuments
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.sheet.DesktopBackgroundSelection
import com.mobixournal.desktop.sheet.DesktopClipboard
import com.mobixournal.desktop.sheet.DesktopDimensionLabel
import com.mobixournal.desktop.sheet.commitDimensionShape
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.WindowEscape
import com.mobixournal.desktop.tools.DESKTOP_TOOLS_THAT_ACT
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.rectRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun `background flatten clips renders png and cuts enclosed elements`() {
        assertTrue(DesktopTool.BG_SELECT in DESKTOP_TOOLS_THAT_ACT)
        val inside = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = "round",
            uniformWidth = true,
            points = listOf(StrokePoint(40.0, 40.0, 2.0), StrokePoint(80.0, 60.0, 2.0)),
        )
        val outside = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = "round",
            uniformWidth = true,
            points = listOf(StrokePoint(300.0, 300.0, 2.0), StrokePoint(360.0, 340.0, 2.0)),
        )
        val page = Page(width = 400.0, height = 400.0, background = Background.Solid(0xFFFFFFFF.toInt(), "plain"), layers = listOf(Layer(elements = listOf(inside, outside))))
        val doc = DesktopDocuments.blank(temp.newFile("bg.mobix"), widthPt = 400.0, heightPt = 400.0)
        doc.editPage(0) { page }
        val tab = DesktopTab(doc)
        val clipped = DesktopBackgroundSelection.clipToPage(page, rectRegion(-20.0, -10.0, 120.0, 120.0))
        assertNotNull(clipped)
        assertEquals(0.0, clipped!!.bounds.left, 0.0)
        assertEquals(0.0, clipped.bounds.top, 0.0)
        tab.backgroundRegion = clipped

        val clipboard = DesktopClipboard()
        assertTrue(DesktopBackgroundSelection.cut(tab, clipboard, scale = 1f))
        assertNull(tab.backgroundRegion)
        val copied = clipboard.elements.single() as ImageElement
        assertTrue(copied.data.size > 16)
        assertEquals(1, tab.document.page(0).layers.first().elements.size)
        assertTrue(tab.undo())
        assertEquals(2, tab.document.page(0).layers.first().elements.size)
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
