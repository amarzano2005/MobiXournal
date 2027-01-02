package com.mobixournal.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.style.TextDecoration
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.MathDiagnostic
import com.mobixournal.render.MathDiagnosticSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MathSourceCaretTest {

    @Test
    fun `clampMathSelection keeps offsets inside valid range`() {
        assertEquals(TextRange(2, 5), clampMathSelection(TextRange(2, 5), length = 10))
        assertEquals(TextRange(2, 6), clampMathSelection(TextRange(2, 20), length = 6))
        assertEquals(TextRange(0, 0), clampMathSelection(TextRange(1, 4), length = 0))
        assertEquals(TextRange(0, 0), clampMathSelection(TextRange(1, 2), length = -5))
    }

    @Test
    fun `mathSelectionSpan returns normalized non-empty ranges only`() {
        assertNull(mathSelectionSpan(TextRange(3, 3), length = 10))
        assertEquals(2 to 6, mathSelectionSpan(TextRange(2, 6), length = 10))
        assertEquals(2 to 6, mathSelectionSpan(TextRange(6, 2), length = 10))
        assertEquals(1 to 5, mathSelectionSpan(TextRange(1, 9), length = 5))
        assertNull(mathSelectionSpan(TextRange(0, 5), length = 0))
    }

    @Test
    fun `highlight visual preserves exact text length and styles commands and errors`() {
        val src = "\\frac{a}{b}"
        val diag = MathDiagnostic(
            severity = MathDiagnosticSeverity.ERROR,
            message = "Test error",
            start = 6,
            end = 7,
        )
        val visual = AndroidMathHighlightVisual(
            flavor = MathFlavor.LATEX,
            cursor = 6,
            diagnostics = listOf(diag),
            cmdColor = Color.Blue,
            delimColor = Color.Gray,
            errColor = Color.Red,
        )
        val out = visual.filter(AnnotatedString(src))
        assertEquals(src, out.text.text)
        assertSame(OffsetMapping.Identity, out.offsetMapping)
        assertTrue(out.text.spanStyles.any { it.item.color == Color.Blue && it.start == 0 && it.end == 5 })
        assertTrue(
            out.text.spanStyles.any {
                it.item.color == Color.Red &&
                    it.item.textDecoration == TextDecoration.Underline &&
                    it.start == 6 &&
                    it.end == 7
            },
        )
    }
}
