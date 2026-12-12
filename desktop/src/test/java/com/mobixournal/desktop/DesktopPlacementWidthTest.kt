package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.TableElement
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.PlotBox
import com.mobixournal.render.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A placement card draws and commits at **one** width: its ink's.
 *
 * The card's preview calls [PendingPlacement.plotIn] with `shapeInk.width`, and Place commits
 * [PendingPlacement.element], which reads the same field — so the thickness promised before the click is
 * the thickness on the sheet. That was true when this test was written and nothing held it: a card that
 * inlined a width of its own would drift from its sheet again. These cases pin both branches, the plot and
 * the table, and a second ink proves the number comes from the ink rather than from a constant. One case
 * covers the table's other source: the width its box was **dragged** at, which the card prints and writes.
 *
 * The card is built the way `DesktopInspectorLaneTest` builds it: a slot, a box and a tab key, with the
 * plot's default equation and the table's default grid already in place.
 */
class DesktopPlacementWidthTest {

    private val bounds = Bounds(0.0, 0.0, 320.0, 140.0)
    private val box = PlotBox(0.0, 0.0, 320.0, 140.0)

    private fun plotCard() = PendingPlacement(LivingSlot.PLOT, bounds, "width-tab")

    private fun tableCard() = PendingPlacement(LivingSlot.TABLE, bounds, "width-tab")

    @Test
    fun thePreviewDrawsAtTheInksWidth() {
        val ink = DesktopInk(width = 3.7f)
        val plot = plotCard().plotIn(box, ink.width.toDouble())
        assertTrue("the default equation and range must draw a graph", plot != null)
        assertTrue("a graph has at least one curve", plot!!.curves.isNotEmpty())
        for (curve in plot.curves) {
            assertEquals("the preview draws every curve at the ink's width", 3.7, curve.strokeWidth, 1e-6)
        }
    }

    @Test
    fun placeLandsTheWidthThePreviewDrew() {
        val ink = DesktopInk(width = 3.7f)
        val placed = plotCard().element(ink, ShapeKind.RECTANGLE)
        assertTrue("a ready plot card builds a plot element", placed is PlotElement)
        for (curve in (placed as PlotElement).curves) {
            assertEquals("Place lands the width the card drew", 3.7, curve.strokeWidth, 1e-6)
        }
    }

    @Test
    fun aTableTakesTheInksWidthAsItsRule() {
        val ink = DesktopInk(width = 3.7f)
        val placed = tableCard().element(ink, ShapeKind.RECTANGLE)
        assertTrue("a table card builds a table element", placed is TableElement)
        assertEquals(
            "the table's rule is the ink's width, like a plot's curves",
            3.7,
            (placed as TableElement).borderWidth,
            1e-6,
        )
    }

    @Test
    fun aTablesRuleIsTheWidthItsBoxWasDraggedAt() {
        val ink = DesktopInk(width = 3.7f)
        val dragged = PendingPlacement(LivingSlot.TABLE, bounds, "width-tab", dragWidthPt = 1.4)

        val placed = dragged.element(ink, ShapeKind.RECTANGLE) as TableElement

        assertEquals("the drag's mean rules the table, not the strip's 3.7 pt", 1.4, placed.borderWidth, 1e-6)
        assertEquals("and the card prints the number Place will use", 1.4, dragged.tableBorderWidthPt(ink), 1e-6)
    }

    @Test
    fun anotherInkGivesAnotherWidthOnBothBranches() {
        val ink = DesktopInk(width = 1.2f)
        val plot = plotCard().element(ink, ShapeKind.RECTANGLE) as PlotElement
        for (curve in plot.curves) {
            assertEquals("a 1.2 pt ink draws a 1.2 pt curve, so no constant can pass", 1.2, curve.strokeWidth, 1e-6)
        }
        val table = tableCard().element(ink, ShapeKind.RECTANGLE) as TableElement
        assertEquals("and a 1.2 pt ink rules a 1.2 pt table", 1.2, table.borderWidth, 1e-6)
    }
}
