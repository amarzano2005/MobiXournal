package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopPdfIndex
import com.mobixournal.desktop.io.DesktopPdfTextHighlight
import com.mobixournal.desktop.io.DesktopPdfTextSelect
import com.mobixournal.desktop.io.DesktopPdfTextSelection
import com.mobixournal.desktop.io.DesktopPdfTextSelectionEdit
import com.mobixournal.desktop.io.DesktopPdfTextStrikethrough
import com.mobixournal.desktop.io.DesktopPdfTextUnderline
import com.mobixournal.desktop.io.pdfTextCopyUi
import com.mobixournal.desktop.sheet.PageBackdrop
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.render.PdfAnnotationKind

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool
import com.mobixournal.render.PdfWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The PDF text selection's rules: a press anchors the word under it, a drag extends the range in reading
 * order, and the selected text is the words joined — the tablet's own `PdfTextIndex` answers, not a second
 * hit test.
 *
 * The other half is what the selection is **not**: nothing on the page changes, no undo step is recorded,
 * and a page with no text layer says so instead of selecting silently.
 */
class DesktopPdfTextSelectionTest {

    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `a press inside a word anchors that word`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            val begun = DesktopPdfTextSelect.begin(tab, 55.0, 106.0)
            assertEquals(0, begun?.anchor)
            assertEquals(0, begun?.focus)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `a drag extends the range in reading order, keeping the anchor`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            val begun = DesktopPdfTextSelect.begin(tab, 55.0, 106.0)!!
            val extended = DesktopPdfTextSelect.extend(tab, begun, 170.0, 106.0)
            assertEquals(0, extended.anchor)
            assertEquals(1, extended.focus)
            assertEquals("Magnetic highlighter", DesktopPdfTextSelect.text(tab, extended))
            assertEquals(2, DesktopPdfTextSelect.boxes(tab, extended).size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `a drag back to the anchor shrinks the selection to one word`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            val begun = DesktopPdfTextSelect.begin(tab, 55.0, 106.0)!!
            val back = DesktopPdfTextSelect.extend(tab, begun.copy(focus = 1), 55.0, 106.0)
            assertEquals("Magnetic", DesktopPdfTextSelect.text(tab, back))
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `the range reads either direction`() {
        val selection = DesktopPdfTextSelection(page = 0, anchor = 1, focus = 0)
        assertEquals(0, selection.first)
        assertEquals(1, selection.last)
    }

    @Test
    fun `selecting writes nothing and records no undo step`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            val before = tab.document.page(0)
            val begun = DesktopPdfTextSelect.begin(tab, 55.0, 106.0)!!
            DesktopPdfTextSelect.extend(tab, begun, 170.0, 106.0)
            assertEquals("the page is untouched", before, tab.document.page(0))
            assertEquals(0, tab.document.edits)
            assertFalse(tab.canUndo)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `Highlight writes ordinary highlighter bands, and one undo takes them all back`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            assertTrue(DesktopPdfTextHighlight.highlight(tab, 0xFFFFFF00.toInt()))
            val bands = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals("one band over the one selected line", 1, bands.size)
            assertEquals(Tool.HIGHLIGHTER, bands.single().tool)
            assertTrue("a highlight is a band, not a growing stroke", bands.single().uniformWidth)
            assertEquals(2, bands.single().points.size)
            assertEquals(1, tab.document.edits)
            assertTrue("the whole highlight is one undo step", tab.canUndo)
            assertTrue(tab.undo())
            assertTrue(
                "undo takes every band of the selection back",
                tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().isEmpty(),
            )
            assertTrue("and redo puts them back", tab.redo())
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `Highlight without a selection writes nothing`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            assertFalse(DesktopPdfTextHighlight.highlight(tab, 0xFFFFFF00.toInt()))
            assertFalse(tab.canUndo)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `Underline writes one thin pen rule under the line, and one undo takes it back`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            assertTrue(DesktopPdfTextUnderline.underline(tab, 0xFF1A237E.toInt(), 1.2))
            val rules = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals("one rule over the one selected line", 1, rules.size)
            val rule = rules.single()
            assertEquals("ordinary pen ink, not a highlighter band", Tool.PEN, rule.tool)
            assertTrue("a constant width, never a pressure profile", rule.uniformWidth)
            assertEquals(2, rule.points.size)
            assertEquals("the rule is level", rule.points[0].y, rule.points[1].y, 1e-9)
            assertEquals("in the pen's own colour", 0xFF1A237E.toInt(), rule.color)
            assertEquals(1.2, rule.points[0].width, 1e-9)
            assertEquals(1, tab.document.edits)
            assertTrue("the whole underline is one undo step", tab.canUndo)
            assertTrue(tab.undo())
            assertTrue(
                "undo takes the rule back",
                tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().isEmpty(),
            )
            assertTrue("and redo puts it back", tab.redo())
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `Underline without a selection writes nothing`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            assertFalse(DesktopPdfTextUnderline.underline(tab, 0xFF000000.toInt(), 1.2))
            assertFalse(tab.canUndo)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `a page that is not a PDF selects nothing`() {
        val model = com.mobixournal.format.model.Document(
            pages = listOf(
                Page(
                    width = 595.0,
                    height = 842.0,
                    background = Background.Solid(color = 0xFFFFFFFF.toInt(), style = "plain", config = ""),
                    layers = listOf(Layer(emptyList())),
                ),
            ),
        )
        val document = DesktopDocument(
            file = temp.newFile("plain.xopp"),
            source = com.mobixournal.format.mobix.PageSource.of(model),
            model = model,
            container = DesktopContainer.XOPP_GZIP,
            backdrop = PageBackdrop(bundled = { null }, documentDir = temp.root),
        )
        val tab = DesktopTabs().open(document)
        try {
            // An index is present (a PDF tab), but this page names no PDF sheet.
            tab.pdfIndex = DesktopPdfIndex(
                com.mobixournal.render.PdfTextIndex(listOf(DesktopPdfFixture.LINE)),
                com.mobixournal.render.PdfOutline.EMPTY,
            )
            assertNull(DesktopPdfTextSelect.begin(tab, 55.0, 106.0))
            assertEquals(emptyList<PdfWord>(), DesktopPdfTextSelect.wordsOf(tab))
        } finally {
            document.close()
        }
    }

    @Test
    fun `Strikethrough writes a centered rule as one undo step and keeps selection until dismissed`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            assertTrue(DesktopPdfTextStrikethrough.strikethrough(tab, 0xFFD32F2F.toInt(), 1.2))
            assertNotNull("committing keeps selection open until outside click", tab.pdfTextSelection)
            val rules = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals(1, rules.size)
            val rule = rules.single()
            assertEquals(Tool.PEN, rule.tool)
            assertEquals(0xFFD32F2F.toInt(), rule.color)
            assertEquals(rule.points[0].y, rule.points[1].y, 1e-9)
            assertTrue("centered inside line vertical span", rule.points[0].y in 100.0..112.0)
            assertTrue(tab.canUndo)
            assertTrue(tab.undo())
            assertTrue(tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().isEmpty())
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `focusSpanOf resolves focus even when selection starts after index zero`() {
        val fourWords = listOf(
            PdfWord("First", 20.0, 40.0, 60.0, 52.0),
            PdfWord("Second", 66.0, 40.0, 110.0, 52.0),
            PdfWord("Third", 20.0, 80.0, 60.0, 92.0),
            PdfWord("Fourth", 66.0, 80.0, 115.0, 92.0),
        )
        val tab = DesktopPdfFixture.tab(temp.root, words = listOf(fourWords))
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 2, focus = 3)
            val ui = pdfTextCopyUi(
                tab = tab,
                highlightColour = 0xFFFFEB3B.toInt(),
                pen = com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f),
            )
            assertTrue("active span resolved for focus word at index 3", ui.active != null)
            assertEquals(80.0, ui.active!!.top, 1e-6)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `combinable selection styles toggle off on second click and recolor in place`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            // First tap turns Highlight ON.
            assertTrue(DesktopPdfTextSelectionEdit.toggleStyle(tab, PdfAnnotationKind.HIGHLIGHT, 0xFFFFEB3B.toInt()))
            assertEquals(1, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)
            // Combining Underline adds a second stroke without removing Highlight.
            assertTrue(DesktopPdfTextSelectionEdit.toggleStyle(tab, PdfAnnotationKind.UNDERLINE, 0xFF000000.toInt()))
            assertEquals(2, tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().size)
            // Picking a new colour recolours Underline in place without stacking a 3rd stroke.
            assertTrue(DesktopPdfTextSelectionEdit.applyOrRecolorStyle(tab, PdfAnnotationKind.UNDERLINE, 0xFF00AA00.toInt()))
            val recolored = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals(2, recolored.size)
            assertEquals(0xFF00AA00.toInt(), recolored.last().color)
            // Re-clicking Highlight toggles it OFF, leaving only Underline.
            assertFalse(DesktopPdfTextSelectionEdit.toggleStyle(tab, PdfAnnotationKind.HIGHLIGHT, 0xFFFFEB3B.toInt()))
            val remaining = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals(1, remaining.size)
            assertEquals(Tool.PEN, remaining.single().tool)
            // Re-clicking Underline toggles it OFF too, leaving no strokes.
            assertFalse(DesktopPdfTextSelectionEdit.toggleStyle(tab, PdfAnnotationKind.UNDERLINE, 0xFF00AA00.toInt()))
            assertTrue(tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>().isEmpty())
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `re-selecting already annotated text seeds initialStyles and allows toggling off`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            assertTrue(DesktopPdfTextHighlight.highlight(tab, 0xFF2196F3.toInt()))
            assertTrue(DesktopPdfTextUnderline.underline(tab, 0xFFD32F2F.toInt()))

            // Simulate deselecting and later re-selecting the same words.
            tab.pdfTextSelection = null
            tab.pdfAppliedSelection.clear()
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)

            val ui = pdfTextCopyUi(
                tab = tab,
                highlightColour = 0xFFFFEB3B.toInt(),
                pen = com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f),
            )
            assertEquals(setOf(PdfAnnotationKind.HIGHLIGHT, PdfAnnotationKind.UNDERLINE), ui.initialStyles.keys)
            assertEquals(0xFF2196F3.toInt(), ui.initialStyles[PdfAnnotationKind.HIGHLIGHT])
            assertEquals(0xFFD32F2F.toInt(), ui.initialStyles[PdfAnnotationKind.UNDERLINE])

            // Re-clicking Highlight toggles off the pre-existing highlight stroke.
            assertFalse(ui.onToggleStyle!!.invoke(PdfAnnotationKind.HIGHLIGHT, 0xFFFFEB3B.toInt()))
            val remaining = tab.document.page(0).layers.flatMap { it.elements }.filterIsInstance<Stroke>()
            assertEquals(1, remaining.size)
            assertEquals(Tool.PEN, remaining.single().tool)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `focusSpanOf picks the matching column on two-column layouts`() {
        val leftCol = PdfWord("LeftWord", 20.0, 100.0, 120.0, 112.0)
        val rightCol = PdfWord("RightWord", 300.0, 100.0, 410.0, 112.0)
        val spans = listOf(
            com.mobixournal.render.PdfSelectionSpan(20.0, 100.0, 120.0, 112.0),
            com.mobixournal.render.PdfSelectionSpan(300.0, 100.0, 410.0, 112.0),
        )
        val picked = com.mobixournal.desktop.io.focusSpanOf(
            DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1),
            listOf(leftCol, rightCol),
            spans,
        )
        assertEquals(300.0, picked!!.left, 1e-6)
    }

    @Test
    fun `keyboard shortcuts support Ctrl+A and Shift+Arrows without turning pages`() {
        val words = listOf(
            PdfWord("One", 20.0, 40.0, 60.0, 52.0),
            PdfWord("Two", 70.0, 40.0, 110.0, 52.0),
            PdfWord("Three", 20.0, 60.0, 70.0, 72.0),
        )
        val tab = DesktopPdfFixture.tab(temp.root, words = listOf(words))
        try {
            assertTrue(
                com.mobixournal.desktop.io.handlePdfTextKey(
                    tab, com.mobixournal.desktop.tools.DesktopTool.HAND,
                    androidx.compose.ui.input.key.Key.A, ctrl = true, shift = false, alt = false,
                ),
            )
            assertEquals(0, tab.pdfTextSelection!!.first)
            assertEquals(2, tab.pdfTextSelection!!.last)
            assertFalse("keyboard selection never shows touch handles", tab.pdfTextTouchHandles)

            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 0)
            assertTrue(
                com.mobixournal.desktop.io.handlePdfTextKey(
                    tab, com.mobixournal.desktop.tools.DesktopTool.HAND,
                    androidx.compose.ui.input.key.Key.DirectionRight, ctrl = true, shift = true, alt = false,
                ),
            )
            assertEquals(1, tab.pdfTextSelection!!.focus)
            assertTrue(
                com.mobixournal.desktop.io.handlePdfTextKey(
                    tab, com.mobixournal.desktop.tools.DesktopTool.HAND,
                    androidx.compose.ui.input.key.Key.DirectionDown, ctrl = false, shift = true, alt = false,
                ),
            )
            assertEquals(2, tab.pdfTextSelection!!.focus)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `pdfTextAvailabilityOf reports INDEXING for unloaded lazy pages`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            val lazy = com.mobixournal.render.PdfTextIndex.lazy(2)
            lazy.setPageWords(1, DesktopPdfFixture.LINE)
            val key = "lazy-test-key"
            tab.pdfIndexKey = key
            tab.pdfIndex = DesktopPdfIndex(lazy, com.mobixournal.render.PdfOutline.EMPTY)
            com.mobixournal.desktop.io.DesktopPdfTextStatus.ready(key)
            val avail = com.mobixournal.desktop.io.pdfTextAvailabilityOf(tab)
            assertEquals(com.mobixournal.render.PdfTextPhase.INDEXING, avail.phase)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `pdfTextCopyUi hides handles for mouse selections and exposes them for touch`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            tab.pdfTextTouchHandles = false
            val mouseUi = pdfTextCopyUi(tab, 0xFFFFFF00.toInt(), com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f))
            assertTrue(mouseUi.handles.isEmpty())

            tab.pdfTextTouchHandles = true
            val touchUi = pdfTextCopyUi(tab, 0xFFFFFF00.toInt(), com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f))
            assertEquals(2, touchUi.handles.size)
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun `appliedStylesFor reflects Undo and Redo directly from document`() {
        val tab = DesktopPdfFixture.tab(temp.root)
        try {
            tab.pdfTextSelection = DesktopPdfTextSelection(page = 0, anchor = 0, focus = 1)
            assertTrue(DesktopPdfTextHighlight.highlight(tab, 0xFFFFEB3B.toInt()))
            val uiAfter = pdfTextCopyUi(tab, 0xFFFFEB3B.toInt(), com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f))
            assertTrue(PdfAnnotationKind.HIGHLIGHT in uiAfter.initialStyles)

            assertTrue(tab.undo())
            val uiUndo = pdfTextCopyUi(tab, 0xFFFFEB3B.toInt(), com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f))
            assertFalse("undo clears highlight style in popup", PdfAnnotationKind.HIGHLIGHT in uiUndo.initialStyles)

            assertTrue(tab.redo())
            val uiRedo = pdfTextCopyUi(tab, 0xFFFFEB3B.toInt(), com.mobixournal.desktop.ink.DesktopInk(0xFF000000.toInt(), 1.5f))
            assertTrue("redo restores highlight style in popup", PdfAnnotationKind.HIGHLIGHT in uiRedo.initialStyles)
        } finally {
            tab.document.close()
        }
    }
}
