package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the pure [LatexParser] — no Android needed. These pin down the shape of the
 * expression tree the renderer relies on: superscripts, fractions, roots, Unicode command
 * mapping, graceful degradation of unknown commands, and empty input.
 */
class LatexParserTest {

    @Test fun emptyStringYieldsEmptyRow() {
        assertEquals(Row(emptyList()), LatexParser.parse(""))
    }

    @Test fun superscriptOnSingleToken() {
        assertEquals(
            Row(listOf(Superscript(SymbolRun("x"), SymbolRun("2")))),
            LatexParser.parse("x^2"),
        )
    }

    @Test fun subscriptOnSingleToken() {
        assertEquals(
            Row(listOf(Subscript(SymbolRun("a"), SymbolRun("1")))),
            LatexParser.parse("a_1"),
        )
    }

    @Test fun superAndSubscriptMergeIntoSubSup() {
        assertEquals(
            Row(listOf(SubSup(SymbolRun("x"), SymbolRun("i"), SymbolRun("2")))),
            LatexParser.parse("x^2_i"),
        )
    }

    @Test fun bracedScriptGroupsMultipleTokens() {
        assertEquals(
            Row(listOf(Superscript(SymbolRun("e"), Row(listOf(SymbolRun("2"), SymbolRun("x")))))),
            LatexParser.parse("e^{2x}"),
        )
    }

    @Test fun fractionHasRowChildren() {
        assertEquals(
            Row(listOf(Fraction(Row(listOf(SymbolRun("a"))), Row(listOf(SymbolRun("b")))))),
            LatexParser.parse("\\frac{a}{b}"),
        )
    }

    @Test fun sqrtWrapsItsGroup() {
        assertEquals(
            Row(listOf(Sqrt(Row(listOf(SymbolRun("x")))))),
            LatexParser.parse("\\sqrt{x}"),
        )
    }

    @Test fun greekCommandMapsToUnicodeGlyph() {
        assertEquals(Row(listOf(SymbolRun("α"))), LatexParser.parse("\\alpha"))
    }

    @Test fun operatorCommandsMapToUnicode() {
        assertEquals(
            Row(listOf(SymbolRun("α"), SymbolRun("+"), SymbolRun("β"))),
            LatexParser.parse("\\alpha + \\beta"),
        )
    }

    @Test fun nestedFractionWithScriptAndRoot() {
        val expected = Row(
            listOf(
                Fraction(
                    Row(listOf(Superscript(SymbolRun("x"), SymbolRun("2")))),
                    Row(listOf(Sqrt(Row(listOf(SymbolRun("y")))))),
                ),
            ),
        )
        assertEquals(expected, LatexParser.parse("\\frac{x^2}{\\sqrt{y}}"))
    }

    @Test fun unknownCommandDegradesToItsName() {
        assertEquals(Row(listOf(SymbolRun("foo"))), LatexParser.parse("\\foo"))
    }

    @Test fun malformedInputDoesNotThrow() {
        // Unbalanced braces, dangling scripts, trailing backslash — all must parse to *something*.
        for (src in listOf("{", "}", "^", "_", "\\", "\\frac{a}", "x^", "{{a}", "\\begin{pmatrix}1&2")) {
            val node = LatexParser.parse(src)
            assertTrue("expected a Row or Matrix for \"$src\"", node is Row || node is Matrix)
        }
    }

    @Test fun outerDelimitersAreStrippedForParsing() {
        assertEquals(LatexParser.parse("x + 1"), LatexParser.parse("\$\$x + 1\$\$"))
        assertEquals(LatexParser.parse("x + 1"), LatexParser.parse("\$x + 1\$"))
        assertEquals(LatexParser.parse("x + 1"), LatexParser.parse("\\[x + 1\\]"))
        assertEquals(LatexParser.parse("x + 1"), LatexParser.parse("\\(x + 1\\)"))
    }

    @Test fun leftRightCreatesAdaptiveDelimitedNode() {
        val node = LatexParser.parse("\\left( \\frac{a}{b} \\right)") as Row
        val delim = node.children.single() as Delimited
        assertEquals("(", delim.left)
        assertEquals(")", delim.right)
        assertTrue(delim.body is Row)
    }

    @Test fun bigOperatorsCollectLimitsIntoBigOp() {
        val sum = (LatexParser.parse("\\sum_{i=1}^{n} x_i") as Row).children.first() as BigOp
        assertEquals("∑", sum.op)
        assertTrue(sum.sub != null && sum.sup != null)
        val integral = (LatexParser.parse("\\int_0^1 f(x) dx") as Row).children.first() as BigOp
        assertEquals("∫", integral.op)
        assertTrue(integral.sub != null && integral.sup != null)
    }

    @Test fun environmentsParseIntoMatrixNodes() {
        val pmat = (LatexParser.parse("\\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}") as Row).children.single() as Matrix
        assertEquals("(", pmat.leftDelim)
        assertEquals(")", pmat.rightDelim)
        assertEquals(2, pmat.rows.size)
        assertEquals(2, pmat.rows[0].size)

        val cases = (LatexParser.parse("\\begin{cases} x & x \\ge 0 \\\\ -x & x < 0 \\end{cases}") as Row).children.single() as Matrix
        assertEquals("{", cases.leftDelim)
        assertEquals("", cases.rightDelim)
        assertEquals(2, cases.rows.size)
    }

    @Test fun textPreservesSpacesAndStylesWrapNodes() {
        val textNode = (LatexParser.parse("\\text{if and only if}") as Row).children.single() as Styled
        assertEquals(MathFontStyle.UPRIGHT, textNode.style)
        assertEquals(SymbolRun("if and only if"), textNode.body)

        val bb = (LatexParser.parse("\\mathbb{R}") as Row).children.single() as Styled
        assertEquals(MathFontStyle.BLACKBOARD, bb.style)

        val over = (LatexParser.parse("\\overset{def}{=}") as Row).children.single() as OverUnder
        assertTrue(over.over != null)
        assertEquals(Row(listOf(SymbolRun("="))), over.base)

        val under = (LatexParser.parse("\\underbrace{a+b}_{n}") as Row).children.single() as Brace
        assertTrue(under.below && under.label != null)

        assertTrue((LatexParser.parse("\\cancel{x}") as Row).children.single() is Cancel)
        assertTrue((LatexParser.parse("\\boxed{x}") as Row).children.single() is Boxed)
        assertEquals(Row(listOf(SymbolRun("≠"))), LatexParser.parse("\\not="))
        assertEquals(Row(listOf(SymbolRun("⇒"))), LatexParser.parse("\\implies"))
        assertEquals(Row(listOf(SymbolRun("⇔"))), LatexParser.parse("\\iff"))
    }
}
