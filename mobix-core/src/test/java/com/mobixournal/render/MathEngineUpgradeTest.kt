package com.mobixournal.render

import com.mobixournal.format.mobix.MobixAssetSink
import com.mobixournal.format.mobix.MobixAssetSource
import com.mobixournal.format.mobix.MobixElementCodec
import com.mobixournal.format.mobix.PageSource
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.TexImageElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEngineUpgradeTest {

    @Test
    fun `simultaneous superscript and subscript stack vertically at same x`() {
        val node = LatexParser.parse("x_i^2")
        val layout = LatexLayout.layout(node, boxHeightPt = 40.0, maxWidthPt = 200.0)
        val sub = layout.glyphs.first { it.text == MathUnicodeStyles.map("i", MathFontStyle.AUTO) }
        val sup = layout.glyphs.first { it.text == "2" }
        assertTrue("sub and sup should share nearly the same x (italic corr allowed): dx=${sup.x - sub.x}", kotlin.math.abs(sup.x - sub.x) < 4.0)
        assertTrue("sup baseline must be above sub baseline", sup.y < sub.y)
    }

    @Test
    fun `all four previously broken Typst snippets parse into real AST nodes`() {
        val diff = TypstMathParser.parse("(diff f)/(diff x)")
        assertTrue(diff is Fraction)
        val frac = diff as Fraction
        assertTrue(MathAstSerializer.toLatex(frac.num).contains("\\partial"))

        val align = TypstMathParser.parse("a &= b \\\n  &= c")
        assertTrue("multiline Typst align should produce Matrix", align is Matrix)
        assertEquals(2, (align as Matrix).rows.size)

        val boxed = TypstMathParser.parse("box(x + 1)")
        assertTrue(boxed is Boxed)

        val dot = TypstMathParser.parse("a dot b")
        val dotGlyphs = LatexLayout.layout(dot, 30.0, 120.0).glyphs.map { it.text }
        assertTrue("standalone Typst dot should emit ·", "·" in dotGlyphs)

        val dotAccent = TypstMathParser.parse("dot(x)")
        assertTrue("dot(x) call must remain Accent", dotAccent is Accent)
    }

    @Test
    fun `array specs hline color cancel limits phantom chemistry and braket parse and lay out`() {
        val arr = (LatexParser.parse("\\begin{array}{l|r} \\hline a & b \\\\ c & d \\hline \\end{array}") as Row).children.single() as Matrix
        assertEquals(listOf(MathAlign.LEFT, MathAlign.RIGHT), arr.colAligns)
        assertTrue(1 in arr.vRules)
        assertTrue(0 in arr.hRules)

        val colored = LatexLayout.layout(LatexParser.parse("\\textcolor{red}{x} + y"), 30.0, 120.0)
        assertEquals(0xFFDC2626.toInt(), colored.glyphs.first().colorArgb)

        val xcancel = LatexLayout.layout(LatexParser.parse("\\xcancel{ab}"), 30.0, 120.0)
        assertEquals(2, xcancel.rules.size)

        val integral = LatexParser.parse("\\int_0^1 x") as Row
        val intOp = integral.children.first() as BigOp
        assertEquals(LimitsMode.AUTO, intOp.limitsMode)
        val intLayout = LatexLayout.layout(intOp, 40.0, 120.0)
        val intGlyph = intLayout.glyphs.first { it.text == "∫" }
        val supGlyph = intLayout.glyphs.first { it.text == "1" }
        assertTrue("integral default limits sit beside operator", supGlyph.x > intGlyph.x)

        val stackedInt = LatexParser.parse("\\int\\limits_0^1")
        val stackedLayout = LatexLayout.layout(stackedInt, 40.0, 120.0)
        val opS = stackedLayout.glyphs.first { it.text == "∫" }
        val supS = stackedLayout.glyphs.first { it.text == "1" }
        assertTrue("\\limits places upper bound above integral", supS.y < opS.y)

        val ph = LatexLayout.layout(LatexParser.parse("\\phantom{xyz}"), 30.0, 120.0)
        assertTrue("phantom reserves width", ph.widthPt > 0.0)
        assertTrue("phantom emits no glyphs", ph.glyphs.isEmpty())

        assertTrue(LatexParser.parse("\\ce{H2O -> H+ + OH-}") is Row)
        assertTrue((LatexParser.parse("\\bra{\\psi}") as Row).children.single() is Delimited)
        assertTrue((LatexParser.parse("\\ket{\\phi}") as Row).children.single() is Delimited)
        assertTrue((LatexParser.parse("\\pdv{f}{x}") as Row).children.single() is Fraction)
    }

    @Test
    fun `extended MathBlockElement round trips through mobix and xopp bridge`() {
        val block = MathBlockElement(
            left = 10.0, top = 20.0, right = 150.0, bottom = 70.0,
            source = "E = mc^2",
            color = 0xFF112233.toInt(),
            flavor = MathFlavor.LATEX,
            id = "mth_ext",
            fontSizePt = 18.0,
            align = MathAlign.LEFT,
            backgroundColor = 0x33F59E0B,
        )
        val encoded = MobixElementCodec.encode(block, MobixAssetSink())
        val decoded = MobixElementCodec.decode(encoded, MobixAssetSource { null }) as MathBlockElement
        assertEquals(block, decoded)

        val tex = MathBlockInk.texImage(block)
        assertEquals("LEFT", tex.extraAttrs[MathBlockInk.ALIGN_ATTR])
        assertEquals("18.0", tex.extraAttrs[MathBlockInk.FONT_SIZE_ATTR])
        assertEquals(0x33F59E0B, MathBlockInk.bgColorOf(tex.extraAttrs[MathBlockInk.BG_COLOR_ATTR]))
    }

    @Test
    fun `PdfPagePlan exports legacy teximage as STIX vector ops and DocumentSearch indexes it`() {
        val tex = TexImageElement(
            left = 20.0, top = 40.0, right = 160.0, bottom = 80.0,
            latex = "\\frac{a}{b}",
            color = 0xFF000000.toInt(),
            data = null,
            extraAttrs = mapOf(MathBlockInk.BG_COLOR_ATTR to "#33FEF3C7"),
        )
        val page = Page(
            width = 595.0,
            height = 842.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(listOf(tex))),
        )
        val ops = PdfPagePlan.of(page, PdfPageTransform(0f, 0f, page.height.toFloat()))
        assertTrue("expected background PdfFill", ops.any { it is PdfFill })
        val mathTexts = ops.filterIsInstance<PdfText>().filter { it.font == PdfFontRef.Bundled(PdfBundledFace.MATH) }
        assertTrue("expected STIX Two Math PdfText ops for teximage", mathTexts.isNotEmpty())
        assertTrue("expected fraction bar PdfPath", ops.any { it is PdfPath })

        val src = object : PageSource {
            override val pageCount = 1
            override fun pageId(index: Int) = "p0"
            override fun page(index: Int) = page
            override fun close() = Unit
        }
        val hits = DocumentSearch.find(src, { emptyList() }, "frac")
        assertNotNull(hits.firstOrNull())
        assertEquals(1, hits.size)
    }
}
