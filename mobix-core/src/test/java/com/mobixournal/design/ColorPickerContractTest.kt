package com.mobixournal.design

import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotCurve
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.PlotKind
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.SplineNode
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TableCell
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextRun
import com.mobixournal.format.model.Tool
import com.mobixournal.render.SelectionOps
import com.mobixournal.render.SelectionStyleSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorPickerContractTest {

    @Test
    fun `nextSeriesColor follows user palette order, skips used and white`() {
        val customPalette = listOf(
            0xFFFFFFFF.toInt(),
            0xFF0EA5E9.toInt(),
            0xFF7C3AED.toInt(),
            0xFF10B981.toInt(),
        )
        assertEquals(0xFF0EA5E9.toInt(), ColorPickerRules.nextSeriesColor(customPalette, emptyList()))
        assertEquals(
            0xFF7C3AED.toInt(),
            ColorPickerRules.nextSeriesColor(customPalette, listOf(0x800EA5E9.toInt())),
        )
        assertEquals(
            0xFF10B981.toInt(),
            ColorPickerRules.nextSeriesColor(customPalette, listOf(0xFF0EA5E9.toInt(), 0xFF7C3AED.toInt())),
        )
        // Cycles non-white once exhausted.
        assertEquals(
            0xFF0EA5E9.toInt(),
            ColorPickerRules.nextSeriesColor(
                customPalette,
                listOf(0xFF0EA5E9.toInt(), 0xFF7C3AED.toInt(), 0xFF10B981.toInt()),
            ),
        )
        // Empty palette falls back to PenPalette.COLORS.
        assertEquals(PenPalette.BLACK, ColorPickerRules.nextSeriesColor(emptyList(), emptyList()))
    }

    @Test
    fun `extractPageColors collects distinct opaque colors across families and caps`() {
        val elements = listOf(
            sampleStroke(0x80123456.toInt()),
            TextElement(
                font = "Sans",
                size = 12.0,
                x = 0.0,
                y = 0.0,
                color = 0xFF112233.toInt(),
                content = "hi",
                runs = listOf(TextRun("hi", color = 0xFF445566.toInt(), highlightColor = 0x55FFFF00)),
            ),
            ParametricShapeElement(
                shape = "triangle",
                vertices = listOf(ShapeVertex(0.0, 0.0), ShapeVertex(10.0, 0.0), ShapeVertex(5.0, 10.0)),
                strokeColor = 0xFF008000.toInt(),
                strokeWidth = 1.5,
                fillColor = 0x400EA5E9,
            ),
            PlotElement(
                left = 0.0, top = 0.0, right = 100.0, bottom = 100.0,
                curves = listOf(PlotCurve(PlotKind.CARTESIAN, "x", 0xFFD32F2F.toInt())),
                axisColor = 0xFF37474F.toInt(),
            ),
            TableElement(
                left = 0.0, top = 0.0,
                colWidths = listOf(40.0),
                rowHeights = listOf(20.0),
                borderColor = 0xFF3333CC.toInt(),
                cells = listOf(listOf(TableCell("a", fillColor = 0x33FF8000))),
            ),
        )
        val extracted = ColorPickerRules.extractPageColors(elements, maxColors = 8)
        assertEquals(
            listOf(
                0xFF123456.toInt(),
                0xFF112233.toInt(),
                0xFF445566.toInt(),
                0xFFFFFF00.toInt(),
                0xFF008000.toInt(),
                0xFF0EA5E9.toInt(),
                0xFFD32F2F.toInt(),
                0xFF37474F.toInt(),
            ),
            extracted,
        )
    }

    @Test
    fun `colorDisplayLabel formats None, known names, and uppercase hex`() {
        assertEquals("None", ColorPickerRules.colorDisplayLabel(null))
        assertEquals("Blue", ColorPickerRules.colorDisplayLabel(PenPalette.BLUE))
        assertEquals("White", ColorPickerRules.colorDisplayLabel(0x40FFFFFF))
        assertEquals("#0EA5E9", ColorPickerRules.colorDisplayLabel(0x800EA5E9.toInt()))
    }

    @Test
    fun `LivingElementRegistry covers all six living families`() {
        val samples = allLivingSamples()
        assertEquals(6, LivingElementRegistry.all().size)
        for (sample in samples) {
            assertNotNull("Missing descriptor for ${sample::class.simpleName}", LivingElementRegistry.of(sample))
        }
        assertNull(LivingElementRegistry.of(sampleStroke(PenPalette.BLACK)))
    }

    @Test
    fun `SelectionStyleSummary enforces Option 1 for single living elements vs strokes and multi`() {
        val stroke = sampleStroke(PenPalette.BLUE)
        val strokeSummary = SelectionStyleSummary.of(listOf(stroke))
        assertFalse(strokeSummary.isSingleLivingElement)
        assertTrue(strokeSummary.supportsRecolor)
        assertTrue(strokeSummary.supportsWidth)
        assertTrue(strokeSummary.supportsLineStyle)

        for (living in allLivingSamples()) {
            val summary = SelectionStyleSummary.of(listOf(living))
            assertTrue("${living::class.simpleName} must be single living", summary.isSingleLivingElement)
            assertFalse("${living::class.simpleName} hides Recolour", summary.supportsRecolor)
            assertFalse("${living::class.simpleName} hides Width", summary.supportsWidth)
            assertFalse("${living::class.simpleName} hides LineStyle", summary.supportsLineStyle)
        }

        val imageSummary = SelectionStyleSummary.of(listOf(ImageElement(0.0, 0.0, 10.0, 10.0, ByteArray(0))))
        assertFalse(imageSummary.isSingleLivingElement)
        assertFalse(imageSummary.supportsRecolor)
        assertFalse(imageSummary.supportsWidth)
        assertFalse(imageSummary.supportsLineStyle)

        val multi = SelectionStyleSummary.of(listOf(stroke, allLivingSamples()[2]))
        assertFalse(multi.isSingleLivingElement)
        assertTrue(multi.supportsRecolor)
        assertTrue(multi.supportsWidth)
    }

    @Test
    fun `restyle on rich TextElement updates base color and clears per-run color overrides`() {
        val rich = TextElement(
            font = "Sans",
            size = 14.0,
            x = 10.0,
            y = 20.0,
            color = PenPalette.BLACK,
            content = "ab",
            runs = listOf(
                TextRun("a", bold = true, color = PenPalette.RED),
                TextRun("b", italic = true, color = PenPalette.GREEN),
            ),
        )
        val recolored = SelectionOps.restyle(rich, color = PenPalette.BLUE, widthPt = null) as TextElement
        assertEquals(PenPalette.BLUE, recolored.color)
        assertTrue(recolored.runs!!.all { it.color == null })
        assertTrue(recolored.runs!![0].bold)
        assertTrue(recolored.runs!![1].italic)
    }

    private fun sampleStroke(color: Int): Stroke = Stroke(
        points = listOf(StrokePoint(0.0, 0.0, 1.5), StrokePoint(10.0, 0.0, 1.5)),
        color = color,
        tool = Tool.PEN,
        capStyle = "round",
        uniformWidth = true,
        lineStyle = LineStyle.PLAIN,
    )

    private fun allLivingSamples() = listOf(
        TableElement(0.0, 0.0, listOf(40.0), listOf(20.0)),
        PlotElement(0.0, 0.0, 100.0, 80.0, listOf(PlotCurve(PlotKind.CARTESIAN, "x", PenPalette.BLUE))),
        ParametricShapeElement(
            shape = "triangle",
            vertices = listOf(ShapeVertex(0.0, 0.0), ShapeVertex(10.0, 0.0), ShapeVertex(5.0, 10.0)),
            strokeColor = PenPalette.BLACK,
            strokeWidth = 1.5,
        ),
        CircuitElement(symbol = "resistor", positionX = 10.0, positionY = 10.0),
        MathBlockElement(0.0, 0.0, 80.0, 30.0, "x^2"),
        SplineElement(listOf(SplineNode(0.0, 0.0), SplineNode(20.0, 10.0))),
    )
}
