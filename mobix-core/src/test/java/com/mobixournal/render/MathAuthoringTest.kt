package com.mobixournal.render

import com.mobixournal.format.model.MathFlavor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathAuthoringTest {

    @Test
    fun `bidirectional LaTeX to Typst conversion preserves structure`() {
        val typst = convertMathSource("\\frac{\\alpha + 1}{\\sqrt{x}}", MathFlavor.LATEX, MathFlavor.TYPST)
        assertTrue("expected frac(...): $typst", typst.contains("frac("))
        assertTrue("expected alpha: $typst", typst.contains("alpha"))
        assertTrue("expected sqrt(: $typst", typst.contains("sqrt("))

        val backLatex = convertMathSource(typst, MathFlavor.TYPST, MathFlavor.LATEX)
        assertTrue("expected \\frac: $backLatex", backLatex.contains("\\frac{"))
        assertTrue("expected \\alpha: $backLatex", backLatex.contains("\\alpha"))
        assertTrue("expected \\sqrt: $backLatex", backLatex.contains("\\sqrt{"))
    }

    @Test
    fun `diagnostics detect typos with quick fix and unbalanced delimiters`() {
        val typo = MathDiagnostics.analyze("\\alpah + 1", MathFlavor.LATEX)
        assertEquals(1, typo.size)
        val fix = typo.first().quickFix
        assertNotNull("expected quick fix for \\alpah", fix)
        assertEquals("\\alpha", fix!!.replacement)
        val (repaired, _) = applyMathQuickFix("\\alpah + 1", fix)
        assertEquals("\\alpha + 1", repaired)

        val unclosed = MathDiagnostics.analyze("\\frac{a}{b", MathFlavor.LATEX)
        assertTrue(unclosed.any { it.severity == MathDiagnosticSeverity.ERROR && it.message.contains("Unclosed") })

        val badEnv = MathDiagnostics.analyze("\\begin{pmatrix} a \\end{bmatrix}", MathFlavor.LATEX)
        assertTrue(badEnv.any { it.message.contains("Expected") })
    }

    @Test
    fun `syntax highlight bracket matching auto-pair tab-stops and completions work`() {
        val spans = MathAuthoring.tokenizeHighlight("\\frac{12}{x^2}", MathFlavor.LATEX)
        assertTrue(spans.any { it.kind == MathTokenKind.COMMAND })
        assertTrue(spans.any { it.kind == MathTokenKind.DELIMITER })
        assertTrue(spans.any { it.kind == MathTokenKind.NUMBER })
        assertTrue(spans.any { it.kind == MathTokenKind.SCRIPT })

        val pair = MathAuthoring.matchingDelimiterPair("\\frac{a}{b}", 6, MathFlavor.LATEX)
        assertEquals(5 to 7, pair)

        val auto = MathAuthoring.applyAutoPair("x", "x{", 2, MathFlavor.LATEX)
        assertEquals("x{}", auto?.text)
        assertEquals(2, auto?.cursorStart)

        val skip = MathAuthoring.applyAutoPair("x{}", "x{}}", 3, MathFlavor.LATEX)
        assertEquals("x{}", skip?.text)
        assertEquals(3, skip?.cursorStart)

        val slot = MathAuthoring.jumpToNextSlot("\\frac{}{}", 0)
        assertEquals(6, slot)
        val slot2 = MathAuthoring.jumpToNextSlot("\\frac{}{}", 6)
        assertEquals(8, slot2)

        val comps = MathAuthoring.completions("\\al", 3, MathFlavor.LATEX)
        assertTrue(comps.any { it.label == "\\alpha" })
    }
}
