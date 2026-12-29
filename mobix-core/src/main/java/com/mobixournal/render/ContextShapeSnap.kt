package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A straight reference segment on the page used for parallel, normal, and tangency snapping. */
data class ContextSegment(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
)

/** A circular reference on the page used for concentric circle snapping. */
data class ContextCircle(
    val cx: Double,
    val cy: Double,
    val radius: Double,
)

/**
 * Snapshot of nearby visible active-layer geometry plus active ruling lattice handed into
 * [ContextShapeSnap.snap]. Kept bounded (`O(K)`) and pure so both shells share one rule.
 */
data class PageContextSnap(
    val segments: List<ContextSegment> = emptyList(),
    val circles: List<ContextCircle> = emptyList(),
    val boxes: List<Bounds> = emptyList(),
    val pins: List<Vec2> = emptyList(),
    val gridLattice: Snapping.Lattice = Snapping.Lattice.NONE,
    val snapToGrid: Boolean = false,
    val zoom: Float = 1.0f,
    val isHold: Boolean = true,
    val activeSnapKey: String? = null,
) {
    companion object {
        private const val MAX_NEIGHBOURS = 128

        fun collect(
            page: Page,
            activeLayerIndex: Int,
            visibleBounds: Bounds?,
            snapToGrid: Boolean,
            zoom: Float,
            exclude: Set<ElementRef> = emptySet(),
            isHold: Boolean = true,
        ): PageContextSnap {
            val layer = page.layers.getOrNull(activeLayerIndex)
            val segments = ArrayList<ContextSegment>()
            val circles = ArrayList<ContextCircle>()
            val boxes = ArrayList<Bounds>()
            val pins = ArrayList<Vec2>()

            if (layer != null) {
                var visited = 0
                for (i in layer.elements.lastIndex downTo 0) {
                    if (visited >= MAX_NEIGHBOURS) break
                    val ref = ElementRef(activeLayerIndex, i)
                    if (ref in exclude) continue
                    val el = layer.elements[i]
                    if (visibleBounds != null && !ElementBounds.of(el).intersects(visibleBounds)) continue
                    collectElement(el, segments, circles, boxes, pins)
                    visited++
                }
            }
            val lattice = if (snapToGrid) Snapping.lattice(page.background, page.width) else Snapping.Lattice.NONE
            return PageContextSnap(
                segments = segments,
                circles = circles,
                boxes = boxes,
                pins = pins,
                gridLattice = lattice,
                snapToGrid = snapToGrid,
                zoom = zoom,
                isHold = isHold,
            )
        }

        private fun collectElement(
            el: Element,
            segments: MutableList<ContextSegment>,
            circles: MutableList<ContextCircle>,
            boxes: MutableList<Bounds>,
            pins: MutableList<Vec2>,
        ) {
            FigurePins.pinsOf(el).forEach { (x, y) -> pins += Vec2(x, y) }
            when (el) {
                is Stroke -> {
                    if (!FigurePins.isFigureStroke(el) || el.points.size < 2) return
                    val pts = el.points
                    val kind = FigurePins.figureKindOf(el)
                    when {
                        kind == ShapeKind.DOUBLE_ARROW && pts.size == 8 ->
                            segments += ContextSegment(pts[1].x, pts[1].y, pts[4].x, pts[4].y)
                        kind == ShapeKind.ARROW && pts.size == 5 ->
                            segments += ContextSegment(pts[0].x, pts[0].y, pts[1].x, pts[1].y)
                        pts.size == 2 ->
                            segments += ContextSegment(pts[0].x, pts[0].y, pts[1].x, pts[1].y)
                        pts.size == 3 -> {
                            segments += ContextSegment(pts[0].x, pts[0].y, pts[1].x, pts[1].y)
                            segments += ContextSegment(pts[1].x, pts[1].y, pts[2].x, pts[2].y)
                        }
                        pts.size >= 4 && dist(pts.first(), pts.last()) <= 1e-3 -> {
                            val unique = pts.dropLast(1)
                            unique.forEach { pins += Vec2(it.x, it.y) }
                            if (unique.size <= 8) {
                                for (j in unique.indices) {
                                    val a = unique[j]
                                    val b = unique[(j + 1) % unique.size]
                                    segments += ContextSegment(a.x, a.y, b.x, b.y)
                                }
                            }
                            if (unique.size == 4) boxes += ElementBounds.of(el)
                        }
                    }
                }
                is ParametricShapeElement -> {
                    val frame = ParametricShapes.conicFrame(el)
                    if (frame != null) {
                        if (abs(frame.rx - frame.ry) <= 1.0) {
                            circles += ContextCircle(frame.cx, frame.cy, 0.5 * (frame.rx + frame.ry))
                        }
                        return
                    }
                    val v = el.vertices
                    if (v.size < 3) return
                    v.forEach { pins += Vec2(it.x, it.y) }
                    for (j in v.indices) {
                        val a = v[j]
                        val b = v[(j + 1) % v.size]
                        segments += ContextSegment(a.x, a.y, b.x, b.y)
                    }
                    if (el.shape == ParametricShapes.RECTANGLE || el.shape == ParametricShapes.SQUARE) {
                        boxes += ElementBounds.of(el)
                    }
                }
                else -> Unit
            }
        }

        private fun dist(a: StrokePoint, b: StrokePoint): Double = hypot(a.x - b.x, a.y - b.y)
    }
}

/**
 * Deterministic `O(K)` context-aware snapping for recognised lines, arrows, straight double arrows,
 * circles, and rectangles against nearby active-layer geometry, pins, and page ruling.
 */
object ContextShapeSnap {

    private const val ENDPOINT_RADIUS_PT = 14.0
    private const val AUTO_ENDPOINT_RADIUS_PT = 8.0
    private const val MIN_AUTO_FIGURE_PT = 60.0
    private const val MIN_HOLD_LINEAR_PT = 30.0
    private const val MAX_PIN_PULL_FRACTION = 0.25
    private const val MIN_SURVIVING_LENGTH_FRACTION = 0.50
    private const val MIN_SURVIVING_LENGTH_PT = 10.0
    private const val ANGLE_ENTER_DEG = 4.5
    private const val ANGLE_EXIT_DEG = 7.5
    private const val PIN_EXIT_FACTOR = 1.43
    private const val CONCENTRIC_RADIUS_PT = 16.0
    private const val TANGENT_RADIUS_PT = 10.0
    private const val ALIGN_RADIUS_PT = 12.0
    private const val EPS = 1e-6

    fun snap(figure: RecognisedFigure, context: PageContextSnap): AdjustResult {
        if (figure.points.size < 2) return AdjustResult(figure, null)
        val invZoom = 1.0 / context.zoom.coerceIn(RecognitionContext.MIN_ZOOM, RecognitionContext.MAX_ZOOM)
        val basePinR = (if (context.isHold) ENDPOINT_RADIUS_PT else AUTO_ENDPOINT_RADIUS_PT) * invZoom
        val concentricR = CONCENTRIC_RADIUS_PT * invZoom
        val tangentR = TANGENT_RADIUS_PT * invZoom
        val alignR = ALIGN_RADIUS_PT * invZoom
        return when (figure.kind) {
            FigureKind.LINE -> snapLinear(figure, context, basePinR, invZoom)
            FigureKind.ARROW -> snapLinear(figure, context, basePinR, invZoom)
            FigureKind.DOUBLE_ARROW -> if (figure.points.size == 8) snapLinear(figure, context, basePinR, invZoom) else AdjustResult(figure, null)
            FigureKind.CURVED_ARROW -> snapCurvedArrow(figure, context, basePinR, invZoom)
            FigureKind.POLYLINE -> snapPolyline(figure, context, basePinR, invZoom)
            FigureKind.CIRCLE -> snapCircle(figure, context, basePinR, concentricR, tangentR, invZoom)
            FigureKind.RECTANGLE -> snapRectangle(figure, context, basePinR, alignR, invZoom)
            else -> AdjustResult(figure, null)
        }
    }

    private fun snapPolyline(
        figure: RecognisedFigure,
        ctx: PageContextSnap,
        basePinR: Double,
        invZoom: Double,
    ): AdjustResult {
        if (figure.points.size != 3) return AdjustResult(figure, null)
        val p0 = figure.points[0]
        val c0 = figure.points[1]
        val p2 = figure.points[2]
        val widthPt = p0.width
        val leg1 = hypot(c0.x - p0.x, c0.y - p0.y)
        val leg2 = hypot(p2.x - c0.x, p2.y - c0.y)
        val totalLen = leg1 + leg2
        val minLen = (if (ctx.isHold) MIN_HOLD_LINEAR_PT else MIN_AUTO_FIGURE_PT) * invZoom
        if (leg1 < EPS || totalLen < minLen) return AdjustResult(figure, null)

        val pinR = min(basePinR, totalLen * MAX_PIN_PULL_FRACTION)
        val minSpan = max(MIN_SURVIVING_LENGTH_PT * invZoom, hypot(p2.x - p0.x, p2.y - p0.y) * MIN_SURVIVING_LENGTH_FRACTION)
        var sx = p0.x
        var sy = p0.y
        var ex = p2.x
        var ey = p2.y
        var startPinned = false
        var guide: ShapeSnapGuide? = null

        nearestPin(sx, sy, ctx.pins, pinR)?.let {
            sx = it.x; sy = it.y; startPinned = true
            guide = ShapeSnapGuide(sx, sy, ex, ey, "Pin", -1, "Pin:${it.x.toInt()},${it.y.toInt()}")
        }
        nearestPin(
            ex, ey, ctx.pins, pinR,
            excludeX = if (startPinned) sx else null,
            excludeY = if (startPinned) sy else null,
            excludeRadius = minSpan,
        )?.let {
            ex = it.x; ey = it.y
            guide = ShapeSnapGuide(sx, sy, ex, ey, "Pin", -1, "Pin:${it.x.toInt()},${it.y.toInt()}")
        }
        if (guide == null && ctx.snapToGrid && ctx.gridLattice.active) {
            val (gx0, gy0) = ctx.gridLattice.snap(sx, sy)
            val (gx1, gy1) = ctx.gridLattice.snap(ex, ey)
            if (hypot(gx0 - sx, gy0 - sy) <= pinR) {
                sx = gx0; sy = gy0
                guide = ShapeSnapGuide(sx, sy, ex, ey, "Grid", -1, "Grid")
            }
            if (hypot(gx1 - ex, gy1 - ey) <= pinR && hypot(gx1 - sx, gy1 - sy) >= minSpan) {
                ex = gx1; ey = gy1
                guide = ShapeSnapGuide(sx, sy, ex, ey, "Grid", -1, "Grid")
            }
        }
        if (guide == null || hypot(ex - sx, ey - sy) < minSpan) return AdjustResult(figure, null)
        val ux = (c0.x - p0.x) / leg1
        val uy = (c0.y - p0.y) / leg1
        val proj = (ex - sx) * ux + (ey - sy) * uy
        val corner = StrokePoint(sx + ux * proj, sy + uy * proj, widthPt)
        if (hypot(corner.x - sx, corner.y - sy) < MIN_SURVIVING_LENGTH_PT * invZoom ||
            hypot(ex - corner.x, ey - corner.y) < MIN_SURVIVING_LENGTH_PT * invZoom
        ) {
            return AdjustResult(figure, null)
        }
        val rebuilt = listOf(StrokePoint(sx, sy, widthPt), corner, StrokePoint(ex, ey, widthPt))
        return AdjustResult(figure.copy(points = rebuilt), guide)
    }

    private fun snapCurvedArrow(
        figure: RecognisedFigure,
        ctx: PageContextSnap,
        basePinR: Double,
        invZoom: Double,
    ): AdjustResult {
        val pts = figure.points
        if (pts.size < 6) return AdjustResult(figure, null)
        val start = pts.first()
        val tip = pts[pts.size - 2]
        val origChord = hypot(tip.x - start.x, tip.y - start.y)
        val minLen = (if (ctx.isHold) MIN_HOLD_LINEAR_PT else MIN_AUTO_FIGURE_PT) * invZoom
        if (origChord < minLen) return AdjustResult(figure, null)

        val pinR = min(basePinR, origChord * MAX_PIN_PULL_FRACTION)
        val minSpan = max(MIN_SURVIVING_LENGTH_PT * invZoom, origChord * 0.7)
        var sx = start.x
        var sy = start.y
        var ex = tip.x
        var ey = tip.y
        var startPinned = false
        var guide: ShapeSnapGuide? = null

        nearestPin(sx, sy, ctx.pins, pinR)?.let {
            sx = it.x; sy = it.y; startPinned = true
            guide = ShapeSnapGuide(sx, sy, ex, ey, "Pin", -1, "Pin:${it.x.toInt()},${it.y.toInt()}")
        }
        nearestPin(
            ex, ey, ctx.pins, pinR,
            excludeX = if (startPinned) sx else null,
            excludeY = if (startPinned) sy else null,
            excludeRadius = minSpan,
        )?.let {
            ex = it.x; ey = it.y
            guide = ShapeSnapGuide(sx, sy, ex, ey, "Pin", -1, "Pin:${it.x.toInt()},${it.y.toInt()}")
        }
        if (guide == null && ctx.snapToGrid && ctx.gridLattice.active) {
            val (gx0, gy0) = ctx.gridLattice.snap(sx, sy)
            val (gx1, gy1) = ctx.gridLattice.snap(ex, ey)
            if (hypot(gx0 - sx, gy0 - sy) <= pinR) {
                sx = gx0; sy = gy0
                guide = ShapeSnapGuide(sx, sy, ex, ey, "Grid", -1, "Grid")
            }
            if (hypot(gx1 - ex, gy1 - ey) <= pinR) {
                ex = gx1; ey = gy1
                guide = ShapeSnapGuide(sx, sy, ex, ey, "Grid", -1, "Grid")
            }
        }
        if (guide == null) return AdjustResult(figure, null)
        val newChord = hypot(ex - sx, ey - sy)
        val ratio = newChord / origChord
        if (newChord < minSpan || ratio < 0.7 || ratio > 1.4) return AdjustResult(figure, null)
        val dTheta = atan2(ey - sy, ex - sx) - atan2(tip.y - start.y, tip.x - start.x)
        val cosA = cos(dTheta)
        val sinA = sin(dTheta)
        val transformed = pts.map { p ->
            val dx = (p.x - start.x) * ratio
            val dy = (p.y - start.y) * ratio
            StrokePoint(sx + dx * cosA - dy * sinA, sy + dx * sinA + dy * cosA, p.width)
        }
        return AdjustResult(figure.copy(points = transformed), guide)
    }

    private fun snapLinear(figure: RecognisedFigure, ctx: PageContextSnap, basePinR: Double, invZoom: Double): AdjustResult {
        val widthPt = figure.points.first().width
        val (origStart, origEnd) = when {
            figure.kind == FigureKind.DOUBLE_ARROW && figure.points.size == 8 -> figure.points[1] to figure.points[4]
            figure.kind == FigureKind.ARROW && figure.points.size == 5 -> figure.points[0] to figure.points[1]
            else -> figure.points.first() to figure.points.last()
        }
        val origLen = hypot(origEnd.x - origStart.x, origEnd.y - origStart.y)
        val minLen = (if (ctx.isHold) MIN_HOLD_LINEAR_PT else MIN_AUTO_FIGURE_PT) * invZoom
        if (origLen < minLen) return AdjustResult(figure, null)

        val pinR = min(basePinR, origLen * MAX_PIN_PULL_FRACTION)
        val pinExitR = min(basePinR * PIN_EXIT_FACTOR, origLen * MAX_PIN_PULL_FRACTION)
        val minSurvivingLen = max(MIN_SURVIVING_LENGTH_PT * invZoom, origLen * MIN_SURVIVING_LENGTH_FRACTION)

        var sx = origStart.x
        var sy = origStart.y
        var ex = origEnd.x
        var ey = origEnd.y
        var startPinned = false
        var endPinned = false
        var guide: ShapeSnapGuide? = null

        nearestPinWithHysteresis(sx, sy, ctx.pins, pinR, pinExitR, ctx.activeSnapKey)?.let {
            sx = it.x; sy = it.y; startPinned = true
            guide = ShapeSnapGuide(sx, sy, ex, ey, "Pin", -1, pinKey(it), badgeX = sx, badgeY = sy)
        }
        nearestPinWithHysteresis(
            ex, ey, ctx.pins, pinR, pinExitR, ctx.activeSnapKey,
            excludeX = if (startPinned) sx else null,
            excludeY = if (startPinned) sy else null,
            excludeRadius = minSurvivingLen,
        )?.let {
            ex = it.x; ey = it.y; endPinned = true
            guide = ShapeSnapGuide(sx, sy, ex, ey, "Pin", -1, pinKey(it), badgeX = ex, badgeY = ey)
        }

        if (!(startPinned && endPinned)) {
            val pivotX = if (endPinned) ex else sx
            val pivotY = if (endPinned) ey else sy
            val moveX = if (endPinned) sx else ex
            val moveY = if (endPinned) sy else ey
            val dx = moveX - pivotX
            val dy = moveY - pivotY
            val len = hypot(dx, dy)
            if (len > EPS) {
                val curDeg = Math.toDegrees(atan2(dy, dx))
                findAngleSnap(curDeg, ctx.segments, ctx.activeSnapKey)?.let { (snappedDeg, reason, seg) ->
                    val rad = Math.toRadians(snappedDeg)
                    val nx = pivotX + len * cos(rad)
                    val ny = pivotY + len * sin(rad)
                    if (endPinned) { sx = nx; sy = ny } else { ex = nx; ey = ny }
                    // Anchor badge at the active endpoint of the drawn line instead of jumping onto `seg`.
                    guide = ShapeSnapGuide(
                        seg.x1, seg.y1, seg.x2, seg.y2, reason, snappedDeg.toInt(), reason,
                        badgeX = nx, badgeY = ny,
                    )
                }
            }
        }

        if (ctx.snapToGrid && ctx.gridLattice.active && guide?.label != "Parallel" && guide?.label != "Normal") {
            if (!startPinned) {
                val (gx, gy) = ctx.gridLattice.snap(sx, sy)
                if (hypot(gx - sx, gy - sy) <= pinR && hypot(ex - gx, ey - gy) >= minSurvivingLen) {
                    sx = gx; sy = gy
                    guide = ShapeSnapGuide(sx, sy, ex, ey, "Grid", -1, "Grid")
                }
            }
            if (!endPinned) {
                val (gx, gy) = ctx.gridLattice.snap(ex, ey)
                if (hypot(gx - ex, gy - ey) <= pinR && hypot(gx - sx, gy - sy) >= minSurvivingLen) {
                    ex = gx; ey = gy
                    guide = ShapeSnapGuide(sx, sy, ex, ey, "Grid", -1, "Grid")
                }
            }
        }

        if (guide == null) return AdjustResult(figure, null)
        // Hard anti-collapse guard: never let a context snap destroy or drastically shrink the stroke.
        if (hypot(ex - sx, ey - sy) < minSurvivingLen) return AdjustResult(figure, null)
        val rebuilt = rebuildLinear(figure.kind, StrokePoint(sx, sy, widthPt), StrokePoint(ex, ey, widthPt), widthPt)
        return AdjustResult(figure.copy(points = rebuilt), guide)
    }

    private fun rebuildLinear(kind: FigureKind, start: StrokePoint, end: StrokePoint, widthPt: Double): List<StrokePoint> {
        val shaft = hypot(end.x - start.x, end.y - start.y)
        val barbLen = (shaft * 0.22).coerceIn(8.0, 28.0)
        return when (kind) {
            FigureKind.DOUBLE_ARROW -> CurvedArrowRecognizer.buildStraightDoubleArrowPoints(start, end, barbLen, widthPt)
            FigureKind.ARROW -> {
                val angle = atan2(end.y - start.y, end.x - start.x)
                val (bA, bB) = CurvedArrowRecognizer.barbPair(end, angle, barbLen, widthPt)
                listOf(start, end, bA, end, bB)
            }
            else -> listOf(start, end)
        }
    }

    private fun snapCircle(
        figure: RecognisedFigure,
        ctx: PageContextSnap,
        pinR: Double,
        concentricR: Double,
        tangentR: Double,
        invZoom: Double,
    ): AdjustResult {
        val unique = if (figure.points.size > 3 && hypot(
                figure.points.first().x - figure.points.last().x,
                figure.points.first().y - figure.points.last().y,
            ) < 1e-2
        ) figure.points.dropLast(1) else figure.points
        if (unique.size < 4) return AdjustResult(figure, null)
        var cx = unique.sumOf { it.x } / unique.size
        var cy = unique.sumOf { it.y } / unique.size
        val origR = unique.sumOf { hypot(it.x - cx, it.y - cy) } / unique.size
        if (!ctx.isHold && 2.0 * origR < MIN_AUTO_FIGURE_PT * invZoom) return AdjustResult(figure, null)
        var r = origR
        var guide: ShapeSnapGuide? = null
        var shifted = false

        val bestCircle = ctx.circles.minByOrNull { hypot(it.cx - cx, it.cy - cy) }
        if (bestCircle != null && hypot(bestCircle.cx - cx, bestCircle.cy - cy) <= concentricR) {
            val dx = bestCircle.cx - cx
            val dy = bestCircle.cy - cy
            cx = bestCircle.cx; cy = bestCircle.cy
            shifted = true
            guide = ShapeSnapGuide(cx, cy, cx + r, cy, "Concentric", -1, "Concentric")
            if (ctx.segments.isEmpty()) {
                return AdjustResult(figure.copy(points = figure.points.map { it.copy(x = it.x + dx, y = it.y + dy) }), guide)
            }
        }

        if (!shifted && ctx.snapToGrid && ctx.gridLattice.active) {
            val (gx, gy) = ctx.gridLattice.snap(cx, cy)
            if (hypot(gx - cx, gy - cy) <= pinR) {
                cx = gx; cy = gy
                shifted = true
                guide = ShapeSnapGuide(cx, cy, cx + r, cy, "Grid", -1, "Grid")
            }
        }

        var bestSegDist = tangentR
        var bestTangent: Pair<Double, Pair<Double, Double>>? = null
        for (seg in ctx.segments) {
            val sdx = seg.x2 - seg.x1
            val sdy = seg.y2 - seg.y1
            val lenSq = sdx * sdx + sdy * sdy
            if (lenSq < EPS) continue
            val t = ((cx - seg.x1) * sdx + (cy - seg.y1) * sdy) / lenSq
            if (t !in -0.1..1.1) continue
            val fx = seg.x1 + t * sdx
            val fy = seg.y1 + t * sdy
            val d = hypot(cx - fx, cy - fy)
            val err = abs(d - r)
            if (d > EPS && err <= bestSegDist) {
                bestSegDist = err
                bestTangent = d to (fx to fy)
            }
        }
        bestTangent?.let { (newR, foot) ->
            if (newR >= max(8.0 * invZoom, origR * 0.6) && newR <= origR * 1.6) {
                r = newR
                guide = ShapeSnapGuide(cx, cy, foot.first, foot.second, "Tangent", -1, "Tangent")
            }
        }

        if (guide == null) return AdjustResult(figure, null)
        val widthPt = figure.points.first().width
        val steps = max(24, unique.size)
        val rebuilt = (0..steps).map { i ->
            val a = 2.0 * PI * i / steps
            StrokePoint(cx + r * cos(a), cy + r * sin(a), widthPt)
        }
        return AdjustResult(figure.copy(points = rebuilt), guide)
    }

    private fun snapRectangle(
        figure: RecognisedFigure,
        ctx: PageContextSnap,
        pinR: Double,
        alignR: Double,
        invZoom: Double,
    ): AdjustResult {
        if (figure.points.size != 5) return AdjustResult(figure, null)
        var minX = figure.points.minOf { it.x }
        var maxX = figure.points.maxOf { it.x }
        var minY = figure.points.minOf { it.y }
        var maxY = figure.points.maxOf { it.y }
        var cx = 0.5 * (minX + maxX)
        var cy = 0.5 * (minY + maxY)
        var w = maxX - minX
        var h = maxY - minY
        if (!ctx.isHold && hypot(w, h) < MIN_AUTO_FIGURE_PT * invZoom) return AdjustResult(figure, null)
        var guide: ShapeSnapGuide? = null

        var dx = 0.0
        var dy = 0.0
        var scaleX = 1.0
        var scaleY = 1.0
        for (box in ctx.boxes) {
            val bcx = 0.5 * (box.left + box.right)
            val bcy = 0.5 * (box.top + box.bottom)
            val bw = box.right - box.left
            val bh = box.bottom - box.top
            if (guide == null && abs(cx - bcx) <= alignR) {
                dx = bcx - cx; guide = ShapeSnapGuide(bcx, min(minY, box.top), bcx, max(maxY, box.bottom), "Aligned", -1, "AlignedX")
            } else if (guide == null && abs(cy - bcy) <= alignR) {
                dy = bcy - cy; guide = ShapeSnapGuide(min(minX, box.left), bcy, max(maxX, box.right), bcy, "Aligned", -1, "AlignedY")
            }
            if (bw > EPS && abs(w - bw) <= alignR && scaleX == 1.0 && bw / w.coerceAtLeast(EPS) >= 0.5) {
                scaleX = bw / w.coerceAtLeast(EPS)
                guide = guide ?: ShapeSnapGuide(minX, cy, maxX, cy, "Aligned", -1, "AlignedW")
            }
            if (bh > EPS && abs(h - bh) <= alignR && scaleY == 1.0 && bh / h.coerceAtLeast(EPS) >= 0.5) {
                scaleY = bh / h.coerceAtLeast(EPS)
                guide = guide ?: ShapeSnapGuide(cx, minY, cx, maxY, "Aligned", -1, "AlignedH")
            }
        }

        if (guide == null && ctx.snapToGrid && ctx.gridLattice.active) {
            val (gx0, gy0) = ctx.gridLattice.snap(minX, minY)
            if (hypot(gx0 - minX, gy0 - minY) <= pinR) {
                dx = gx0 - minX; dy = gy0 - minY
                guide = ShapeSnapGuide(gx0, gy0, maxX + dx, maxY + dy, "Grid", -1, "Grid")
            }
        }
        if (guide == null) return AdjustResult(figure, null)
        val transformed = figure.points.map { p ->
            StrokePoint(
                cx + dx + (p.x - cx) * scaleX,
                cy + dy + (p.y - cy) * scaleY,
                p.width,
            )
        }
        return AdjustResult(figure.copy(points = transformed), guide)
    }

    private fun pinKey(p: Vec2): String = "Pin:${p.x.toInt()},${p.y.toInt()}"

    private fun nearestPinWithHysteresis(
        x: Double,
        y: Double,
        pins: List<Vec2>,
        enterRadius: Double,
        exitRadius: Double,
        activeSnapKey: String?,
        excludeX: Double? = null,
        excludeY: Double? = null,
        excludeRadius: Double = 0.0,
    ): Vec2? {
        var best: Vec2? = null
        var bestD = Double.MAX_VALUE
        for (p in pins) {
            if (excludeX != null && excludeY != null && hypot(p.x - excludeX, p.y - excludeY) < excludeRadius) continue
            val limit = if (activeSnapKey == pinKey(p)) exitRadius else enterRadius
            val d = hypot(p.x - x, p.y - y)
            if (d <= limit && d < bestD) { bestD = d; best = p }
        }
        return best
    }

    private fun nearestPin(
        x: Double,
        y: Double,
        pins: List<Vec2>,
        radius: Double,
        excludeX: Double? = null,
        excludeY: Double? = null,
        excludeRadius: Double = 0.0,
    ): Vec2? = nearestPinWithHysteresis(x, y, pins, radius, radius, null, excludeX, excludeY, excludeRadius)

    private fun findAngleSnap(
        curDeg: Double,
        segments: List<ContextSegment>,
        activeSnapKey: String? = null,
    ): Triple<Double, String, ContextSegment>? {
        var bestDelta = Double.MAX_VALUE
        var best: Triple<Double, String, ContextSegment>? = null
        for (seg in segments) {
            if (hypot(seg.x2 - seg.x1, seg.y2 - seg.y1) < EPS) continue
            val segDeg = Math.toDegrees(atan2(seg.y2 - seg.y1, seg.x2 - seg.x1))
            val candidates = listOf(
                segDeg to "Parallel",
                (segDeg + 180.0) to "Parallel",
                (segDeg + 90.0) to "Normal",
                (segDeg - 90.0) to "Normal",
            )
            for ((cand, label) in candidates) {
                val limit = if (activeSnapKey == label) ANGLE_EXIT_DEG else ANGLE_ENTER_DEG
                val delta = abs(angleDeltaDeg(curDeg, cand))
                if (delta <= limit && delta < bestDelta) {
                    bestDelta = delta
                    best = Triple(cand, label, seg)
                }
            }
        }
        return best
    }

    private fun angleDeltaDeg(a: Double, b: Double): Double {
        var d = (a - b) % 360.0
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }
}
