package com.mobixournal.render

import com.mobixournal.format.Xopp
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Regression test for shape recognition on documents parsed from an existing `.xopp` file:
 * verifies that recognizing a triangle and a line on a parsed Xournal++ document produces a
 * living [ParametricShapeElement] and a snapped [Stroke] in memory, and that saving back to `.xopp`
 * through [XoppSynthesis] preserves both on reopen.
 */
class XoppShapeRecognitionTest {

    @Test
    fun `shape recognition on parsed existing xopp commits shapes and round-trips`() {
        val xoppXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <xournal creator="Xournal++ 1.2.3" fileversion="4">
              <title>Xournal++ document - see https://github.com/xournalpp/xournalpp</title>
              <page width="595.27559100" height="841.88976400">
                <background type="solid" color="#ffffffff" style="graph"/>
                <layer name="Background">
                  <stroke tool="pen" color="#000000ff" width="1.41">50.0 50.0 90.0 50.0</stroke>
                </layer>
                <layer name="Ink"/>
              </page>
            </xournal>
        """.trimIndent()

        val parsed = Xopp.parseXml(xoppXml)
        val trianglePoints = sampledTriangle()
        val triangleFigure = ShapeRecognizer.classify(trianglePoints, 1.41, ShapeRecognizer.DEFAULT_SENSITIVITY)
        assertNotNull("freehand triangle should be recognized on parsed .xopp", triangleFigure)
        assertEquals(FigureKind.TRIANGLE, triangleFigure!!.kind)

        val shape = ParametricShapes.elementFor(
            figure = triangleFigure,
            strokeColor = 0xFF000000.toInt(),
            strokeWidth = 1.41,
            lineStyle = LineStyle.PLAIN,
            aspectLocked = false,
        )
        assertNotNull("triangle should promote to ParametricShapeElement", shape)

        val withShape = ElementEdits.addElement(parsed, 0, shape!!) { it.layers.lastIndex }!!
        val linePoints = sampledLine()
        val lineFigure = ShapeRecognizer.classify(linePoints, 1.41, ShapeRecognizer.DEFAULT_SENSITIVITY)
        assertNotNull("freehand line should be recognized on parsed .xopp", lineFigure)
        assertEquals(FigureKind.LINE, lineFigure!!.kind)
        val snappedLine = Stroke(Tool.PEN, 0xFF000000.toInt(), "round", lineFigure.points, uniformWidth = true)
        val withBoth = ElementEdits.addElement(withShape, 0, snappedLine) { it.layers.lastIndex }!!

        val topLayerElements = withBoth.pages.single().layers.last().elements
        assertEquals(2, topLayerElements.size)
        assertTrue(topLayerElements[0] is ParametricShapeElement)
        assertTrue(topLayerElements[1] is Stroke)

        val synthesized = XoppSynthesis.synthesize(withBoth)
        assertTrue("all recognized elements should synthesize cleanly", synthesized.uncompiled.isEmpty())

        val out = ByteArrayOutputStream()
        Xopp.save(synthesized.document, out)
        val reopened = Xopp.open(ByteArrayInputStream(out.toByteArray()))
        val reopenedTop = reopened.pages.single().layers.last().elements
        assertEquals(
            "synthesized triangle and snapped line should survive .xopp save/reopen as strokes",
            2,
            reopenedTop.filterIsInstance<Stroke>().size,
        )
    }

    private fun sampledTriangle(): List<StrokePoint> {
        val corners = listOf(100.0 to 120.0, 360.0 to 120.0, 230.0 to 340.0)
        val pts = ArrayList<StrokePoint>()
        for (c in corners.indices) {
            val (x0, y0) = corners[c]
            val (x1, y1) = corners[(c + 1) % corners.size]
            for (i in 0 until 24) {
                val t = i / 24.0
                pts += StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, 1.41)
            }
        }
        pts += StrokePoint(corners[0].first, corners[0].second, 1.41)
        return pts
    }

    private fun sampledLine(): List<StrokePoint> =
        (0..30).map { i ->
            val t = i / 30.0
            StrokePoint(80.0 + 220.0 * t, 420.0 + 3.0 * t, 1.41)
        }
}
