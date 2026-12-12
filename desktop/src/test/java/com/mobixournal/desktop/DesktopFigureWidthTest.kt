package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.InkSample
import com.mobixournal.desktop.ink.strokeOf
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.sheet.commitShape
import com.mobixournal.desktop.sheet.figureDragWidth
import com.mobixournal.desktop.sheet.figurePreviewFactor
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.desktop.sheet.CircuitSpan
import com.mobixournal.desktop.sheet.circuitElementForSpan
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.Tool
import com.mobixournal.render.InkPointer
import com.mobixournal.render.InkPointerPhase
import com.mobixournal.render.PointerKind
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.ShapeKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A figure's width is the pen's, not the strip's: the number [FigureWidthSamples] settles on is the one
 * the lift writes, for a rectangle and for a line beside it alike.
 *
 * The rule itself is `FigureWidthTest` in `mobix-core`; this suite is the window's half — that the drag
 * computes it from the press ([figureDragWidth]), that the live preview is painted at that same number
 * ([figurePreviewFactor]), and that the commit writes it instead of `ink.width`, which is what a `.mobix`
 * save then stores.
 */
class DesktopFigureWidthTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun notebook(name: String): File =
        temp.newFile(name).also { file -> SyntheticNotebook.write(file, SyntheticNotebook.pages(2)) }

    private fun elements(tab: DesktopTab): List<Any> =
        tab.document.page(0).layers.flatMap { it.elements }

    @Test
    fun aFigureCommitsAtThePensFilteredWidth() {
        val tabs = DesktopTabs()
        try {
            val tab = tabs.open(DocumentLoader.load(notebook("figure-pressure.mobix")))
            val ink = DesktopInk(width = 6f)
            val points = ShapeBuilder.build(ShapeKind.RECTANGLE, 10.0, 10.0, 60.0, 40.0, ink.width.toDouble())
            val half = figureDragWidth(ink, pressure = 0.5f)
            assertEquals("half pressure on a 6 pt figure is 3 pt", 3.0, half, 1e-5)

            commitShape(points, ShapeKind.RECTANGLE, tab, ink, onEdited = {}, widthPt = half)

            val shape = elements(tab).filterIsInstance<ParametricShapeElement>().single()
            assertEquals("the lift writes the pen's width, not the strip's", half, shape.strokeWidth, 1e-5)
        } finally {
            tabs.closeAll()
        }
    }

    @Test
    fun thePreviewPaintsTheWidthTheLiftWrites() {
        val ink = DesktopInk(width = 6f)
        val half = figureDragWidth(ink, pressure = 0.5f)
        val pointer = InkPointer(
            id = 1, x = 0f, y = 0f, pressure = 0.5f, timeMs = 0L,
            tool = PointerKind.STYLUS, phase = InkPointerPhase.MOVE,
        )
        val samples = listOf(0.0, 1.0, 2.0).map { x -> InkSample(x, 0.0, figurePreviewFactor(ink, half), pointer) }

        // The draft is painted at the tool's width; the factor is what makes that paint the drag's number.
        val preview = strokeOf(Tool.PEN, 0xFF000000.toInt(), ink.width, samples)
            ?: error("a draft of three samples is a stroke")
        assertTrue(
            "the preview paints the 3 pt the lift writes, not the 6 pt setting",
            preview.points.all { it.width == 3.0 },
        )
    }

    @Test
    fun aCircuitPartTakesThePensWidthToo() {
        val ink = DesktopInk(width = 6f)
        val half = figureDragWidth(ink, pressure = 0.5f)

        val part = circuitElementForSpan(ShapeKind.RESISTOR, CircuitSpan(10.0, 10.0, 70.0, 10.0), ink, half)
            as? CircuitElement

        assertNotNull("the resistor is in the library", part)
        assertEquals("the part is stroked at the pen's 3 pt, not the 6 pt setting", 3.0, part!!.strokeWidth, 1e-5)
    }

    @Test
    fun aLineTakesThePensWidthToo() {
        val tabs = DesktopTabs()
        try {
            val tab = tabs.open(DocumentLoader.load(notebook("line-width.mobix")))
            val ink = DesktopInk(width = 6f)
            val points = ShapeBuilder.build(ShapeKind.LINE, 10.0, 10.0, 60.0, 40.0, ink.width.toDouble())
            val half = figureDragWidth(ink, pressure = 0.5f)
            assertEquals("half pressure on a 6 pt line is 3 pt", 3.0, half, 1e-5)

            commitShape(points, ShapeKind.LINE, tab, ink, onEdited = {}, widthPt = half)

            val line = elements(tab).filterIsInstance<Stroke>().last()
            assertTrue("every point carries the pen's width", line.points.all { it.width == 3.0 })
        } finally {
            tabs.closeAll()
        }
    }
}
