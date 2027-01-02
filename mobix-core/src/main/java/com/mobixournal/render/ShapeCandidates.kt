package com.mobixournal.render

import com.mobixournal.design.ToolGlyph
import com.mobixournal.format.model.StrokePoint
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
 * Unified error-scored multi-hypothesis shape classifier backing both [ShapeRecognizer.classify]
 * and the live candidate pill / Surface Dial cycling.
 *
 * Guarantees by construction that index `0` equals [ShapeRecognizer.classify] and `"Keep ink"` is
 * always appended as the last option.
 */
object ShapeCandidates {

    private const val MAX_GEOMETRIC = 4
    private const val EPS = 1e-6
    private const val MARGIN_ABS = 0.045
    private const val MARGIN_REL = 2.2
    private const val MARGIN_REL_FLOOR = 0.015
    private const val ELLIPSE_TO_CIRCLE_MAX_RATIO = 1.35
    private const val SHORT_LINE_MAX_SPAN_PT = 80.0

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
        minLinePt: Double = ShapeRecognizer.MIN_LINE_SIZE_PT,
        calibration: ShapeCalibration = ShapeCalibration.EMPTY,
    ): List<ShapeCandidate> {
        if (points.size < 3) return emptyList()
        val context = RecognitionContext(sensitivity, zoom, calibration)
        val span = ShapeRecognizer.diagonal(points)
        if (span < context.minSize(minLinePt)) return emptyList()

        val filtered = StrokeSmoothing.smooth(points)
        val breaks = IntArray(ShapeRecognizer.MAX_POLYGON_SIDES + 1)
        val fits = MutableList(ShapeRecognizer.MAX_POLYGON_SIDES) { Inertia() }
        val lineScale = context.scaleFor(FigureKind.LINE)
        val count = ShapePolygonFit.findPolygonal(
            filtered, 0, filtered.size - 1, ShapeRecognizer.MAX_POLYGON_SIDES, breaks, fits, 0, context.scale,
        )
        val isStrictLine = count == 1 && fits[0].det < ShapeRecognizer.LINE_MAX_DET * lineScale
        val isShortLine = !isStrictLine &&
            span < context.minSize(SHORT_LINE_MAX_SPAN_PT) &&
            ShapePolygonFit.isStraightShortLine(filtered, minLinePt, context, lineScale)
        if (isStrictLine || isShortLine) {
            val seg = if (isStrictLine) {
                ShapeRecognizer.segmentsOfInternal(filtered, breaks, count).single()
            } else {
                ShapeRecognizer.segmentsOfInternal(filtered, intArrayOf(0, filtered.lastIndex), 1).single()
            }
            val line = ShapeRegularity.refine(
                RecognisedFigure(FigureKind.LINE, ShapePolygonFit.line(seg, filtered, widthPt)),
            )
            return listOf(candidateFor(line, filtered, errorFor(line, filtered)), keepInkCandidate())
        }
        if (span < context.minSize(ShapeRecognizer.MIN_OTHER_FIGURE_SIZE_PT)) return emptyList()

        val closedPool = ArrayList<ShapeCandidate>()
        val openPool = ArrayList<ShapeCandidate>()
        collectClosedCandidates(filtered, widthPt, count, breaks, fits, context, closedPool)
        collectOpenCandidates(points, filtered, widthPt, context, openPool)

        val ordered = rankAndMergePools(closedPool, openPool, filtered, widthPt)
        if (ordered.isEmpty()) return emptyList()

        val primary = ordered.first()
        val limit = max(primary.error + MARGIN_ABS, primary.error * MARGIN_REL + MARGIN_REL_FLOOR)
        val seen = HashSet<String>().apply { add(primary.label) }
        val secondary = ordered.drop(1)
            .filter { it.error <= limit && seen.add(it.label) }
            .take(MAX_GEOMETRIC - 1)

        return buildList {
            add(primary)
            addAll(secondary)
            add(keepInkCandidate())
        }
    }

    private fun collectClosedCandidates(
        filtered: List<StrokePoint>,
        widthPt: Double,
        fitCount: Int,
        breaks: IntArray,
        fits: MutableList<Inertia>,
        context: RecognitionContext,
        out: MutableList<ShapeCandidate>,
    ) {
        val triScale = context.scaleFor(FigureKind.TRIANGLE)
        val rectScale = context.scaleFor(FigureKind.RECTANGLE)
        val polyScale = context.scaleFor(FigureKind.POLYGON)
        val circleScale = context.scaleFor(FigureKind.CIRCLE)
        val ellipseScale = context.scaleFor(FigureKind.ELLIPSE)

        var strictFound = false
        if (fitCount > 0) {
            ShapePolygonFit.optimizePolygonal(filtered, fitCount, breaks, fits)
            val segments = ShapeRecognizer.segmentsOfInternal(filtered, breaks, fitCount)
            for (fig in ShapeRecognizer.strictPolygonCandidates(filtered, widthPt, segments, triScale, rectScale)) {
                val refined = ShapeRegularity.refine(fig)
                out += scored(refined, filtered)
                strictFound = true
            }
        }
        val cornerRings = PolygonCorners.rings(filtered, minEpsilonPt = context.minSize(1.5), scale = context.scale)
        for (ring in cornerRings) {
            val segments = ShapeRecognizer.segmentsOfInternal(ring.points, ring.breaks, ring.sides)
            for (fig in ShapeRecognizer.strictPolygonCandidates(ring.points, widthPt, segments, triScale, rectScale)) {
                val refined = ShapeRegularity.refine(fig)
                out += scored(refined, ring.points)
                strictFound = true
            }
        }
        // Only admit general N-gon if no strict polygon was found (or as a competitive sibling).
        var bestPoly: ShapeCandidate? = null
        for (ring in cornerRings) {
            val segments = ShapeRecognizer.segmentsOfInternal(ring.points, ring.breaks, ring.sides)
            val generalRing = ShapePolygonFit.generalPolygon(segments, widthPt, polyScale) ?: continue
            if (ShapeRecognizer.agreement(ring.points, generalRing, polyScale) == null) continue
            val cand = scored(RecognisedFigure(FigureKind.POLYGON, generalRing), ring.points)
            if (bestPoly == null || cand.error < bestPoly.error) bestPoly = cand
        }
        if (bestPoly != null) out += bestPoly

        // When a strict polygon already matched cleanly, still evaluate conics so a rounded
        // rectangle or circle won't lose if the conic fits substantially better.
        CircleRecognizer.recognize(filtered, widthPt, circleScale)?.let { pts ->
            out += scored(RecognisedFigure(FigureKind.CIRCLE, pts), filtered)
        }
        EllipseRecognizer.recognize(filtered, widthPt, ellipseScale)?.let { fig ->
            out += scored(fig, filtered)
        }
        if (strictFound) {
            // Keep closed candidates strictly scoped; any polygon/conic already present competes cleanly.
            return
        }
    }

    private fun collectOpenCandidates(
        raw: List<StrokePoint>,
        filtered: List<StrokePoint>,
        widthPt: Double,
        context: RecognitionContext,
        out: MutableList<ShapeCandidate>,
    ) {
        ArrowRecognizer.recognize(raw, widthPt, context.scaleFor(FigureKind.ARROW), minShaftPt = context.minSize(60.0))
            ?.let { out += scored(RecognisedFigure(FigureKind.ARROW, it), raw) }
        CurvedArrowRecognizer.recognizeDoubleStraight(
            raw, widthPt, context.scaleFor(FigureKind.DOUBLE_ARROW), minShaftPt = context.minSize(60.0),
        )?.let { out += scored(it, raw) }
        CurvedArrowRecognizer.recognizeCurvedDouble(
            raw, widthPt, context.scaleFor(FigureKind.DOUBLE_ARROW), minChordPt = context.minSize(60.0),
        )?.let { out += scored(it, raw) }
        CurvedArrowRecognizer.recognizeCurved(
            raw, widthPt, context.scaleFor(FigureKind.CURVED_ARROW), minChordPt = context.minSize(60.0),
        )?.let { out += scored(it, raw) }
        ArcRecognizer.recognize(filtered, widthPt, context.scaleFor(FigureKind.ARC), minChordPt = context.minSize(60.0))
            ?.let { out += scored(RecognisedFigure(FigureKind.ARC, it), filtered) }
        OpenPolylineRecognizer.recognize(
            filtered, widthPt, context.scaleFor(FigureKind.POLYLINE), minLegPt = context.minSize(40.0),
        )?.let { out += scored(it, filtered) }
    }

    private fun rankAndMergePools(
        closedPool: List<ShapeCandidate>,
        openPool: List<ShapeCandidate>,
        filtered: List<StrokePoint>,
        widthPt: Double,
    ): List<ShapeCandidate> {
        val strictClosed = closedPool.filter { it.figure?.kind != FigureKind.POLYGON }
        val sortedClosed = closedPool.sortedBy { it.error }
        val sortedOpen = openPool.sortedBy { it.error }

        val merged = when {
            strictClosed.isNotEmpty() -> {
                // Compare ALL closed figures (strict polygons, general N-gon, circle, ellipse) by
                // Occam-penalized outline error so a crisp pentagon/hexagon is never overwritten by a circle.
                val bestClosed = sortedClosed.first()
                val othersClosed = sortedClosed.drop(1)
                val arrowOverrides = sortedOpen.filter {
                    val k = it.figure?.kind
                    k == FigureKind.ARROW || k == FigureKind.DOUBLE_ARROW || k == FigureKind.CURVED_ARROW
                }
                if (arrowOverrides.isNotEmpty() && arrowOverrides.first().error + 0.005 < bestClosed.error) {
                    arrowOverrides + bestClosed + othersClosed
                } else {
                    listOf(bestClosed) + othersClosed
                }
            }
            sortedClosed.isNotEmpty() -> {
                // Only a general N-gon matched in the closed bucket; let open primitives compete fairly.
                (sortedClosed + sortedOpen).sortedBy { it.error }
            }
            else -> sortedOpen
        }.toMutableList()

        val top = merged.firstOrNull()?.figure ?: return emptyList()
        addSiblingAlternatives(top, filtered, widthPt, merged)
        return merged.sortedBy { it.error }.let { list ->
            // Guarantee primary stays at index 0 after injecting sibling hints.
            val topCand = merged.first()
            listOf(topCand) + list.filter { it !== topCand }
        }
    }

    private fun addSiblingAlternatives(
        top: RecognisedFigure,
        filtered: List<StrokePoint>,
        widthPt: Double,
        out: MutableList<ShapeCandidate>,
    ) {
        if (top.kind == FigureKind.RECTANGLE && isSquare(top.points) && out.none { it.label == "Rectangle" }) {
            unSquaredRect(filtered, widthPt)?.let { rect ->
                out += ShapeCandidate(rect, "Rectangle", errorFor(rect, filtered) + 0.005, ToolGlyph.RECTANGLE)
            }
        }
        if (top.kind == FigureKind.ELLIPSE && out.none { it.label == "Circle" }) {
            val ratio = axisRatio(top.points)
            if (ratio <= ELLIPSE_TO_CIRCLE_MAX_RATIO) {
                meanCircle(top.points, widthPt)?.let { circle ->
                    out += ShapeCandidate(circle, "Circle", errorFor(circle, filtered) + 0.008, ToolGlyph.ELLIPSE)
                }
            }
        }
        if (top.kind == FigureKind.POLYLINE && out.none { it.label == "Line" }) {
            val line = RecognisedFigure(
                FigureKind.LINE,
                listOf(filtered.first().copy(width = widthPt), filtered.last().copy(width = widthPt)),
            )
            out += scored(line, filtered)
        }
    }

    private fun scored(figure: RecognisedFigure, samples: List<StrokePoint>): ShapeCandidate =
        candidateFor(figure, samples, errorFor(figure, samples) + occamPenalty(figure))

    private fun occamPenalty(figure: RecognisedFigure): Double = when (figure.kind) {
        FigureKind.LINE -> 0.000
        FigureKind.CIRCLE -> 0.000
        FigureKind.RECTANGLE -> if (isSquare(figure.points)) 0.002 else 0.004
        FigureKind.TRIANGLE -> 0.004
        FigureKind.ARROW -> 0.002
        FigureKind.DOUBLE_ARROW -> 0.002
        FigureKind.ARC -> 0.003
        FigureKind.CURVED_ARROW -> 0.004
        FigureKind.POLYLINE -> 0.006
        FigureKind.ELLIPSE -> 0.005
        FigureKind.POLYGON -> 0.002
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

    private fun isSquare(pts: List<StrokePoint>): Boolean {
        if (pts.size != 5) return false
        val w = hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y)
        val h = hypot(pts[2].x - pts[1].x, pts[2].y - pts[1].y)
        val lo = min(w, h)
        val hi = max(w, h)
        return lo > EPS && hi / lo <= 1.07
    }

    private fun axisRatio(pts: List<StrokePoint>): Double {
        val w = pts.maxOf { it.x } - pts.minOf { it.x }
        val h = pts.maxOf { it.y } - pts.minOf { it.y }
        val lo = min(w, h)
        val hi = max(w, h)
        return if (lo < EPS) Double.POSITIVE_INFINITY else hi / lo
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
