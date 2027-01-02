package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Pure, Android-free heuristic that identifies character- and digit-sized strokes — standalone or
 * clustered along horizontal writing lines and vertical columns (fractions, matrices, lists).
 * Reused by `Automatic` (`ON_LIFT`) single- and multi-stroke recognition and batch
 * [SelectionBeautifier] so handwritten letters and digits (`0`–`9`, `A`–`Z`, `a`–`z`, `-`, `/`)
 * remain ink while standalone diagrams, underlines, and large shapes still recognise normally.
 *
 * Never applied to explicit `On hold` (`ShapeDwell`) gestures.
 */
object HandwritingGuard {

    private const val MAX_HANDWRITING_ZOOM = 1.25f
    private const val MAX_STANDALONE_DIM_PT = 44.0
    private const val MAX_STANDALONE_DIAG_PT = 54.0
    private const val MAX_TALL_GLYPH_HEIGHT_PT = 56.0
    private const val MAX_TALL_NARROW_WIDTH_PT = 24.0
    private const val MAX_TALL_OVAL_WIDTH_PT = 36.0
    private const val MIN_TALL_OVAL_RATIO = 1.15
    private const val MAX_BAR_WIDTH_PT = 54.0
    private const val MAX_BAR_HEIGHT_PT = 16.0

    private const val MAX_CHAR_HEIGHT_PT = 50.0
    private const val MAX_CHAR_WIDTH_PT = 70.0
    private const val MAX_CHAR_DIAG_PT = 78.0
    private const val MAX_NEIGHBOUR_HEIGHT_PT = 54.0
    private const val MAX_NEIGHBOUR_WIDTH_PT = 70.0
    private const val MAX_HORIZONTAL_GAP_PT = 48.0
    private const val MIN_VERTICAL_BAND_PT = 18.0
    private const val VERTICAL_BAND_HEIGHT_FACTOR = 0.75
    private const val MAX_COLUMN_HORIZONTAL_GAP_PT = 24.0
    private const val MIN_COLUMN_VERTICAL_GAP_PT = 36.0
    private const val COLUMN_VERTICAL_GAP_FACTOR = 1.5
    private const val RECENT_ELEMENT_WINDOW = 40
    private const val MIN_UNDERLINE_WIDTH_PT = 24.0
    private const val MAX_UNDERLINE_HEIGHT_PT = 8.0
    private const val MAX_UNDERLINE_HEIGHT_RATIO = 0.18
    private const val MAX_UNDERLINE_SLOPE_TAN = 0.2126 // tan(12 deg)
    private const val UNDERLINE_ABOVE_MAX_GAP_PT = 28.0
    private const val UNDERLINE_ABOVE_OVERLAP_TOL_PT = 6.0
    private const val UNDERLINE_BELOW_MAX_GAP_PT = 28.0
    private const val UNDERLINE_BELOW_OVERLAP_TOL_PT = 4.0
    private const val MIN_UNDERLINE_SPAN_COVERAGE = 0.45
    private const val MIN_SINGLE_ABOVE_WIDTH_RATIO = 0.50

    private data class StrokeBox(
        val index: Int,
        val minX: Double,
        val maxX: Double,
        val minY: Double,
        val maxY: Double,
    ) {
        val width: Double get() = maxX - minX
        val height: Double get() = maxY - minY
        val diag: Double get() = hypot(width, height)
        val midY: Double get() = 0.5 * (minY + maxY)
    }

    /**
     * Returns `true` when [strokePoints] is standalone glyph/digit-sized OR sits in a horizontal
     * or vertical handwriting cluster near recent non-figure strokes in [recentElements].
     */
    fun isLikelyHandwritingStroke(
        strokePoints: List<StrokePoint>,
        recentElements: List<Element>,
        zoom: Float = 1.0f,
    ): Boolean {
        if (strokePoints.isEmpty()) return false
        val invZoom = invZoomOf(zoom)
        val cur = boxOf(-1, strokePoints)
        if (isLikelyUnderline(cur, strokePoints, recentElements, invZoom)) return false
        if (isStandaloneGlyphSized(cur, invZoom)) return true
        return isInHandwritingCluster(cur, recentElements, invZoom)
    }

    /**
     * Returns `true` when [cur] is a clean horizontal underline drawn directly beneath recent
     * handwritten word strokes — with no stroke directly below it (so fraction bars stay protected).
     */
    private fun isLikelyUnderline(
        cur: StrokeBox,
        strokePoints: List<StrokePoint>,
        recentElements: List<Element>,
        invZoom: Double,
    ): Boolean {
        if (strokePoints.size < 3 || recentElements.isEmpty()) return false
        if (cur.width < MIN_UNDERLINE_WIDTH_PT * invZoom) return false
        if (cur.height > max(MAX_UNDERLINE_HEIGHT_PT * invZoom, MAX_UNDERLINE_HEIGHT_RATIO * cur.width)) return false
        val first = strokePoints.first()
        val last = strokePoints.last()
        val endDx = abs(last.x - first.x)
        if (endDx < cur.width * 0.8 || abs(last.y - first.y) > endDx * MAX_UNDERLINE_SLOPE_TAN) return false

        val padX = UNDERLINE_ABOVE_OVERLAP_TOL_PT * invZoom
        val rangeMinX = cur.minX - padX
        val rangeMaxX = cur.maxX + padX
        var aboveCount = 0
        var aboveMinX = Double.MAX_VALUE
        var aboveMaxX = -Double.MAX_VALUE
        var singleWideAbove = false
        var scanned = 0

        for (i in recentElements.lastIndex downTo 0) {
            if (scanned >= RECENT_ELEMENT_WINDOW) break
            val el = recentElements[i]
            if (el !is Stroke || FigurePins.isFigureStroke(el) || el.points.isEmpty()) continue
            scanned++
            val other = boxOf(i, el.points)
            val overlapsX = other.maxX >= rangeMinX && other.minX <= rangeMaxX
            if (!overlapsX) continue

            // Protect fraction bars: any overlapping stroke directly below rejects underline.
            if (other.minY >= cur.maxY - UNDERLINE_BELOW_OVERLAP_TOL_PT * invZoom &&
                other.minY - cur.maxY <= UNDERLINE_BELOW_MAX_GAP_PT * invZoom
            ) {
                return false
            }
            if (other.maxY <= cur.minY + UNDERLINE_ABOVE_OVERLAP_TOL_PT * invZoom &&
                cur.minY - other.maxY <= UNDERLINE_ABOVE_MAX_GAP_PT * invZoom
            ) {
                aboveCount++
                if (other.minX < aboveMinX) aboveMinX = other.minX
                if (other.maxX > aboveMaxX) aboveMaxX = other.maxX
                if (other.width >= cur.width * MIN_SINGLE_ABOVE_WIDTH_RATIO &&
                    other.height <= MAX_NEIGHBOUR_HEIGHT_PT * invZoom
                ) {
                    singleWideAbove = true
                }
            }
        }
        if (aboveCount == 0) return false
        if (aboveCount < 2 && !singleWideAbove) return false
        val coveredMin = max(aboveMinX, cur.minX)
        val coveredMax = minOf(aboveMaxX, cur.maxX)
        return (coveredMax - coveredMin) >= cur.width * MIN_UNDERLINE_SPAN_COVERAGE
    }

    /**
     * Returns `true` when [strokePoints] is character-sized and sits adjacent on the same
     * horizontal writing line or vertical column to at least one recent non-figure stroke.
     */
    fun isInHandwritingCluster(
        strokePoints: List<StrokePoint>,
        recentElements: List<Element>,
        zoom: Float = 1.0f,
    ): Boolean {
        if (strokePoints.isEmpty()) return false
        return isInHandwritingCluster(boxOf(-1, strokePoints), recentElements, invZoomOf(zoom))
    }

    /** Returns `true` when [points] fits inside a standalone character or digit envelope. */
    fun isStandaloneGlyphBounds(
        points: List<StrokePoint>,
        zoom: Float = 1.0f,
    ): Boolean {
        if (points.isEmpty()) return false
        return isStandaloneGlyphSized(boxOf(-1, points), invZoomOf(zoom))
    }

    /** Returns `true` when the combined bounding box of [pointLists] fits a standalone glyph/digit. */
    @JvmName("isStandaloneGlyphGroupBounds")
    fun isStandaloneGlyphBounds(
        pointLists: List<List<StrokePoint>>,
        zoom: Float = 1.0f,
    ): Boolean {
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        var any = false
        for (pts in pointLists) {
            for (p in pts) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
                any = true
            }
        }
        if (!any) return false
        return isStandaloneGlyphSized(StrokeBox(-1, minX, maxX, minY, maxY), invZoomOf(zoom))
    }

    private fun isInHandwritingCluster(
        cur: StrokeBox,
        recentElements: List<Element>,
        invZoom: Double,
    ): Boolean {
        if (!isCharacterSized(cur, invZoom, MAX_CHAR_WIDTH_PT, MAX_CHAR_HEIGHT_PT, MAX_CHAR_DIAG_PT)) {
            return false
        }
        val maxGap = MAX_HORIZONTAL_GAP_PT * invZoom
        var scanned = 0
        for (i in recentElements.lastIndex downTo 0) {
            if (scanned >= RECENT_ELEMENT_WINDOW) break
            val el = recentElements[i]
            if (el !is Stroke || FigurePins.isFigureStroke(el) || el.points.isEmpty()) continue
            scanned++
            val other = boxOf(i, el.points)
            if (!isNeighbourSized(other, invZoom)) continue
            if (sameWritingLine(cur, other, maxGap, invZoom) || sameWritingColumn(cur, other, invZoom)) {
                return true
            }
        }
        return false
    }

    /**
     * Returns the indices in [elements] of non-figure [Stroke]s that belong to horizontal or
     * vertical handwriting clusters (at least 2 character-sized strokes in the same band/column).
     */
    fun handwritingIndices(
        elements: List<Element>,
        zoom: Float = 1.0f,
    ): Set<Int> {
        val invZoom = invZoomOf(zoom)
        val candidates = ArrayList<StrokeBox>()
        for (i in elements.indices) {
            val el = elements[i]
            if (el !is Stroke || FigurePins.isFigureStroke(el) || el.points.isEmpty()) continue
            val box = boxOf(i, el.points)
            if (isCharacterSized(box, invZoom, MAX_CHAR_WIDTH_PT, MAX_CHAR_HEIGHT_PT, MAX_CHAR_DIAG_PT)) {
                candidates += box
            }
        }
        if (candidates.size < 2) return emptySet()
        val maxGap = MAX_HORIZONTAL_GAP_PT * invZoom
        val result = HashSet<Int>()
        for (i in candidates.indices) {
            val a = candidates[i]
            for (j in i + 1 until candidates.size) {
                val b = candidates[j]
                if (sameWritingLine(a, b, maxGap, invZoom) || sameWritingColumn(a, b, invZoom)) {
                    result += a.index
                    result += b.index
                }
            }
        }
        return result
    }

    private fun isStandaloneGlyphSized(box: StrokeBox, invZoom: Double): Boolean {
        val compact = box.height <= MAX_STANDALONE_DIM_PT * invZoom &&
            box.width <= MAX_STANDALONE_DIM_PT * invZoom &&
            box.diag <= MAX_STANDALONE_DIAG_PT * invZoom
        if (compact) return true
        val tallNarrow = box.height <= MAX_TALL_GLYPH_HEIGHT_PT * invZoom &&
            box.width <= MAX_TALL_NARROW_WIDTH_PT * invZoom
        if (tallNarrow) return true
        val tallOval = box.height <= MAX_TALL_GLYPH_HEIGHT_PT * invZoom &&
            box.width <= MAX_TALL_OVAL_WIDTH_PT * invZoom &&
            box.height >= box.width * MIN_TALL_OVAL_RATIO
        if (tallOval) return true
        return box.width <= MAX_BAR_WIDTH_PT * invZoom && box.height <= MAX_BAR_HEIGHT_PT * invZoom
    }

    private fun isCharacterSized(
        box: StrokeBox,
        invZoom: Double,
        maxW: Double,
        maxH: Double,
        maxDiag: Double,
    ): Boolean = box.height <= maxH * invZoom &&
        box.width <= maxW * invZoom &&
        box.diag <= maxDiag * invZoom

    private fun isNeighbourSized(box: StrokeBox, invZoom: Double): Boolean =
        box.height <= MAX_NEIGHBOUR_HEIGHT_PT * invZoom &&
            box.width <= MAX_NEIGHBOUR_WIDTH_PT * invZoom

    private fun sameWritingLine(a: StrokeBox, b: StrokeBox, maxGap: Double, invZoom: Double): Boolean {
        val band = max(MIN_VERTICAL_BAND_PT * invZoom, VERTICAL_BAND_HEIGHT_FACTOR * max(a.height, b.height))
        if (abs(a.midY - b.midY) > band) return false
        val gap = horizontalGap(a, b)
        return gap <= maxGap
    }

    private fun sameWritingColumn(a: StrokeBox, b: StrokeBox, invZoom: Double): Boolean {
        if (horizontalGap(a, b) > MAX_COLUMN_HORIZONTAL_GAP_PT * invZoom) return false
        val maxVGap = max(MIN_COLUMN_VERTICAL_GAP_PT * invZoom, COLUMN_VERTICAL_GAP_FACTOR * max(a.height, b.height))
        return verticalGap(a, b) <= maxVGap
    }

    private fun horizontalGap(a: StrokeBox, b: StrokeBox): Double = when {
        a.maxX < b.minX -> b.minX - a.maxX
        b.maxX < a.minX -> a.minX - b.maxX
        else -> 0.0
    }

    private fun verticalGap(a: StrokeBox, b: StrokeBox): Double = when {
        a.maxY < b.minY -> b.minY - a.maxY
        b.maxY < a.minY -> a.minY - b.maxY
        else -> 0.0
    }

    private fun boxOf(index: Int, points: List<StrokePoint>): StrokeBox {
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        return StrokeBox(index, minX, maxX, minY, maxY)
    }

    private fun invZoomOf(zoom: Float): Double =
        1.0 / zoom.coerceIn(RecognitionContext.MIN_ZOOM, MAX_HANDWRITING_ZOOM)
}
