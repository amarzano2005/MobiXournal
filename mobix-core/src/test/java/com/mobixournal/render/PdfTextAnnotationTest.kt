package com.mobixournal.render

import com.mobixournal.design.PenPalette
import com.mobixournal.format.Xopp
import com.mobixournal.format.mobix.MobixAssetSink
import com.mobixournal.format.mobix.MobixAssetSource
import com.mobixournal.format.mobix.MobixElementCodec
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextAnnotationTest {

    @Test
    fun oversizedFontDescriptorAscentAndDescentAreClamped() {
        val (ascent, descent) = PdfGlyphBoxMath.fontMetricsPt(
            ascentThousandths = 1600f,
            descentThousandths = -700f,
            capHeightThousandths = null,
            fontSizePt = 10.0,
        )
        assertEquals(9.5, ascent, 1e-6)
        assertEquals(2.8, descent, 1e-6)
    }

    @Test
    fun adaptiveUnderlineAndStrikethroughScaleWithTextHeightAndUseButtCaps() {
        val footnote = listOf(PdfWord("footnote", 10.0, 200.0, 60.0, 207.0))
        val heading = listOf(PdfWord("Heading", 10.0, 50.0, 120.0, 74.0))

        val smallUnder = PdfTextUnderline.strokesAdaptive(footnote, PenPalette.RED).single()
        val bigUnder = PdfTextUnderline.strokesAdaptive(heading, PenPalette.RED).single()
        assertEquals("butt", smallUnder.capStyle)
        assertEquals("butt", bigUnder.capStyle)
        assertEquals(0.6, smallUnder.points[0].width, 1e-6)
        assertTrue("heading rule (${bigUnder.points[0].width}) thicker than footnote", bigUnder.points[0].width > smallUnder.points[0].width)

        val smallStrike = PdfTextStrikethrough.strokesAdaptive(footnote, PenPalette.BLUE).single()
        assertEquals("butt", smallStrike.capStyle)
        assertEquals(0.6, smallStrike.points[0].width, 1e-6)
    }

    @Test
    fun hitWordHitsTinyFootnoteTextCleanlyEvenNearLargerWords() {
        val tiny = PdfWord("tiny", 10.0, 100.0, 24.0, 106.0)
        val large = PdfWord("LARGE", 10.0, 72.0, 60.0, 92.0)
        val index = PdfTextIndex(listOf(listOf(large, tiny)))

        // Touching 3pt below the 6pt footnote (within MIN_WORD_SLACK_PT = 4.2) still hits `tiny`.
        assertEquals(1, index.hitWord(0, 17.0, 109.0, tolerancePt = 6.0))
        // Exact containment picks `tiny`.
        assertEquals(1, index.hitWord(0, 17.0, 103.0, tolerancePt = 6.0))
    }

    @Test
    fun annotationPaletteRemembersIndependentColorPerStyle() {
        val p0 = PdfAnnotationPalette()
        assertEquals(PenPalette.YELLOW, p0.highlightColor)
        assertEquals(PenPalette.RED, p0.underlineColor)
        val p1 = p0.withActive(PdfAnnotationKind.UNDERLINE).withColor(PdfAnnotationKind.UNDERLINE, PenPalette.BLUE)
        assertEquals(PdfAnnotationKind.UNDERLINE, p1.active)
        assertEquals(PenPalette.YELLOW, p1.highlightColor)
        assertEquals(PenPalette.BLUE, p1.underlineColor)
    }

    @Test
    fun tapToEditFindsRecolorsConvertsAndRoundTripsCleanly() {
        val words = listOf(
            PdfWord("First", 20.0, 100.0, 55.0, 112.0),
            PdfWord("Phrase", 60.0, 100.0, 110.0, 112.0),
        )
        val highlight = MagneticHighlighter.selectionStrokes(words, PenPalette.YELLOW).single()
        assertEquals("butt", highlight.capStyle)

        val page = Page(
            width = 595.0,
            height = 842.0,
            background = Background.Solid(-1, "plain"),
            layers = listOf(Layer(listOf(highlight))),
        )
        val match = PdfAnnotationEdit.findAt(page, words, xPt = 65.0, yPt = 106.0)
        assertNotNull(match)
        assertEquals(PdfAnnotationKind.HIGHLIGHT, match!!.kind)

        // Recolour keeps Tool.HIGHLIGHTER and applies translucent alpha
        val greenHl = PdfAnnotationEdit.recolor(match.stroke, PenPalette.GREEN)
        assertEquals(Tool.HIGHLIGHTER, greenHl.tool)
        assertEquals(PenPalette.GREEN and 0x00FFFFFF, greenHl.color and 0x00FFFFFF)

        // Convert Highlight -> Underline -> Strikethrough
        val underlined = PdfAnnotationEdit.convertKind(match, PdfAnnotationKind.UNDERLINE, PenPalette.BLUE)
        assertEquals(Tool.PEN, underlined.tool)
        assertEquals("butt", underlined.capStyle)
        assertTrue(underlined.points[0].y > 112.0)

        val pageWithUnder = page.copy(layers = listOf(Layer(listOf(underlined))))
        val underMatch = PdfAnnotationEdit.findAt(pageWithUnder, words, xPt = 65.0, yPt = underlined.points[0].y)
        assertEquals(PdfAnnotationKind.UNDERLINE, underMatch!!.kind)

        val struck = PdfAnnotationEdit.convertKind(underMatch, PdfAnnotationKind.STRIKETHROUGH, PenPalette.MAGENTA)
        val pageWithStrike = page.copy(layers = listOf(Layer(listOf(struck))))
        val strikeMatch = PdfAnnotationEdit.findAt(pageWithStrike, words, xPt = 65.0, yPt = struck.points[0].y)
        assertEquals(PdfAnnotationKind.STRIKETHROUGH, strikeMatch!!.kind)

        // Plain ink unrelated to PDF words is ignored
        assertNull(PdfAnnotationEdit.findAt(pageWithStrike, emptyList(), xPt = 65.0, yPt = struck.points[0].y))

        // Lossless .xopp and .mobix round-trip of butt-cap strokes
        val doc = Document(pages = listOf(pageWithStrike))
        assertEquals(doc, Xopp.parseXml(Xopp.toXml(doc)))
        val sink = MobixAssetSink()
        val encoded = MobixElementCodec.encode(struck, sink)
        val map = sink.entries().associate { it.name to it.bytes }
        val decoded = MobixElementCodec.decode(encoded, MobixAssetSource { map[it] }) as Stroke
        assertEquals("butt", decoded.capStyle)
        assertEquals(struck.copy(id = decoded.id), decoded)
    }

    @Test
    fun tapToEditInPlaceConversionKeepsSlotAndLineEvenNearAdjacentAnnotation() {
        val targetWords = listOf(PdfWord("Target", 20.0, 100.0, 75.0, 112.0))
        val nextWords = listOf(PdfWord("Adjacent", 20.0, 114.0, 90.0, 126.0))
        val targetHl = MagneticHighlighter.selectionStrokes(targetWords, PenPalette.YELLOW).single()
        val adjacentHl = MagneticHighlighter.selectionStrokes(nextWords, PenPalette.GREEN).single()
        val page = Page(
            width = 595.0,
            height = 842.0,
            background = Background.Solid(-1, "plain"),
            layers = listOf(Layer(listOf(targetHl, adjacentHl))),
        )
        val initial = PdfAnnotationEdit.findAt(page, targetWords + nextWords, xPt = 40.0, yPt = 106.0)!!
        assertEquals(0, initial.elementIndex)

        val underStroke = PdfAnnotationEdit.convertKind(initial, PdfAnnotationKind.UNDERLINE, initial.stroke.color)
        val underMatch = PdfAnnotationEdit.withUpdatedStroke(initial, underStroke, PdfAnnotationKind.UNDERLINE)
        assertEquals(0, underMatch.layerIndex)
        assertEquals(0, underMatch.elementIndex)
        assertEquals(initial.lineTop, underMatch.lineTop, 1e-6)
        assertEquals(initial.lineBottom, underMatch.lineBottom, 1e-6)
        assertEquals(initial.bounds.left, underMatch.bounds.left, 1e-6)
        assertEquals(initial.bounds.right, underMatch.bounds.right, 1e-6)

        val strikeStroke = PdfAnnotationEdit.convertKind(underMatch, PdfAnnotationKind.STRIKETHROUGH, underMatch.stroke.color)
        val strikeMatch = PdfAnnotationEdit.withUpdatedStroke(underMatch, strikeStroke, PdfAnnotationKind.STRIKETHROUGH)
        assertEquals(0, strikeMatch.elementIndex)
        assertEquals(initial.bounds.left, strikeMatch.bounds.left, 1e-6)
        assertEquals(initial.bounds.right, strikeMatch.bounds.right, 1e-6)

        val backToHl = PdfAnnotationEdit.convertKind(strikeMatch, PdfAnnotationKind.HIGHLIGHT, strikeMatch.stroke.color)
        val finalMatch = PdfAnnotationEdit.withUpdatedStroke(strikeMatch, backToHl, PdfAnnotationKind.HIGHLIGHT)
        assertEquals(0, finalMatch.elementIndex)
        assertEquals(initial.lineTop, finalMatch.lineTop, 1e-6)
        assertEquals(initial.lineBottom, finalMatch.lineBottom, 1e-6)
        assertEquals(initial.bounds.left, finalMatch.bounds.left, 1e-6)
        assertEquals(initial.bounds.right, finalMatch.bounds.right, 1e-6)
    }

    @Test
    fun tapToEditUnderlineAndStyleConversionStayStrictlyOnSingleLineInStackedText() {
        val line1 = listOf(PdfWord("FirstLine", 20.0, 100.0, 90.0, 112.0))
        val line2 = listOf(PdfWord("SecondLine", 20.0, 114.0, 95.0, 126.0))
        val allWords = line1 + line2

        // Tapping an existing underline on line1 must NOT include line2 even though line2 is only 2pt below.
        val underStroke = PdfTextUnderline.strokesAdaptive(line1, PenPalette.RED).single()
        val page = Page(
            width = 595.0,
            height = 842.0,
            background = Background.Solid(-1, "plain"),
            layers = listOf(Layer(listOf(underStroke))),
        )
        val underMatch = PdfAnnotationEdit.findAt(page, allWords, xPt = 50.0, yPt = underStroke.points[0].y)!!
        assertEquals(PdfAnnotationKind.UNDERLINE, underMatch.kind)
        assertEquals(100.0, underMatch.lineTop, 1e-6)
        assertEquals(112.0, underMatch.lineBottom, 1e-6)
        assertTrue(underMatch.bounds.bottom < 114.0)

        // Converting Underline -> Highlight -> Underline -> Strikethrough -> Highlight must stay on line1.
        val hlStroke = PdfAnnotationEdit.convertKind(underMatch, PdfAnnotationKind.HIGHLIGHT, PenPalette.YELLOW)
        val hlMatch = PdfAnnotationEdit.withUpdatedStroke(underMatch, hlStroke, PdfAnnotationKind.HIGHLIGHT)
        assertEquals(100.0, hlMatch.lineTop, 1e-6)
        assertEquals(112.0, hlMatch.lineBottom, 1e-6)
        assertTrue(hlMatch.bounds.bottom <= 112.5 + 1e-6)

        val backUnder = PdfAnnotationEdit.convertKind(hlMatch, PdfAnnotationKind.UNDERLINE, PenPalette.RED)
        val backUnderMatch = PdfAnnotationEdit.withUpdatedStroke(hlMatch, backUnder, PdfAnnotationKind.UNDERLINE)
        assertEquals(100.0, backUnderMatch.lineTop, 1e-6)
        assertEquals(112.0, backUnderMatch.lineBottom, 1e-6)
        assertTrue(backUnderMatch.bounds.bottom < 114.0)

        val strike = PdfAnnotationEdit.convertKind(backUnderMatch, PdfAnnotationKind.STRIKETHROUGH, PenPalette.BLUE)
        val strikeMatch = PdfAnnotationEdit.withUpdatedStroke(backUnderMatch, strike, PdfAnnotationKind.STRIKETHROUGH)
        assertEquals(100.0, strikeMatch.lineTop, 1e-6)
        assertEquals(112.0, strikeMatch.lineBottom, 1e-6)
        assertEquals(112.0, strikeMatch.bounds.bottom, 1e-6)

        val finalHl = PdfAnnotationEdit.convertKind(strikeMatch, PdfAnnotationKind.HIGHLIGHT, PenPalette.YELLOW)
        val finalHlMatch = PdfAnnotationEdit.withUpdatedStroke(strikeMatch, finalHl, PdfAnnotationKind.HIGHLIGHT)
        assertEquals(100.0, finalHlMatch.lineTop, 1e-6)
        assertEquals(112.0, finalHlMatch.lineBottom, 1e-6)
        assertTrue(finalHlMatch.bounds.bottom <= 112.5 + 1e-6)
    }

    @Test
    fun quickColorsComeFromActiveHighlighterOrPenPaletteCappedAtFive() {
        val customPen = listOf(0xFF111111.toInt(), 0xFF222222.toInt(), 0xFF333333.toInt(), 0xFF444444.toInt(), 0xFF555555.toInt(), 0xFF666666.toInt())
        val customHl = listOf(0xFFAAAAAA.toInt(), 0xFFBBBBBB.toInt(), 0xFFCCCCCC.toInt(), 0xFFDDDDDD.toInt(), 0xFFEEEEEE.toInt(), 0xFF999999.toInt())

        assertEquals(
            customHl.take(5),
            PdfAnnotationPalette.quickColorsFor(PdfAnnotationKind.HIGHLIGHT, customPen, customHl),
        )
        assertEquals(
            customPen.take(5),
            PdfAnnotationPalette.quickColorsFor(PdfAnnotationKind.UNDERLINE, customPen, customHl),
        )
        assertEquals(
            customPen.take(5),
            PdfAnnotationPalette.quickColorsFor(PdfAnnotationKind.STRIKETHROUGH, customPen, customHl),
        )
        assertEquals(
            PenPalette.HIGHLIGHTER_COLORS.take(5),
            PdfAnnotationPalette.quickColorsFor(PdfAnnotationKind.HIGHLIGHT, emptyList(), emptyList()),
        )
        assertEquals(
            PenPalette.COLORS.take(5),
            PdfAnnotationPalette.quickColorsFor(PdfAnnotationKind.UNDERLINE, emptyList(), emptyList()),
        )
    }

    @Test
    fun tapToEditGroupsAdjacentMultiLineAnnotationsForAtomicEdit() {
        val line1 = listOf(PdfWord("First", 20.0, 100.0, 100.0, 112.0))
        val line2 = listOf(PdfWord("Second", 20.0, 118.0, 110.0, 130.0))
        val other = listOf(PdfWord("Far", 20.0, 260.0, 60.0, 272.0))
        val s1 = MagneticHighlighter.selectionStrokes(line1, PenPalette.YELLOW).single()
        val s2 = MagneticHighlighter.selectionStrokes(line2, PenPalette.YELLOW).single()
        val sFar = MagneticHighlighter.selectionStrokes(other, PenPalette.YELLOW).single()
        val page = Page(
            width = 595.0,
            height = 842.0,
            background = Background.Solid(-1, "plain"),
            layers = listOf(Layer(listOf(s1, s2, sFar))),
        )
        val match = PdfAnnotationEdit.findAt(page, line1 + line2 + other, xPt = 50.0, yPt = 106.0)!!
        assertEquals(2, match.allMembers().size)
        assertTrue(match.bounds.top <= 100.0 && match.bounds.bottom >= 130.0)

        val recolored = PdfAnnotationEdit.recolorGroup(match, PenPalette.GREEN)
        assertEquals(2, recolored.size)
        assertTrue(recolored.all { (_, st) -> (st.color and 0x00FFFFFF) == (PenPalette.GREEN and 0x00FFFFFF) })

        val converted = PdfAnnotationEdit.convertGroupKind(match, PdfAnnotationKind.UNDERLINE, PenPalette.BLUE)
        assertEquals(2, converted.size)
        assertTrue(converted.all { (_, st) -> st.tool == Tool.PEN && st.capStyle == "butt" })

        val updated = PdfAnnotationEdit.withUpdatedGroup(match, converted, PdfAnnotationKind.UNDERLINE)
        assertEquals(PdfAnnotationKind.UNDERLINE, updated.kind)
        assertEquals(2, updated.allMembers().size)
    }
}
