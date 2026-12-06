package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Result of composing one or more preceding strokes with the current stroke into a closed polygon. */
data class MultiStrokePolygonMatch(
    val consumedPreviousCount: Int,
    val figure: RecognisedFigure,
)

/**
 * Multi-stroke polygon composer: merges 2..8 consecutive pen strokes (individual lines or open
 * polylines such as L/U bends) whose endpoints meet cleanly into a closed `TRIANGLE`, `RECTANGLE`,
 * or general `POLYGON` (`3..8` vertices).
 */
internal object MultiStrokePolygon {

    private const val MAX_PREVIOUS_STROKES = 7
    private const val MIN_POLYGON_DIAGONAL_PT = 45.0
    private const val MIN_JOIN_PT = 12.0
    private const val JOIN_FRACTION = 0.14
    private const val MIN_STROKE_FRACTION = 0.08
    private const val MIN_OPEN_SPAN_FRACTION = 0.30
    private const val POLYLINE_EPS_FRACTION = 0.032
    private const val LINE_MAX_DET_POLY = 0.035
    private const val MAX_INTERIOR_BEND_DEG = 152.0
    private const val COLLINEAR_SEAM_DEG = 168.0
    private const val MIN_CORNER_DEG = 12.0
    private const val MIN_EDGE_FRACTION = 0.05
    private const val MIN_AREA_RATIO = 0.15
    private const val RECTANGLE_ANGLE_TOL_DEG = 15.0
    private const val AXIS_ALIGN_TOL_DEG = 8.0
    private const val EPS = 1e-6

    fun tryPolygon(
        previousElements: List<Element>,
        current: List<StrokePoint>,
        widthPt: Double,
        color: Int,
        lineStyle: LineStyle,
        context: RecognitionContext = RecognitionContext(),
    ): MultiStrokePolygonMatch? {
        if (current.size < 2 || previousElements.isEmpty()) return null
        val eligible = trailingPenStrokes(previousElements, color, lineStyle)
        if (eligible.isEmpty()) return null
        for (k in 1..eligible.size) {
            val candidate = eligible.takeLast(k).map { it.points } + listOf(current)
            val fig = matchClosedPolygon(candidate, widthPt, context) ?: continue
            return MultiStrokePolygonMatch(consumedPreviousCount = k, figure = fig)
        }
        return null
    }

    private fun trailingPenStrokes(
        elements: List<Element>,
        color: Int,
        lineStyle: LineStyle,
    ): List<Stroke> {
        val collected = ArrayList<Stroke>(MAX_PREVIOUS_STROKES)
        for (i in elements.lastIndex downTo 0) {
            val s = elements[i] as? Stroke ?: break
            if (s.tool != Tool.PEN || s.color != color || s.lineStyle != lineStyle || s.points.size < 2) {
                break
            }
            collected += s
            if (collected.size >= MAX_PREVIOUS_STROKES) break
        }
        collected.reverse()
        return collected
    }

    private fun matchClosedPolygon(
        strokes: List<List<StrokePoint>>,
        widthPt: Double,
        context: RecognitionContext,
    ): RecognisedFigure? {
        val (w, h, diagonal) = combinedBounds(strokes)
        if (w <= 0.0 || h <= 0.0 || diagonal < context.minSize(MIN_POLYGON_DIAGONAL_PT)) return null
        val scale = context.scale
        val joinTol = maxOf(context.minSize(MIN_JOIN_PT), diagonal * JOIN_FRACTION * scale)

        val polylines = ArrayList<List<StrokePoint>>(strokes.size)
        for (pts in strokes) {
            polylines += toOpenPolyline(pts, diagonal, scale) ?: return null
        }
        val ordered = chainOpenPolylines(polylines, joinTol) ?: return null
        val corners = cleanCorners(buildRawCorners(ordered), diagonal)
        if (corners.size !in 3..8) return null
        if (!validPolygonGeometry(corners, diagonal, w * h)) return null
        return classifyPolygon(corners, widthPt, scale)
    }

    private fun combinedBounds(strokes: List<List<StrokePoint>>): Triple<Double, Double, Double> {
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (pts in strokes) {
            for (p in pts) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        val w = (maxX - minX).coerceAtLeast(0.0)
        val h = (maxY - minY).coerceAtLeast(0.0)
        return Triple(w, h, hypot(w, h))
    }

    private fun toOpenPolyline(
        pts: List<StrokePoint>,
        overallDiag: Double,
        scale: Double,
    ): List<StrokePoint>? {
        val strokeDiag = boundingDiagonal(pts)
        val span = dist(pts.first(), pts.last())
        if (strokeDiag < overallDiag * MIN_STROKE_FRACTION) return null
        if (span < strokeDiag * MIN_OPEN_SPAN_FRACTION) return null
        if (pts.size == 2) return pts

        val eps = maxOf(2.0, overallDiag * POLYLINE_EPS_FRACTION * scale)
        // Drop near-collinear breaks that RDP can emit along a flat middle edge parallel to the endpoint chord.
        val breaks = dropCollinearOpen(pts, rdpIndices(pts, eps))
        if (breaks.size !in 2..4) return null
        val inertia = Inertia()
        for (i in 0 until breaks.lastIndex) {
            val a = breaks[i]
            val b = breaks[i + 1]
            if (b - a >= 2) {
                inertia.calc(pts, a, b)
                if (inertia.det >= LINE_MAX_DET_POLY * scale) return null
            }
        }
        for (i in 1 until breaks.lastIndex) {
            val angle = interiorAngleDeg(pts[breaks[i - 1]], pts[breaks[i]], pts[breaks[i + 1]])
            if (angle > MAX_INTERIOR_BEND_DEG) return null
        }
        return breaks.map { pts[it] }
    }

    private fun dropCollinearOpen(points: List<StrokePoint>, raw: List<Int>): List<Int> {
        if (raw.size <= 2) return raw
        val kept = raw.toMutableList()
        var changed = true
        while (changed && kept.size > 2) {
            changed = false
            for (i in 1 until kept.lastIndex) {
                if (interiorAngleDeg(points[kept[i - 1]], points[kept[i]], points[kept[i + 1]]) > COLLINEAR_SEAM_DEG) {
                    kept.removeAt(i)
                    changed = true
                    break
                }
            }
        }
        return kept
    }

    private fun chainOpenPolylines(
        polylines: List<List<StrokePoint>>,
        joinTol: Double,
    ): List<List<StrokePoint>>? {
        val used = BooleanArray(polylines.size)
        val ordered = ArrayList<List<StrokePoint>>(polylines.size)
        ordered += polylines.last()
        used[polylines.lastIndex] = true

        while (ordered.size < polylines.size) {
            val tail = ordered.last().last()
            var bestIdx = -1
            var bestDist = joinTol
            var reverseBest = false
            for (i in polylines.indices) {
                if (used[i]) continue
                val dFirst = dist(tail, polylines[i].first())
                val dLast = dist(tail, polylines[i].last())
                if (dFirst <= bestDist) {
                    bestDist = dFirst
                    bestIdx = i
                    reverseBest = false
                }
                if (dLast <= bestDist) {
                    bestDist = dLast
                    bestIdx = i
                    reverseBest = true
                }
            }
            if (bestIdx < 0) return null
            used[bestIdx] = true
            ordered += if (reverseBest) polylines[bestIdx].asReversed() else polylines[bestIdx]
        }

        if (dist(ordered.last().last(), ordered.first().first()) > joinTol) return null
        return ordered
    }

    private fun buildRawCorners(ordered: List<List<StrokePoint>>): MutableList<StrokePoint> {
        val raw = ArrayList<StrokePoint>()
        val n = ordered.size
        for (i in 0 until n) {
            val cur = ordered[i]
            for (j in 1 until cur.lastIndex) raw += cur[j]
            val a = cur.last()
            val b = ordered[(i + 1) % n].first()
            raw += StrokePoint(0.5 * (a.x + b.x), 0.5 * (a.y + b.y), a.width)
        }
        return raw
    }

    private fun cleanCorners(ring: MutableList<StrokePoint>, diagonal: Double): List<StrokePoint> {
        val minEdge = diagonal * MIN_EDGE_FRACTION
        var changed = true
        while (changed && ring.size > 3) {
            changed = false
            for (i in ring.indices) {
                val n = ring.size
                val prev = ring[(i - 1 + n) % n]
                val curr = ring[i]
                val next = ring[(i + 1) % n]
                if (interiorAngleDeg(prev, curr, next) > COLLINEAR_SEAM_DEG) {
                    ring.removeAt(i)
                    changed = true
                    break
                }
            }
            if (changed || ring.size <= 3) continue
            for (i in ring.indices) {
                val n = ring.size
                val j = (i + 1) % n
                if (dist(ring[i], ring[j]) < minEdge) {
                    val angI = interiorAngleDeg(ring[(i - 1 + n) % n], ring[i], ring[j])
                    val angJ = interiorAngleDeg(ring[i], ring[j], ring[(j + 1) % n])
                    ring.removeAt(if (angI > angJ) i else j)
                    changed = true
                    break
                }
            }
        }
        return ring
    }

    private fun validPolygonGeometry(
        corners: List<StrokePoint>,
        diagonal: Double,
        bboxArea: Double,
    ): Boolean {
        val n = corners.size
        val minEdge = diagonal * MIN_EDGE_FRACTION
        for (i in 0 until n) {
            val prev = corners[(i - 1 + n) % n]
            val curr = corners[i]
            val next = corners[(i + 1) % n]
            if (dist(curr, next) < minEdge) return false
            if (interiorAngleDeg(prev, curr, next) < MIN_CORNER_DEG) return false
        }
        for (i in 0 until n) {
            val a1 = corners[i]
            val a2 = corners[(i + 1) % n]
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue
                if (segmentsIntersect(a1, a2, corners[j], corners[(j + 1) % n])) return false
            }
        }
        return abs(signedArea(corners)) / bboxArea >= MIN_AREA_RATIO
    }

    private fun classifyPolygon(
        corners: List<StrokePoint>,
        widthPt: Double,
        scale: Double,
    ): RecognisedFigure {
        val sized = corners.map { it.copy(width = widthPt) }
        if (sized.size == 3) {
            return RecognisedFigure(FigureKind.TRIANGLE, sized + sized.first())
        }
        if (sized.size == 4) {
            val tol = RECTANGLE_ANGLE_TOL_DEG * scale
            val allRight = (0 until 4).all { i ->
                abs(interiorAngleDeg(sized[(i + 3) % 4], sized[i], sized[(i + 1) % 4]) - 90.0) <= tol
            }
            if (allRight) {
                return RecognisedFigure(FigureKind.RECTANGLE, squareUpRectangle(sized, widthPt))
            }
        }
        return RecognisedFigure(FigureKind.POLYGON, sized + sized.first())
    }

    private fun squareUpRectangle(corners: List<StrokePoint>, widthPt: Double): List<StrokePoint> {
        val cx = corners.sumOf { it.x } / 4.0
        val cy = corners.sumOf { it.y } / 4.0
        val e0x = corners[1].x - corners[0].x
        val e0y = corners[1].y - corners[0].y
        val e1x = corners[2].x - corners[1].x
        val e1y = corners[2].y - corners[1].y
        val e2x = corners[3].x - corners[2].x
        val e2y = corners[3].y - corners[2].y
        val e3x = corners[0].x - corners[3].x
        val e3y = corners[0].y - corners[3].y

        val baseLen = hypot(e0x, e0y).coerceAtLeast(EPS)
        val u0x = e0x / baseLen
        val u0y = e0y / baseLen
        val turnSign = if (e1x * (-u0y) + e1y * u0x >= 0.0) 1.0 else -1.0

        var sumCos = 0.0
        var sumSin = 0.0
        val ex = doubleArrayOf(e0x, e1x, e2x, e3x)
        val ey = doubleArrayOf(e0y, e1y, e2y, e3y)
        for (i in 0 until 4) {
            val len = hypot(ex[i], ey[i]).coerceAtLeast(EPS)
            val ang = atan2(ey[i] / len, ex[i] / len) - i * turnSign * (PI / 2.0)
            sumCos += cos(ang)
            sumSin += sin(ang)
        }
        var theta = atan2(sumSin, sumCos)
        val axisTolRad = Math.toRadians(AXIS_ALIGN_TOL_DEG)
        theta = snapAxisAngle(theta, axisTolRad)

        val ux = cos(theta)
        val uy = sin(theta)
        val vx = -turnSign * uy
        val vy = turnSign * ux
        val halfW = 0.25 * (hypot(e0x, e0y) + hypot(e2x, e2y))
        val halfH = 0.25 * (hypot(e1x, e1y) + hypot(e3x, e3y))

        val p0 = StrokePoint(cx - halfW * ux - halfH * vx, cy - halfW * uy - halfH * vy, widthPt)
        val p1 = StrokePoint(cx + halfW * ux - halfH * vx, cy + halfW * uy - halfH * vy, widthPt)
        val p2 = StrokePoint(cx + halfW * ux + halfH * vx, cy + halfW * uy + halfH * vy, widthPt)
        val p3 = StrokePoint(cx - halfW * ux + halfH * vx, cy - halfW * uy + halfH * vy, widthPt)
        return listOf(p0, p1, p2, p3, p0)
    }

    private fun snapAxisAngle(theta: Double, tolRad: Double): Double {
        val targets = doubleArrayOf(0.0, PI / 2.0, -PI / 2.0, PI, -PI)
        for (target in targets) {
            if (abs(theta - target) <= tolRad) return target
        }
        return theta
    }

    private fun rdpIndices(points: List<StrokePoint>, epsilon: Double): List<Int> {
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeLast()
            if (end <= start + 1) continue
            var farthest = -1
            var maxDist = epsilon
            for (i in start + 1 until end) {
                val d = perpendicularDistance(points[i], points[start], points[end])
                if (d > maxDist) {
                    maxDist = d
                    farthest = i
                }
            }
            if (farthest > 0) {
                keep[farthest] = true
                stack.addLast(start to farthest)
                stack.addLast(farthest to end)
            }
        }
        return keep.indices.filter { keep[it] }
    }

    private fun perpendicularDistance(p: StrokePoint, a: StrokePoint, b: StrokePoint): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0.0) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    private fun boundingDiagonal(points: List<StrokePoint>): Double {
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (p in points) {
            minX = min(minX, p.x)
            maxX = max(maxX, p.x)
            minY = min(minY, p.y)
            maxY = max(maxY, p.y)
        }
        return hypot((maxX - minX).coerceAtLeast(0.0), (maxY - minY).coerceAtLeast(0.0))
    }

    private fun interiorAngleDeg(from: StrokePoint, vertex: StrokePoint, to: StrokePoint): Double {
        val a = atan2(from.y - vertex.y, from.x - vertex.x)
        val b = atan2(to.y - vertex.y, to.x - vertex.x)
        val deg = Math.toDegrees(abs(a - b))
        return if (deg > 180.0) 360.0 - deg else deg
    }

    private fun signedArea(corners: List<StrokePoint>): Double {
        var sum = 0.0
        val n = corners.size
        for (i in 0 until n) {
            val a = corners[i]
            val b = corners[(i + 1) % n]
            sum += a.x * b.y - b.x * a.y
        }
        return 0.5 * sum
    }

    private fun segmentsIntersect(
        a1: StrokePoint,
        a2: StrokePoint,
        b1: StrokePoint,
        b2: StrokePoint,
    ): Boolean {
        val d1 = cross(b1, b2, a1)
        val d2 = cross(b1, b2, a2)
        val d3 = cross(a1, a2, b1)
        val d4 = cross(a1, a2, b2)
        return ((d1 > EPS && d2 < -EPS) || (d1 < -EPS && d2 > EPS)) &&
            ((d3 > EPS && d4 < -EPS) || (d3 < -EPS && d4 > EPS))
    }

    private fun cross(o: StrokePoint, a: StrokePoint, b: StrokePoint): Double =
        (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun dist(a: StrokePoint, b: StrokePoint): Double = hypot(a.x - b.x, a.y - b.y)
}
