package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypstMathParserTest {

    @Test
    fun `parses fractions roots and parenthesised scripts without backslashes`() {
        val node = TypstMathParser.parse("(a + b) / sqrt(c^2) + x_(i+1)")
        val layout = LatexLayout.layout(node, boxHeightPt = 40.0, maxWidthPt = 200.0)
        assertTrue("expected vector radical path", layout.paths.isNotEmpty())
        assertTrue(layout.rules.isNotEmpty())
        val text = layout.glyphs.joinToString("") { it.text }
        assertTrue(text.contains("𝑎"))
        assertTrue(text.contains("𝑏"))
        assertTrue(text.contains("𝑐"))
        assertTrue(text.contains("𝑖"))
    }

    @Test
    fun `parses nth root matrix vector cases accents and big operators`() {
        val root = TypstMathParser.parse("root(3, x)")
        assertTrue(root is NthRoot)
        val matrix = TypstMathParser.parse("mat(1, 2; 3, 4)")
        assertTrue(matrix is Matrix)
        assertEquals(2, (matrix as Matrix).rows.size)
        assertTrue(TypstMathParser.parse("vec(x, y)") is Matrix)
        assertTrue(TypstMathParser.parse("cases(x, y)") is Matrix)
        assertTrue(TypstMathParser.parse("hat(x)") is Accent)
        assertTrue(TypstMathParser.parse("sum_(i=1)^n x_i") is Row)
        val sumNode = (TypstMathParser.parse("sum_(i=1)^n x_i") as Row).children.first()
        assertTrue(sumNode is BigOp)
        val layout = LatexLayout.layout(matrix, boxHeightPt = 60.0, maxWidthPt = 120.0)
        assertTrue("expected tall paren vector paths", layout.paths.size >= 2)
    }

    @Test
    fun `strips delimiters supports cases ampersand lr pipes matrix options and styles`() {
        val delimited = TypstMathParser.parse("\$x = (a + b) / c\$")
        val delimLayout = LatexLayout.layout(delimited, boxHeightPt = 40.0, maxWidthPt = 200.0)
        assertTrue("no literal dollar", delimLayout.glyphs.none { it.text == "$" })

        val cases = TypstMathParser.parse("cases(x & \"if \" x >= 0, -x & \"otherwise\")") as Matrix
        assertEquals(2, cases.rows.size)
        assertEquals(2, cases.rows[0].size)

        val sqMat = TypstMathParser.parse("mat(delim: \"[\", 1, 2; 3, 4)") as Matrix
        assertEquals("[", sqMat.leftDelim)
        assertEquals("]", sqMat.rightDelim)
        assertEquals(2, sqMat.rows.size)

        val lrPipes = TypstMathParser.parse("lr(|a / b|)") as Delimited
        assertEquals("|", lrPipes.left)
        assertEquals("|", lrPipes.right)

        val negPow = TypstMathParser.parse("x^-1") as Superscript
        val negLayout = LatexLayout.layout(negPow, boxHeightPt = 40.0, maxWidthPt = 100.0)
        assertTrue(negLayout.glyphs.any { it.text == "1" && it.size < negLayout.glyphs.first().size })

        val dotted = LatexLayout.layout(TypstMathParser.parse("a arrow.r b, x eq.not y"), 40.0, 200.0)
            .glyphs.joinToString("") { it.text }
        assertTrue(dotted.contains("→"))
        assertTrue(dotted.contains("≠"))

        assertTrue(TypstMathParser.parse("underbrace(a + b, n)") is Brace)
        assertTrue(TypstMathParser.parse("cancel(x)") is Cancel)
        assertTrue(TypstMathParser.parse("bold(v)") is Styled)
        assertTrue(TypstMathParser.parse("floor(x)") is Delimited)
    }

    @Test
    fun `maps typst symbols and dispatches through MathSourceParser`() {
        val node = MathSourceParser.parse("alpha + beta -> oo, x in RR", MathFlavor.TYPST)
        val glyphs = LatexLayout.layout(node, boxHeightPt = 36.0, maxWidthPt = 240.0)
            .glyphs.joinToString("") { it.text }
        assertTrue(glyphs.contains("𝛼"))
        assertTrue(glyphs.contains("𝛽"))
        assertTrue(glyphs.contains("→"))
        assertTrue(glyphs.contains("∞"))
        assertTrue(glyphs.contains("∈"))
        assertTrue(glyphs.contains("ℝ"))
    }

    @Test
    fun `svg and pdf exporters emit vector output for typst math blocks`() {
        val block = MathBlockElement(
            left = 40.0,
            top = 50.0,
            right = 220.0,
            bottom = 100.0,
            source = "(alpha + 1) / sqrt(beta)",
            color = 0xFF000000.toInt(),
            flavor = MathFlavor.TYPST,
        )
        val page = Page(
            width = 400.0,
            height = 300.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(elements = listOf(block))),
        )
        val svg = PageSvgWriter.write(page)
        assertTrue("expected SVG <text> for Typst math block", svg.contains("<text "))
        assertTrue("expected SVG <line> for fraction/radical rule", svg.contains("<line "))
        assertTrue("expected Greek alpha in SVG", svg.contains("𝛼"))

        val ops = PdfPagePlan.of(page, PdfPageTransform(0f, 0f, page.height.toFloat()))
        assertTrue(ops.any { it is PdfText && it.lines.any { l -> l.contains("𝛼") } })
        assertTrue(ops.any { it is PdfPath })
    }

    @Test
    fun `malformed typst input never throws`() {
        val samples = listOf("", "(((", "mat(1, 2; ", "frac(", "root(", "sum^", "\"unclosed")
        for (s in samples) {
            val node = TypstMathParser.parse(s)
            LatexLayout.layout(node, boxHeightPt = 40.0, maxWidthPt = 100.0)
        }
    }
}
