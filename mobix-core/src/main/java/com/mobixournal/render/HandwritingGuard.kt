package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Pure, Android-free heuristic that identifies character-sized strokes clustered along horizontal
 * handwriting lines. Reused by both `Automatic` (`ON_LIFT`) recognition and batch
 * [SelectionBeautifier] so small handwritten letters (`I`, `L`, `T`, `C`, `O`, `0`, `1`) remain ink
 * while standalone diagrams, underlines, and large shapes still recognise normally.
 *
 * Never applied to explicit `On hold` (`ShapeDwell`) gestures.
 */
object HandwritingGuard {

    private const val MAX_CHAR_HEIGHT_PT = 38.0
    private const val MAX_CHAR_WIDTH_PT = 65.0
    private const val MAX_CHAR_DIAG_PT = 70.0
    private const val MAX_NEIGHBOUR_HEIGHT_PT = 42.0
    private const val MAX_NEIGHBOUR_WIDTH_PT = 65.0
    private const val MAX_HORIZONTAL_GAP_PT = 48.0
    private const val MIN_VERTICAL_BAND_PT = 18.0
    private const val VERTICAL_BAND_HEIGHT_FACTOR = 0.75
    private const val RECENT_ELEMENT_WINDOW = 10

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
     * Returns `true` when [strokePoints] is character-sized and sits adjacent on the same
     * horizontal writing line to at least one recent non-figure stroke in [recentElements].
     */
    fun isLikelyHandwritingStroke(
        strokePoints: List<StrokePoint>,
        recentElements: List<Element>,
        zoom: Float = 1.0f,
    ): Boolean {
        if (strokePoints.isEmpty()) return false
        val invZoom = invZoomOf(zoom)
        val cur = boxOf(-1, strokePoints)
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
            if (sameWritingLine(cur, other, maxGap, invZoom)) return true
        }
        return false
    }

    /**
     * Returns the indices in [elements] of non-figure [Stroke]s that belong to horizontal
     * handwriting clusters (at least 2 character-sized strokes on the same writing band).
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
                if (sameWritingLine(a, b, maxGap, invZoom)) {
                    result += a.index
                    result += b.index
                }
            }
        }
        return result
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

    private fun horizontalGap(a: StrokeBox, b: StrokeBox): Double = when {
        a.maxX < b.minX -> b.minX - a.maxX
        b.maxX < a.minX -> a.minX - b.maxX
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
        1.0 / zoom.coerceIn(RecognitionContext.MIN_ZOOM, RecognitionContext.MAX_ZOOM)
}
