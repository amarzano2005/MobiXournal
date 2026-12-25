package com.mobixournal.ui

import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotCurve
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.PlotKind
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.TableCell
import com.mobixournal.format.model.TableElement
import com.mobixournal.render.LivingEditTarget
import com.mobixournal.render.Placement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LivingEditorsPaneGatingTest {

    private fun newUi() = EditorUiState(
        tool = EditorTool.SELECT,
        color = 0xFF000000.toInt(),
        width = 1.5f,
        highlighterColorInit = 0x66FFFF00,
        highlighterWidthInit = 12f,
    )

    private fun samplePlot() = PlotElement(
        left = 0.0, top = 0.0, right = 100.0, bottom = 80.0,
        curves = listOf(PlotCurve(PlotKind.CARTESIAN, source = "x", color = 0xFF0000FF.toInt())),
        xMin = -5.0, xMax = 5.0,
    )

    private fun sampleTable() = TableElement(
        left = 0.0, top = 0.0, colWidths = listOf(60.0), rowHeights = listOf(24.0),
        cells = listOf(listOf(TableCell("a"))),
    )

    private fun sampleCircuit() = CircuitElement(
        symbol = "resistor", positionX = 10.0, positionY = 10.0,
    )

    private fun sampleShape() = ParametricShapeElement(
        shape = "triangle",
        vertices = listOf(ShapeVertex(0.0, 0.0), ShapeVertex(40.0, 0.0), ShapeVertex(20.0, 30.0)),
        strokeColor = 0xFF000000.toInt(),
    )

    private fun sampleMath() = MathBlockElement(
        left = 0.0, top = 0.0, right = 80.0, bottom = 24.0, source = "x^2",
    )

    @Test
    fun openingEachLivingEditorRecordsPaneIndexAndIsolatesPanes() {
        val ui = newUi()
        assertFalse(ui.isEditingLivingInPane(0))
        assertFalse(ui.isEditingLivingInPane(1))

        ui.openPlotInspector(samplePlot(), paneIndex = 1)
        assertEquals(1, ui.livingEditorPaneIndex)
        assertFalse(ui.isEditingLivingInPane(0))
        assertTrue(ui.isEditingLivingInPane(1))

        ui.openTableInspector(sampleTable(), row = 0, col = 0, paneIndex = 0)
        assertEquals(0, ui.livingEditorPaneIndex)
        assertTrue(ui.isEditingLivingInPane(0))
        assertFalse(ui.isEditingLivingInPane(1))

        ui.openCircuitInspector(sampleCircuit(), paneIndex = 1)
        assertEquals(1, ui.livingEditorPaneIndex)
        assertTrue(ui.isEditingLivingInPane(1))

        ui.openShapeInspector(sampleShape(), paneIndex = 0)
        assertEquals(0, ui.livingEditorPaneIndex)
        assertTrue(ui.isEditingLivingInPane(0))

        ui.openMathBlockEditor(sampleMath(), paneIndex = 1)
        assertEquals(1, ui.livingEditorPaneIndex)
        assertTrue(ui.isEditingLivingInPane(1))

        ui.openLivingEditor(LivingEditTarget.Plot(samplePlot()), paneIndex = 1)
        assertEquals(1, ui.livingEditorPaneIndex)
        assertTrue(ui.isEditingLivingInPane(1))

        val placement = Placement(pageIndex = 0, xPt = 10.0, yPt = 10.0, math = sampleMath())
        assertTrue(ui.openPlacedTex(placement, paneIndex = 1))
        assertEquals(1, ui.livingEditorPaneIndex)
        assertTrue(ui.isEditingLivingInPane(1))
    }

    @Test
    fun dismissLivingEditorsClearsOnlyMatchingPane() {
        val ui = newUi()
        ui.openPlotInspector(samplePlot(), paneIndex = 0)

        ui.dismissLivingEditors(paneIndex = 1)
        assertNotNull(ui.editingPlot)

        ui.dismissLivingEditors(paneIndex = 0)
        assertNull(ui.editingPlot)
        assertNull(ui.editingTableCell)
        assertNull(ui.editingCircuit)
        assertNull(ui.editingShape)
        assertNull(ui.editingMathBlock)
    }

    @Test
    fun inlineTextSessionIsIsolatedAndClearedOnlyForMatchingPane() {
        val ui = newUi()
        ui.openInlineText(pageIndex = 0, xPt = 10.0, yPt = 20.0, existing = null, openedFromSelect = false, paneIndex = 0)
        assertTrue(ui.isEditingLivingInPane(0))
        assertFalse(ui.isEditingLivingInPane(1))

        commitActiveInlineText(ui, paneIndex = 1)
        assertNotNull(ui.inlineTextSession)

        commitActiveInlineText(ui, paneIndex = 0)
        assertNull(ui.inlineTextSession)
        assertNull(ui.activeInlineTextState)
    }
}
