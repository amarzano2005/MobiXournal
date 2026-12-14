package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.PlotCurve
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.PlotKind
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TableCell
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan is the half of the PDF export both shells share, so it is tested where it lives: the ops it
 * produces for a page, in order, with the numbers the emitters would otherwise have to compute
 * themselves. The emitters are then a `when` over these — if the plan is right, the app's PDF and the
 * desktop's are the same drawing.
 */
class PdfPagePlanTest {

    private val height = 842.0
    private val black = 0xFF000000.toInt()
    private val red = 0xFFD32F2F.toInt()

    private val transform = PdfPageTransform(0f, 0f, height.toFloat())

    private fun page(vararg elements: Element) = Page(
        width = 595.27559100,
        height = height,
        background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
        layers = listOf(Layer(elements.toList())),
    )

    private fun pen(vararg points: StrokePoint, tool: Tool = Tool.PEN, style: LineStyle = LineStyle.PLAIN) = Stroke(
        tool = tool,
        color = black,
        capStyle = "round",
        points = points.toList(),
        uniformWidth = true,
        lineStyle = style,
    )

    private fun text(content: String = "Hello", font: String = "Sans") = TextElement(
        font = font,
        size = 12.0,
        x = 72.0,
        y = 96.0,
        color = black,
        content = content,
    )

    private fun table() = TableElement(
        left = 72.0,
        top = 320.0,
        colWidths = listOf(120.0, 180.0),
        rowHeights = listOf(24.0),
        cells = listOf(listOf(TableCell("Parametro", bold = true), TableCell("Formula"))),
        headerRow = true,
        id = "tbl_1",
    )

    @Test
    fun thePageIsFlippedIntoPdfUserSpace() {
        val plan = PdfPagePlan.of(page(pen(StrokePoint(10.0, 10.0, 1.0), StrokePoint(40.0, 60.0, 1.0))), transform)

        val path = plan.filterIsInstance<PdfPath>().single()
        // y-down on the sheet, y-up in PDF user space: the page height is what flips it.
        assertEquals(PdfPoint(10f, 832f), path.points[0])
        assertEquals(PdfPoint(40f, 782f), path.points[1])
        assertEquals(black, path.colour)
        assertEquals(1f, path.alpha, 0f)
    }

    @Test
    fun thePenCarriesOneWidthPerSegment() {
        val plan = PdfPagePlan.of(
            page(pen(StrokePoint(1.0, 1.0, 1.0), StrokePoint(2.0, 2.0, 3.0), StrokePoint(3.0, 3.0, 5.0))),
            transform,
        )

        val path = plan.filterIsInstance<PdfPath>().single()
        assertEquals("two segments between three points", 2, path.widths.size)
        assertEquals("the midpoint of the two vertices", 2.0, path.widths[0], 1e-6)
        assertEquals(4.0, path.widths[1], 1e-6)
        assertEquals("a per-segment path has no constant width", 0.0, path.width, 1e-6)
    }

    @Test
    fun theHighlighterIsOneFlatBandWithMultiply() {
        val plan = PdfPagePlan.of(
            page(pen(StrokePoint(1.0, 1.0, 12.0), StrokePoint(40.0, 4.0, 12.0), tool = Tool.HIGHLIGHTER)),
            transform,
        )

        val path = plan.filterIsInstance<PdfPath>().single()
        assertTrue("one constant width, not a per-segment taper", path.widths.isEmpty())
        assertEquals(12.0, path.width, 1e-6)
        assertTrue("the flatten is a multiply, so the band does not darken itself", path.multiply)
        assertEquals(
            "the highlighter paints at its own render alpha, not the stored one",
            InkGeometry.renderColor(Tool.HIGHLIGHTER, black).ushr(24).and(0xFF) / 255f,
            path.alpha,
            1e-6f,
        )
    }

    @Test
    fun aFilledStrokeIsAFillUnderItsOutline() {
        // `fill` is the alpha of the wash (XoppColor.withAlpha), not a second colour.
        val filled = pen(StrokePoint(1.0, 1.0, 1.0), StrokePoint(9.0, 9.0, 1.0)).copy(fill = 0x80)
        val plan = PdfPagePlan.of(page(filled), transform)

        assertEquals("the fill comes first, so the outline sits on top", 2, plan.size)
        val fill = plan[0] as PdfFill
        assertEquals(0x80 / 255f, fill.alpha, 1e-6f)
        assertTrue(plan[1] is PdfPath)
    }

    @Test
    fun textIsLaidOutAndKeepsItsCharactersForTheEmitter() {
        val plan = PdfPagePlan.of(page(text("café 😀")), transform)

        val run = plan.filterIsInstance<PdfText>().single()
        // Nothing is sanitised at plan time any more: an emitter knows which face it can draw, and a run
        // holding an emoji asks for the bundled one instead of travelling as `café ??`.
        assertEquals("one line, as written", listOf("café 😀"), run.lines)
        assertEquals(
            PdfFontRef.Named("Sans", false, false, PdfFontRef.Bundled(PdfBundledFace.PROPORTIONAL)),
            run.font,
        )
        // The baseline sits an ascent below the box's top edge, flipped into PDF space.
        assertEquals(842f - (96.0 + 12.0 * PdfPagePlan.ASCENT_RATIO).toFloat(), run.y, 1e-4f)
        assertEquals(12.0 * PdfPagePlan.LINE_HEIGHT_RATIO, run.lineHeight, 1e-6)
    }

    @Test
    fun aSerifAndAMonoFontAskForTheirOwnBaseFourteenFace() {
        assertEquals(
            PdfFontRef.Named(
                "Times",
                bold = true,
                italic = false,
                fallback = PdfFontRef.Base14(PdfFontFace(PdfFamily.SERIF, bold = true, italic = false)),
            ),
            PdfPagePlan.of(page(text(font = "Times Bold")), transform).filterIsInstance<PdfText>().single().font,
        )
        assertEquals(
            PdfFontRef.Named(
                "Courier",
                bold = false,
                italic = true,
                fallback = PdfFontRef.Base14(PdfFontFace(PdfFamily.MONO, bold = false, italic = true)),
            ),
            PdfPagePlan.of(page(text(font = "Courier Italic")), transform).filterIsInstance<PdfText>().single().font,
        )
    }

    @Test
    fun theLivingTableArrivesAsItsOwnOpsInPlace() {
        val plan = PdfPagePlan.of(page(pen(StrokePoint(1.0, 1.0, 1.0), StrokePoint(2.0, 2.0, 1.0)), table()), transform)

        assertTrue("the hand stroke is first", plan[0] is PdfPath)
        val words = plan.filterIsInstance<PdfText>().flatMap { it.lines }
        assertTrue("the table's cells are text of their own", words.contains("Parametro"))
        assertTrue("including the header's second cell", words.contains("Formula"))
        assertTrue("and its grid is ink", plan.filterIsInstance<PdfPath>().size > 1)
    }

    @Test
    fun aPlotIsCompiledRatherThanRecomputed() {
        val plot = PlotElement(
            left = 100.0, top = 200.0, right = 300.0, bottom = 320.0,
            curves = listOf(PlotCurve(PlotKind.CARTESIAN, "sin(x)", red, strokeWidth = 1.5)),
            xMin = -6.28, xMax = 6.28, samples = 60,
            id = "plt_1",
        )

        val plan = PdfPagePlan.of(page(plot), transform)

        assertTrue("a plot draws axes, ticks and a curve", plan.filterIsInstance<PdfPath>().size >= 3)
        assertTrue("and says what it is", plan.filterIsInstance<PdfText>().isNotEmpty())
    }

    @Test
    fun anImageKeepsItsBytesAndItsBoxForTheEmitterToDecode() {
        val image = ImageElement(
            data = byteArrayOf(1, 2, 3),
            left = 10.0, top = 20.0, right = 60.0, bottom = 90.0,
        )

        val op = PdfPagePlan.of(page(image), transform).filterIsInstance<PdfImage>().single()

        assertEquals(3, op.data.size)
        assertEquals(10f, op.left, 0f)
        assertEquals("the bottom edge is flipped", 842f - 90f, op.bottom, 1e-4f)
        assertEquals(50f, op.width, 1e-4f)
        assertEquals(70f, op.height, 1e-4f)
    }

    @Test
    fun aTransparentHighlighterFillStillFloodsAtItsOwnAlpha() {
        val highlight = pen(StrokePoint(1.0, 1.0, 12.0), StrokePoint(9.0, 9.0, 12.0), tool = Tool.HIGHLIGHTER)
            .copy(fill = 0xFF)
        val plan = PdfPagePlan.of(page(highlight), transform)

        val fill = plan.filterIsInstance<PdfFill>().single()
        assertTrue("the fill blends the same way the stroke does", fill.multiply)
        assertEquals(1f, fill.alpha, 1e-6f)
    }

    /**
     * The paper is part of the page, not of a shell: a ruled sheet that exported blank on the PC while the
     * phone ruled it is what a geometry owned by one emitter produces. The fill comes first and every rule
     * after it, at the sheet's own spacing and widths.
     */
    @Test
    fun aRuledPagesPlanIsItsSheetAndOnePathPerRule() {
        val ruled = page().copy(background = Background.Solid(0xFFFFFFFF.toInt(), "ruled"))

        val paper = PdfPagePlan.paper(ruled, transform)

        val sheet = paper.first()
        assertTrue("the sheet is one filled outline, and it comes first", sheet is PdfFill)
        sheet as PdfFill
        assertEquals("the page's four corners", 4, sheet.points.size)
        assertEquals("flooded opaque white", 0xFFFFFFFF.toInt(), sheet.colour)
        assertEquals(false, sheet.multiply)
        val rules = paper.drop(1).filterIsInstance<PdfPath>()
        assertEquals("one path per rule and nothing else", paper.size - 1, rules.size)
        // 842 pt of sheet at the default 24 pt spacing: the interior rules the screen draws.
        assertEquals(
            "the sheet's own spacing, not a number of the emitter's",
            BackgroundGrid.lines(ruled.height, BackgroundRulings.defaultSpacingPt("ruled")).size + 1,
            rules.size,
        )
        val body = rules.dropLast(1)
        assertTrue(
            "each rule spans the page, at the paper's own colour",
            body.all { it.points.size == 2 && it.colour == (0xFF000000.toInt() or BackgroundGrid.LINED_RGB) },
        )
        assertEquals(
            "and a ruled sheet closes with its margin line",
            0xFF000000.toInt() or BackgroundGrid.MARGIN_RGB,
            rules.last().colour,
        )
        assertTrue("every rule has a width to stroke with", rules.all { it.width > 0.0 })
    }

    /** A plain sheet is its fill alone — no rules invented for a page that carries none. */
    @Test
    fun aPlainPagesPlanIsOnlyItsSheet() {
        val paper = PdfPagePlan.paper(page(), transform)

        assertEquals("one op: the sheet", 1, paper.size)
        assertTrue(paper.single() is PdfFill)
    }

    @Test
    fun wrappedRichTextWrapsLinesAndPreservesRunStyles() {
        val rich = TextElement(
            font = "Sans",
            size = 12.0,
            x = 72.0,
            y = 100.0,
            color = black,
            content = "Alpha Beta Gamma",
            widthPt = 60.0,
            runs = listOf(
                TextRun(text = "Alpha ", bold = true, color = red),
                TextRun(text = "Beta ", italic = true, underline = true, highlightColor = 0x80FFFF00.toInt()),
                TextRun(text = "Gamma", strikethrough = true),
            ),
        )
        val plan = PdfPagePlan.of(page(rich), transform)

        val texts = plan.filterIsInstance<PdfText>()
        assertTrue("wrapped text produces multiple PdfText ops", texts.size >= 3)
        // Distinct y values prove word wrapping placed segments on multiple lines.
        assertTrue("wrapped text spans more than one baseline", texts.map { it.y }.distinct().size >= 2)
        val alphaOp = texts.first { it.lines.single().contains("Alpha") }
        assertEquals(red, alphaOp.colour)
        assertEquals(
            PdfFontRef.Named(
                family = "Sans",
                bold = true,
                italic = false,
                fallback = PdfFontRef.Base14(PdfFontFace(PdfFamily.SANS, bold = true, italic = false)),
            ),
            alphaOp.font,
        )
        val betaOp = texts.first { it.lines.single().contains("Beta") }
        assertEquals(
            PdfFontRef.Named(
                family = "Sans",
                bold = false,
                italic = true,
                fallback = PdfFontRef.Base14(PdfFontFace(PdfFamily.SANS, bold = false, italic = true)),
            ),
            betaOp.font,
        )
        // Highlight fill + underline path + strikethrough path.
        val fills = plan.filterIsInstance<PdfFill>()
        assertEquals(1, fills.size)
        assertEquals(0x80FFFF00.toInt(), fills.single().colour)
        val paths = plan.filterIsInstance<PdfPath>()
        assertEquals(2, paths.size)
    }

    @Test
    fun alignedAndListRichTextEmitsPrefixesAndShiftedX() {
        val centered = TextElement(
            font = "Sans",
            size = 12.0,
            x = 50.0,
            y = 100.0,
            color = black,
            content = "Hi",
            widthPt = 200.0,
            align = TextAlign.CENTER,
        )
        val centeredOp = PdfPagePlan.of(page(centered), transform).filterIsInstance<PdfText>().single()
        assertTrue("centered text is shifted right from box left", centeredOp.x > 100f)

        val numbered = TextElement(
            font = "Sans",
            size = 12.0,
            x = 50.0,
            y = 150.0,
            color = black,
            content = "First\nSecond",
            listKind = TextListKind.NUMBERED,
        )
        val listTexts = PdfPagePlan.of(page(numbered), transform).filterIsInstance<PdfText>()
        assertTrue(listTexts.any { it.lines.single() == "1. " })
        assertTrue(listTexts.any { it.lines.single() == "2. " })
    }

    @Test
    fun sameStyleWordsMergeIntoOneTextOpPerLineOnNonJustifiedRichText() {
        val wrapped = TextElement(
            font = "Sans Bold",
            size = 12.0,
            x = 40.0,
            y = 80.0,
            color = black,
            content = "One two three four",
            widthPt = 300.0,
        )
        val texts = PdfPagePlan.of(page(wrapped), transform).filterIsInstance<PdfText>()
        assertEquals(1, texts.size)
        assertEquals(listOf("One two three four"), texts.single().lines)
        val font = texts.single().font as PdfFontRef.Named
        assertTrue("base bold on TextElement.font survives when runs is null", font.bold)
    }

    @Test
    fun customMeasurerDrivesExactWrapBaselineSpacingHighlightAndUnderline() {
        val fixed = object : RichTextMeasurer {
            override fun widthPt(text: String, font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double =
                text.length * 10.0

            override fun ascentPt(font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double = 15.0

            override fun naturalLineHeightPt(font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double = 20.0
        }
        val rich = TextElement(
            font = "Inter",
            size = 14.0,
            x = 50.0,
            y = 100.0,
            color = black,
            content = "AAAA BBBB",
            widthPt = 60.0,
            lineSpacing = 1.5,
            runs = listOf(
                TextRun(text = "AAAA BBBB", underline = true, highlightColor = 0x80FFFF00.toInt()),
            ),
        )
        val plan = PdfPagePlan.of(page(rich), transform, textMeasurer = fixed)
        val texts = plan.filterIsInstance<PdfText>()
        assertEquals(2, texts.size)
        assertEquals(listOf("AAAA"), texts[0].lines)
        assertEquals(listOf("BBBB"), texts[1].lines)
        // Line 0 baseline = 100 + 15 = 115 -> PDF y = 842 - 115 = 727
        assertEquals(842f - 115f, texts[0].y, 1e-4f)
        // Line 1 baseline = 100 + (20 * 1.5) + 15 = 145 -> PDF y = 842 - 145 = 697
        assertEquals(842f - 145f, texts[1].y, 1e-4f)

        val fills = plan.filterIsInstance<PdfFill>()
        assertEquals(2, fills.size)
        assertEquals(40f, fills[0].points[1].x - fills[0].points[0].x, 1e-4f)
        val underlines = plan.filterIsInstance<PdfPath>()
        assertEquals(2, underlines.size)
        assertEquals(40f, underlines[0].points[1].x - underlines[0].points[0].x, 1e-4f)
    }

    @Test
    fun serifAndMonoFamilyAliasesKeepCorrectBase14Fallback() {
        assertEquals(PdfFamily.SERIF, PdfFontFace.of("Georgia").family)
        assertEquals(PdfFamily.SERIF, PdfFontFace.of("Cambria Italic").family)
        assertEquals(PdfFamily.SERIF, PdfFontFace.of("Times New Roman Bold").family)
        assertEquals(PdfFamily.MONO, PdfFontFace.of("JetBrains Mono").family)
        assertEquals(PdfFamily.MONO, PdfFontFace.of("Courier New").family)
    }

    @Test
    fun mixedStyleWordAndAdjacentPunctuationStayTogetherAcrossWrap() {
        val fixed = object : RichTextMeasurer {
            override fun widthPt(text: String, font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double =
                text.length * 10.0
        }
        val rich = TextElement(
            font = "Georgia",
            size = 12.0,
            x = 20.0,
            y = 20.0,
            color = black,
            content = "in prestito,",
            widthPt = 100.0,
            runs = listOf(
                TextRun(text = "in "),
                TextRun(text = "prestito", bold = true),
                TextRun(text = ","),
            ),
        )
        val result = RichTextLayout.layout(rich, fixed)
        assertEquals(2, result.lines.size)
        assertEquals("in", result.lines[0].segments.joinToString("") { it.text }.trim())
        assertEquals("prestito,", result.lines[1].segments.joinToString("") { it.text })
    }
}
