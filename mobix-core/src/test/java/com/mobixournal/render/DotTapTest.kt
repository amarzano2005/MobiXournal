package com.mobixournal.render

import com.mobixournal.format.Xopp
import com.mobixournal.format.mobix.MobixContainer
import com.mobixournal.format.mobix.MobixDocument
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DotTapTest {

    @Test
    fun `ensureDotPoints expands stationary pen and highlighter taps only`() {
        val pt = StrokePoint(42.0, 84.0, 1.5, pressure = 0.6f)
        val penDot = InkGeometry.ensureDotPoints(listOf(pt), Tool.PEN)
        assertEquals(2, penDot.size)
        assertEquals(pt, penDot[0])
        assertEquals(pt, penDot[1])
        assertTrue(InkGeometry.isZeroLength(penDot))

        val hlDot = InkGeometry.ensureDotPoints(listOf(pt), Tool.HIGHLIGHTER)
        assertEquals(2, hlDot.size)
        assertTrue(InkGeometry.isZeroLength(hlDot))

        assertEquals(1, InkGeometry.ensureDotPoints(listOf(pt), Tool.ERASER).size)
        assertTrue(InkGeometry.ensureDotPoints(emptyList<StrokePoint>(), Tool.PEN).isEmpty())

        val line = listOf(pt, StrokePoint(50.0, 84.0, 1.5))
        assertEquals(line, InkGeometry.ensureDotPoints(line, Tool.PEN))
        assertFalse(InkGeometry.isZeroLength(line))
    }

    @Test
    fun `coincident dot stroke round-trips through xopp, mobix, pdf plan, and svg`() {
        val pt = StrokePoint(100.0, 120.0, 2.0)
        val dot = Stroke(
            tool = Tool.PEN,
            color = 0xFF000000.toInt(),
            capStyle = "round",
            points = InkGeometry.ensureDotPoints(listOf(pt), Tool.PEN),
            uniformWidth = true,
        )
        val doc = Document(
            pages = listOf(
                Page(
                    width = 595.0,
                    height = 842.0,
                    background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
                    layers = listOf(Layer(elements = listOf(dot))),
                ),
            ),
        )

        // .xopp round-trip
        val xoppParsed = Xopp.parseXml(Xopp.toXml(doc))
        val xoppStroke = xoppParsed.pages[0].layers[0].elements[0] as Stroke
        assertEquals(2, xoppStroke.points.size)
        assertTrue(InkGeometry.isZeroLength(xoppStroke.points))
        assertEquals("round", xoppStroke.capStyle)

        // .mobix round-trip
        val bytes = MobixDocument.of(doc, appVersion = "2.7.2", nowMillis = 42L).toBytes(42L)
        val mobixParsed = MobixDocument.open(MobixContainer.open(ByteArrayInputStream(bytes)))
        val mobixStroke = mobixParsed.pages[0].layers[0].elements[0] as Stroke
        assertEquals(2, mobixStroke.points.size)
        assertTrue(InkGeometry.isZeroLength(mobixStroke.points))

        // PDF vector plan
        val ops = PdfPagePlan.of(doc.pages[0], PdfPageTransform(0f, 0f, doc.pages[0].height.toFloat()))
        val pdfPath = ops.filterIsInstance<PdfPath>().single()
        assertEquals(2, pdfPath.points.size)
        assertEquals("round", pdfPath.capStyle)

        // SVG export
        val svg = PageSvgWriter.write(doc.pages[0])
        assertTrue("SVG should contain a polyline for the dot stroke", svg.contains("<polyline"))
        assertTrue("SVG should use round linecap", svg.contains("stroke-linecap=\"round\""))
    }
}
