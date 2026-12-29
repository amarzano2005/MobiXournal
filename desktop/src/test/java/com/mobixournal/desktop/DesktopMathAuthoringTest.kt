package com.mobixournal.desktop

import com.mobixournal.desktop.io.DesktopPdfFonts
import com.mobixournal.desktop.sheet.LivingFamily
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.PdfBundledFace
import com.mobixournal.render.ShapeKind
import com.mobixournal.render.fitMathBox
import org.apache.pdfbox.pdmodel.PDDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopMathAuthoringTest {

    @Test
    fun `STIX Two Math embeds cleanly in PDFBox 2`() {
        PDDocument().use { doc ->
            DesktopPdfFonts().use { fonts ->
                val embedded = fonts.load(doc, PdfBundledFace.MATH)
                assertNotNull(embedded.font)
                assertTrue("STIX Two Math encodes mathematical italic x", embedded.canEncode("𝑥"))
                assertTrue("STIX Two Math encodes integral and Greek alpha", embedded.canEncode("∫𝛼"))
            }
        }
    }

    @Test
    fun `PendingPlacement carries extended math appearance fields and fitted bounds`() {
        val initial = Bounds(50.0, 60.0, 170.0, 92.0)
        val pending = PendingPlacement(LivingSlot.MATH, initial, "tab_1", defaultColour = 0xFF1F6FEB.toInt())
        pending.mathSource = "\\frac{a + b}{c}"
        pending.mathAlign = MathAlign.LEFT
        pending.mathFontSizePt = 18.0
        pending.mathBackgroundColor = 0x22F59E0B
        pending.mathBounds = fitMathBox(initial, pending.mathSource, MathFlavor.LATEX)

        val element = pending.element(com.mobixournal.desktop.ink.DesktopInk(), ShapeKind.RESISTOR) as MathBlockElement
        assertEquals(MathAlign.LEFT, element.align)
        assertEquals(18.0, element.fontSizePt!!, 1e-6)
        assertEquals(0x22F59E0B, element.backgroundColor)
        assertEquals(pending.mathBounds.left, element.left, 1e-6)
    }

    @Test
    fun `legacy TexImageElement resolves as LivingFamily MATH`() {
        val tex = TexImageElement(
            left = 10.0, top = 10.0, right = 120.0, bottom = 50.0,
            latex = "E = mc^2",
            color = 0xFF000000.toInt(),
            data = null,
        )
        assertEquals(LivingFamily.MATH, LivingFamily.of(tex))
    }
}
