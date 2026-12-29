package com.mobixournal.render

import com.mobixournal.design.ToolGlyph
import com.mobixournal.format.model.StrokePoint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One ranked hypothesis returned by [ShapeRecognizer.classifyAll] and [ShapeDwell.figureFor]. */
data class ShapeCandidate(
    val figure: RecognisedFigure?,
    val label: String,
    val error: Double,
    val glyph: ToolGlyph,
    val consumedPreviousCount: Int = 0,
) {
    val isKeepInk: Boolean get() = figure == null
}

/** Active candidate strip state shared by Android and Desktop shells (plus Surface Dial cycling). */
data class ActiveShapeCandidates(
    val candidates: List<ShapeCandidate>,
    val selectedIndex: Int = 0,
    val isHolding: Boolean = false,
) {
    val selected: ShapeCandidate? get() = candidates.getOrNull(selectedIndex)
    val geometricCount: Int get() = candidates.count { !it.isKeepInk }
    val shouldShowPill: Boolean
        get() = ShapeCandidates.shouldShowPill(candidates, isHolding)

    fun step(delta: Int): ActiveShapeCandidates {
        if (candidates.isEmpty()) return this
        val size = candidates.size
        val next = ((selectedIndex + delta) % size + size) % size
        return copy(selectedIndex = next)
    }
}

/**
 * Multi-hypothesis shape candidate ranker backing the live candidate pill and Surface Dial cycling.
 * Guarantees that when at least one geometric match exists, index `0` agrees with
 * [ShapeRecognizer.classify] and `"Keep ink"` is always appended as the last option.
 */
object ShapeCandidates {

    private const val MAX_GEOMETRIC = 4
    private const val EPS = 1e-6

    /**
     * Show the candidate pill only when genuine ambiguity exists (at least 2 geometric hypotheses)
     * or during a live multi-stroke hold preview — never for an unambiguous plain `Line`.
     */
    fun shouldShowPill(candidates: List<ShapeCandidate>, isHolding: Boolean): Boolean =
        candidates.count { !it.isKeepInk } >= 2 || (isHolding && candidates.any { it.consumedPreviousCount > 0 })

    fun classifyAll(
        points: List<StrokePoint>,
        widthPt: Double,
        sensitivity: Float = ShapeRecognizer.DEFAULT_SENSITIVITY,
        zoom: Float = 1.0f,
    ): List<ShapeCandidate> {
        if (points.size < 3) return emptyList()
        val top = ShapeRecognizer.classify(points, widthPt, sensitivity, zoom) ?: return emptyList()
        val context = RecognitionContext(sensitivity, zoom)
        val scale = context.scale
        val filtered = StrokeSmoothing.smooth(points)

        val primary = candidateFor(top, filtered, errorFor(top, filtered))
        val pool = ArrayList<ShapeCandidate>()

        addConicAlternatives(top, filtered, widthPt, scale, pool)
        addPolygonAlternatives(top, filtered, widthPt, context, pool)
        addOtherAlternatives(top, points, filtered, widthPt, context, pool)

        val seen = HashSet<String>().apply { add(primary.label) }
        val secondary = pool
            .filter { seen.add(it.label) }
            .sortedBy { it.error }
            .take(MAX_GEOMETRIC - 1)

        return buildList {
            add(primary)
            addAll(secondary)
            add(keepInkCandidate())
        }
    }

    fun keepInkCandidate(): ShapeCandidate = ShapeCandidate(
        figure = null,
        label = "Keep ink",
        error = Double.POSITIVE_INFINITY,
        glyph = ToolGlyph.PEN,
    )

    fun candidateFor(
        figure: RecognisedFigure,
        rawPoints: List<StrokePoint>,
        error: Double = errorFor(figure, rawPoints),
        consumedPreviousCount: Int = 0,
    ): ShapeCandidate {
        val (label, glyph) = labelAndGlyph(figure)
        return ShapeCandidate(figure, label, error, glyph, consumedPreviousCount)
    }

    fun labelAndGlyph(figure: RecognisedFigure): Pair<String, ToolGlyph> = when (figure.kind) {
        FigureKind.LINE -> "Line" to ToolGlyph.LINE
        FigureKind.ARROW -> "Arrow" to ToolGlyph.ARROW
        FigureKind.DOUBLE_ARROW -> "Double arrow" to ToolGlyph.DOUBLE_ARROW
        FigureKind.CURVED_ARROW -> "Curved arrow" to ToolGlyph.ARROW
        FigureKind.POLYLINE -> "Elbow" to ToolGlyph.LINE
        FigureKind.TRIANGLE -> "Triangle" to ToolGlyph.TRIANGLE
        FigureKind.RECTANGLE -> if (isSquare(figure.points)) "Square" to ToolGlyph.SQUARE else "Rectangle" to ToolGlyph.RECTANGLE
        FigureKind.POLYGON -> "Polygon" to ToolGlyph.POLYGON
        FigureKind.CIRCLE -> "Circle" to ToolGlyph.ELLIPSE
        FigureKind.ELLIPSE -> "Ellipse" to ToolGlyph.ELLIPSE
        FigureKind.ARC -> "Arc" to ToolGlyph.SPLINE
    }

    private fun addConicAlternatives(
        top: RecognisedFigure,
        filtered: List<StrokePoint>,
        widthPt: Double,
        scale: Double,
        out: MutableList<ShapeCandidate>,
    ) {
        if (top.kind == FigureKind.CIRCLE) {
            EllipseRecognizer.recognize(filtered, widthPt, scale)?.let { e ->
                if (e.kind == FigureKind.ELLIPSE) {
                    out += candidateFor(e, filtered, errorFor(e, filtered) + 0.01)
                }
            }
            if (out.none { it.label == "Ellipse" }) {
                val rect = boundingRect(filtered, widthPt)
                if (rect != null) out += ShapeCandidate(rect, "Rectangle", errorFor(rect, filtered) + 0.05, ToolGlyph.RECTANGLE)
            }
        } else if (top.kind == FigureKind.ELLIPSE) {
            val circle = meanCircle(top.points, widthPt)
            if (circle != null) {
                out += ShapeCandidate(circle, "Circle", errorFor(circle, filtered) + 0.01, ToolGlyph.ELLIPSE)
            }
            boundingRect(filtered, widthPt)?.let { rect ->
                out += ShapeCandidate(rect, "Rectangle", errorFor(rect, filtered) + 0.05, ToolGlyph.RECTANGLE)
            }
        }
    }

    private fun addPolygonAlternatives(
        top: RecognisedFigure,
        filtered: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext,
        out: MutableList<ShapeCandidate>,
    ) {
        val scale = context.scale
        if (top.kind == FigureKind.RECTANGLE) {
            if (isSquare(top.points)) {
                unSquaredRect(filtered, widthPt)?.let { rect ->
                    out += ShapeCandidate(rect, "Rectangle", errorFor(rect, filtered) + 0.005, ToolGlyph.RECTANGLE)
                }
            }
            val cornerRings = PolygonCorners.rings(filtered, minEpsilonPt = context.minSize(1.5), scale = scale)
            for (ring in cornerRings) {
                val segments = ShapeRecognizer.segmentsOfInternal(ring.points, ring.breaks, ring.sides)
                val general = ShapePolygonFit.generalPolygon(segments, widthPt, scale) ?: continue
                val poly = RecognisedFigure(FigureKind.POLYGON, general)
                out += ShapeCandidate(poly, "Polygon", errorFor(poly, filtered) + 0.02, ToolGlyph.POLYGON)
                break
            }
        } else if (top.kind == FigureKind.POLYGON) {
            EllipseRecognizer.recognize(filtered, widthPt, scale)?.let { e ->
                out += candidateFor(e, filtered, errorFor(e, filtered) + 0.015)
            }
        } else if (top.kind == FigureKind.TRIANGLE) {
            val cornerRings = PolygonCorners.rings(filtered, minEpsilonPt = context.minSize(1.5), scale = scale)
            for (ring in cornerRings) {
                if (ring.sides >= 4) {
                    val segments = ShapeRecognizer.segmentsOfInternal(ring.points, ring.breaks, ring.sides)
                    val general = ShapePolygonFit.generalPolygon(segments, widthPt, scale) ?: continue
                    val poly = RecognisedFigure(FigureKind.POLYGON, general)
                    out += ShapeCandidate(poly, "Polygon", errorFor(poly, filtered) + 0.025, ToolGlyph.POLYGON)
                    break
                }
            }
        }
    }

    private fun addOtherAlternatives(
        top: RecognisedFigure,
        raw: List<StrokePoint>,
        filtered: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext,
        out: MutableList<ShapeCandidate>,
    ) {
        val scale = context.scale
        if (top.kind != FigureKind.ARC) {
            ArcRecognizer.recognize(filtered, widthPt, scale, minChordPt = context.minSize(60.0))?.let { pts ->
                val arc = RecognisedFigure(FigureKind.ARC, pts)
                out += candidateFor(arc, filtered, errorFor(arc, filtered) + 0.02)
            }
        }
        if (top.kind == FigureKind.CURVED_ARROW) {
            ArrowRecognizer.recognize(raw, widthPt, scale, minShaftPt = context.minSize(60.0))?.let { pts ->
                val arr = RecognisedFigure(FigureKind.ARROW, pts)
                out += candidateFor(arr, raw, errorFor(arr, raw) + 0.04)
            }
        }
        if (top.kind == FigureKind.POLYLINE) {
            val line = RecognisedFigure(FigureKind.LINE, listOf(raw.first().copy(width = widthPt), raw.last().copy(width = widthPt)))
            out += candidateFor(line, filtered, errorFor(line, filtered) + 0.05)
        }
    }

    private fun isSquare(pts: List<StrokePoint>): Boolean {
        if (pts.size != 5) return false
        val w = hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y)
        val h = hypot(pts[2].x - pts[1].x, pts[2].y - pts[1].y)
        val lo = min(w, h)
        val hi = max(w, h)
        return lo > EPS && hi / lo <= 1.07
    }

    private fun unSquaredRect(points: List<StrokePoint>, widthPt: Double): RecognisedFigure? {
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }
        if (maxX - minX < EPS || maxY - minY < EPS) return null
        val p0 = StrokePoint(minX, minY, widthPt)
        val p1 = StrokePoint(maxX, minY, widthPt)
        val p2 = StrokePoint(maxX, maxY, widthPt)
        val p3 = StrokePoint(minX, maxY, widthPt)
        return RecognisedFigure(FigureKind.RECTANGLE, listOf(p0, p1, p2, p3, p0))
    }

    private fun boundingRect(points: List<StrokePoint>, widthPt: Double): RecognisedFigure? =
        unSquaredRect(points, widthPt)

    private fun meanCircle(pts: List<StrokePoint>, widthPt: Double): RecognisedFigure? {
        val unique = if (pts.size > 3 && hypot(pts.first().x - pts.last().x, pts.first().y - pts.last().y) < 1e-2) {
            pts.dropLast(1)
        } else pts
        if (unique.size < 4) return null
        val cx = unique.sumOf { it.x } / unique.size
        val cy = unique.sumOf { it.y } / unique.size
        val r = unique.sumOf { hypot(it.x - cx, it.y - cy) } / unique.size
        if (r < EPS) return null
        val steps = 48
        val circle = (0..steps).map { i ->
            val a = 2.0 * Math.PI * i / steps
            StrokePoint(cx + r * cos(a), cy + r * sin(a), widthPt)
        }
        return RecognisedFigure(FigureKind.CIRCLE, circle)
    }

    private fun errorFor(figure: RecognisedFigure, samples: List<StrokePoint>): Double {
        val outline = figure.points
        if (outline.size < 2 || samples.isEmpty()) return 0.0
        val diag = hypot(
            outline.maxOf { it.x } - outline.minOf { it.x },
            outline.maxOf { it.y } - outline.minOf { it.y },
        )
        if (diag < EPS) return 0.0
        var sum = 0.0
        for (p in samples) {
            var best = Double.MAX_VALUE
            for (i in 0 until outline.size - 1) {
                val a = outline[i]
                val b = outline[i + 1]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val lenSq = dx * dx + dy * dy
                val t = if (lenSq < EPS) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
                val d = hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
                if (d < best) best = d
            }
            sum += best
        }
        return (sum / samples.size) / diag
    }
}
