package com.mobixournal.render

import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the rebuilt PDF text core: real ascent/descent glyph geometry, CropBox + `/Rotate`
 * mapping, column-aware layout reading order, lazy page-first indexing, character-level selection,
 * line selection, strikethrough strokes, and column-safe highlighting.
 */
class PdfPageLayoutTest {

    private fun charAt(c: Char, x: Double, y: Double, w: Double = 8.0, h: Double = 12.0) =
        CharBox(c, x, y, x + w, y + h, baseline = y + h * 0.8)

    private fun fakeWord(text: String, left: Double, top: Double, charW: Double = 7.0, h: Double = 12.0): List<CharBox> =
        text.mapIndexed { idx, ch -> charAt(ch, left + idx * charW, top, charW, h) }

    @Test
    fun glyphBoxesFromPdfSpaceRespectCropBoxAndRotation() {
        // CropBox [50, 50, 545, 792] -> visual size 495 x 742.
        // Glyph at PDF (100, 700), advance (24, 0), ascent 10, descent 3.
        val chars = PdfGlyphBoxMath.fromPdfUserSpace(
            text = "Ab",
            pdfX = 100.0,
            pdfY = 700.0,
            advanceX = 24.0,
            advanceY = 0.0,
            upX = 0.0,
            upY = 1.0,
            ascentPt = 10.0,
            descentPt = 3.0,
            cropLlx = 50.0,
            cropLly = 50.0,
            cropWidth = 495.0,
            cropHeight = 742.0,
            rotationDeg = 0,
        )
        assertEquals(2, chars.size)
        // Visual baseline x = 100 - 50 = 50; visual baseline y = 792 - 700 = 92; top = 92 - 10 = 82; bottom = 92 + 3 = 95
        assertEquals(50.0, chars[0].left, 1e-6)
        assertEquals(62.0, chars[0].right, 1e-6)
        assertEquals(82.0, chars[0].top, 1e-6)
        assertEquals(95.0, chars[0].bottom, 1e-6)
        assertEquals(92.0, chars[0].baseline, 1e-6)

        // Rotated 90 deg: toVisual(px, py) -> (cy, cx) = (py - 50, px - 50)
        val rot90 = PdfGlyphBoxMath.fromPdfUserSpace(
            text = "A",
            pdfX = 100.0,
            pdfY = 700.0,
            advanceX = 12.0,
            advanceY = 0.0,
            upX = 0.0,
            upY = 1.0,
            ascentPt = 10.0,
            descentPt = 3.0,
            cropLlx = 50.0,
            cropLly = 50.0,
            cropWidth = 495.0,
            cropHeight = 742.0,
            rotationDeg = 90,
        ).single()
        assertTrue(rot90.right > rot90.left)
        assertTrue(rot90.bottom > rot90.top)
        assertEquals(650.0 - 3.0, rot90.left, 1e-6)
        assertEquals(650.0 + 10.0, rot90.right, 1e-6)
        assertEquals(50.0, rot90.top, 1e-6)
        assertEquals(62.0, rot90.bottom, 1e-6)
    }

    @Test
    fun twoColumnLayoutReadsLeftColumnBeforeRightColumn() {
        val chars = buildList {
            // Left column: x=40..140, 3 lines
            addAll(fakeWord("LeftOne", 40.0, 100.0))
            addAll(fakeWord("LeftTwo", 40.0, 120.0))
            addAll(fakeWord("LeftThree", 40.0, 140.0))
            // Right column: x=300..420, same y coordinates!
            addAll(fakeWord("RightOne", 300.0, 100.0))
            addAll(fakeWord("RightTwo", 300.0, 120.0))
            addAll(fakeWord("RightThree", 300.0, 140.0))
        }
        val words = PdfPageLayout.buildWords(chars)
        assertEquals(
            listOf("LeftOne", "LeftTwo", "LeftThree", "RightOne", "RightTwo", "RightThree"),
            words.map { it.text },
        )
    }

    @Test
    fun lazyIndexLoadsOnlyRequestedPageAndSupportsProgressiveSeeding() {
        var calls = 0
        val index = PdfTextIndex.lazy(pageCount = 3) { page ->
            calls++
            listOf(PdfWord("page$page", 10.0, 10.0, 60.0, 22.0))
        }
        assertEquals("page1", index.words(1).single().text)
        assertEquals(1, calls)
        assertEquals("page1", index.words(1).single().text)
        assertEquals("cached after first request", 1, calls)
        index.setPageWords(2, listOf(PdfWord("seeded", 10.0, 10.0, 60.0, 22.0)))
        assertEquals("seeded", index.words(2).single().text)
        assertEquals("seeded page never triggered loader", 1, calls)
    }

    @Test
    fun characterSelectionAndLineSelectionWorkPrecisely() {
        val w1 = PdfPageLayout.buildWords(fakeWord("Hello", 10.0, 100.0, charW = 10.0)).single()
        val w2 = PdfPageLayout.buildWords(fakeWord("World", 70.0, 100.0, charW = 10.0)).single()
        val w3 = PdfPageLayout.buildWords(fakeWord("NextLine", 10.0, 130.0, charW = 10.0)).single()
        val index = PdfTextIndex(listOf(listOf(w1, w2, w3)))
        val sheet = PdfSheetRef("doc.pdf", 0)

        // Start inside 'l' (index 2) of "Hello" (x=35 -> char center at 35)
        val begun = PdfTextSelection.beginChar(index, sheet, 35.0, 106.0, tolerancePt = 2.0)
        assertNotNull(begun)
        // Drag to 'r' (index 2) of "World" (x=95)
        val extended = PdfTextSelection.extendChar(index, begun!!, sheet, 95.0, 106.0)
        assertEquals("llo Wor", PdfTextSelection.text(index, extended))

        // Triple click / line select on line 1 selects only "Hello World", not "NextLine"
        val line = PdfTextSelection.selectLine(index, sheet, 20.0, 106.0, tolerancePt = 2.0)
        assertNotNull(line)
        assertEquals("Hello World", PdfTextSelection.text(index, line!!))
        assertNull(PdfTextSelection.selectLine(index, sheet, 300.0, 300.0, tolerancePt = 2.0))
    }

    @Test
    fun strikethroughAndColumnHighlightProduceSeparateColumnBands() {
        val left = PdfWord("LeftCol", 20.0, 100.0, 80.0, 114.0)
        val right = PdfWord("RightCol", 220.0, 100.0, 290.0, 114.0)

        val strikes = PdfTextStrikethrough.strokes(listOf(left, right), color = 0xFFE53935.toInt(), widthPt = 1.2)
        assertEquals("two separate strikethroughs across a gutter", 2, strikes.size)
        assertEquals(Tool.PEN, strikes[0].tool)
        val expectedY = 100.0 + 14.0 * PdfTextStrikethrough.MID_FRACTION
        assertEquals(expectedY, strikes[0].points[0].y, 1e-6)

        val highlights = MagneticHighlighter.bandsOf(listOf(left, right))
        assertEquals("column gutter is never bridged by highlight", 2, highlights.size)
    }

    @Test
    fun handlePointsCarryTopEdgeForVerticalStemRendering() {
        val index = PdfTextIndex(listOf(listOf(PdfWord("Alpha", 20.0, 100.0, 70.0, 114.0))))
        val pts = PdfTextHandles.points(index, PdfTextRange(PdfSheetRef("a.pdf", 0), 0, 0))
        assertEquals(2, pts.size)
        assertEquals(100.0, pts[0].top, 1e-9)
        assertEquals(114.0, pts[0].y, 1e-9)
        assertEquals(100.0, pts[1].top, 1e-9)
        assertEquals(114.0, pts[1].y, 1e-9)
    }

    @Test
    fun singleWordRangeWithOnlyFocusCharSlicesPrefixCorrectly() {
        val word = PdfWord(
            text = "Selecting",
            left = 10.0, top = 100.0, right = 100.0, bottom = 114.0,
            chars = "Selecting".mapIndexed { i, ch ->
                CharBox(ch, 10.0 + i * 10.0, 100.0, 20.0 + i * 10.0, 114.0)
            },
        )
        val index = PdfTextIndex(listOf(listOf(word)))
        val range = PdfTextRange(PdfSheetRef("a.pdf", 0), anchor = 0, focus = 0, anchorChar = -1, focusChar = 4)
        assertEquals("Selec", PdfTextSelection.text(index, range))
    }

    @Test
    fun grabbingTeardropBelowLineKeepsHorizontalDragOnSameLineInsteadOfJumpingDown() {
        val line1 = listOf(
            PdfWord("First", 20.0, 100.0, 60.0, 114.0),
            PdfWord("Line", 68.0, 100.0, 108.0, 114.0),
        )
        val line2 = listOf(
            PdfWord("Second", 20.0, 118.0, 70.0, 132.0),
            PdfWord("Line", 78.0, 118.0, 120.0, 132.0),
        )
        val index = PdfTextIndex(listOf(line1 + line2))
        val sheet = PdfSheetRef("a.pdf", 0)
        val initial = PdfTextRange(sheet, anchor = 0, focus = 0)
        // Grab END teardrop below "First" (y = 119 is actually inside line 2's top edge!).
        val grab = PdfTextHandles.grab(index, initial, x = 60.0, y = 119.0, radiusPt = 12.0)!!
        // Drag right to x = 95 still at teardrop y = 119 -> must land on "Line" of line 1, NOT line 2.
        val dragged = PdfTextHandles.drag(index, initial, grab, x = 95.0, y = 119.0)
        assertEquals(1, dragged.focus)
        assertEquals("First Line", PdfTextSelection.text(index, dragged))
    }

    @Test
    fun teardropKnobBottomIsGrabbableAtPhoneAndWideSlideZooms() {
        val index = PdfTextIndex(listOf(listOf(PdfWord("Target", 100.0, 100.0, 160.0, 114.0))))
        val range = PdfTextRange(PdfSheetRef("a.pdf", 0), anchor = 0, focus = 0)
        val density = 3f
        val drawnPx = PdfTextHandles.drawnRadiusPx(density)
        val touchPx = PdfTextHandles.touchRadiusPx(density).toDouble()
        for (scale in listOf(1.8, 0.9)) {
            val radiusPt = PdfTextHandles.touchRadiusPt(touchPx, scale * density)
            val drawnPt = drawnPx / (scale * density)
            val bottomY = 114.0 + drawnPt * 1.65
            val grab = PdfTextHandles.grab(index, range, x = 166.0, y = bottomY, radiusPt = radiusPt)
            assertNotNull("scale=$scale should grab bottom of teardrop at y=$bottomY", grab)
            assertEquals(PdfTextHandle.END, grab!!.handle)
        }
    }

    @Test
    fun closelyStackedLinesDoNotCascadeIntoASingleWordOrLine() {
        // 5 stacked lines with overlapping ascenders/descenders (7pt pitch on 12pt tall glyphs).
        val chars = buildList {
            for (row in 0 until 5) {
                addAll(fakeWord("Row$row", left = 40.0, top = 100.0 + row * 7.0, charW = 8.0, h = 12.0))
            }
        }
        val words = PdfPageLayout.buildWords(chars)
        assertEquals(listOf("Row0", "Row1", "Row2", "Row3", "Row4"), words.map { it.text })
    }
}
