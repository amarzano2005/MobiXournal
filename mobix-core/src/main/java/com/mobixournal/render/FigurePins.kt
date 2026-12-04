package com.mobixournal.render

import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.render.CircuitSnapping.PinTarget
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pins on **every figure**, as Xnotes draws them — which figure may join which, and where its pins sit.
 *
 * Four families carry pins: a **circuit** (its symbols' terminals), a **wire** (a line's two ends), an
 * **arrow** (its tail, tip and barbs) and a plain **figure** (a rectangle's corners and the middle of each
 * side, a triangle's, an ellipse's outline). The last one is no connector: it is what a line or an arrow
 * attaches to — and a figure **dragged** across a line's end lands on that end, so the pairing can be made
 * from either side instead of only by moving the line.
 *
 * What a gesture shows is exactly what it may join, and the rule is one small matrix per family:
 *
 * | figure in hand | marks, and joins |
 * |---|---|
 * | circuit | parts' pins, and wires |
 * | wire (line) | parts' pins, wires, arrows' tips, and figures' pins |
 * | arrow | every figure — parts, wires, arrows and drawn figures |
 * | drawn figure | the ends of the lines it may be paired with |
 *
 * The matrix is the whole point of the file: a mark a gesture could not join would be a promise the lift
 * breaks, and a target joined without a mark was the invisible-joint bug the rings were added to fix. Both
 * shells read their chrome from [targets], so the two cannot disagree.
 *
 * Pure geometry — no Android types, no view — so it is unit-tested on the JVM (`FigurePinsTest`).
 */
enum class PinFamily {
    CIRCUIT,
    WIRE,
    ARROW,

    /** A drawn figure — a rectangle, an ellipse, a triangle: pins, but never a connector. */
    FIGURE,
}

object FigurePins {

    /** Two vertices closer than this are the same vertex — a head repeats its tip exactly. */
    private const val SAME_POINT_PT = 1e-6

    /** A closed outline up to this many vertices is a polygon: corners **and** side midpoints get a pin. */
    private const val MAX_POLYGON_VERTICES = 12

    /** Points on a dense outline (an ellipse's polyline) that get a pin. */
    private const val OUTLINE_PINS = 8

    private val ARROW_KINDS = setOf(
        ShapeKind.ARROW, ShapeKind.DOUBLE_ARROW, ShapeKind.COORDINATE_AXIS, ShapeKind.DIMENSION,
    )

    private val FIGURE_KINDS = setOf(
        ShapeKind.RECTANGLE, ShapeKind.ELLIPSE, ShapeKind.TRIANGLE, ShapeKind.SQUARE,
        ShapeKind.TRAPEZOID, ShapeKind.POLYGON, ShapeKind.CHEM_BENZENE,
    )

    /**
     * The `extraAttrs` key a **figure tool** mints its stroke with — the one thing that tells a drawn figure
     * from ink.
     *
     * A line and a pen stroke are the same element with the same kind of point list, and nothing in the
     * vertices separates them: the line tool writes two of them, and a short pen stroke is two or three on
     * one straight line, which is exactly the geometry a wire has. Reading the family off the vertices alone
     * therefore made handwriting a magnetic target — every scribble offered its ends as pins. So the tool that
     * mints a figure says so here, and the magnet asks [pinFamilyOf] instead of guessing.
     *
     * An extra attribute on purpose: `.xopp` and `.mobix` both carry those through untouched, so the claim
     * survives a save in either format, and a stroke written before it simply carries no pins.
     */
    const val SHAPE_ATTR: String = "shape"

    /** The attribute this build read before [SHAPE_ATTR]: a stroke marking either name is a figure. */
    private const val LEGACY_SHAPE_ATTR: String = "figure"

    /** The `extraAttrs` a stroke is minted with when a figure tool — not the pen — drew it. */
    val FIGURE_ATTRS: Map<String, String> = mapOf(SHAPE_ATTR to "true")

    /** Whether [stroke] was **minted by a figure tool** — a line, arrow, rectangle or component — not by the pen. */
    fun isFigureStroke(stroke: Stroke): Boolean =
        stroke.extraAttrs.containsKey(SHAPE_ATTR) || stroke.extraAttrs.containsKey(LEGACY_SHAPE_ATTR)

    /**
     * The `extraAttrs` a figure tool mints its stroke with: the claim **and which figure it drew**.
     *
     * [FIGURE_ATTRS] only says "a tool drew me", which was enough while the pins were the sole reader. It
     * cannot answer "is this the very figure the tool in hand places?", and a top-bar figure tool now asks
     * that of the ink under its press (`render/PlacementPick.kt`), so a press on a rectangle selects it
     * instead of stacking a second one on top. The value is [ShapeKind.name] — the same spelling an
     * `EditorTool` uses for its own figure — and it rides through `.xopp` and `.mobix` as an uninterpreted
     * attribute, like the claim itself.
     */
    fun figureAttrs(kind: ShapeKind): Map<String, String> = mapOf(SHAPE_ATTR to kind.name)

    /**
     * The figure [kind] that minted [stroke], or null for ink — and for a claim written before the kind was
     * recorded, which only the geometry can speak for ([isFigureOf]).
     */
    fun figureKindOf(stroke: Stroke): ShapeKind? {
        if (!isFigureStroke(stroke)) return null
        val claimed = stroke.extraAttrs[SHAPE_ATTR] ?: stroke.extraAttrs[LEGACY_SHAPE_ATTR] ?: return null
        return ShapeKind.entries.firstOrNull { it.name == claimed }
    }

    /**
     * Whether [stroke] is **the figure [kind] draws** — the question a top-bar figure tool asks of the ink
     * under its press, the way an element tool asks [LivingEditFamily.matches] of a living object.
     *
     * A stroke that names its kind answers for that kind alone, so the triangle tool does not pick up a
     * rectangle. A stroke written before the kind was recorded answers by its **geometry**, which is all it
     * can say: a straight two-point stroke is the line tool's, a headed one an arrow's, a closed outline any
     * drawn figure's. That is coarse at the edges and it is the only answer an older document can give;
     * every stroke this build writes names its kind.
     */
    fun isFigureOf(stroke: Stroke, kind: ShapeKind): Boolean {
        if (!isFigureStroke(stroke)) return false
        figureKindOf(stroke)?.let { return it == kind }
        val drawn = familyOfPoints(stroke.points)
        return drawn != null && drawn == familyOf(kind)
    }

    /**
     * The family the **magnet** sees in a committed [element], or null for anything that is not a terminal.
     *
     * A component is a connector by nature; a stroke is one only when a figure tool minted it
     * ([isFigureStroke]), because ink that happens to lie on one straight line is still handwriting. This is
     * the question the marks, the targets and a moved selection ask; [familyOf] is what the element *looks
     * like*, which the selection's own drawing still reads.
     */
    fun pinFamilyOf(element: Element): PinFamily? = when (element) {
        is CircuitElement -> PinFamily.CIRCUIT
        is Stroke -> if (isFigureStroke(element)) familyOfPoints(element.points) else null
        is ParametricShapeElement -> familyOf(element)
        else -> null
    }

    /** The family the shape [kind] carries when it is drawn or placed, or null for one with no pins. */
    fun familyOf(kind: ShapeKind): PinFamily? = when {
        CircuitElementFactory.isCircuitKind(kind) -> PinFamily.CIRCUIT
        kind == ShapeKind.LINE -> PinFamily.WIRE
        kind in ARROW_KINDS -> PinFamily.ARROW
        kind in FIGURE_KINDS -> PinFamily.FIGURE
        else -> null
    }

    /**
     * Whether [page] already holds ink an element of [kind] could join, in **either** direction.
     *
     * This is the question a mark **in flight** asks. While a figure is being drawn its pins are shown, so the
     * border a connector will attach to is visible as it is laid down; on a page with nothing to join those
     * dots are furniture on empty paper. A connector asks the matrix it aims with ([targets]); a drawn figure
     * is a target rather than a seeker, so what it asks for is a connector that can reach it.
     */
    fun hasCompany(
        page: Page,
        kind: ShapeKind,
        /** Elements whose pins are the **actor** — a moved selection — so they are not company for it. */
        exclude: Set<ElementRef> = emptySet(),
    ): Boolean = familyOf(kind)?.let { hasCompany(page, it, exclude) } ?: false

    /** [hasCompany] for a family already read — what a **selected** element asks about itself. */
    fun hasCompany(
        page: Page,
        family: PinFamily,
        exclude: Set<ElementRef> = emptySet(),
    ): Boolean {
        // A figure is joined and never joins, so its company is read the other way round: the families whose
        // own gesture can reach it (`aimsAt`) have to be **on the page**. Asking `targets(page, WIRE)`
        // instead answered yes for every figure in the world, its own pins included.
        if (family == PinFamily.FIGURE) {
            val actors = PinFamily.entries.filter { aimsAt(it, family) }.toSet()
            for (layerIndex in page.layers.indices) {
                val elements = page.layers[layerIndex].elements
                for (elementIndex in elements.indices) {
                    if (ElementRef(layerIndex, elementIndex) in exclude) continue
                    val present = pinFamilyOf(elements[elementIndex])
                    if (present != null && present in actors) return true
                }
            }
            return false
        }
        return targets(page, family, exclude = exclude).isNotEmpty()
    }

    /**
     * The family [kind] **aims with**, or null — only a connector magnetises. A rectangle has pins, but it
     * is a target rather than a seeker, so its own drag keeps the hand's geometry.
     */
    fun aimFamily(kind: ShapeKind): PinFamily? = familyOf(kind)?.takeIf { it != PinFamily.FIGURE }

    /** The family a committed [element] carries, or null when it has no pins. */
    fun familyOf(element: Element): PinFamily? = when (element) {
        is CircuitElement -> PinFamily.CIRCUIT
        is Stroke -> familyOfPoints(element.points)
        // A living figure is a closed outline kept as vertices, so it carries the border pins of its kind —
        // the same dots the rectangle a pen drew has, which is what a connector attaches to.
        is ParametricShapeElement ->
            ShapeKind.entries.firstOrNull { it.name == element.shape }?.let(::familyOf) ?: PinFamily.FIGURE
        else -> null
    }

    /**
     * The family a **stroke's vertices** show, read the way the tools wrote them: a straight segment is a
     * wire, a headed figure is an arrow (`FigureRedraw` reads the very layouts `FigureGeometry` emits), and
     * a closed outline is a figure.
     */
    fun familyOfPoints(points: List<StrokePoint>): PinFamily? {
        if (points.size < 2) return null
        if (points.size in 2..4 && straight(points)) return PinFamily.WIRE
        if (FigureRedraw.read(points) != null) return PinFamily.ARROW
        if (closed(points)) return PinFamily.FIGURE
        return null
    }

    /**
     * Whether a gesture of [actor] may join [target] — the mark it shows and the target its magnet takes.
     *
     * A circuit reaches wires; a wire reaches parts, wires, **arrows' tips** and drawn figures; an arrow
     * reaches every family; a drawn figure reaches the ends of the lines it can be paired with. Two figures
     * are never pulled together.
     *
     * A wire reaching an arrow was refused, and the refusal was invisible: the arrow could join the wire but
     * the wire could not join the tip it was drawn onto, so a line aimed at a tip kept the hand's few points
     * of slop and the pair was left **nearly** joined — the tip's handle and the wire's end pin a tenth of an
     * inch apart, which read as "the pins do not attach". A joint is one joint whichever end is drawn second,
     * and an arrow offers its tip and nothing else ([tip]), so nothing else can be caught by mistake.
     */
    fun aimsAt(actor: PinFamily, target: PinFamily): Boolean = when (actor) {
        PinFamily.CIRCUIT -> target == PinFamily.CIRCUIT || target == PinFamily.WIRE
        PinFamily.WIRE -> true
        PinFamily.ARROW -> true
        PinFamily.FIGURE -> target == PinFamily.WIRE
    }

    /** The pins [element] itself carries — a part's terminals, a figure stroke's corners, ends and tip. */
    fun pinsOf(element: Element): List<Pair<Double, Double>> = when (element) {
        is CircuitElement -> element.pins.map { CircuitSnapping.pinAbsolutePosition(element, it) }
        is Stroke -> pinFamilyOf(element)?.let { pinsOf(it, element.points) }.orEmpty()
        is ParametricShapeElement -> pinFamilyOf(element)?.let { pinsOf(it, pointsOf(element)) }.orEmpty()
        else -> emptyList()
    }

    /** A living figure's outline points at the width it is drawn with. */
    private fun pointsOf(shape: ParametricShapeElement): List<StrokePoint> =
        (if (ParametricShapes.isConic(shape)) ParametricShapes.conicOutlinePoints(shape) else shape.vertices)
            .map { StrokePoint(it.x, it.y, shape.strokeWidth) }

    /**
     * The marks a **selected** element wears: its **own** pins, and the **compatible** ones it can be paired
     * with — both, which is what makes the pairing readable on the page.
     *
     * A connector's compatible pins are the targets its magnet would take ([targets]); a drawn figure joins
     * nothing, so its compatible pins are read the other way round — the pins of the elements that could
     * reach *it* ([joiningPins]): a wire's ends and an arrow's tip. Without them a selected figure showed only
     * where a joint could land, never what it could land on, and the pairing had to be guessed. An empty
     * [SelectionMarks.compatible] means the page holds nothing to pair with, so nothing is marked at all —
     * the same rule a mark in flight follows ([hasCompany]).
     */
    fun selectionMarks(
        page: Page,
        element: Element?,
        exclude: Set<ElementRef> = emptySet(),
        hiddenLayers: Set<Int> = emptySet(),
    ): SelectionMarks {
        val family = element?.let(::pinFamilyOf) ?: return SelectionMarks(emptyList(), emptyList())
        val compatible = if (family == PinFamily.FIGURE) {
            joiningPins(page, family, exclude, hiddenLayers)
        } else {
            targets(page, family, exclude = exclude, hiddenLayers = hiddenLayers)
        }
        if (compatible.isEmpty()) return SelectionMarks(emptyList(), emptyList())
        return SelectionMarks(pinsOf(element), compatible)
    }

    /** What a **selected** element wears: its own pins, and the pins it can be paired with. */
    data class SelectionMarks(
        val own: List<Pair<Double, Double>>,
        val compatible: List<CircuitSnapping.PinTarget>,
    ) {
        /**
         * The compatible marks that are **not** joints already made: [compatible] minus the pins sitting on
         * one of [own].
         *
         * A compatible pin lying on the element's own pin is the same point, not a second target — the two
         * ends already meet there — and both shells drew a square and a dot on it until they filtered it out
         * by hand. One list here, so the mark a shell **paints** and the mark a press **joins** cannot be two
         * answers: what is on screen is what a press can catch.
         */
        val joinable: List<CircuitSnapping.PinTarget>
            get() = compatible.filter { target ->
                own.none { (x, y) -> hypot(x - target.absX, y - target.absY) <= JOINED_POINT_PT }
            }
    }

    /** Two points closer than this are one joint: a compatible pin already sitting on an own pin. */
    private const val JOINED_POINT_PT = 0.5

    /**
     * The join a **press on a marked pin** makes: the compatible pin a selection's mark promises under
     * ([xPt], [yPt]), and the translation that puts the element's nearest own pin exactly on it.
     *
     * A selection wears **both halves** of a pairing ([selectionMarks]) — its own pins and the compatible
     * ones it can be joined to — and until now only a drag could act on the second half. A press on one of
     * those marks is the hand asking for that joint by name, so the element travels onto the pin and stays
     * selected, instead of the part the pin belongs to being picked: the press was aimed at a **mark**, not
     * at an object. It is one undoable move, and the shortest one — the own pin nearest the target travels.
     *
     * [reachPt] is the magnet's own reach ([CircuitSnapping.thresholdFor]), so a mark is as easy to hit as it
     * is to aim a drag at. Null when nothing marked is in reach (the press is then the pick or placement it
     * was), when the element has no pins to land with, and when it is already exactly on that pin — a press
     * on a joint that is already made changes nothing.
     */
    fun pressJoin(
        page: Page,
        ref: ElementRef,
        xPt: Double,
        yPt: Double,
        reachPt: Double,
    ): PinJoin? {
        if (reachPt <= 0.0) return null
        val element = page.layers.getOrNull(ref.layerIndex)
            ?.elements?.getOrNull(ref.elementIndex) ?: return null
        val marks = selectionMarks(page, element, exclude = setOf(ref))
        val target = CircuitSnapping.findSnapTarget(xPt, yPt, marks.joinable, reachPt) ?: return null
        val own = marks.own.minByOrNull { (x, y) -> hypot(x - target.absX, y - target.absY) } ?: return null
        val dx = target.absX - own.first
        val dy = target.absY - own.second
        if (dx == 0.0 && dy == 0.0) return null
        return PinJoin(target, dx, dy)
    }

    /** What [pressJoin] answers with: the pin, and the translation that lands the element on it. */
    data class PinJoin(
        val target: CircuitSnapping.PinTarget,
        val dx: Double,
        val dy: Double,
    )

    /** Two marks closer than this are one point: a pin sitting on the handle it coincides with. */
    private const val HANDLE_MERGE_PT = 0.75

    /**
     * [own] without the pins a **selection handle** already sits on.
     *
     * A selected figure's border pins are its box's corners and the middle of each side — exactly where the
     * eight resize handles are drawn — so the red pin and the accent handle landed on one point, two dots
     * stacked, and the reader could not tell which was which. The **handle** owns that point: it is the thing
     * a press acts on (a pin on the tablet is a mark, not a grip), so drawing a second mark there promises a
     * grip that is not there. Only the points the handles occupy go; a triangle's corner and an ellipse's
     * sampled outline are pins and not handles, and they stay.
     */
    fun withoutHandles(
        own: List<Pair<Double, Double>>,
        bounds: Bounds,
        flatX: Boolean,
        flatY: Boolean,
        tolerancePt: Double = HANDLE_MERGE_PT,
    ): List<Pair<Double, Double>> {
        if (own.isEmpty()) return own
        val handles = handlePoints(bounds, flatX, flatY)
        return own.filter { (x, y) -> handles.none { (hx, hy) -> hypot(x - hx, y - hy) <= tolerancePt } }
    }

    /**
     * The points [withoutHandles] removes — the handles a selection of [bounds] wears, in page pt.
     *
     * The mirror of what `SelectionHandlesPaint.drawSelectionHandleDots` and `handleResizeStart` use for the
     * same box: a corner for each of the four when the box has both extents, the two midpoints of an axis the
     * box has, and none across one it does not ([flatX], [flatY] — a line's own thickness).
     */
    private fun handlePoints(
        bounds: Bounds,
        flatX: Boolean,
        flatY: Boolean,
    ): List<Pair<Double, Double>> {
        val midX = (bounds.left + bounds.right) / 2
        val midY = (bounds.top + bounds.bottom) / 2
        val out = mutableListOf<Pair<Double, Double>>()
        if (!flatX && !flatY) {
            out += bounds.left to bounds.top
            out += bounds.right to bounds.top
            out += bounds.right to bounds.bottom
            out += bounds.left to bounds.bottom
        }
        if (!flatY) {
            out += midX to bounds.top
            out += midX to bounds.bottom
        }
        if (!flatX) {
            out += bounds.left to midY
            out += bounds.right to midY
        }
        return out
    }

    /**
     * The pins of the elements that could join a **figure being drawn** — the in-flight half of
     * [selectionMarks], so the page's wires and arrows are visible while the figure is still under the stylus
     * and the pairing can be made before the lift.
     */
    fun joinedBy(
        page: Page,
        kind: ShapeKind,
        exclude: Set<ElementRef> = emptySet(),
        hiddenLayers: Set<Int> = emptySet(),
    ): List<PinTarget> = familyOf(kind)?.let { joiningPins(page, it, exclude, hiddenLayers) }.orEmpty()

    /** Pins of elements that can attach to this figure family. */
    private fun joiningPins(
        page: Page,
        family: PinFamily,
        exclude: Set<ElementRef>,
        hiddenLayers: Set<Int>,
    ): List<PinTarget> {
        if (family != PinFamily.FIGURE) return emptyList()
        val actors = PinFamily.entries.filter { aimsAt(it, PinFamily.FIGURE) }.toSet()
        val out = mutableListOf<PinTarget>()
        page.layers.forEachIndexed { layerIndex, layer ->
            if (layerIndex in hiddenLayers) return@forEachIndexed
            layer.elements.forEachIndexed { elementIndex, other ->
                if (ElementRef(layerIndex, elementIndex) in exclude) return@forEachIndexed
                val family = pinFamilyOf(other) ?: return@forEachIndexed
                if (family !in actors) return@forEachIndexed
                for ((x, y) in pinsOf(other)) {
                    out += PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, x, y, null)
                }
            }
        }
        return out
    }

    /**
     * The two points a stroke offers as its **ends** — a wire's ends, an arrow's tail and tip.
     *
     * A headed figure traces its tip *through* the head (`tail, tip, barb, tip, barb`), so the pair cannot
     * be "first and last": the farthest two vertices are the ones the shaft runs between.
     */
    fun ends(points: List<StrokePoint>): List<Pair<Double, Double>> {
        if (points.size < 2) return emptyList()
        var a = 0
        var b = points.lastIndex
        var best = -1.0
        for (i in points.indices) {
            for (j in i + 1 until points.size) {
                val d = hypot(points[i].x - points[j].x, points[i].y - points[j].y)
                if (d > best) {
                    best = d
                    a = i
                    b = j
                }
            }
        }
        return listOf(points[a].x to points[a].y, points[b].x to points[b].y)
    }

    /**
     * Every pin a figure's vertices carry: a wire's two ends, an arrow's tail, tip and barbs, a closed
     * figure's corners **and the middle of each side** (an ellipse's dense outline is sampled instead).
     *
     * [kind] only settles a tie the vertices cannot: a figure drawn at tap size is one point, and a
     * rectangle's own drag is still a rectangle.
     */
    fun pinsOf(kind: ShapeKind, points: List<StrokePoint>): List<Pair<Double, Double>> =
        when (familyOfPoints(points) ?: familyOf(kind)) {
            PinFamily.WIRE -> ends(points)
            PinFamily.ARROW -> listOfNotNull(tip(points))
            PinFamily.FIGURE -> borderPins(points)
            else -> emptyList()
        }

    /**
     * The **one** point an arrow attaches to: its tip.
     *
     * An arrow is a pointer, not a wire: what it joins is where it points, so only the head end carries a
     * pin — the tail is the hand's own point and the barbs are the drawing of the head, not anchors.
     */
    fun tip(points: List<StrokePoint>): Pair<Double, Double>? = ends(points).lastOrNull()

    /**
     * The vertex indices of the two pins a figure **being drawn** offers, per `FigureGeometry`'s layouts:
     * a line is its own two ends, an arrow is `tail, tip, …`, a double arrow `…, tail, …, tip, …`.
     */
    fun endIndices(kind: ShapeKind, points: List<StrokePoint>): Pair<Int, Int> {
        if (points.size < 2) return 0 to 0
        val last = points.lastIndex
        val (a, b) = when (kind) {
            ShapeKind.ARROW -> 0 to 1
            ShapeKind.DOUBLE_ARROW -> 1 to 4
            ShapeKind.COORDINATE_AXIS -> 1 to 4
            else -> 0 to last
        }
        return a.coerceIn(0, last) to b.coerceIn(0, last)
    }

    /**
     * Pulls the two ends of a **drawn connector** onto [targets] in reach, moving every vertex that sits on
     * the same end: a head traces its tip twice, and moving one copy would tear the figure open.
     *
     * [magnet] is the live drag's hold, one per end; null judges each end once (the lift, a test).
     */
    fun snapEnds(
        points: List<StrokePoint>,
        kind: ShapeKind,
        targets: List<PinTarget>,
        thresholdPt: Double,
        magnet: EndsMagnet? = null,
    ): List<StrokePoint> {
        if (points.size < 2 || targets.isEmpty()) return points
        val (startIndex, endIndex) = endIndices(kind, points)
        val start = points[startIndex]
        val end = points[endIndex]
        // An arrow attaches by its **tip** only, so its tail is never pulled: what the user drew is kept.
        val arrowOnly = (familyOfPoints(points) ?: familyOf(kind)) == PinFamily.ARROW
        val snapStart = if (arrowOnly) {
            null
        } else {
            magnet?.snapStart(start.x, start.y, targets, thresholdPt)
                ?: CircuitSnapping.findSnapTarget(start.x, start.y, targets, thresholdPt)?.let { it.absX to it.absY }
        }
        val snapEnd = magnet?.snapEnd(end.x, end.y, targets, thresholdPt)
            ?: CircuitSnapping.findSnapTarget(end.x, end.y, targets, thresholdPt)?.let { it.absX to it.absY }
        if (snapStart == null && snapEnd == null) return points
        return points.map { p ->
            when {
                snapStart != null && same(p, start) -> p.copy(x = snapStart.first, y = snapStart.second)
                snapEnd != null && same(p, end) -> p.copy(x = snapEnd.first, y = snapEnd.second)
                else -> p
            }
        }
    }

    /**
     * Every pin on [page] a gesture of [actor] may join ([aimsAt]). [exclude] leaves out the elements being
     * moved, and [near] skips an element whose pins cannot be within the caller's reach.
     */
    fun targets(
        page: Page,
        actor: PinFamily,
        exclude: Set<ElementRef> = emptySet(),
        near: Bounds? = null,
        hiddenLayers: Set<Int> = emptySet(),
    ): List<PinTarget> {
        val out = mutableListOf<PinTarget>()
        page.layers.forEachIndexed { layerIndex, layer ->
            if (layerIndex in hiddenLayers) return@forEachIndexed
            layer.elements.forEachIndexed { elementIndex, element ->
                if (ElementRef(layerIndex, elementIndex) in exclude) return@forEachIndexed
                val family = pinFamilyOf(element) ?: return@forEachIndexed
                if (!aimsAt(actor, family)) return@forEachIndexed
                when (element) {
                    is CircuitElement -> {
                        if (element.pins.isEmpty()) return@forEachIndexed
                        if (near != null && !envelopeOf(element).intersects(near)) return@forEachIndexed
                        for (pin in element.pins) {
                            val (x, y) = CircuitSnapping.pinAbsolutePosition(element, pin)
                            out += PinTarget(element.id, pin.id, x, y, pin.connectedTo)
                        }
                    }
                    is Stroke -> {
                        if (near != null && !envelopeOf(element).intersects(near)) return@forEachIndexed
                        for ((x, y) in pinsOf(family, element.points)) {
                            out += PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, x, y, null)
                        }
                    }
                    is ParametricShapeElement -> {
                        if (near != null && !envelopeOf(element).intersects(near)) return@forEachIndexed
                        for ((x, y) in pinsOf(element)) {
                            out += PinTarget(null, CircuitSnapping.WIRE_END_PIN_ID, x, y, null)
                        }
                    }
                    else -> Unit
                }
            }
        }
        return out
    }

    /**
     * The family a **moved selection** aims with: an arrow as soon as one is in it, else a wire, else a
     * figure, else a part. Null only when what moves carries no pins at all.
     */
    fun moveActor(page: Page, refs: Set<ElementRef>): PinFamily? {
        val families = refs.mapNotNull { ref ->
            page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)?.let(::pinFamilyOf)
        }.toSet()
        if (families.isEmpty()) return null
        return when {
            PinFamily.ARROW in families -> PinFamily.ARROW
            PinFamily.WIRE in families -> PinFamily.WIRE
            PinFamily.FIGURE in families -> PinFamily.FIGURE
            PinFamily.CIRCUIT in families -> PinFamily.CIRCUIT
            else -> null
        }
    }

    /** Pins of a family whose points we have, not the element (`pinsOf` without a [ShapeKind]). */
    private fun pinsOf(family: PinFamily, points: List<StrokePoint>): List<Pair<Double, Double>> =
        when (family) {
            PinFamily.WIRE -> ends(points)
            PinFamily.ARROW -> listOfNotNull(tip(points))
            PinFamily.FIGURE -> borderPins(points)
            else -> emptyList()
        }

    /** The distinct vertices of a stroke, in order — an arrow's tail, tip and two barbs. */
    private fun uniqueVertices(points: List<StrokePoint>): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        for (p in points) {
            val at = p.x to p.y
            if (out.none { hypot(it.first - at.first, it.second - at.second) <= SAME_POINT_PT }) out += at
        }
        return out
    }

    /**
     * A closed figure's pins: one at every corner and one at the middle of every side, which is what a
     * connector needs to attach to a border rather than only to a corner.
     *
     * A dense outline (an ellipse, whose polyline is 24 to 96 points) gets [OUTLINE_PINS] points spread
     * around it instead of a pin per segment.
     */
    private fun borderPins(points: List<StrokePoint>): List<Pair<Double, Double>> {
        val ring = uniqueVertices(points).let { vertices ->
            if (vertices.size > 1 && hypot(
                    vertices.first().first - vertices.last().first,
                    vertices.first().second - vertices.last().second,
                ) <= SAME_POINT_PT
            ) {
                vertices.dropLast(1)
            } else {
                vertices
            }
        }
        if (ring.size < 3) return ring
        if (ring.size > MAX_POLYGON_VERTICES) {
            return (0 until OUTLINE_PINS).map { i ->
                ring[i * (ring.size - 1) / (OUTLINE_PINS - 1)]
            }
        }
        val out = ring.toMutableList()
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            out += ((a.first + b.first) / 2.0) to ((a.second + b.second) / 2.0)
        }
        return out
    }

    /** A stroke that ends where it began, and is not just a wiggle: a drawn figure. */
    private fun closed(points: List<StrokePoint>): Boolean =
        points.size >= 4 &&
            hypot(points.first().x - points.last().x, points.first().y - points.last().y) <= SAME_POINT_PT &&
            uniqueVertices(points).size >= 3

    /** Every vertex on one straight segment — what a wire is. */
    private fun straight(points: List<StrokePoint>): Boolean {
        val first = points.first()
        val last = points.last()
        val dx = last.x - first.x
        val dy = last.y - first.y
        val len = hypot(dx, dy)
        if (len < 1e-6) return false
        return points.all { p -> abs((p.x - first.x) * dy - (p.y - first.y) * dx) / len <= 1.0 }
    }

    private fun same(a: StrokePoint, b: StrokePoint): Boolean =
        abs(a.x - b.x) <= SAME_POINT_PT && abs(a.y - b.y) <= SAME_POINT_PT

    /** The box an element's pins occupy — a superset of everything it can offer as a target. */
    private fun envelopeOf(element: Element): Bounds = when (element) {
        is CircuitElement -> {
            val pins = element.pins.map { CircuitSnapping.pinAbsolutePosition(element, it) }
            if (pins.isEmpty()) {
                Bounds(element.positionX, element.positionY, element.positionX, element.positionY)
            } else {
                Bounds(
                    pins.minOf { it.first }, pins.minOf { it.second },
                    pins.maxOf { it.first }, pins.maxOf { it.second },
                )
            }
        }
        is Stroke -> Bounds(
            element.points.minOf { it.x }, element.points.minOf { it.y },
            element.points.maxOf { it.x }, element.points.maxOf { it.y },
        )
        is ParametricShapeElement -> Bounds(
            element.vertices.minOf { it.x }, element.vertices.minOf { it.y },
            element.vertices.maxOf { it.x }, element.vertices.maxOf { it.y },
        )
        else -> Bounds(0.0, 0.0, 0.0, 0.0)
    }
}
