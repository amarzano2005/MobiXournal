package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.CircuitPin
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.ShapeVertex
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The pins **every figure** carries, and which figure may join which — the matrix both shells paint from
 * (`FigurePins`).
 */
class FigurePinsTest {

    private fun part(x: Double, y: Double) = partAt(x, y, id = "c1")

    /** A part with pins 40 pt either side of ([x], [y]), under its own id. */
    private fun partAt(x: Double, y: Double, id: String) = CircuitElement(
        symbol = "RESISTOR",
        positionX = x,
        positionY = y,
        pins = listOf(CircuitPin("p1", -40.0, 0.0), CircuitPin("p2", 40.0, 0.0)),
        id = id,
    )

    /** A stroke a **figure tool** minted: marked, which is what makes it a figure rather than ink. */
    private fun stroke(points: List<StrokePoint>) =
        Stroke(Tool.PEN, 0xFF000000.toInt(), "round", points, true, extraAttrs = FigurePins.FIGURE_ATTRS)

    /** What the **pen** writes: same shape of stroke, no marker, so nothing about it is a terminal. */
    private fun ink(x0: Double, y0: Double, x1: Double, y1: Double) =
        Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            listOf(StrokePoint(x0, y0, 1.0), StrokePoint(x1, y1, 1.0)),
            true,
        )

    private fun wire(x0: Double, y0: Double, x1: Double, y1: Double) =
        stroke(listOf(StrokePoint(x0, y0, 1.0), StrokePoint(x1, y1, 1.0)))

    private fun arrow(x0: Double, y0: Double, x1: Double, y1: Double) =
        stroke(ShapeBuilder.build(ShapeKind.ARROW, x0, y0, x1, y1, 2.0))

    private fun figure(x0: Double, y0: Double, x1: Double, y1: Double) =
        stroke(ShapeBuilder.build(ShapeKind.RECTANGLE, x0, y0, x1, y1, 2.0))

    private fun pageOf(vararg elements: Element) = Page(
        width = 612.0,
        height = 792.0,
        background = Background.Solid(-1, "plain"),
        layers = listOf(Layer(elements.toList())),
    )

    /** The rule as the owner stated it: circuit → line, line → circuit, line or figure, arrow → all. */
    @Test
    fun theAimMatrixIsTheXnotesOne() {
        assertTrue(FigurePins.aimsAt(PinFamily.CIRCUIT, PinFamily.CIRCUIT))
        assertTrue(FigurePins.aimsAt(PinFamily.CIRCUIT, PinFamily.WIRE))
        assertFalse("a part does not reach an arrow", FigurePins.aimsAt(PinFamily.CIRCUIT, PinFamily.ARROW))
        assertFalse("a part does not reach a drawn figure", FigurePins.aimsAt(PinFamily.CIRCUIT, PinFamily.FIGURE))

        assertTrue(FigurePins.aimsAt(PinFamily.WIRE, PinFamily.CIRCUIT))
        assertTrue(FigurePins.aimsAt(PinFamily.WIRE, PinFamily.WIRE))
        assertTrue("a line attaches to a figure's border", FigurePins.aimsAt(PinFamily.WIRE, PinFamily.FIGURE))
        // A line drawn onto an arrow's tip is the joint the hand makes, and refusing it left the pair a few
        // points apart with a pin that looked displaced. The arrow offers its tip and nothing else.
        assertTrue("a line lands on an arrow's tip", FigurePins.aimsAt(PinFamily.WIRE, PinFamily.ARROW))

        assertTrue(FigurePins.aimsAt(PinFamily.ARROW, PinFamily.CIRCUIT))
        assertTrue(FigurePins.aimsAt(PinFamily.ARROW, PinFamily.WIRE))
        assertTrue(FigurePins.aimsAt(PinFamily.ARROW, PinFamily.ARROW))
        assertTrue(FigurePins.aimsAt(PinFamily.ARROW, PinFamily.FIGURE))

        // The pairing is made from **either** side: a dragged figure lands on the end of the line it is
        // paired with, just as that line lands on the figure's border.
        assertTrue("a figure reaches a line's ends", FigurePins.aimsAt(PinFamily.FIGURE, PinFamily.WIRE))
        assertFalse("but two figures are never pulled together", FigurePins.aimsAt(PinFamily.FIGURE, PinFamily.FIGURE))
        assertFalse("nor is a figure a part's terminal", FigurePins.aimsAt(PinFamily.FIGURE, PinFamily.CIRCUIT))
        assertTrue("a figure reaches an arrow's tip symmetrically", FigurePins.aimsAt(PinFamily.FIGURE, PinFamily.ARROW))
    }

    /** Every figure a hand draws has a family; a rectangle, a bond and free ink do not. */
    @Test
    fun aFiguresFamilyIsThePinsItCarries() {
        assertEquals(PinFamily.CIRCUIT, FigurePins.familyOf(ShapeKind.RESISTOR))
        assertEquals(PinFamily.WIRE, FigurePins.familyOf(ShapeKind.LINE))
        assertEquals(PinFamily.ARROW, FigurePins.familyOf(ShapeKind.ARROW))
        assertEquals(PinFamily.ARROW, FigurePins.familyOf(ShapeKind.DOUBLE_ARROW))
        assertEquals(PinFamily.FIGURE, FigurePins.familyOf(ShapeKind.RECTANGLE))
        assertEquals(PinFamily.FIGURE, FigurePins.familyOf(ShapeKind.TRIANGLE))
        assertNull(FigurePins.familyOf(ShapeKind.CHEM_BOND_SINGLE))
        assertNull("a figure has pins, but it is no connector", FigurePins.aimFamily(ShapeKind.RECTANGLE))

        assertEquals(PinFamily.CIRCUIT, FigurePins.familyOf(part(200.0, 200.0)))
        assertEquals(PinFamily.WIRE, FigurePins.familyOf(wire(0.0, 0.0, 100.0, 0.0)))
        assertEquals(PinFamily.ARROW, FigurePins.familyOf(arrow(0.0, 0.0, 100.0, 0.0)))
    }

    /** An arrow attaches by its **tip** only: a head traces the tip through the head, and it is found. */
    @Test
    fun anArrowsOnlyPinIsItsTip() {
        val points = arrow(100.0, 100.0, 300.0, 100.0).points
        val pins = FigurePins.pinsOf(ShapeKind.ARROW, points)
        assertEquals("one pin, not tail and barbs", 1, pins.size)
        assertEquals(300.0, pins[0].first, 1e-6)
        assertEquals(100.0, pins[0].second, 1e-6)
    }

    /** A part marks the parts' pins and the wires' ends, and nothing of an arrow's or a figure's. */
    @Test
    fun aComponentMarksWiresButNotArrows() {
        val page = pageOf(
            part(200.0, 200.0),
            wire(400.0, 100.0, 500.0, 100.0),
            arrow(100.0, 400.0, 200.0, 400.0),
            figure(300.0, 500.0, 400.0, 600.0),
        )
        assertEquals("two pins and two wire ends", 4, FigurePins.targets(page, PinFamily.CIRCUIT).size)
        assertEquals(
            "and the figure's eight border points and the arrow's tip, which a line does reach",
            13,
            FigurePins.targets(page, PinFamily.WIRE).size,
        )
        assertEquals(
            "everything the page carries: two pins, two wire ends, eight figure pins, one arrow tip",
            13,
            FigurePins.targets(page, PinFamily.ARROW).size,
        )
    }

    /** A closed figure carries a pin at every corner **and** at the middle of every side. */
    @Test
    fun aFiguresPinsAreItsCornersAndSideMidpoints() {
        val rectangle = ShapeBuilder.build(ShapeKind.RECTANGLE, 100.0, 100.0, 200.0, 200.0, 2.0)
        val pins = FigurePins.pinsOf(ShapeKind.RECTANGLE, rectangle)
        assertEquals("four corners and four side midpoints", 8, pins.size)
        assertTrue("a side midpoint is a pin", pins.any { abs(it.first - 150.0) < 1e-6 && abs(it.second - 100.0) < 1e-6 })
        assertTrue("so is a corner", pins.any { abs(it.first - 200.0) < 1e-6 && abs(it.second - 200.0) < 1e-6 })
    }

    /** An arrow is the only figure that reaches another arrow's ends. */
    @Test
    fun aMovedArrowJoinsAnotherArrowsPins() {
        val page = pageOf(arrow(100.0, 100.0, 200.0, 100.0), arrow(300.0, 100.0, 400.0, 100.0))
        val moved = setOf(ElementRef(0, 0))
        assertEquals("the other arrow's tip", 1, CircuitSnapping.collectMoveTargets(page, moved).size)

        val movedPart = pageOf(part(200.0, 200.0), arrow(300.0, 100.0, 400.0, 100.0))
        assertTrue(
            "a part ignores an arrow",
            CircuitSnapping.collectMoveTargets(movedPart, setOf(ElementRef(0, 0))).isEmpty(),
        )
    }

    /**
     * The marks of an element **in flight** are only worth showing when the page already holds something it
     * could join — on an empty page they are dots on paper.
     */
    @Test
    fun `a mark in flight is drawn only when the page has company for it`() {
        assertFalse("an empty page joins nothing", FigurePins.hasCompany(pageOf(), ShapeKind.RECTANGLE))
        assertFalse(FigurePins.hasCompany(pageOf(), ShapeKind.RESISTOR))
        assertFalse(FigurePins.hasCompany(pageOf(), ShapeKind.LINE))
        // A figure is a target: a wire on the page is company for the rectangle being drawn.
        assertTrue(FigurePins.hasCompany(pageOf(wire(10.0, 10.0, 60.0, 10.0)), ShapeKind.RECTANGLE))
        // A connector asks the matrix it aims with: a part joins a wire, an arrow joins a closed figure.
        assertTrue(FigurePins.hasCompany(pageOf(wire(10.0, 10.0, 60.0, 10.0)), ShapeKind.RESISTOR))
        assertTrue(FigurePins.hasCompany(pageOf(figure(10.0, 10.0, 60.0, 60.0)), ShapeKind.ARROW))
        assertFalse("a part does not reach a closed figure", FigurePins.hasCompany(pageOf(figure(10.0, 10.0, 60.0, 60.0)), ShapeKind.RESISTOR))
    }

    /**
     * A written stroke is never a terminal, however straight it is: the line tool's two vertices are the very
     * two vertices a short written stroke leaves, so only the **marker** separates them. Reading the family
     * off the vertices is what made handwriting a magnetic target.
     */
    @Test
    fun `a written stroke carries no pins`() {
        assertNull(FigurePins.pinFamilyOf(ink(10.0, 10.0, 90.0, 10.0)))
        val page = pageOf(part(200.0, 200.0), ink(10.0, 10.0, 90.0, 10.0))
        assertEquals("the part's two pins, and nothing of the ink", 2, FigurePins.targets(page, PinFamily.CIRCUIT).size)
        assertTrue(
            "a wire reaches the part's pins, never the written stroke's ends",
            FigurePins.targets(page, PinFamily.WIRE).none { it.isWireEnd },
        )
        assertTrue(
            "and a written stroke never magnetises a move of its own",
            CircuitSnapping.collectMoveTargets(page, setOf(ElementRef(0, 1))).isEmpty(),
        )
    }

    /**
     * A living figure — the closed polygon the recogniser keeps as vertices — carries the same border pins a
     * drawn one does, so a rectangle the pen left as geometry can be aimed at by a wire.
     */
    @Test
    fun `a living figure carries the border pins of its kind`() {
        val living = ParametricShapeElement(
            shape = ShapeKind.RECTANGLE.name,
            vertices = listOf(
                ShapeVertex(100.0, 100.0), ShapeVertex(200.0, 100.0),
                ShapeVertex(200.0, 200.0), ShapeVertex(100.0, 200.0),
            ),
            strokeColor = 0xFF000000.toInt(),
        )
        assertEquals(PinFamily.FIGURE, FigurePins.pinFamilyOf(living))
        assertEquals("four corners and four side midpoints", 8, FigurePins.pinsOf(living).size)
        assertEquals(
            "a wire may reach its border",
            8,
            FigurePins.targets(pageOf(living), PinFamily.WIRE).size,
        )
        assertEquals(
            "and a selected one wears them next to a wire",
            8,
            FigurePins.selectionMarks(pageOf(living, wire(10.0, 10.0, 60.0, 10.0)), living).own.size,
        )
    }

    /**
     * A **selected figure** wears its own pins *and* the compatible ones it can be paired with — both ends of
     * the join, so the pairing can be read on the page — and nothing while the page holds nothing to join it.
     */
    @Test
    fun `a selected figure wears its pins and what may join it`() {
        val rectangle = figure(300.0, 500.0, 400.0, 600.0)
        fun marks(vararg elements: Element) = FigurePins.selectionMarks(pageOf(*elements), rectangle)

        val bare = marks(rectangle)
        assertTrue("a figure alone on the page is bare", bare.own.isEmpty() && bare.compatible.isEmpty())

        val withWire = marks(rectangle, wire(10.0, 10.0, 60.0, 10.0))
        assertEquals("its own eight border pins", 8, withWire.own.size)
        assertEquals("and the wire's two ends", 2, withWire.compatible.size)

        val withArrow = marks(rectangle, arrow(10.0, 10.0, 60.0, 10.0))
        assertEquals("an arrow's tip is the other half of the join", 1, withArrow.compatible.size)
        assertEquals(8, withArrow.own.size)

        val withPart = marks(rectangle, part(200.0, 200.0))
        assertTrue("a part never reaches a figure", withPart.compatible.isEmpty())

        // The same half is marked while the figure is still **in flight**, so it can be lined up before the lift.
        assertEquals(
            "a wire's two ends and an arrow's tip are the figure's company",
            3,
            FigurePins.joinedBy(
                pageOf(wire(10.0, 10.0, 60.0, 10.0), arrow(80.0, 10.0, 140.0, 10.0)),
                ShapeKind.RECTANGLE,
            ).size,
        )

        // A connector's marks are the **targets** its magnet would take, plus its own pins.
        val selectedWire = wire(10.0, 10.0, 60.0, 10.0)
        val connector = FigurePins.selectionMarks(
            pageOf(selectedWire, figure(300.0, 500.0, 400.0, 600.0)),
            selectedWire,
            exclude = setOf(ElementRef(0, 0)),
        )
        assertEquals("its own two ends", 2, connector.own.size)
        assertEquals("and the figure's eight border pins it may reach", 8, connector.compatible.size)
    }

    /** A **moved** element is the actor of its own drag: its own pins are never company for it. */
    @Test
    fun `a moved element marks nothing when it is all the page holds`() {
        val alone = pageOf(wire(10.0, 10.0, 60.0, 10.0))
        assertFalse(
            "its own pins are not a target of its own move",
            FigurePins.hasCompany(alone, ShapeKind.LINE, exclude = setOf(ElementRef(0, 0))),
        )
        val company = pageOf(wire(10.0, 10.0, 60.0, 10.0), wire(10.0, 40.0, 60.0, 40.0))
        assertTrue(
            FigurePins.hasCompany(company, ShapeKind.LINE, exclude = setOf(ElementRef(0, 0))),
        )
    }

    /**
     * A **dragged figure** lands on a line's end — the pairing made from the other side.
     *
     * Until now a figure was a target only: the pins its line could be paired with were shown, the rectangle
     * was picked up, and nothing ever caught. Its border pins are the moving ends, and a line's ends are the
     * targets, so a rectangle dropped eight points short of a wire's end is pulled onto it.
     */
    @Test
    fun `a dragged figure lands on a lines end`() {
        val page = pageOf(figure(100.0, 100.0, 200.0, 160.0), wire(208.0, 100.0, 300.0, 100.0))
        val moved = setOf(ElementRef(0, 0))
        assertEquals(
            "the line's two ends are what the figure may land on",
            2,
            CircuitSnapping.collectMoveTargets(page, moved).size,
        )
        // The figure's right-edge pins sit on x = 200; a raw move of (8, 3) leaves its right side 3 pt below
        // the line's start (208, 100) — inside the reach, so only the magnet puts it exactly there.
        val (dx, dy) = CircuitSnapping.snapTranslation(page, moved, 8.0, 3.0)
        assertEquals("the border lands on the line's end", 8.0, dx, 1e-9)
        assertEquals("and the corner comes up to the line", 0.0, dy, 1e-9)
    }

    /** Two figures are not pulled together: a rectangle near another keeps the hand's own translation. */
    @Test
    fun `a dragged figure ignores another figure`() {
        val page = pageOf(figure(100.0, 100.0, 200.0, 200.0), figure(203.0, 100.0, 300.0, 200.0))
        assertTrue(CircuitSnapping.collectMoveTargets(page, setOf(ElementRef(0, 0))).isEmpty())
        val (dx, dy) = CircuitSnapping.snapTranslation(page, setOf(ElementRef(0, 0)), 4.0, 3.0)
        assertEquals("the corner keeps the hand's own translation", 4.0, dx, 1e-9)
        assertEquals(3.0, dy, 1e-9)
    }

    /** Snapping an arrow moves every vertex of its tip together, so the head cannot tear open. */
    @Test
    fun snappingATipMovesItsRepeatedVertex() {
        val a = arrow(100.0, 100.0, 300.0, 100.0)
        val targets = listOf(CircuitSnapping.PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, 305.0, 100.0, null))
        val snapped = FigurePins.snapEnds(a.points, ShapeKind.ARROW, targets, thresholdPt = 12.0)
        assertEquals(305.0, snapped[1].x, 1e-6)
        assertEquals("the head's second copy of the tip moves with it", 305.0, snapped[3].x, 1e-6)
        assertEquals("the tail is untouched", 100.0, snapped[0].x, 1e-6)
    }

    /**
     * A pin a **handle** already sits on is not drawn a second time: a figure's border pins are its box's
     * corners and side midpoints, which is exactly where the eight handles are, so the red dot and the
     * accent dot landed on one point and the two marks could not be told apart.
     */
    @Test
    fun aPinOnAHandleIsNotASecondMark() {
        val bounds = Bounds(0.0, 0.0, 100.0, 60.0)
        val own = listOf(
            0.0 to 0.0, 100.0 to 0.0, 100.0 to 60.0, 0.0 to 60.0,
            50.0 to 0.0, 50.0 to 60.0, 0.0 to 30.0, 100.0 to 30.0,
            25.0 to 15.0,
        )
        assertEquals(
            "the border pins the handles own are dropped, the one inside stays",
            listOf(25.0 to 15.0),
            FigurePins.withoutHandles(own, bounds, flatX = false, flatY = false),
        )
    }

    /**
     * A line aimed at an **arrow's tip** is pulled onto it.
     *
     * The arrow could join a wire and the wire could not join the arrow, so a line drawn onto a tip kept the
     * hand's few points of slop and the pair stayed *nearly* joined: the tip's handle and the wire's end pin a
     * tenth of an inch apart, which reads as pins that do not attach. The tip is the only pin an arrow offers,
     * so nothing else can be caught by mistake.
     */
    @Test
    fun `a line ends on an arrows tip`() {
        val page = pageOf(arrow(100.0, 100.0, 300.0, 100.0))
        val targets = CircuitSnapping.gestureTargets(ShapeKind.LINE, page).orEmpty()
        assertTrue(
            "an arrow's tip is a target a line may land on",
            targets.any { it.absX == 300.0 && it.absY == 100.0 },
        )
        val wire = listOf(StrokePoint(150.0, 160.0, 1.0), StrokePoint(296.0, 104.0, 1.0))
        val snapped = FigurePins.snapEnds(wire, ShapeKind.LINE, targets, thresholdPt = 12.0)
        assertEquals("the end lands on the tip", 300.0, snapped[1].x, 1e-6)
        assertEquals(100.0, snapped[1].y, 1e-6)
        assertEquals("the start keeps the hand's own point", 150.0, snapped[0].x, 1e-6)
    }

    /**
     * Every stroke a figure tool writes names **which figure** it drew, and only that figure answers for it.
     *
     * The bare "a tool drew me" claim could not tell a triangle from a rectangle, so a top-bar figure tool had
     * no way to select its own work; the kind is what lets the triangle tool pick a triangle and leave a
     * rectangle beside it alone.
     */
    @Test
    fun aToolMintedFigureNamesItsKind() {
        val rectangle = Stroke(
            Tool.PEN, 0xFF000000.toInt(), "round",
            ShapeBuilder.build(ShapeKind.RECTANGLE, 100.0, 100.0, 200.0, 160.0, 2.0),
            true, extraAttrs = FigurePins.figureAttrs(ShapeKind.RECTANGLE),
        )
        assertEquals(ShapeKind.RECTANGLE, FigurePins.figureKindOf(rectangle))
        assertTrue("the rectangle tool's own figure", FigurePins.isFigureOf(rectangle, ShapeKind.RECTANGLE))
        assertFalse("a triangle is not a rectangle", FigurePins.isFigureOf(rectangle, ShapeKind.TRIANGLE))
        assertFalse("and ink drawn by the pen is nobody's figure", FigurePins.isFigureOf(ink(0.0, 0.0, 50.0, 0.0), ShapeKind.LINE))
    }

    /**
     * A stroke an older build marked with the bare claim is read by its **geometry** — the only answer such a
     * stroke can give: a straight two-point stroke is a wire, a headed one an arrow.
     */
    @Test
    fun aStrokeWithoutAKindIsReadByItsGeometry() {
        assertNull("the bare claim names no kind", FigurePins.figureKindOf(wire(0.0, 0.0, 50.0, 0.0)))
        assertTrue(FigurePins.isFigureOf(wire(0.0, 0.0, 50.0, 0.0), ShapeKind.LINE))
        assertFalse(FigurePins.isFigureOf(wire(0.0, 0.0, 50.0, 0.0), ShapeKind.RECTANGLE))
        assertTrue(FigurePins.isFigureOf(arrow(0.0, 0.0, 60.0, 0.0), ShapeKind.ARROW))
        assertTrue(FigurePins.isFigureOf(figure(0.0, 0.0, 60.0, 40.0), ShapeKind.ELLIPSE))
    }

    /**
     * A **press** on a marked pin joins it: the element's nearest own pin lands on the target in one move.
     *
     * The mark says "this can join here" and the press is the hand saying it, so the element travels onto the
     * pin instead of the part behind the pin being picked — which is what a press used to do, mark or no mark.
     */
    @Test
    fun aPressOnAMarkedPinJoinsIt() {
        val selected = part(200.0, 200.0)
        val page = pageOf(selected, partAt(400.0, 300.0, id = "c2"))
        // The second part's left pin is at (360, 300); the press is 2 pt off it.
        val join = FigurePins.pressJoin(page, ElementRef(0, 0), 362.0, 300.0, reachPt = 12.0)!!
        assertEquals("the pin the press is aimed at", 360.0, join.target.absX, 1e-6)
        assertEquals(300.0, join.target.absY, 1e-6)
        // The own pin nearest that target is the selected part's right one, (240, 200): the shortest travel.
        assertEquals(120.0, join.dx, 1e-6)
        assertEquals(100.0, join.dy, 1e-6)
    }

    /**
     * A mark that is **already joined** is not a target: the press finds nothing and the ordinary press runs.
     *
     * A compatible pin sitting on one of the element's own pins is the same joint — the two ends already meet
     * there — so it is neither painted as a target nor joined by a press (`SelectionMarks.joinable`).
     */
    @Test
    fun aJoinedMarkIsNotAJoin() {
        val selected = part(200.0, 200.0)
        // A wire that ends exactly on the selected part's right pin.
        val page = pageOf(selected, wire(240.0, 200.0, 320.0, 200.0))
        val marks = FigurePins.selectionMarks(page, selected, exclude = setOf(ElementRef(0, 0)))
        assertTrue(
            "the wire's end is compatible",
            marks.compatible.any { it.absX == 240.0 && it.absY == 200.0 },
        )
        assertFalse(
            "but it is the still point of a joint already made",
            marks.joinable.any { it.absX == 240.0 && it.absY == 200.0 },
        )
        assertNull(
            "and a press on it changes nothing",
            FigurePins.pressJoin(page, ElementRef(0, 0), 240.0, 200.0, reachPt = 12.0),
        )
    }

    /** A **drawn figure** joins the end of a wire the same way: its nearest border pin travels onto it. */
    @Test
    fun aFigureJoinsAWiresEnd() {
        val page = pageOf(figure(100.0, 100.0, 200.0, 160.0), wire(300.0, 300.0, 400.0, 300.0))
        val join = FigurePins.pressJoin(page, ElementRef(0, 0), 302.0, 300.0, reachPt = 12.0)!!
        assertEquals(300.0, join.target.absX, 1e-6)
        assertEquals(300.0, join.target.absY, 1e-6)
        // The nearest border pin is the rectangle's bottom-right corner, (200, 160).
        assertEquals(100.0, join.dx, 1e-6)
        assertEquals(140.0, join.dy, 1e-6)
    }

    /**
     * An **armed** figure tool is offered the ends it could pair with before the figure exists.
     *
     * The marks used to arrive only with the gesture, so an armed tool read as a sheet with no pins until the
     * press had already been made; what a figure could join is answered by `joinedBy` from the tool in hand,
     * which is exactly what the sheet paints while the tool is armed.
     */
    @Test
    fun anArmedFigureIsOfferedTheWiresEnds() {
        val page = pageOf(wire(300.0, 300.0, 400.0, 300.0))
        assertEquals(
            "both of the wire's ends",
            2,
            FigurePins.joinedBy(page, ShapeKind.RECTANGLE).size,
        )
        assertNull("a figure is no connector, so it aims at nothing", FigurePins.aimFamily(ShapeKind.RECTANGLE))
        assertTrue("a rectangle tool's marks are the ends it is joined by", FigurePins.joinedBy(page, ShapeKind.RECTANGLE).isNotEmpty())
    }

    /** A box with no height wears its two end handles and nothing else, so only those points are taken. */
    @Test
    fun aFlatBoxTakesOnlyTheHandlesItWears() {
        val bounds = Bounds(0.0, 50.0, 100.0, 50.0)
        val own = listOf(0.0 to 50.0, 100.0 to 50.0, 50.0 to 50.0)
        assertEquals(
            "the ends are handles, the middle of the line is not",
            listOf(50.0 to 50.0),
            FigurePins.withoutHandles(own, bounds, flatX = false, flatY = true),
        )
    }

    @Test
    fun draftPinHintsMatchDraftTargetsForEveryShapeKind() {
        val page = pageOf(
            part(100.0, 100.0),
            wire(200.0, 200.0, 320.0, 200.0),
            arrow(200.0, 260.0, 340.0, 260.0),
            figure(400.0, 100.0, 480.0, 180.0),
        )
        for (kind in ShapeKind.entries) {
            val targets = CircuitSnapping.draftTargets(kind, page)
            assertEquals(
                "drawing hints for $kind must match snap targets",
                targets,
                CircuitSnapping.draftPinHints(kind, page, drawing = true),
            )
            assertEquals(
                "hover hints for $kind must match snap targets",
                targets,
                CircuitSnapping.draftPinHints(kind, page, drawing = false),
            )
        }
    }

    @Test
    fun doubleArrowExposesAndSnapsBothEnds() {
        val built = ShapeBuilder.build(ShapeKind.DOUBLE_ARROW, 100.0, 100.0, 300.0, 100.0, 1.5)
        val pins = FigurePins.pinsOf(ShapeKind.DOUBLE_ARROW, built)
        assertEquals(2, pins.size)
        val targets = listOf(
            CircuitSnapping.PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, 96.0, 103.0, null),
            CircuitSnapping.PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, 304.0, 97.0, null),
        )
        val snapped = FigurePins.snapEnds(built, ShapeKind.DOUBLE_ARROW, targets, thresholdPt = 12.0)
        val (sIdx, eIdx) = FigurePins.endIndices(ShapeKind.DOUBLE_ARROW, snapped)
        assertEquals(96.0, snapped[sIdx].x, 1e-6)
        assertEquals(103.0, snapped[sIdx].y, 1e-6)
        assertEquals(304.0, snapped[eIdx].x, 1e-6)
        assertEquals(97.0, snapped[eIdx].y, 1e-6)
    }

    @Test
    fun figurePinSnapAlignsRealTriangleAndEllipsePinsToTarget() {
        val targets = listOf(CircuitSnapping.PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, 204.0, 103.0, null))
        val tri = ShapeBuilder.build(ShapeKind.TRIANGLE, 150.0, 100.0, 250.0, 190.0, 1.5)
        val triSnapped = FigurePinSnap.snapOutline(tri, ShapeKind.TRIANGLE, targets, thresholdPt = 12.0)
        assertNotNull("triangle apex near target pin must snap directly onto it", triSnapped.caught)
        val triPins = FigurePins.pinsOf(ShapeKind.TRIANGLE, triSnapped.points)
        assertTrue(
            "a real triangle pin sits exactly on target",
            triPins.any { (x, y) -> kotlin.math.hypot(x - 204.0, y - 103.0) < 1e-6 },
        )

        val ellipse = ShapeBuilder.build(ShapeKind.ELLIPSE, 160.0, 105.0, 240.0, 185.0, 1.5)
        val ellipsePin = FigurePins.pinsOf(ShapeKind.ELLIPSE, ellipse).first()
        val ellipseTargets = listOf(
            CircuitSnapping.PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, ellipsePin.first + 3.0, ellipsePin.second - 2.0, null),
        )
        val ellipseSnapped = FigurePinSnap.snapOutline(ellipse, ShapeKind.ELLIPSE, ellipseTargets, thresholdPt = 12.0)
        assertNotNull("ellipse outline pin near target must snap onto it", ellipseSnapped.caught)
        val ellipsePins = FigurePins.pinsOf(ShapeKind.ELLIPSE, ellipseSnapped.points)
        assertTrue(
            "a real ellipse pin sits exactly on target",
            ellipsePins.any { (x, y) -> kotlin.math.hypot(x - (ellipsePin.first + 3.0), y - (ellipsePin.second - 2.0)) < 1e-6 },
        )
    }

    @Test
    fun conicEnvelopeIncludesDiagonalEllipsePinsInNearQuery() {
        val tilt = Math.toRadians(45.0)
        val cx = 200.0
        val cy = 200.0
        val rx = 100.0
        val ry = 40.0
        val ux = rx * kotlin.math.cos(tilt)
        val uy = rx * kotlin.math.sin(tilt)
        val vx = -ry * kotlin.math.sin(tilt)
        val vy = ry * kotlin.math.cos(tilt)
        val ellipse = ParametricShapeElement(
            shape = ParametricShapes.ELLIPSE,
            vertices = listOf(
                ShapeVertex(cx - vx, cy - vy),
                ShapeVertex(cx + ux, cy + uy),
                ShapeVertex(cx + vx, cy + vy),
                ShapeVertex(cx - ux, cy - uy),
            ),
            strokeColor = 0xFF000000.toInt(),
            strokeWidth = 1.5,
        )
        val page = pageOf(ellipse)
        val allPins = FigurePins.pinsOf(ellipse)
        val nearTopRight = allPins.maxByOrNull { it.first }!!
        val found = FigurePins.targets(
            page,
            PinFamily.WIRE,
            near = Bounds(nearTopRight.first - 5.0, nearTopRight.second - 5.0, nearTopRight.first + 5.0, nearTopRight.second + 5.0),
        )
        assertTrue(
            "near query around conic extremity must retain diagonal pin",
            found.any { kotlin.math.hypot(it.absX - nearTopRight.first, it.absY - nearTopRight.second) < 1e-6 },
        )
    }

    @Test
    fun everyClosedFigureEitherSnapsByRealOutlinePinsOrHasVerticesOnDragCorners() {
        for (kind in ShapeKind.entries) {
            if (FigurePins.familyOf(kind) != PinFamily.FIGURE) continue
            val pts = ShapeBuilder.build(kind, 100.0, 100.0, 220.0, 200.0, 1.5)
            if (pts.size < 3) continue
            if (!FigurePinSnap.usesOutlineSnap(kind)) {
                assertTrue(
                    "$kind must keep its start corner as a real vertex when not using outline snap",
                    pts.any { kotlin.math.hypot(it.x - 100.0, it.y - 100.0) < 1e-6 },
                )
                continue
            }
            val pins = FigurePins.pinsOf(kind, pts)
            assertTrue("$kind must expose outline pins", pins.isNotEmpty())
            val firstPin = pins.first()
            val target = CircuitSnapping.PinTarget(
                null,
                CircuitSnapping.WIRE_END_PIN_ID,
                firstPin.first + 4.0,
                firstPin.second - 3.0,
                null,
            )
            val snapped = FigurePinSnap.snapOutline(pts, kind, listOf(target), thresholdPt = 12.0)
            assertNotNull("$kind must snap its real border pin onto a nearby target", snapped.caught)
            val snappedPins = FigurePins.pinsOf(kind, snapped.points)
            assertTrue(
                "$kind must place a real pin directly on target after snapping",
                snappedPins.any { (x, y) -> kotlin.math.hypot(x - target.absX, y - target.absY) < 1e-6 },
            )
        }
    }
}
