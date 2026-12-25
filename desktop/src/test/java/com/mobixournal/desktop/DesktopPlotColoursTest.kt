package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.desktop.tools.recolourPlotCurve
import com.mobixournal.desktop.tools.restylePlotCurve
import com.mobixournal.desktop.tools.updatePlotDomain
import com.mobixournal.desktop.tools.updatePlotFormula
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.LivingPlacement

import com.mobixournal.design.PenPalette
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.PlotBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A graph's **equations each carry their own colour**.
 *
 * A plot of two curves is read by colour — `sin(x)` and `cos(x)` in the same black are two lines the eye
 * has to trace — so the placement card and the lane both give every equation its own ink. What this file
 * protects is that the colour the card shows is the colour the placed element carries: both go through
 * [PendingPlacement.plotIn], the builder **Place** commits, so a card that drew one ink and wrote another
 * cannot ship.
 */
class DesktopPlotColoursTest {

    private val box = PlotBox(0.0, 0.0, 300.0, 180.0)
    private val bounds = Bounds(0.0, 0.0, 300.0, 180.0)

    private fun card(ink: Int = 0xFF000000.toInt()) =
        PendingPlacement(LivingSlot.PLOT, bounds, "tab", ink)

    @Test
    fun `the first equation starts in the tool's own ink`() {
        val pending = card(ink = 0xFFE53935.toInt())
        assertEquals(0xFFE53935.toInt(), pending.formulaColours.single())
        val plot = pending.plotIn(box, 1.0)!!
        assertEquals(0xFFE53935.toInt(), plot.curves.single().color)
    }

    @Test
    fun `a second equation takes an ink of its own`() {
        val pending = card()
        pending.formulas[0] = "sin(x)"
        pending.addFormula()
        pending.formulas[1] = "cos(x)"
        assertEquals(2, pending.formulaColours.size)
        assertTrue(
            "a new row takes one of the palette's colours",
            pending.formulaColours[1] in PenPalette.COLORS,
        )
        val plot = pending.plotIn(box, 1.0)!!
        assertEquals("sin(x)", plot.curves[0].source)
        assertEquals("cos(x)", plot.curves[1].source)
        assertEquals("the first keeps the tool's ink", pending.formulaColours[0], plot.curves[0].color)
        assertEquals("the second carries its own", pending.formulaColours[1], plot.curves[1].color)
    }

    @Test
    fun `a colour picked in the card is the colour of the curve`() {
        val pending = card()
        pending.formulas[0] = "x"
        pending.addFormula()
        pending.formulas[1] = "x^2"
        pending.setFormulaColour(1, 0xFF1E88E5.toInt())

        val plot = pending.plotIn(box, 1.0)!!
        assertEquals(0xFF1E88E5.toInt(), plot.curves[1].color)
        assertNotEquals("and the first curve is left alone", 0xFF1E88E5.toInt(), plot.curves[0].color)
    }

    @Test
    fun `removing an equation takes its colour with it`() {
        val pending = card()
        pending.formulas[0] = "a"
        pending.addFormula()
        pending.formulas[1] = "b"
        pending.setFormulaColour(1, 0xFF43A047.toInt())
        pending.removeFormula(0)

        assertEquals(1, pending.formulas.size)
        assertEquals("b", pending.formulas.single())
        assertEquals("the colour that survives is the one its row had", 0xFF43A047.toInt(), pending.formulaColours.single())
        assertEquals(0xFF43A047.toInt(), pending.plotIn(box, 1.0)!!.curves.single().color)
    }

    @Test
    fun `a blank equation is neither drawn nor given a colour`() {
        val pending = card()
        pending.formulas[0] = "sin(x)"
        pending.addFormula()
        val plot = pending.plotIn(box, 1.0)!!
        assertEquals("only the filled row is a curve", 1, plot.curves.size)
        assertEquals("sin(x)", plot.curves.single().source)
    }

    @Test
    fun `recolourPlotCurve updates only the selected curve and preserves summaryText`() {
        val base = LivingPlacement.plot(
            bounds = bounds,
            colour = 0xFF111111.toInt(),
            strokeWidthPt = 1.5,
            formula = "x",
            includeSummary = true,
        )
        val withSecond = com.mobixournal.desktop.sheet.plotWithEquation(base, 0xFF222222.toInt())
            .copy(summaryText = "cached summary")
        val updated = recolourPlotCurve(withSecond, 1, 0xFF33AA55.toInt())
        assertEquals(0xFF111111.toInt(), updated.curves[0].color)
        assertEquals(0xFF33AA55.toInt(), updated.curves[1].color)
        assertEquals("cached summary", updated.summaryText)
    }

    @Test
    fun `restylePlotCurve updates only the selected curve`() {
        val base = LivingPlacement.plot(
            bounds = bounds,
            colour = 0xFF111111.toInt(),
            strokeWidthPt = 1.5,
            formula = "x",
        )
        val withSecond = com.mobixournal.desktop.sheet.plotWithEquation(base, 0xFF222222.toInt())
        val updated = restylePlotCurve(withSecond, 1, strokeWidth = 3.0, lineStyle = LineStyle.DASHED)
        assertEquals(1.5, updated.curves[0].strokeWidth, 1e-9)
        assertEquals(LineStyle.PLAIN, updated.curves[0].lineStyle)
        assertEquals(3.0, updated.curves[1].strokeWidth, 1e-9)
        assertEquals(LineStyle.DASHED, updated.curves[1].lineStyle)
    }

    @Test
    fun `updatePlotFormula and updatePlotDomain preserve and recompute summary when enabled`() {
        val withSummary = LivingPlacement.plot(
            bounds = bounds,
            colour = 0xFF111111.toInt(),
            strokeWidthPt = 1.5,
            formula = "x",
            xMin = -5.0,
            xMax = 5.0,
            includeSummary = true,
        )
        val formulaUpdated = updatePlotFormula(withSummary, 0, "x^2 - 4")
        assertEquals("x^2 - 4", formulaUpdated.curves[0].source)
        assertTrue("summary stays non-null after formula edit", !formulaUpdated.summaryText.isNullOrBlank())

        val domainUpdated = updatePlotDomain(formulaUpdated, xMin = -3.0, xMax = 3.0)
        assertEquals(-3.0, domainUpdated.xMin, 1e-9)
        assertEquals(3.0, domainUpdated.xMax, 1e-9)
        assertTrue("summary stays non-null after domain edit", !domainUpdated.summaryText.isNullOrBlank())

        val withoutSummary = withSummary.copy(summaryText = null)
        assertEquals(null, updatePlotFormula(withoutSummary, 0, "sin(x)").summaryText)
        assertEquals(null, updatePlotDomain(withoutSummary, xMin = -2.0, xMax = 2.0).summaryText)
    }
}
