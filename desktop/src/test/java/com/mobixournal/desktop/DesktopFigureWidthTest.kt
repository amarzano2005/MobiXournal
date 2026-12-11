package com.mobixournal.desktop

import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.sheet.commitShape
import com.mobixournal.desktop.sheet.figureDragWidth
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.DesktopTabs
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.render.FigureWidth
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.ShapeKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * A figure's width is the pen's, not the strip's: the number [FigureWidth] settles on is the one the lift
 * writes, and a line beside it keeps the tool's width.
 *
 * The rule itself is `FigureWidthTest` in `mobix-core`; this suite is the window's half — that the drag
 * computes it from the press ([figureDragWidth]) and the commit writes it instead of `ink.width`, which
 * is what a `.mobix` save then stores.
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
            val half = figureDragWidth(ShapeKind.RECTANGLE, ink, pressure = 0.5f)
            assertEquals("half pressure on a 6 pt figure is 3 pt", 3.0, half, 1e-5)

            commitShape(points, ShapeKind.RECTANGLE, tab, ink, onEdited = {}, widthPt = half)

            val shape = elements(tab).filterIsInstance<ParametricShapeElement>().single()
            assertEquals("the lift writes the pen's width, not the strip's", half, shape.strokeWidth, 1e-5)
        } finally {
            tabs.closeAll()
        }
    }

    @Test
    fun aLineStillCommitsAtTheToolsWidth() {
        val tabs = DesktopTabs()
        try {
            val tab = tabs.open(DocumentLoader.load(notebook("line-width.mobix")))
            val ink = DesktopInk(width = 6f)
            val points = ShapeBuilder.build(ShapeKind.LINE, 10.0, 10.0, 60.0, 40.0, ink.width.toDouble())
            val kept = figureDragWidth(ShapeKind.LINE, ink, pressure = 0.5f)
            assertEquals("a line is a stroke: the tool's width", ink.width.toDouble(), kept, 1e-5)
            assertEquals(
                "and the rule says the same",
                6.0,
                FigureWidth.of(ShapeKind.LINE, 6.0, PressureCurve.widthPt(6f, 0.5f, true, 1f, PressureCurve.MINIMUM_PRESSURE_DEFAULT)),
                1e-5,
            )

            commitShape(points, ShapeKind.LINE, tab, ink, onEdited = {}, widthPt = kept)

            val line = elements(tab).filterIsInstance<Stroke>().last()
            assertTrue("every point carries the strip's width", line.points.all { it.width == 6.0 })
        } finally {
            tabs.closeAll()
        }
    }
}
