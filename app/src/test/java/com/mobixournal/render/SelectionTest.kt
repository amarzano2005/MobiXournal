package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.RawElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.hypot

class SelectionTest {

    private fun stroke(vararg pts: Pair<Double, Double>) =
        Stroke(Tool.PEN, 0xFF000000.toInt(), "round", pts.map { StrokePoint(it.first, it.second, 0.0) }, false)

    private fun page(vararg layers: Layer) =
        Page(200.0, 200.0, Background.Solid(0xFFFFFFFF.toInt(), "plain"), layers.toList())

    // A page with three strokes on one layer: near, far, and a corner-crosser.
    private val near = stroke(10.0 to 10.0, 30.0 to 30.0)      // inside a 0..50 rect
    private val far = stroke(100.0 to 100.0, 120.0 to 120.0)   // outside a 0..50 rect
    private val straddle = stroke(40.0 to 40.0, 80.0 to 80.0)  // crosses the rect edge
    private val p = page(Layer(listOf(near, far, straddle)))

    @Test fun inRectSelectsOnlyFullyEnclosedElements() {
        val refs = SelectionTester.inRect(p, Bounds(0.0, 0.0, 50.0, 50.0))
        assertEquals(setOf(ElementRef(0, 0)), refs) // only `near`
    }

    @Test fun inRectAcrossLayers() {
        val two = page(Layer(listOf(near)), Layer(listOf(far)))
        val all = SelectionTester.inRect(two, Bounds(0.0, 0.0, 200.0, 200.0))
        assertEquals(setOf(ElementRef(0, 0), ElementRef(1, 0)), all)
    }

    @Test fun inRectRestrictedToTheActiveLayer() {
        val two = page(Layer(listOf(near)), Layer(listOf(far)))
        val rect = Bounds(0.0, 0.0, 200.0, 200.0)
        assertEquals(setOf(ElementRef(1, 0)), SelectionTester.inRect(two, rect, onlyLayer = 1))
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inRect(two, rect, onlyLayer = 0))
    }

    @Test fun inPolygonRestrictedToTheActiveLayer() {
        val two = page(Layer(listOf(near)), Layer(listOf(far)))
        val box = listOf(Vec2(-5.0, -5.0), Vec2(200.0, -5.0), Vec2(200.0, 200.0), Vec2(-5.0, 200.0))
        assertEquals(setOf(ElementRef(1, 0)), SelectionTester.inPolygon(two, box, onlyLayer = 1))
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inPolygon(two, box, onlyLayer = 0))
    }

    @Test fun anOutOfRangeActiveLayerFallsBackToTheWholePage() {
        val two = page(Layer(listOf(near)), Layer(listOf(far)))
        val rect = Bounds(0.0, 0.0, 200.0, 200.0)
        assertEquals(setOf(ElementRef(0, 0), ElementRef(1, 0)), SelectionTester.inRect(two, rect, onlyLayer = -1))
    }

    @Test fun pickTopmostReturnsLastDrawnAtPoint() {
        // Two overlapping images; the later one wins.
        val lo = ImageElement(0.0, 0.0, 50.0, 50.0, ByteArray(0))
        val hi = ImageElement(0.0, 0.0, 50.0, 50.0, byteArrayOf(1))
        val pg = page(Layer(listOf(lo, hi)))
        assertEquals(ElementRef(0, 1), SelectionTester.pickTopmost(pg, 25.0, 25.0))
    }

    @Test fun pickTopmostPrefersDirectStrokeHitOverNearbyLaterStroke() {
        val direct = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 10.0, 2.0), StrokePoint(50.0, 10.0, 2.0)), false,
        )
        val nearbyLater = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 13.0, 2.0), StrokePoint(50.0, 13.0, 2.0)), false,
        )
        val pg = page(Layer(listOf(direct, nearbyLater)))
        assertEquals(ElementRef(0, 0), SelectionTester.pickTopmost(pg, 30.0, 10.0))
        assertEquals(ElementRef(0, 1), SelectionTester.pickTopmost(pg, 30.0, 13.0))
    }

    @Test fun pickTopmostPrefersNearStrokeAboveImageOverTheImageBelow() {
        val photo = ImageElement(0.0, 0.0, 100.0, 100.0, byteArrayOf(1))
        val inkAbove = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 50.0, 2.0), StrokePoint(90.0, 50.0, 2.0)), false,
        )
        val pg = page(Layer(listOf(photo, inkAbove)))
        // Tap 2 pt off the stroke centerline (edge distance 1 pt, inside TAP_PAD = 4 pt): ink above wins.
        assertEquals(ElementRef(0, 1), SelectionTester.pickTopmost(pg, 50.0, 52.0))
        // Tap well away from the stroke still picks the photo underneath.
        assertEquals(ElementRef(0, 0), SelectionTester.pickTopmost(pg, 50.0, 20.0))
    }

    @Test fun pickTopmostPrefersDirectLowerStrokeOverNearbyUpperStrokeAboveImage() {
        val photo = ImageElement(0.0, 0.0, 100.0, 100.0, byteArrayOf(1))
        val direct = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 40.0, 2.0), StrokePoint(90.0, 40.0, 2.0)), false,
        )
        val nearbyLater = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 43.0, 2.0), StrokePoint(90.0, 43.0, 2.0)), false,
        )
        val pg = page(Layer(listOf(photo, direct, nearbyLater)))
        assertEquals(ElementRef(0, 1), SelectionTester.pickTopmost(pg, 50.0, 40.0))
        assertEquals(ElementRef(0, 2), SelectionTester.pickTopmost(pg, 50.0, 44.0))
    }

    @Test fun pickTopmostKeepsImageAboveStrokeWhenImageIsOnTop() {
        val inkBelow = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 50.0, 2.0), StrokePoint(90.0, 50.0, 2.0)), false,
        )
        val photoAbove = ImageElement(0.0, 0.0, 100.0, 100.0, byteArrayOf(1))
        val pg = page(Layer(listOf(inkBelow, photoAbove)))
        assertEquals(ElementRef(0, 1), SelectionTester.pickTopmost(pg, 50.0, 50.0))
    }

    @Test fun pickTopmostMissReturnsNull() {
        assertNull(SelectionTester.pickTopmost(p, 500.0, 500.0))
    }

    @Test fun aTapPickAndLiftPickStayOnTheActiveLayer() {
        val away = stroke(150.0 to 150.0, 170.0 to 170.0)
        val photo = ImageElement(10.0, 10.0, 50.0, 50.0, byteArrayOf(1))
        val pg = page(Layer(listOf(away)), Layer(listOf(photo)))
        assertNull("layer 0 holds no image under the point", SelectionTester.pickTopmost(pg, 25.0, 25.0, onlyLayer = 0))
        assertEquals(ElementRef(1, 0), SelectionTester.pickTopmost(pg, 25.0, 25.0, onlyLayer = 1))

        val tap = SelectionRegion.Rect(Bounds(25.0, 25.0, 25.0, 25.0))
        assertTrue("a tap from layer 0 does not reach across layers", tap.pickedAtLift(pg, Vec2(25.0, 25.0), 1f, layer = 0).isEmpty())
        assertEquals(setOf(ElementRef(1, 0)), tap.pickedAtLift(pg, Vec2(25.0, 25.0), 1f, layer = 1))
    }

    /**
     * A diagonal stroke's box is mostly empty paper, so a press in that emptiness is not a press on the
     * stroke: the ink is what the selection tool may pick.
     *
     * Reading the box as the element made the top-right corner of every diagonal line a target, which is
     * how a click in blank space picked ink the user had not touched.
     */
    @Test fun pickTopmostIgnoresTheEmptyPartOfAStrokesBox() {
        val diagonal = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(10.0, 10.0, 4.0), StrokePoint(110.0, 110.0, 4.0)), false,
        )
        val pg = page(Layer(listOf(diagonal)))
        assertNull(
            "the far corner of the box is empty paper",
            SelectionTester.pickTopmost(pg, 105.0, 15.0),
        )
        assertEquals("the line itself is pickable", ElementRef(0, 0), SelectionTester.pickTopmost(pg, 60.0, 62.0))
    }

    /**
     * A marquee judges a stroke by its **ink**, so a thick band whose box spills past the trace is caught.
     *
     * A 30 pt marker band reaches 15 pt to either side of the line it was drawn on; a rectangle traced
     * around the line therefore never contains the band's box, and the old containment rule — the box's
     * corners inside the trace — answered "nothing" for ink the user had drawn a box around.
     */
    @Test fun aMarqueeJudgesAStrokeByItsInkNotItsBox() {
        val band = Stroke(
            Tool.HIGHLIGHTER, 0xFFFFF000.toInt(), "round",
            listOf(StrokePoint(10.0, 100.0, 30.0), StrokePoint(50.0, 100.0, 30.0)), false,
        )
        val pg = page(Layer(listOf(band)))
        assertEquals(
            "the ink is inside the trace, so the band is caught",
            setOf(ElementRef(0, 0)),
            SelectionTester.inRect(pg, Bounds(0.0, 90.0, 60.0, 110.0)),
        )
    }

    @Test fun boundsOfUnionsSelectedElements() {
        val refs = setOf(ElementRef(0, 0), ElementRef(0, 1))
        val b = SelectionTester.boundsOf(p, refs)!!
        assertEquals(10.0, b.left, 1e-9)
        assertEquals(10.0, b.top, 1e-9)
        assertEquals(120.0, b.right, 1e-9)
        assertEquals(120.0, b.bottom, 1e-9)
    }

    @Test fun translateMovesOnlySelectedElements() {
        val moved = SelectionOps.translate(listOf(p), 0, setOf(ElementRef(0, 0)), 5.0, 7.0)
        val layer = moved[0].layers[0]
        val movedStroke = layer.elements[0] as Stroke
        assertEquals(15.0, movedStroke.points[0].x, 1e-9)
        assertEquals(17.0, movedStroke.points[0].y, 1e-9)
        // `far` (index 1) is untouched.
        assertEquals(far, layer.elements[1])
    }

    @Test fun translateTextElement() {
        val t = TextElement("Sans", 10.0, 100.0, 50.0, 0xFF000000.toInt(), "hi")
        val moved = SelectionOps.translate(t, -10.0, 20.0) as TextElement
        assertEquals(90.0, moved.x, 1e-9)
        assertEquals(70.0, moved.y, 1e-9)
    }

    @Test fun deleteRemovesSelectedAndKeepsOrder() {
        val pages = SelectionOps.delete(listOf(p), 0, setOf(ElementRef(0, 1))) // remove `far`
        val kept = pages[0].layers[0].elements
        assertEquals(listOf<Any>(near, straddle), kept)
    }

    @Test fun deleteAcrossIndicesIsPositionStable() {
        // Removing indices 0 and 2 leaves only index 1.
        val pages = SelectionOps.delete(listOf(p), 0, setOf(ElementRef(0, 0), ElementRef(0, 2)))
        assertEquals(listOf<Any>(far), pages[0].layers[0].elements)
    }

    @Test fun emptySelectionOpsReturnTheSameList() {
        val pages = listOf(p)
        assertTrue(SelectionOps.translate(pages, 0, emptySet(), 5.0, 5.0) === pages)
        assertTrue(SelectionOps.delete(pages, 0, emptySet()) === pages)
        assertTrue(SelectionOps.scale(pages, 0, emptySet(), 2.0, 0.0, 0.0) === pages)
        assertTrue(SelectionOps.rotate(pages, 0, emptySet(), 1.0, 0.0, 0.0) === pages)
        assertTrue(SelectionOps.restyle(pages, 0, emptySet(), 0xFFFF0000.toInt(), 3.0) === pages)
        // A no-op factor / angle / all-null restyle is also identity.
        assertSame(pages, SelectionOps.scale(pages, 0, setOf(ElementRef(0, 0)), 1.0, 0.0, 0.0))
        assertSame(pages, SelectionOps.rotate(pages, 0, setOf(ElementRef(0, 0)), 0.0, 0.0, 0.0))
        assertSame(pages, SelectionOps.restyle(pages, 0, setOf(ElementRef(0, 0)), null, null))
    }

    // --- resize (affine scale about an anchor) ---------------------------------------------------

    private fun wide(w: Double, vararg pts: Pair<Double, Double>) =
        Stroke(Tool.PEN, 0xFF000000.toInt(), "round", pts.map { StrokePoint(it.first, it.second, w) }, true)

    @Test fun scaleGrowsStrokeAboutAnchorAndKeepsItsWidth() {
        val s = wide(2.0, 10.0 to 10.0, 20.0 to 20.0)
        val pg = page(Layer(listOf(s)))
        // Double about the anchor (0,0): the geometry doubles, the line stays as thick as it was.
        val out = SelectionOps.scale(listOf(pg), 0, setOf(ElementRef(0, 0)), 2.0, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as Stroke
        assertEquals(20.0, r.points[0].x, 1e-9)
        assertEquals(40.0, r.points[1].y, 1e-9)
        assertEquals(2.0, r.points[0].width, 1e-9)
        assertEquals(2.0, r.points[1].width, 1e-9)
    }

    @Test fun shrinkingAFigureKeepsItsWidthToo() {
        // The same rule backwards: a halved arrow is not a hairline one.
        val s = wide(3.0, 0.0 to 0.0, 40.0 to 0.0)
        val out = SelectionOps.scale(listOf(page(Layer(listOf(s)))), 0, setOf(ElementRef(0, 0)), 0.5, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as Stroke
        assertEquals(20.0, r.points[1].x, 1e-9)
        assertEquals(3.0, r.points[1].width, 1e-9)
    }

    @Test fun rehomingStillScalesTheInk() {
        // The other caller of the same primitive: ink moved onto another page's frame IS rescaled,
        // width included — that is a change of units, not a resize of the figure.
        val s = wide(2.0, 10.0 to 10.0)
        val r = SelectionOps.affineXY(s, 2.0, 2.0, 0.0, 0.0) as Stroke
        assertEquals(4.0, r.points[0].width, 1e-9)
    }

    @Test fun scaleKeepsAnchorCornerFixed() {
        // Scaling about (100,100) leaves a vertex sitting on the anchor unmoved.
        val s = wide(1.0, 100.0 to 100.0, 60.0 to 60.0)
        val pg = page(Layer(listOf(s)))
        val out = SelectionOps.scale(listOf(pg), 0, setOf(ElementRef(0, 0)), 0.5, 100.0, 100.0)
        val r = out[0].layers[0].elements[0] as Stroke
        assertEquals(100.0, r.points[0].x, 1e-9)
        assertEquals(80.0, r.points[1].x, 1e-9) // 100 + (60-100)*0.5
    }

    @Test fun scaleTextScalesFontSize() {
        val t = TextElement("Sans", 10.0, 20.0, 20.0, 0xFF000000.toInt(), "hi")
        val out = SelectionOps.scale(listOf(page(Layer(listOf(t)))), 0, setOf(ElementRef(0, 0)), 3.0, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as TextElement
        assertEquals(30.0, r.size, 1e-9)
        assertEquals(60.0, r.x, 1e-9)
    }

    // --- non-uniform resize (per-axis scale) -----------------------------------------------------

    @Test fun scaleXYStretchesOneAxisAndLeavesTheOtherAlone() {
        val s = wide(2.0, 10.0 to 10.0, 20.0 to 30.0)
        val pg = page(Layer(listOf(s)))
        // 3× wider about the origin, height untouched: the element is out of proportion.
        val out = SelectionOps.scaleXY(listOf(pg), 0, setOf(ElementRef(0, 0)), 3.0, 1.0, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as Stroke
        // x triples…
        assertEquals(30.0, r.points[0].x, 1e-9)
        assertEquals(60.0, r.points[1].x, 1e-9)
        // …while y is carried through untouched (10 and 30 stay 10 and 30).
        assertEquals(10.0, r.points[0].y, 1e-9)
        assertEquals(30.0, r.points[1].y, 1e-9)
    }

    @Test fun scaleXYStretchesGeometryAndKeepsStrokeWidth() {
        // 4:1 out-of-proportion stretch: the ink widens fourfold, the line keeps its 2 pt.
        val s = wide(2.0, 10.0 to 10.0)
        val pg = page(Layer(listOf(s)))
        val out = SelectionOps.scaleXY(listOf(pg), 0, setOf(ElementRef(0, 0)), 4.0, 1.0, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as Stroke
        assertEquals(40.0, r.points[0].x, 1e-9)
        assertEquals(2.0, r.points[0].width, 1e-9)
    }

    @Test fun scaleXYKeepsTheOppositeEdgePinned() {
        // A horizontal drag on the right edge anchors on the left edge: a vertex on the anchor keeps
        // its x, and the far vertex moves by the factor.
        val s = wide(1.0, 100.0 to 50.0, 200.0 to 50.0)
        val pg = page(Layer(listOf(s)))
        val out = SelectionOps.scaleXY(listOf(pg), 0, setOf(ElementRef(0, 0)), 0.5, 1.0, 100.0, 50.0)
        val r = out[0].layers[0].elements[0] as Stroke
        assertEquals(100.0, r.points[0].x, 1e-9)
        assertEquals(150.0, r.points[1].x, 1e-9)
        assertEquals(50.0, r.points[1].y, 1e-9)
    }

    @Test fun scaleXYScalesBoxesPerAxis() {
        val img = ImageElement(0.0, 0.0, 10.0, 20.0, ByteArray(0))
        val out = SelectionOps.scaleXY(listOf(page(Layer(listOf(img)))), 0, setOf(ElementRef(0, 0)), 2.0, 3.0, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as ImageElement
        assertEquals(20.0, r.right, 1e-9)
        assertEquals(60.0, r.bottom, 1e-9)
    }

    @Test fun scaleXYIdentityReturnsTheSameList() {
        val pages = listOf(p)
        assertSame(pages, SelectionOps.scaleXY(pages, 0, setOf(ElementRef(0, 0)), 1.0, 1.0, 0.0, 0.0))
    }

    // --- rotate (strokes only) -------------------------------------------------------------------

    @Test fun rotateStroke90AboutOrigin() {
        val s = stroke(10.0 to 0.0, 0.0 to 10.0)
        val out = SelectionOps.rotate(listOf(page(Layer(listOf(s)))), 0, setOf(ElementRef(0, 0)), PI / 2, 0.0, 0.0)
        val r = out[0].layers[0].elements[0] as Stroke
        // (10,0) -> (0,10); (0,10) -> (-10,0) for a +90° (x→y, y→-x in y-down space)
        assertEquals(0.0, r.points[0].x, 1e-9)
        assertEquals(10.0, r.points[0].y, 1e-9)
        assertEquals(-10.0, r.points[1].x, 1e-9)
        assertEquals(0.0, r.points[1].y, 1e-9)
    }

    @Test fun rotateLeavesNonStrokeElementsUntouched() {
        val img = ImageElement(0.0, 0.0, 10.0, 10.0, ByteArray(0))
        val out = SelectionOps.rotate(img, PI / 3, 5.0, 5.0)
        assertSame(img, out) // no rotation representation in .xopp -> unchanged
    }

    // --- restyle (colour / width) ----------------------------------------------------------------

    @Test fun restyleRecoloursAndReWidthsStroke() {
        val s = wide(1.0, 0.0 to 0.0, 5.0 to 5.0)
        val out = SelectionOps.restyle(listOf(page(Layer(listOf(s)))), 0, setOf(ElementRef(0, 0)), 0xFFFF0000.toInt(), 4.0)
        val r = out[0].layers[0].elements[0] as Stroke
        assertEquals(0xFFFF0000.toInt(), r.color)
        assertTrue(r.uniformWidth)
        assertTrue(r.points.all { it.width == 4.0 })
    }

    @Test fun restyleColoursTextButNotImage() {
        val t = SelectionOps.restyle(TextElement("Sans", 10.0, 0.0, 0.0, 0xFF000000.toInt(), "x"), 0xFF00FF00.toInt(), null) as TextElement
        assertEquals(0xFF00FF00.toInt(), t.color)
        val img = ImageElement(0.0, 0.0, 1.0, 1.0, ByteArray(0))
        assertSame(img, SelectionOps.restyle(img, 0xFF00FF00.toInt(), 5.0))
    }

    // --- clipboard: elementsAt / addToTopLayer / moveToPage --------------------------------------

    @Test fun elementsAtResolvesInStableOrder() {
        val els = SelectionOps.elementsAt(p, setOf(ElementRef(0, 2), ElementRef(0, 0)))
        assertEquals(listOf<Any>(near, straddle), els) // sorted by index: 0 then 2
    }

    @Test fun addToTopLayerAppendsAndReportsRefs() {
        val extra = stroke(1.0 to 1.0)
        val (pages, refs) = SelectionOps.addToTopLayer(listOf(p), 0, listOf(extra))
        assertEquals(4, pages[0].layers[0].elements.size)
        assertEquals(setOf(ElementRef(0, 3)), refs)
        assertSame(extra, pages[0].layers[0].elements[3])
    }

    @Test fun moveToPageRemovesFromSourceAndAppendsToTarget() {
        val two = listOf(page(Layer(listOf(near, far))), page(Layer(emptyList())))
        // Shift by (100,0) with unit scale onto page 1.
        val (pages, refs) = SelectionOps.moveToPage(two, 0, 1, setOf(ElementRef(0, 0)), 1.0, 100.0, 0.0)
        assertEquals(1, pages[0].layers[0].elements.size)       // `near` left page 0
        assertEquals(setOf(ElementRef(0, 0)), refs)             // landed as page 1's first element
        val moved = pages[1].layers[0].elements[0] as Stroke
        assertEquals(110.0, moved.points[0].x, 1e-9)            // 10 + 100
    }

    // --- lasso (polygon) select ------------------------------------------------------------------

    @Test fun inPolygonSelectsWhollyEnclosed() {
        // A right triangle x+y<=70 in the top-left: near (max corner sum 60) is wholly inside;
        // straddle (corner sums >=80) and far are not.
        val triangle = listOf(Vec2(0.0, 0.0), Vec2(70.0, 0.0), Vec2(0.0, 70.0))
        val refs = SelectionTester.inPolygon(p, triangle)
        assertEquals(setOf(ElementRef(0, 0)), refs)
    }

    @Test fun inPolygonSelectsDiagonalStrokeWhoseBoxCornersFallOutside() {
        // A tight sleeve around the diagonal (10,10)-(30,30). The stroke's box corners (10,30) and
        // (30,10) sit outside this polygon, so the old corner rule missed it.
        val sleeve = listOf(Vec2(5.0, 12.0), Vec2(27.0, 34.0), Vec2(34.0, 27.0), Vec2(12.0, 5.0))
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inPolygon(p, sleeve))
    }

    @Test fun inPolygonRejectsStrokeWithAPointOutside() {
        // `straddle` runs (40,40)-(80,80); this box holds only its first point.
        val box = listOf(Vec2(0.0, 0.0), Vec2(60.0, 0.0), Vec2(60.0, 60.0), Vec2(0.0, 60.0))
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inPolygon(p, box))
    }

    @Test fun inPolygonSelectsImageByItsCorners() {
        val img = ImageElement(10.0, 10.0, 30.0, 30.0, ByteArray(0))
        val one = page(Layer(listOf(img)))
        val box = listOf(Vec2(0.0, 0.0), Vec2(50.0, 0.0), Vec2(50.0, 50.0), Vec2(0.0, 50.0))
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inPolygon(one, box))
        val tight = listOf(Vec2(0.0, 0.0), Vec2(20.0, 0.0), Vec2(20.0, 20.0), Vec2(0.0, 20.0))
        assertTrue(SelectionTester.inPolygon(one, tight).isEmpty())
    }

    @Test fun inPolygonIgnoresEmptyStroke() {
        val one = page(Layer(listOf(stroke())))
        val box = listOf(Vec2(0.0, 0.0), Vec2(50.0, 0.0), Vec2(50.0, 50.0), Vec2(0.0, 50.0))
        assertTrue(SelectionTester.inPolygon(one, box).isEmpty())
    }

    // An unmodelled element gets an empty box at (0,0); no gesture over the page corner may pick it.
    @Test fun unmodelledElementIsNeverSelected() {
        val one = page(Layer(listOf(RawElement("vendor:thing"), stroke())))
        val box = listOf(Vec2(-5.0, -5.0), Vec2(50.0, -5.0), Vec2(50.0, 50.0), Vec2(-5.0, 50.0))
        assertTrue(SelectionTester.inPolygon(one, box).isEmpty())
        assertTrue(SelectionTester.inRect(one, Bounds(-5.0, -5.0, 50.0, 50.0)).isEmpty())
        assertNull(SelectionTester.pickTopmost(one, 0.0, 0.0))
    }

    // --- strict containment: marquee and lasso match the traced outline (0 pt external margin) -

    @Test fun inPolygonRejectsAPointOutsideTheTracedLine() {
        // `near` ends at (30,30): 1 pt outside a 0..29 polygon must NOT be selected, while 0..30 catches it.
        val short = listOf(Vec2(0.0, 0.0), Vec2(29.0, 0.0), Vec2(29.0, 29.0), Vec2(0.0, 29.0))
        assertTrue(SelectionTester.inPolygon(p, short).isEmpty())
        val exact = listOf(Vec2(0.0, 0.0), Vec2(30.0, 0.0), Vec2(30.0, 30.0), Vec2(0.0, 30.0))
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inPolygon(p, exact))
    }

    @Test fun inPolygonStillRejectsPointsBeyondThePad() {
        // (30,30) is 10pt outside this 0..20 box.
        val box = listOf(Vec2(0.0, 0.0), Vec2(20.0, 0.0), Vec2(20.0, 20.0), Vec2(0.0, 20.0))
        assertTrue(SelectionTester.inPolygon(p, box).isEmpty())
    }

    @Test fun inRectRejectsAnElementOutsideTheDraggedBox() {
        // `near` spans 10..30; stopping at 29 must NOT catch it, while 30 catches it.
        assertTrue(SelectionTester.inRect(p, Bounds(0.0, 0.0, 29.0, 29.0)).isEmpty())
        assertEquals(setOf(ElementRef(0, 0)), SelectionTester.inRect(p, Bounds(0.0, 0.0, 30.0, 30.0)))
    }

    @Test fun inPolygonDegenerateSelectsNothing() {
        assertTrue(SelectionTester.inPolygon(p, listOf(Vec2(0.0, 0.0), Vec2(1.0, 1.0))).isEmpty())
    }

    // --- how far a lasso was traced: the drag distance the tap/drag decision reads ----------------

    @Test fun aLassoTraceIsMeasuredByItsExtentNotItsStartToEndGap() {
        // A 100x60pt loop closed back onto its first vertex, on a 2 px/pt view.
        val loop = listOf(
            Vec2(0.0, 0.0), Vec2(100.0, 0.0), Vec2(100.0, 60.0), Vec2(0.0, 60.0), Vec2(0.0, 0.0),
        )
        assertEquals(hypot(200.0, 120.0), lassoExtentPx(loop, 2f).toDouble(), 1e-4)
        // That loop's start-to-end gap is zero — the measure that used to read it as a tap.
        assertEquals(0.0, hypot(loop.last().x - loop.first().x, loop.last().y - loop.first().y), 1e-9)
    }

    @Test fun aTraceThatNeverLeftASpotIsStillATap() {
        assertEquals(0.0, lassoExtentPx(listOf(Vec2(5.0, 5.0), Vec2(5.2, 5.0)), 2f).toDouble(), 0.5)
        assertEquals(0.0, lassoExtentPx(emptyList(), 2f).toDouble(), 1e-9)
    }
}
