package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.CircuitPin
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The magnet's **hold** (`PinMagnet`): a caught target survives the jitter on the edge of the reach, and
 * is let go once the hand really leaves. Plus the one thing the spatial filter must not change — which
 * target wins.
 */
class PinMagnetTest {

    private val reach = 20.0

    private fun part(x: Double, y: Double, id: String): CircuitElement = CircuitElement(
        symbol = "RESISTOR",
        positionX = x,
        positionY = y,
        pins = listOf(CircuitPin("p1", 0.0, 0.0)),
        id = id,
    )

    private fun pageOf(vararg elements: com.mobixournal.format.model.Element): Page = Page(
        width = 612.0,
        height = 792.0,
        background = Background.Solid(-1, "plain"),
        layers = listOf(Layer(elements.toList())),
    )

    /** A **figure tool's** wire: marked, which is what makes its ends terminals (`FigurePins`). */
    private fun wire(x0: Double, y0: Double, x1: Double, y1: Double): Stroke = Stroke(
        Tool.PEN,
        0xFF000000.toInt(),
        "round",
        listOf(StrokePoint(x0, y0, 1.0), StrokePoint(x1, y1, 1.0)),
        true,
        extraAttrs = com.mobixournal.render.FigurePins.FIGURE_ATTRS,
    )

    /** A mover at (180, 200) whose pin is exactly on the edge of a reach from an anchor at (200, 200). */
    private fun edgePage(): Page = pageOf(part(200.0, 200.0, "anchor"), part(180.0, 200.0, "mover"))

    @Test
    fun aCaughtTargetHoldsWhileTheHandStaysInsideTheReleaseRatio() {
        val magnet = PinMagnet()
        val refs = setOf(ElementRef(0, 1))

        val (dx, dy) = magnet.translation(edgePage(), refs, 0.0, 0.0, reach)
        assertEquals("the pin lands on the anchor", 20.0, dx, 1e-9)
        assertEquals(0.0, dy, 1e-9)
        assertEquals("and the anchor is what it caught", "anchor", magnet.caught?.circuitId)

        // 22.4 pt away is past the reach but inside 1.5 × it: the hold keeps the pin attached.
        val (heldX, heldY) = magnet.translation(edgePage(), refs, 0.0, 10.0, reach)
        assertEquals("a jitter on the edge does not drop the target", 20.0, heldX, 1e-9)
        assertEquals(0.0, heldY, 1e-9)
        assertEquals("anchor", magnet.caught?.circuitId)
    }

    @Test
    fun aLivingRectangleKeepsTheSameSourcePinWhileMoving() {
        val points = ShapeBuilder.build(ShapeKind.RECTANGLE, 100.0, 100.0, 120.0, 120.0, 2.0)
        val rectangle = requireNotNull(ParametricShapes.elementForShapeTool(ShapeKind.RECTANGLE, points, -1, 2.0))
        val page = pageOf(rectangle, wire(30.0, 100.0, 99.0, 100.0))
        val magnet = PinMagnet()
        val refs = setOf(ElementRef(0, 0))

        assertEquals(-1.0 to 0.0, magnet.translation(page, refs, 0.0, 0.0, reach, grab = 100.0 to 100.0))
        assertEquals(99.0, magnet.caught?.absX)
        assertEquals(-1.0 to 0.0, magnet.translation(page, refs, -14.0, 0.0, reach))
        assertEquals(-21.0 to 0.0, magnet.translation(page, refs, -35.0, 0.0, reach))
    }

    @Test
    fun aPolygonGrabbedByOnePinDoesNotJumpToAnotherOrHoldAHiddenWire() {
        val points = ShapeBuilder.build(ShapeKind.POLYGON, 80.0, 80.0, 120.0, 120.0, 2.0)
        val polygon = requireNotNull(ParametricShapes.elementForShapeTool(ShapeKind.POLYGON, points, -1, 2.0))
        val page = pageOf(polygon).copy(layers = listOf(Layer(listOf(polygon)), Layer(listOf(wire(140.0, 100.0, 250.0, 100.0)))))
        val refs = setOf(ElementRef(0, 0))
        val magnet = PinMagnet()
        val top = 100.0 to 80.0
        val right = 120.0 to 100.0
        assertEquals(18.0 to 0.0, magnet.translation(page, refs, 18.0, 0.0, 12.0, grab = top))
        assertNull(magnet.caught)
        assertEquals(20.0 to 0.0, magnet.translation(page, refs, 18.0, 0.0, 12.0, grab = right))
        assertEquals(18.0 to 0.0, magnet.translation(page, refs, 18.0, 0.0, 12.0, grab = right, hiddenLayers = setOf(1)))
        assertNull(magnet.caught)
    }

    @Test
    fun aTargetIsLetGoPastTheHoldAndTheHandKeepsItsOwnMove() {
        val magnet = PinMagnet()
        val refs = setOf(ElementRef(0, 1))

        magnet.translation(edgePage(), refs, 0.0, 0.0, reach)
        // 44.7 pt away: well past 1.5 × 20, so nothing holds.
        val (dx, dy) = magnet.translation(edgePage(), refs, 0.0, 40.0, reach)
        assertEquals("the hand's own move", 0.0, dx, 1e-9)
        assertEquals(40.0, dy, 1e-9)
        assertNull("and the magnet holds nothing", magnet.caught)
    }

    @Test
    fun aResetDropsTheHold() {
        val magnet = PinMagnet()
        val refs = setOf(ElementRef(0, 1))
        magnet.translation(edgePage(), refs, 0.0, 0.0, reach)
        magnet.reset()
        assertNull(magnet.caught)
        // The same frame that was held before the reset is now judged on its own: 22.4 pt > 20.
        val (dx, dy) = magnet.translation(edgePage(), refs, 0.0, 10.0, reach)
        assertEquals(0.0, dx, 1e-9)
        assertEquals(10.0, dy, 1e-9)
    }

    /**
     * The magnet on a **shape gesture**: a wire's end (or a part's end being placed) holds the pin it caught
     * across the frames of the drag, exactly as a dragged selection does, and lets go past the hold.
     */
    @Test
    fun aPointMagnetDropsATargetThatIsNoLongerEligible() {
        val magnet = PointMagnet()
        val pin = CircuitSnapping.PinTarget(null, "pin", 200.0, 200.0, null)
        assertEquals(200.0 to 200.0, magnet.snap(201.0, 200.0, listOf(pin), reach))
        assertEquals(201.0 to 200.0, magnet.snap(201.0, 200.0, emptyList(), reach))
        assertNull(magnet.caught)
    }

    @Test
    fun aShapeEndHoldsItsPinAcrossFrames() {
        val magnet = EndsMagnet()
        val pin = CircuitSnapping.PinTarget(null, "p1", 200.0, 200.0, null)
        val targets = listOf(pin)

        val (sx, sy) = magnet.snapStart(200.0, 200.0, targets, reach)
        assertEquals(200.0, sx, 1e-9)
        assertEquals(200.0, sy, 1e-9)
        assertEquals("p1", magnet.caught.first()?.pinId)

        // 28 pt away: outside the reach, inside 1.5 × it.
        val (hx, hy) = magnet.snapStart(228.0, 200.0, targets, reach)
        assertEquals("the caught pin still wins", 200.0, hx, 1e-9)
        assertEquals(200.0, hy, 1e-9)
        assertEquals("p1", magnet.caught.first()?.pinId)

        // 40 pt away: past the hold, so the hand's own point is the answer.
        val (fx, fy) = magnet.snapStart(240.0, 200.0, targets, reach)
        assertEquals(240.0, fx, 1e-9)
        assertEquals(200.0, fy, 1e-9)
        assertNull("and nothing is held", magnet.caught.first())
    }

    /** The two ends are independent: aiming one at a pin must not pull the other onto it. */
    @Test
    fun theTwoEndsOfAShapeGestureAreIndependent() {
        val magnet = EndsMagnet()
        val left = CircuitSnapping.PinTarget(null, "left", 100.0, 100.0, null)
        val right = CircuitSnapping.PinTarget(null, "right", 400.0, 100.0, null)
        val targets = listOf(left, right)

        magnet.snapStart(101.0, 100.0, targets, reach)
        magnet.snapEnd(399.0, 101.0, targets, reach)
        assertEquals("left", magnet.caught.first()?.pinId)
        assertEquals("right", magnet.caught[1]?.pinId)

        // Only the start is moved away: the end keeps its own pin.
        magnet.snapStart(300.0, 300.0, targets, reach)
        assertNull("the start let go", magnet.caught.first())
        assertEquals("right", magnet.caught[1]?.pinId)
    }

    /** Every figure carries pins: a wire dragged onto another wire's end is pulled onto it. */
    @Test
    fun aMovedWireJoinsAnotherWiresEnd() {
        val page = pageOf(wire(170.0, 100.0, 250.0, 100.0), wire(100.0, 100.0, 150.0, 100.0))
        val magnet = PinMagnet()

        // The second wire's end sits at (160, 100) after a 10 pt move — 10 pt short of the other wire's
        // start (170, 100), inside the reach, so only the magnet can close the last 10 pt.
        val (dx, dy) = magnet.translation(page, setOf(ElementRef(0, 1)), 10.0, 0.0, reach)
        assertEquals("the end lands on the other wire's end", 20.0, dx, 1e-9)
        assertEquals(0.0, dy, 1e-9)
        assertEquals(CircuitSnapping.WIRE_END_PIN_ID, magnet.caught?.pinId)
    }

    /**
     * The spatial filter is an optimisation, not a rule: a pin far across the page is collected away, and
     * the answer is still the near anchor — the diff a prefilter must never introduce.
     */
    @Test
    fun aTargetAcrossThePageDoesNotChangeWhichPinWins() {
        val page = pageOf(
            part(500.0, 500.0, "far"),
            part(200.0, 200.0, "anchor"),
            part(180.0, 200.0, "mover"),
        )
        val magnet = PinMagnet()
        val refs = setOf(ElementRef(0, 2))

        val (dx, dy) = magnet.translation(page, refs, 0.0, 0.0, reach)
        assertEquals("the near anchor still wins", 20.0, dx, 1e-9)
        assertEquals(0.0, dy, 1e-9)
        assertEquals("anchor", magnet.caught?.circuitId)
    }

    /**
     * The pin **in hand** wins over the nearest pair.
     *
     * A moved part carries several pins, so with the nearest-pair rule alone a drag could join the second
     * pin to a terminal the reader never aimed at, purely because it passed closer: the part "attaches to
     * the wrong point". Where the hand went down settles which pin is the one being aimed, and that pin is
     * asked first — the nearest pair answers only when it has nothing in reach.
     */
    @Test
    fun thePinInHandWinsOverTheNearestPair() {
        // Two terminals, and a mover whose pins each sit in reach of one: p1 is 12 pt from t1, p2 only 4 pt
        // from t2, so the nearest pair is the second — the one the hand is *not* holding.
        val mover = CircuitElement(
            symbol = "RESISTOR",
            positionX = 100.0,
            positionY = 100.0,
            pins = listOf(CircuitPin("p1", 0.0, 0.0), CircuitPin("p2", 50.0, 0.0)),
            id = "mover",
        )
        val page = pageOf(part(112.0, 100.0, "t1"), part(154.0, 100.0, "t2"), mover)
        val refs = setOf(ElementRef(0, 2))

        val nearest = PinMagnet().translation(page, refs, 0.0, 0.0, reach)
        assertEquals("with no grab the nearest pair wins", 4.0, nearest.first, 1e-9)

        val magnet = PinMagnet()
        val (dx, dy) = magnet.translation(page, refs, 0.0, 0.0, reach, grab = 100.0 to 100.0)
        assertEquals("the pin under the hand joins its own terminal", 12.0, dx, 1e-9)
        assertEquals(0.0, dy, 1e-9)
        assertEquals("and that terminal is what it caught", "t1", magnet.caught?.circuitId)
    }

    /** A grab on no pin at all changes nothing: the nearest pair still answers. */
    @Test
    fun aGrabOnBarePaperLeavesTheNearestPairAlone() {
        val page = edgePage()
        val magnet = PinMagnet()

        val (dx, dy) = magnet.translation(page, setOf(ElementRef(0, 1)), 0.0, 0.0, reach, grab = 150.0 to 400.0)
        assertEquals("the nearest pair still wins", 20.0, dx, 1e-9)
        assertEquals(0.0, dy, 1e-9)
    }
}
