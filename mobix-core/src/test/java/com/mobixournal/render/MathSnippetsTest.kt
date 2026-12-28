package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathSnippetsTest {

    @Test
    fun `every category holds non-empty dual-syntax snippets`() {
        assertEquals("five compact categories fit one row", 5, MathSnippetCategory.entries.size)
        for (cat in MathSnippetCategory.entries) {
            val items = MATH_SNIPPETS[cat]
            assertTrue("category $cat must not be empty", !items.isNullOrEmpty())
            for (snip in items!!) {
                assertTrue("label blank for $cat", snip.label.isNotBlank())
                assertTrue("latex blank for ${snip.label}", snip.latex.isNotBlank())
                assertTrue("typst blank for ${snip.label}", snip.typst.isNotBlank())
            }
        }
    }

    @Test
    fun `insertMathSnippet lands cursor inside first slot when nothing is selected`() {
        val frac = MATH_SNIPPETS[MathSnippetCategory.CALC]!!.first()
        val latex = insertMathSnippet("y = ", 4, 4, frac, MathFlavor.LATEX)
        assertEquals("y = \\frac{}{}", latex.text)
        assertEquals("y = \\frac{".length, latex.cursorStart)

        val typst = insertMathSnippet("y = ", 4, 4, frac, MathFlavor.TYPST)
        assertEquals("y = frac(, )", typst.text)
        assertEquals("y = frac(".length, typst.cursorStart)
    }

    @Test
    fun `insertMathSnippet wraps active selection inside slot`() {
        val sqrt = MATH_SNIPPETS[MathSnippetCategory.CALC]!!.first { it.label == "√" }
        val latex = insertMathSnippet("x + 1", 0, 5, sqrt, MathFlavor.LATEX)
        assertEquals("\\sqrt{x + 1}", latex.text)
        assertEquals("\\sqrt{x + 1".length, latex.cursorStart)

        val typst = insertMathSnippet("x + 1", 0, 5, sqrt, MathFlavor.TYPST)
        assertEquals("sqrt(x + 1)", typst.text)
        assertEquals("sqrt(x + 1".length, typst.cursorStart)
    }

    @Test
    fun `mathDelimiterWarning catches unbalanced delimiters without false positives`() {
        assertNull(mathDelimiterWarning("", MathFlavor.LATEX))
        assertNull(mathDelimiterWarning("\\frac{a}{b}", MathFlavor.LATEX))
        assertNull(mathDelimiterWarning("\\{ x \\}", MathFlavor.LATEX))
        assertEquals("Unclosed '{' (1)", mathDelimiterWarning("\\frac{a}{b", MathFlavor.LATEX))
        assertEquals("Extra '}' (1)", mathDelimiterWarning("\\frac{a}}{b}", MathFlavor.LATEX))

        assertNull(mathDelimiterWarning("frac(a, b)", MathFlavor.TYPST))
        assertNull(mathDelimiterWarning("cases(x & \"(ok\")", MathFlavor.TYPST))
        assertEquals("Unclosed '(' (1)", mathDelimiterWarning("frac(a, sqrt(b)", MathFlavor.TYPST))
        assertEquals("Extra ')' (1)", mathDelimiterWarning("frac(a, b))", MathFlavor.TYPST))
        assertEquals("Unclosed '\"'", mathDelimiterWarning("\"text", MathFlavor.TYPST))
        assertNotNull(mathDelimiterWarning("mat[1, 2", MathFlavor.TYPST))
    }

    @Test
    fun `fitMathBox resizes around center and keeps blank box unchanged`() {
        val start = Bounds(100.0, 100.0, 200.0, 160.0)
        assertEquals(start, fitMathBox(start, "   ", MathFlavor.LATEX))

        val wide = fitMathBox(start, "\\int_{-\\infty}^{\\infty} e^{-x^2} \\, dx = \\sqrt{\\pi}", MathFlavor.LATEX)
        assertEquals((start.left + start.right) / 2.0, (wide.left + wide.right) / 2.0, 0.01)
        assertEquals((start.top + start.bottom) / 2.0, (wide.top + wide.bottom) / 2.0, 0.01)
        assertTrue("wide integral expands box width", wide.width > start.width)
    }
}
