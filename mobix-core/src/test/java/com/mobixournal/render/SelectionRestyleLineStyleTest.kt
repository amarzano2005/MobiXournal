package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.SplineNode
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SelectionRestyleLineStyleTest {

    private val stroke = Stroke(
        tool = Tool.PEN,
        color = 0xFF000000.toInt(),
        capStyle = null,
        points = listOf(StrokePoint(0.0, 0.0, 1.0), StrokePoint(10.0, 10.0, 1.0)),
        uniformWidth = true,
        lineStyle = LineStyle.PLAIN,
    )

    private val shape = ParametricShapeElement(
        id = "s1",
        shape = "rectangle",
        vertices = listOf(ShapeVertex(0.0, 0.0), ShapeVertex(20.0, 10.0)),
        strokeColor = 0xFF000000.toInt(),
        strokeWidth = 1.0,
        lineStyle = LineStyle.PLAIN,
    )

    private val spline = SplineElement(
        id = "sp1",
        nodes = listOf(SplineNode(0.0, 0.0), SplineNode(20.0, 20.0)),
        color = 0xFF000000.toInt(),
        width = 1.0,
        lineStyle = LineStyle.PLAIN,
    )

    private val image = ImageElement(
        left = 0.0,
        top = 0.0,
        right = 10.0,
        bottom = 10.0,
        data = byteArrayOf(),
    )

    @Test
    fun restyleUpdatesLineStyleOnStrokeShapeAndSpline() {
        val page = Page(
            width = 100.0,
            height = 100.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(listOf(stroke, shape, spline, image))),
        )
        val refs = setOf(ElementRef(0, 0), ElementRef(0, 1), ElementRef(0, 2), ElementRef(0, 3))
        val updated = SelectionOps.restyle(
            pages = listOf(page),
            pageIndex = 0,
            refs = refs,
            color = null,
            widthPt = null,
            lineStyle = LineStyle.DASHED,
        )
        val elements: List<Element> = updated[0].layers[0].elements
        assertEquals(LineStyle.DASHED, (elements[0] as Stroke).lineStyle)
        assertEquals(LineStyle.DASHED, (elements[1] as ParametricShapeElement).lineStyle)
        assertEquals(LineStyle.DASHED, (elements[2] as SplineElement).lineStyle)
        assertSame(image, elements[3])
    }

    @Test
    fun restyleWithAllNullLeavesPageUnchanged() {
        val page = Page(
            width = 100.0,
            height = 100.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(listOf(stroke))),
        )
        val pages = listOf(page)
        val result = SelectionOps.restyle(pages, 0, setOf(ElementRef(0, 0)), null, null, lineStyle = null)
        assertSame(pages, result)
    }
}
