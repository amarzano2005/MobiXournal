package com.mobixournal.render

import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A geometric shape the shape tools draw. Each is emitted as an ordinary constant-width stroke. */
enum class ShapeKind {
    LINE, ARROW, DOUBLE_ARROW, COORDINATE_AXIS, RECTANGLE, ELLIPSE,
    // The STEM set: the regular figures reached for when annotating maths and science. POLYGON is the
    // only regular figure with a side count of its own — a pentagon and a hexagon are that same kind,
    // drawn with sides = 5 and sides = 6.
    TRIANGLE, SQUARE, TRAPEZOID, POLYGON,
    TABLE,
    // Electronic circuits & logic gates
    RESISTOR, CAPACITOR, INDUCTOR, GROUND,
    DIODE, LED, ZENER_DIODE, OPAMP, BJT_NPN, BJT_PNP, DC_SOURCE, CURRENT_SOURCE,
    AND_GATE, OR_GATE, NOT_GATE,
    NAND_GATE, NOR_GATE, XOR_GATE, XNOR_GATE,
    BUFFER_GATE,
    SWITCH_OPEN, SWITCH_CLOSED, TRANSFORMER, JUNCTION,
    // Technical dimensioning: a double-ended arrow with a gap for the measured value.
    DIMENSION,
    // Chemistry: the bonds of a skeletal formula and an aromatic ring.
    CHEM_BOND_SINGLE, CHEM_BOND_DOUBLE, CHEM_BOND_TRIPLE, CHEM_BENZENE,
}

/**
 * Pure geometry that turns a drag (start → end, in page-local pt) into the vertex list of a shape.
 * Shapes round-trip as normal `<stroke>` point-lists — desktop Xournal++ records line/arrow/rect/
 * ellipse the same way — so nothing new touches the `.xopp` format. Kept Android-free so it's
 * unit-testable on the JVM ([ShapeBuilderTest]). All points carry the same constant [widthPt].
 */
object ShapeBuilder {

    /** How many segments approximate an ellipse (more when it's larger, clamped for sanity). */
    private const val ELLIPSE_MIN_SEGMENTS = 24
    private const val ELLIPSE_MAX_SEGMENTS = 96

    /**
     * The base angles a scalene trapezoid may be configured with, in degrees. Bounded away from 0/180
     * so a leg can never be parallel to a base: at either extreme the figure would stop being a
     * trapezoid at all (a rectangle, or the legs meeting).
     */
    const val MIN_TRAPEZOID_ANGLE_DEG = 5.0
    const val MAX_TRAPEZOID_ANGLE_DEG = 175.0

    /**
     * The sides a [ShapeKind.POLYGON] may be drawn with: a triangle at least (two sides meet in a
     * line) and twelve at most, past which the vertices pile up into an ellipse at any size a page
     * holds and the polygon stops telling itself apart from the ellipse tool.
     */
    const val MIN_POLYGON_SIDES = 3
    const val MAX_POLYGON_SIDES = 12

    /**
     * The count a fresh install draws: four, so the Polygon tool opens as the square a table of
     * figures starts from, and every other count is a step in the slot's own menu.
     */
    const val DEFAULT_POLYGON_SIDES = 4

    fun build(
        kind: ShapeKind,
        startX: Double, startY: Double,
        endX: Double, endY: Double,
        widthPt: Double,
        rows: Int = 3,
        cols: Int = 3,
        hasHeader: Boolean = false,
        triangleKind: TriangleKind = TriangleKind.EQUILATERAL,
        angleA: Double = 40.0,
        angleB: Double = 60.0,
        angleC: Double = 80.0,
        trapezoidKind: TrapezoidKind = TrapezoidKind.ISOSCELES,
        trapezoidAngleA: Double = 75.0,
        trapezoidAngleB: Double = 60.0,
        polygonSides: Int = DEFAULT_POLYGON_SIDES,
    ): List<StrokePoint> = when (kind) {
        ShapeKind.LINE -> line(startX, startY, endX, endY, widthPt)
        ShapeKind.ARROW -> arrow(startX, startY, endX, endY, widthPt)
        ShapeKind.DOUBLE_ARROW -> doubleArrow(startX, startY, endX, endY, widthPt)
        ShapeKind.COORDINATE_AXIS -> coordinateAxis(startX, startY, endX, endY, widthPt)
        ShapeKind.RECTANGLE -> rectangle(startX, startY, endX, endY, widthPt)
        ShapeKind.ELLIPSE -> ellipse(startX, startY, endX, endY, widthPt)
        ShapeKind.TRIANGLE -> triangle(startX, startY, endX, endY, widthPt, triangleKind, angleA, angleB, angleC)
        ShapeKind.SQUARE -> square(startX, startY, endX, endY, widthPt)
        ShapeKind.TRAPEZOID -> trapezoid(
            startX, startY, endX, endY, widthPt,
            trapezoidKind, trapezoidAngleA, trapezoidAngleB,
        )
        ShapeKind.POLYGON -> regularPolygon(
            startX, startY, endX, endY, widthPt,
            sides = polygonSides.coerceIn(MIN_POLYGON_SIDES, MAX_POLYGON_SIDES),
        )
        ShapeKind.TABLE -> table(startX, startY, endX, endY, widthPt, rows, cols, hasHeader)
        ShapeKind.RESISTOR -> CircuitShapes.resistor(startX, startY, endX, endY, widthPt)
        ShapeKind.CAPACITOR -> CircuitShapes.capacitor(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.INDUCTOR -> CircuitShapes.inductor(startX, startY, endX, endY, widthPt)
        ShapeKind.GROUND -> CircuitShapes.ground(startX, startY, endX, endY, widthPt)
        ShapeKind.DIODE -> CircuitShapes.diode(startX, startY, endX, endY, widthPt)
        ShapeKind.LED -> CircuitShapes.led(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.ZENER_DIODE -> CircuitShapes.zenerDiode(startX, startY, endX, endY, widthPt)
        ShapeKind.OPAMP -> CircuitShapes.opAmp(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.BJT_NPN -> CircuitShapes.bjtNpn(startX, startY, endX, endY, widthPt)
        ShapeKind.BJT_PNP -> CircuitShapes.bjtPnp(startX, startY, endX, endY, widthPt)
        ShapeKind.DC_SOURCE -> CircuitShapes.dcSource(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.CURRENT_SOURCE -> CircuitShapes.currentSource(startX, startY, endX, endY, widthPt)
        ShapeKind.AND_GATE -> CircuitShapes.andGate(startX, startY, endX, endY, widthPt)
        ShapeKind.OR_GATE -> CircuitShapes.orGate(startX, startY, endX, endY, widthPt)
        ShapeKind.NOT_GATE -> CircuitShapes.notGate(startX, startY, endX, endY, widthPt)
        ShapeKind.NAND_GATE -> CircuitShapes.nandGate(startX, startY, endX, endY, widthPt)
        ShapeKind.NOR_GATE -> CircuitShapes.norGate(startX, startY, endX, endY, widthPt)
        ShapeKind.XOR_GATE -> CircuitShapes.xorGate(startX, startY, endX, endY, widthPt)
        ShapeKind.XNOR_GATE -> CircuitShapes.xnorGate(startX, startY, endX, endY, widthPt)
        ShapeKind.BUFFER_GATE -> CircuitShapes.bufferGate(startX, startY, endX, endY, widthPt)
        ShapeKind.SWITCH_OPEN -> CircuitShapes.switchOpen(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.SWITCH_CLOSED -> CircuitShapes.switchClosed(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.TRANSFORMER -> CircuitShapes.transformer(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.JUNCTION -> CircuitShapes.junction(startX, startY, endX, endY, widthPt)
        ShapeKind.DIMENSION -> dimension(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.CHEM_BOND_SINGLE -> ChemShapes.bondSingle(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.CHEM_BOND_DOUBLE -> ChemShapes.bondDouble(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.CHEM_BOND_TRIPLE -> ChemShapes.bondTriple(startX, startY, endX, endY, widthPt).flatten()
        ShapeKind.CHEM_BENZENE -> ChemShapes.benzeneRing(startX, startY, endX, endY, widthPt).flatten()
    }

    /**
     * Whether [kind] is written as **several strokes** — a dimension's two halves around its gap, an
     * op-amp's body and its input signs.
     *
     * The top-bar press rule asks this before it claims anything: such a figure has no identity the model
     * could gather its parts by, so picking one half would select half an object, and the tool goes on
     * drawing there instead. The answer comes from [buildMulti] itself rather than from a second list of
     * kinds, so a kind that starts decomposing is excluded without anyone having to remember to say so.
     */
    fun isMultiStroke(kind: ShapeKind): Boolean = buildMulti(kind, 0.0, 0.0, 1.0, 1.0, 1.0) != null

    /**
     * When a shape decomposes into multiple disconnected strokes (a capacitor with an open gap, an
     * LED's detached light rays, an op-amp's input signs), returns the list of stroke point-lists;
     * returns null for single-stroke figures.
     */
    fun buildMulti(
        kind: ShapeKind,
        startX: Double, startY: Double,
        endX: Double, endY: Double,
        widthPt: Double,
        rows: Int = 3,
        cols: Int = 3,
        hasHeader: Boolean = false,
    ): List<List<StrokePoint>>? = when (kind) {
        ShapeKind.CAPACITOR -> CircuitShapes.capacitor(startX, startY, endX, endY, widthPt)
        ShapeKind.DC_SOURCE -> CircuitShapes.dcSource(startX, startY, endX, endY, widthPt)
        ShapeKind.LED -> CircuitShapes.led(startX, startY, endX, endY, widthPt)
        ShapeKind.OPAMP -> CircuitShapes.opAmp(startX, startY, endX, endY, widthPt)
        ShapeKind.SWITCH_OPEN -> CircuitShapes.switchOpen(startX, startY, endX, endY, widthPt)
        ShapeKind.SWITCH_CLOSED -> CircuitShapes.switchClosed(startX, startY, endX, endY, widthPt)
        ShapeKind.TRANSFORMER -> CircuitShapes.transformer(startX, startY, endX, endY, widthPt)
        ShapeKind.DIMENSION -> dimension(startX, startY, endX, endY, widthPt)
        ShapeKind.CHEM_BOND_SINGLE -> ChemShapes.bondSingle(startX, startY, endX, endY, widthPt)
        ShapeKind.CHEM_BOND_DOUBLE -> ChemShapes.bondDouble(startX, startY, endX, endY, widthPt)
        ShapeKind.CHEM_BOND_TRIPLE -> ChemShapes.bondTriple(startX, startY, endX, endY, widthPt)
        ShapeKind.CHEM_BENZENE -> ChemShapes.benzeneRing(startX, startY, endX, endY, widthPt)
        else -> null
    }

    private fun p(x: Double, y: Double, w: Double) = StrokePoint(x, y, w)

    /**
     * A dimensioning arrow: a shaft with an arrowhead at each end and a **gap in the middle** where
     * the measured value is written. Two strokes — the left half (tail head + shaft up to the gap)
     * and the right half (shaft from the gap to the tip head) — so nothing is drawn across the gap.
     * The gap is a fixed fraction of the span, so the room for a label scales with the figure.
     */
    private fun dimension(
        sx: Double, sy: Double, ex: Double, ey: Double, w: Double,
    ): List<List<StrokePoint>> {
        val len = hypot(ex - sx, ey - sy)
        if (len == 0.0) return listOf(line(sx, sy, ex, ey, w))
        val ux = (ex - sx) / len
        val uy = (ey - sy) / len
        val gapHalf = (len * 0.12).coerceIn(6.0, 40.0)
        val midX = (sx + ex) / 2.0
        val midY = (sy + ey) / 2.0
        val leftGap = p(midX - ux * gapHalf, midY - uy * gapHalf, w)
        val rightGap = p(midX + ux * gapHalf, midY + uy * gapHalf, w)
        // The heads are the pen's own size — and the stroke's width, not the span's: an earlier
        // version passed the span as the point width, which drew the whole dimension as one fat band.
        val headPt = FigureGeometry.headPt(w, len)
        val left = head(ex, ey, sx, sy, w, headPt).reversed() + leftGap
        val right = listOf(rightGap) + head(sx, sy, ex, ey, w, headPt)
        return listOf(left, right)
    }

    private fun line(sx: Double, sy: Double, ex: Double, ey: Double, w: Double) =
        listOf(p(sx, sy, w), p(ex, ey, w))

    /**
     * A shaft plus a V-shaped head, as one stroke — [FigureGeometry]'s arrow, whose head is sized by
     * the pen rather than by the shaft (see that file for why).
     */
    private fun arrow(sx: Double, sy: Double, ex: Double, ey: Double, w: Double): List<StrokePoint> =
        FigureGeometry.arrow(sx, sy, ex, ey, w)

    /** A head at *both* ends of one shaft, still a single stroke. */
    private fun doubleArrow(sx: Double, sy: Double, ex: Double, ey: Double, w: Double): List<StrokePoint> =
        FigureGeometry.doubleArrow(sx, sy, ex, ey, w)

    /**
     * A pair of arrowed axes meeting at the drag's start: y runs vertically to the drag's end height,
     * x runs horizontally to its end width, and both heads are the same size — one pen, one head.
     */
    private fun coordinateAxis(
        sx: Double, sy: Double, ex: Double, ey: Double, w: Double,
    ): List<StrokePoint> {
        val yLen = kotlin.math.abs(ey - sy)
        val xLen = kotlin.math.abs(ex - sx)
        // Axes point away from the origin in whichever direction the drag went.
        val yTip = sy + if (ey <= sy) -yLen else yLen
        val xTip = sx + if (ex >= sx) xLen else -xLen
        return FigureGeometry.axes(
            originX = sx, originY = sy,
            xTipX = xTip, xTipY = sy,
            yTipX = sx, yTipY = yTip,
            widthPt = w,
        )
    }

    /**
     * A V-shaped head — `tip, barb, tip, barb` — for the dimensioning arrow, which needs a head at
     * each end of a **gapped** shaft and so cannot use [FigureGeometry.doubleArrow] directly.
     */
    private fun head(
        sx: Double, sy: Double, ex: Double, ey: Double,
        w: Double, size: Double,
    ): List<StrokePoint> {
        val head = FigureGeometry.barbs(sx, sy, ex, ey, size)
        return listOf(
            p(head.tip.x, head.tip.y, w),
            p(head.a.x, head.a.y, w),
            p(head.tip.x, head.tip.y, w),
            p(head.b.x, head.b.y, w),
        )
    }

    /** A closed rectangle from the drag's bounding box (corners in order, back to the start). */
    private fun rectangle(sx: Double, sy: Double, ex: Double, ey: Double, w: Double): List<StrokePoint> {
        val l = minOf(sx, ex); val r = maxOf(sx, ex)
        val top = minOf(sy, ey); val bot = maxOf(sy, ey)
        return listOf(
            p(l, top, w), p(r, top, w), p(r, bot, w), p(l, bot, w), p(l, top, w),
        )
    }

    /**
     * A triangle according to [kind]:
     * - [TriangleKind.EQUILATERAL]: All 3 sides equal, 60° angles (factory default).
     * - [TriangleKind.RIGHT]: 90° angle at corner (sx, ey) connecting to (sx, sy) and (ex, ey).
     * - [TriangleKind.ISOSCELES]: Two equal sides, apex centered over base.
     * - [TriangleKind.SCALENE]: 3 customizable angles [angleA], [angleB], [angleC], preserved under scaling.
     */
    private fun triangle(
        sx: Double, sy: Double, ex: Double, ey: Double, w: Double,
        kind: TriangleKind = TriangleKind.EQUILATERAL,
        angleA: Double = 40.0,
        angleB: Double = 60.0,
        angleC: Double = 80.0,
    ): List<StrokePoint> {
        val l = minOf(sx, ex); val r = maxOf(sx, ex)
        val top = minOf(sy, ey); val bot = maxOf(sy, ey)
        val width = r - l; val height = bot - top
        if (width == 0.0 || height == 0.0) return line(sx, sy, ex, ey, w)

        return when (kind) {
            TriangleKind.EQUILATERAL -> {
                val hBase = kotlin.math.sqrt(3.0) / 2.0
                if (sy <= ey) {
                    val s = minOf(width, height / hBase)
                    val h = s * hBase
                    val dir = if (ex >= sx) 1.0 else -1.0
                    val bx1 = ex
                    val bx2 = ex - dir * s
                    val cx = (bx1 + bx2) / 2.0
                    val yTop = ey - h
                    listOf(p(cx, yTop, w), p(maxOf(bx1, bx2), ey, w), p(minOf(bx1, bx2), ey, w), p(cx, yTop, w))
                } else {
                    val h = sy - ey
                    val s = h / hBase
                    listOf(p(ex, ey, w), p(ex + s / 2.0, sy, w), p(ex - s / 2.0, sy, w), p(ex, ey, w))
                }
            }
            TriangleKind.RIGHT -> {
                if (sy <= ey) {
                    listOf(p(sx, sy, w), p(sx, ey, w), p(ex, ey, w), p(sx, sy, w))
                } else {
                    listOf(p(ex, ey, w), p(ex, sy, w), p(sx, sy, w), p(ex, ey, w))
                }
            }
            TriangleKind.ISOSCELES -> {
                if (sy <= ey) {
                    val cx = (l + r) / 2.0
                    listOf(p(cx, top, w), p(r, bot, w), p(l, bot, w), p(cx, top, w))
                } else {
                    val otherX = 2.0 * ex - sx
                    listOf(p(ex, ey, w), p(maxOf(sx, otherX), sy, w), p(minOf(sx, otherX), sy, w), p(ex, ey, w))
                }
            }
            TriangleKind.SCALENE -> {
                scaleneTriangle(sx, sy, ex, ey, w, angleA, angleB, angleC)
            }
        }
    }

    private fun scaleneTriangle(
        sx: Double, sy: Double, ex: Double, ey: Double,
        w: Double,
        aA: Double, aB: Double, aC: Double,
    ): List<StrokePoint> {
        val total = aA + aB + aC
        val (angA, angB, angC) = if (total > 0 && kotlin.math.abs(total - 180.0) < 1.0) {
            Triple(aA, aB, aC)
        } else if (aA > 0 && aB > 0 && aA + aB < 180) {
            Triple(aA, aB, 180.0 - aA - aB)
        } else {
            Triple(40.0, 60.0, 80.0)
        }

        val rA = Math.toRadians(angA)
        val rB = Math.toRadians(angB)
        val rC = Math.toRadians(angC)

        // Side lengths by Law of Sines: c = sin(C), b = sin(B)
        val c = kotlin.math.sin(rC)
        val b = kotlin.math.sin(rB)

        // Vertex A at (0, 0), Vertex B at (c, 0)
        // Vertex C at (b * cos(A), b * sin(A))
        val cx = b * kotlin.math.cos(rA)
        val cy = b * kotlin.math.sin(rA)

        val xMin = minOf(0.0, cx)
        val xMax = maxOf(c, cx)
        val normW = xMax - xMin
        val normH = cy

        val l = minOf(sx, ex); val r = maxOf(sx, ex)
        val top = minOf(sy, ey); val bot = maxOf(sy, ey)
        val boxW = r - l
        val boxH = bot - top
        if (normW <= 1e-9 || normH <= 1e-9) return listOf(p(l, top, w), p(r, bot, w))

        val scale = minOf(boxW / normW, boxH / normH)
        return if (sy <= ey) {
            val xOff = if (ex >= sx) ex - c * scale else ex
            val yOff = ey
            val ptA = p(xOff, yOff, w)
            val ptB = p(xOff + c * scale, yOff, w)
            val ptC = p(xOff + cx * scale, yOff - cy * scale, w)
            listOf(ptC, ptB, ptA, ptC)
        } else {
            val xOff = ex - cx * scale
            val yOff = ey + cy * scale
            val ptA = p(xOff, yOff, w)
            val ptB = p(xOff + c * scale, yOff, w)
            val ptC = p(ex, ey, w)
            listOf(ptC, ptB, ptA, ptC)
        }
    }

    /**
     * A square: the drag's longer side, squared off in the direction it was drawn, so a drag that is
     * not exactly diagonal still gives four equal sides.
     */
    private fun square(sx: Double, sy: Double, ex: Double, ey: Double, w: Double): List<StrokePoint> {
        val dx = ex - sx
        val dy = ey - sy
        val side = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
        val ex2 = sx + if (dx >= 0) side else -side
        val ey2 = sy + if (dy >= 0) side else -side
        return rectangle(sx, sy, ex2, ey2, w)
    }

    /**
     * A trapezoid — a quadrilateral with one pair of horizontal parallel sides — drawn into the
     * drag's box, in the variant [kind] (see [TrapezoidKind]).
     *
     * The box's width is the **longer** (bottom) base and its height the figure's height, the same way
     * [rectangle] takes the box as the figure: a drag says where the trapezoid goes and
     * how big it is, and the kind says which trapezoid it is. Only the scalene variant needs angles,
     * which it lays out through [trapezoidOutline] — the same function the settings' angle dialog
     * previews with, so what is shown there is what gets drawn.
     */
    private fun trapezoid(
        sx: Double, sy: Double, ex: Double, ey: Double, w: Double,
        kind: TrapezoidKind = TrapezoidKind.ISOSCELES,
        angleA: Double = 75.0,
        angleB: Double = 60.0,
    ): List<StrokePoint> {
        val l = minOf(sx, ex); val r = maxOf(sx, ex)
        val top = minOf(sy, ey); val bot = maxOf(sy, ey)
        val boxW = r - l; val boxH = bot - top
        if (boxW == 0.0 || boxH == 0.0) return line(sx, sy, ex, ey, w)

        // The outline is expressed in a box the drag's own size (the scalene fit included), so it
        // only needs moving onto the drag. Tracing starts at the bottom-left corner and returns to
        // it, which keeps the closed figure a single stroke.
        val out = trapezoidOutline(kind, boxW, boxH, angleA, angleB)
        val raw = out.map { (x, y) -> p(l + x, top + y, w) }
        val aligned = if (ey < sy && kind != TrapezoidKind.SCALENE) {
            val anchor = raw.minBy { kotlin.math.hypot(it.x - ex, it.y - ey) }
            val dx = ex - anchor.x
            val dy = ey - anchor.y
            raw.map { p(it.x + dx, it.y + dy, w) }
        } else {
            raw
        }
        return aligned + aligned.first()
    }

    /**
     * The trapezoid's four vertices in a [widthPt] × [heightPt] pt box whose top-left corner is the
     * origin, as (x, y) pairs, bottom-left corner first and traced anticlockwise — the order the
     * stroke follows. Pure box geometry, so both the tool ([trapezoid]) and the settings dialog's
     * preview can lay the figure out identically.
     *
     * - [TrapezoidKind.ISOSCELES]: the shorter base is centred over the longer one at half its width.
     * - [TrapezoidKind.RIGHT]: the left leg is vertical (right angles at the bottom-left and
     *   top-left), the shorter base running half the box's width from that edge.
     * - [TrapezoidKind.SCALENE]: base angles [angleA] (left) and [angleB] (right) in degrees, with the
     *   parallel sides horizontal. Either angle may be obtuse — the leg then leans outward — and the
     *   figure is uniformly scaled to stay inside the box (angles preserved) and centred in it, exactly
     *   as the scalene triangle is fitted to its drag.
     */
    fun trapezoidOutline(
        kind: TrapezoidKind,
        widthPt: Double,
        heightPt: Double,
        angleA: Double = 75.0,
        angleB: Double = 60.0,
    ): List<Pair<Double, Double>> = when (kind) {
        TrapezoidKind.ISOSCELES -> {
            val inset = widthPt / 4.0
            listOf(
                0.0 to heightPt,
                widthPt to heightPt,
                widthPt - inset to 0.0,
                inset to 0.0,
            )
        }
        TrapezoidKind.RIGHT -> {
            val topLen = widthPt / 2.0
            listOf(
                0.0 to heightPt,
                widthPt to heightPt,
                topLen to 0.0,
                0.0 to 0.0,
            )
        }
        TrapezoidKind.SCALENE -> scaleneTrapezoidOutline(widthPt, heightPt, angleA, angleB)
    }

    /**
     * The scalene trapezoid: two base angles define the shape, and the given box only how big it is.
     *
     * Built at full box height, which fixes the top base as `width - h·(cot A + cot B)`; when the legs
     * would cross (or the shorter base would all but vanish) the whole figure is scaled down uniformly
     * about its own centre, which preserves both angles — the same trade the scalene triangle makes.
     */
    private fun scaleneTrapezoidOutline(
        widthPt: Double,
        heightPt: Double,
        angleA: Double,
        angleB: Double,
    ): List<Pair<Double, Double>> {
        val a = kotlin.math.abs(angleA).coerceIn(MIN_TRAPEZOID_ANGLE_DEG, MAX_TRAPEZOID_ANGLE_DEG)
        val b = kotlin.math.abs(angleB).coerceIn(MIN_TRAPEZOID_ANGLE_DEG, MAX_TRAPEZOID_ANGLE_DEG)
        val h = heightPt
        val runLeft = h * cotDeg(a)
        val runRight = h * cotDeg(b)
        val topLeft = runLeft
        val topRight = widthPt - runRight
        // The figure's own bounds at that height: a leg may lean outside the box (obtuse base angle),
        // pushing a top corner past a bottom one.
        val minX = minOf(0.0, topLeft, topRight, widthPt)
        val maxX = maxOf(0.0, topLeft, topRight, widthPt)
        val figW = (maxX - minX).coerceAtLeast(1e-9)
        val figH = h.coerceAtLeast(1e-9)
        val scale = minOf(1.0, widthPt / figW, heightPt / figH)
        val scaledW = figW * scale
        val scaledH = figH * scale
        val offsetX = (widthPt - scaledW) / 2.0 - minX * scale
        val offsetY = (heightPt - scaledH) / 2.0
        fun x(v: Double) = v * scale + offsetX
        fun y(v: Double) = v * scale + offsetY
        return listOf(
            x(0.0) to y(heightPt),
            x(widthPt) to y(heightPt),
            x(topRight) to y(0.0),
            x(topLeft) to y(0.0),
        )
    }

    /** `cot` of an angle in degrees, via `tan` (0 at 90°, negative past it — an outward-leaning leg). */
    private fun cotDeg(degrees: Double): Double {
        val t = kotlin.math.tan(Math.toRadians(degrees.coerceIn(MIN_TRAPEZOID_ANGLE_DEG, MAX_TRAPEZOID_ANGLE_DEG)))
        return if (kotlin.math.abs(t) < 1e-9) 0.0 else 1.0 / t
    }

    /**
     * A regular [sides]-gon centred on the drag midpoint whose first vertex lands directly under the
     * pen at ([ex], [ey]) — and whose opposite vertex lands at ([sx], [sy]) for even side counts.
     */
    private fun regularPolygon(
        sx: Double, sy: Double, ex: Double, ey: Double, w: Double, sides: Int,
    ): List<StrokePoint> {
        val cx = (sx + ex) / 2.0; val cy = (sy + ey) / 2.0
        val r = hypot(ex - sx, ey - sy) / 2.0
        if (r < 1e-9) return line(sx, sy, ex, ey, w)
        val startAngle = kotlin.math.atan2(ey - cy, ex - cx)
        return (0..sides).map { i ->
            val a = startAngle + 2.0 * PI * i / sides
            p(cx + r * cos(a), cy + r * sin(a), w)
        }
    }

    /**
     * An axis-aligned ellipse circumscribed around the drag's diagonal corners ([sx], [sy]) and
     * ([ex], [ey]), so the curve passes directly beneath the pen tip instead of shrinking inside a box.
     */
    private fun ellipse(sx: Double, sy: Double, ex: Double, ey: Double, w: Double): List<StrokePoint> {
        val cx = (sx + ex) / 2.0
        val cy = (sy + ey) / 2.0
        val rx = kotlin.math.abs(ex - sx) * kotlin.math.sqrt(2.0) / 2.0
        val ry = kotlin.math.abs(ey - sy) * kotlin.math.sqrt(2.0) / 2.0
        val perimeter = 2.0 * PI * maxOf(rx, ry)
        val segments = (perimeter / 8.0).toInt().coerceIn(ELLIPSE_MIN_SEGMENTS, ELLIPSE_MAX_SEGMENTS)
        val out = ArrayList<StrokePoint>(segments + 1)
        for (i in 0..segments) {
            val a = 2.0 * PI * i / segments
            out += p(cx + rx * cos(a), cy + ry * sin(a), w)
        }
        return out
    }

    /**
     * A grid table with [rows] and [cols] inscribed in the drag bounding box, traced as a single
     * continuous polyline along its outer borders and dividing lines so it round-trips as an
     * ordinary stroke.
     */
    fun table(
        sx: Double, sy: Double, ex: Double, ey: Double, w: Double,
        rows: Int = 3, cols: Int = 3,
        hasHeader: Boolean = false,
    ): List<StrokePoint> {
        val l = minOf(sx, ex); val r = maxOf(sx, ex)
        val top = minOf(sy, ey); val bot = maxOf(sy, ey)
        if (kotlin.math.abs(r - l) < 1e-4 && kotlin.math.abs(bot - top) < 1e-4) return line(sx, sy, ex, ey, w)

        val safeRows = rows.coerceIn(1, 50)
        val safeCols = cols.coerceIn(1, 50)

        val pts = ArrayList<StrokePoint>()
        // Outer border
        pts += p(l, top, w)
        pts += p(r, top, w)
        pts += p(r, bot, w)
        pts += p(l, bot, w)
        pts += p(l, top, w)

        var curX = l
        var curY = top

        // [rows] counts **data** rows only: turning the header on stacks one extra row above them,
        // rather than consuming the first of the rows the user asked for.
        val effectiveRows = safeRows + if (hasHeader) 1 else 0
        val rowHeight = (bot - top) / effectiveRows
        val headerGap = if (hasHeader) {
            (w * 2.5).coerceIn(2.0, (rowHeight * 0.3).coerceAtLeast(2.0))
        } else 0.0

        // Horizontal dividers
        if (effectiveRows > 1) {
            for (i in 1 until effectiveRows) {
                val y = top + i * rowHeight
                pts += p(curX, y, w)
                curX = if (curX == l) r else l
                pts += p(curX, y, w)
                curY = y
                if (hasHeader && i == 1) {
                    val doubleY = (y + headerGap).coerceAtMost(bot)
                    if (doubleY > y && doubleY < bot) {
                        pts += p(curX, doubleY, w)
                        curX = if (curX == l) r else l
                        pts += p(curX, doubleY, w)
                        curY = doubleY
                    }
                }
            }
        }

        // Vertical dividers: divide every column from top to bottom (including the header row)
        if (safeCols > 1) {
            val colWidth = (r - l) / safeCols
            val targetY = if (kotlin.math.abs(curY - top) <= kotlin.math.abs(curY - bot)) top else bot
            if (curY != targetY) {
                pts += p(curX, targetY, w)
                curY = targetY
            }
            val colIndices = if (curX == l) (1 until safeCols).toList() else (safeCols - 1 downTo 1).toList()
            for (j in colIndices) {
                val x = l + j * colWidth
                pts += p(x, curY, w)
                curY = if (curY == top) bot else top
                pts += p(x, curY, w)
                curX = x
            }
        }

        return pts
    }
}
