package com.mobixournal.render

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure geometry helpers that turn PDF user-space glyph positions + real font ascent/descent metrics
 * into visual top-left y-down [CharBox]es (matching `Background.Pdf` / `PdfOverlayMatrix`), and
 * assemble a page's glyphs into column-ordered lines and words.
 */
object PdfGlyphBoxMath {

    private const val DEFAULT_ASCENT_RATIO = 0.82
    private const val DEFAULT_DESCENT_RATIO = 0.22
    private const val MIN_GLYPH_HEIGHT_PT = 2.0

    /**
     * Convert a glyph string positioned at ([pdfX], [pdfY]) in **unrotated PDF user space** (baseline
     * origin, y-up) into visual rotated CropBox top-left y-down [CharBox]es.
     *
     * [advanceX] / [advanceY] is the glyph's displacement vector in unrotated PDF user space (usually
     * `(advanceWidth, 0)` for horizontal text, or `(0, advanceWidth)` for 90°-rotated labels).
     * [upX] / [upY] is the unit vector pointing from baseline toward cap-top in unrotated PDF space
     * (usually `(0, 1)` for horizontal text).
     *
     * Every corner of the glyph's `[ascent, descent]` box is transformed through [cropBox] and
     * [rotationDeg] (`0, 90, 180, 270`) so cropped and rotated pages align pixel-for-pixel with the
     * rasterised page behind the ink.
     */
    @Suppress("LongParameterList")
    fun fromPdfUserSpace(
        text: String,
        pdfX: Double,
        pdfY: Double,
        advanceX: Double,
        advanceY: Double,
        upX: Double,
        upY: Double,
        ascentPt: Double,
        descentPt: Double,
        cropLlx: Double,
        cropLly: Double,
        cropWidth: Double,
        cropHeight: Double,
        rotationDeg: Int,
    ): List<CharBox> {
        if (text.isEmpty() || cropWidth <= 0.0 || cropHeight <= 0.0) return emptyList()
        val ascent = ascentPt.coerceAtLeast(1.0)
        val descent = descentPt.coerceAtLeast(0.0)
        val n = text.length
        val out = ArrayList<CharBox>(n)
        for (i in 0 until n) {
            val t0 = i.toDouble() / n
            val t1 = (i + 1).toDouble() / n
            val x0 = pdfX + advanceX * t0
            val y0 = pdfY + advanceY * t0
            val x1 = pdfX + advanceX * t1
            val y1 = pdfY + advanceY * t1

            val c0 = toVisual(x0 + upX * ascent, y0 + upY * ascent, cropLlx, cropLly, cropWidth, cropHeight, rotationDeg)
            val c1 = toVisual(x1 + upX * ascent, y1 + upY * ascent, cropLlx, cropLly, cropWidth, cropHeight, rotationDeg)
            val c2 = toVisual(x0 - upX * descent, y0 - upY * descent, cropLlx, cropLly, cropWidth, cropHeight, rotationDeg)
            val c3 = toVisual(x1 - upX * descent, y1 - upY * descent, cropLlx, cropLly, cropWidth, cropHeight, rotationDeg)

            val base0 = toVisual(x0, y0, cropLlx, cropLly, cropWidth, cropHeight, rotationDeg)
            val base1 = toVisual(x1, y1, cropLlx, cropLly, cropWidth, cropHeight, rotationDeg)

            val left = minOf(c0.first, c1.first, c2.first, c3.first)
            val right = maxOf(c0.first, c1.first, c2.first, c3.first)
            val top = minOf(c0.second, c1.second, c2.second, c3.second)
            val bottom = maxOf(c0.second, c1.second, c2.second, c3.second).coerceAtLeast(top + MIN_GLYPH_HEIGHT_PT)
            val baseline = ((base0.second + base1.second) * 0.5).coerceIn(top, bottom)
            out += CharBox(
                ch = text[i],
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                baseline = baseline,
            )
        }
        return out
    }

    /**
     * Resolve reliable positive ascent and descent in points from font descriptor values (in 1/1000 em)
     * and [fontSizePt]. Falls back cleanly when a PDF font omits or zeros its descriptor metrics.
     */
    fun fontMetricsPt(
        ascentThousandths: Float?,
        descentThousandths: Float?,
        capHeightThousandths: Float?,
        fontSizePt: Double,
    ): Pair<Double, Double> {
        val size = fontSizePt.coerceAtLeast(2.0)
        val rawAscent = ascentThousandths?.toDouble()?.let { a ->
            when {
                a > 50.0 && a < 2000.0 -> (a / 1000.0) * size
                else -> null
            }
        } ?: capHeightThousandths?.toDouble()?.let { c ->
            if (c > 50.0 && c < 2000.0) (c / 1000.0) * size * 1.1 else null
        } ?: (size * DEFAULT_ASCENT_RATIO)

        val rawDescent = descentThousandths?.toDouble()?.let { d ->
            val mag = abs(d)
            if (mag in 10.0..1000.0) (mag / 1000.0) * size else null
        } ?: (size * DEFAULT_DESCENT_RATIO)

        return rawAscent.coerceIn(size * 0.55, size * 0.95) to rawDescent.coerceIn(size * 0.12, size * 0.28)
    }

    /** Map one unrotated PDF user-space point ([px], [py]) to visual rotated CropBox top-left points. */
    fun toVisual(
        px: Double,
        py: Double,
        cropLlx: Double,
        cropLly: Double,
        cropWidth: Double,
        cropHeight: Double,
        rotationDeg: Int,
    ): Pair<Double, Double> {
        val cx = px - cropLlx
        val cy = py - cropLly
        val norm = ((rotationDeg % 360) + 360) % 360
        return when (norm) {
            90 -> cy to cx
            180 -> (cropWidth - cx) to cy
            270 -> (cropHeight - cy) to (cropWidth - cx)
            else -> cx to (cropHeight - cy)
        }
    }
}

/**
 * Column-aware reading-order layout builder for a single PDF page.
 *
 * Groups raw [CharBox] glyphs into visual lines, detects true multi-column vertical gutters so left
 * columns read completely before right columns, and builds clean [PdfWord]s without splitting words
 * across kerning, ligatures, or font-style transitions.
 */
object PdfPageLayout {

    private const val LINE_Y_OVERLAP_RATIO = 0.45
    private const val WORD_GAP_RATIO = 0.28
    private const val MIN_GUTTER_PT = 12.0
    private const val GUTTER_HEIGHT_MULTIPLIER = 1.4

    /** Build reading-order [PdfWord]s for one page from its positioned glyphs. */
    fun buildWords(rawChars: List<CharBox>): List<PdfWord> {
        if (rawChars.isEmpty()) return emptyList()
        val usable = rawChars.filter { c ->
            !c.ch.isISOControl() &&
                c.left.isFinite() && c.top.isFinite() && c.right.isFinite() && c.bottom.isFinite() &&
                c.bottom > c.top && c.right >= c.left
        }
        if (usable.isEmpty()) return emptyList()
        val blocks = splitIntoReadingBlocks(usable, depth = 0)
        val out = ArrayList<PdfWord>()
        for (block in blocks) {
            val lines = clusterLines(block)
            for (line in lines) {
                out += groupLineWords(line)
            }
        }
        return out
    }

    /**
     * Recursively split a block across strong vertical whitespace gutters (columns) when each side
     * contains multiple lines. Falls back to a single block when no clean multi-line gutter exists.
     */
    private fun splitIntoReadingBlocks(chars: List<CharBox>, depth: Int): List<List<CharBox>> {
        if (depth >= 3 || chars.size < 16) return listOf(chars)
        val nonSpace = chars.filter { !it.ch.isWhitespace() }
        if (nonSpace.size < 12) return listOf(chars)

        val medianH = medianHeight(nonSpace)
        val minGutter = max(MIN_GUTTER_PT, medianH * GUTTER_HEIGHT_MULTIPLIER)

        // Sort horizontally by left edge to sweep for an x-interval devoid of glyph interiors.
        val byLeft = nonSpace.sortedBy { it.left }
        var maxRight = byLeft.first().right
        var bestSplitX = Double.NaN
        var bestScore = 0.0

        for (i in 1 until byLeft.size) {
            val c = byLeft[i]
            val gap = c.left - maxRight
            if (gap >= minGutter) {
                val splitX = (maxRight + c.left) * 0.5
                val leftCount = nonSpace.count { (it.left + it.right) * 0.5 < splitX }
                val rightCount = nonSpace.size - leftCount
                if (leftCount >= 6 && rightCount >= 6) {
                    val leftLines = approxLineCount(nonSpace.filter { (it.left + it.right) * 0.5 < splitX }, medianH)
                    val rightLines = approxLineCount(nonSpace.filter { (it.left + it.right) * 0.5 >= splitX }, medianH)
                    if (leftLines >= 2 && rightLines >= 2) {
                        val score = gap * min(leftLines, rightLines)
                        if (score > bestScore) {
                            bestScore = score
                            bestSplitX = splitX
                        }
                    }
                }
            }
            if (c.right > maxRight) maxRight = c.right
        }

        if (bestSplitX.isNaN()) return listOf(chars)

        // Do not split if a single wide header/footer spans across the split above/below?
        // Actually split header/body horizontally first if a horizontal gap separates full-width header from 2-column body!
        val horizontalSplit = splitFullWidthBands(chars, bestSplitX, medianH)
        if (horizontalSplit != null) {
            return horizontalSplit.flatMap { splitIntoReadingBlocks(it, depth + 1) }
        }

        val left = chars.filter { (it.left + it.right) * 0.5 < bestSplitX }
        val right = chars.filter { (it.left + it.right) * 0.5 >= bestSplitX }
        return splitIntoReadingBlocks(left, depth + 1) + splitIntoReadingBlocks(right, depth + 1)
    }

    /**
     * Separate full-width banners/titles (above or below columns) from a multi-column region so a
     * page title isn't cut in half when splitting columns below it.
     */
    private fun splitFullWidthBands(
        chars: List<CharBox>,
        splitX: Double,
        medianH: Double,
    ): List<List<CharBox>>? {
        val lines = clusterLines(chars)
        if (lines.size < 3) return null
        val groups = ArrayList<MutableList<CharBox>>()
        var currentMultiCol: Boolean? = null
        for (line in lines) {
            val hasLeft = line.any { !it.ch.isWhitespace() && it.right <= splitX + 2.0 }
            val hasRight = line.any { !it.ch.isWhitespace() && it.left >= splitX - 2.0 }
            val bridgesSplit = line.any { !it.ch.isWhitespace() && it.left < splitX - 4.0 && it.right > splitX + 4.0 }
            val isFullWidth = bridgesSplit || (!hasLeft && hasRight && lineWidth(line) > medianH * 10)
            val tag = !isFullWidth && (hasLeft || hasRight)
            if (currentMultiCol == null || currentMultiCol != tag) {
                groups += ArrayList(line)
                currentMultiCol = tag
            } else {
                groups.last() += line
            }
        }
        return if (groups.size > 1) groups else null
    }

    private fun lineWidth(line: List<CharBox>): Double =
        (line.maxOfOrNull { it.right } ?: 0.0) - (line.minOfOrNull { it.left } ?: 0.0)

    private fun approxLineCount(chars: List<CharBox>, medianH: Double): Int {
        if (chars.isEmpty()) return 0
        val sorted = chars.sortedBy { it.baseline }
        var count = 1
        var lastY = sorted.first().baseline
        val thresh = (medianH * 0.65).coerceAtLeast(3.0)
        for (i in 1 until sorted.size) {
            if (abs(sorted[i].baseline - lastY) > thresh) {
                count++
                lastY = sorted[i].baseline
            }
        }
        return count
    }

    private fun medianHeight(chars: List<CharBox>): Double {
        val hs = chars.map { it.bottom - it.top }.sorted()
        return hs[hs.size / 2].coerceAtLeast(4.0)
    }

    /** Cluster glyphs into visual lines ordered top-to-bottom, each line sorted left-to-right. */
    private fun clusterLines(chars: List<CharBox>): List<List<CharBox>> {
        val sorted = chars.sortedWith(compareBy<CharBox> { it.baseline }.thenBy { it.left })
        val lines = ArrayList<MutableList<CharBox>>()
        val lineTops = ArrayList<Double>()
        val lineBottoms = ArrayList<Double>()
        val lineBaselines = ArrayList<Double>()
        val lineRefHeights = ArrayList<Double>()

        for (c in sorted) {
            var matched = -1
            var bestDelta = Double.MAX_VALUE
            val cH = (c.bottom - c.top).coerceAtLeast(1.0)
            for (i in lines.indices.reversed()) {
                val lTop = lineTops[i]
                val lBottom = lineBottoms[i]
                val lH = (lBottom - lTop).coerceAtLeast(1.0)
                if (c.top - lBottom > max(lH, cH) * 2.0) break
                val refH = lineRefHeights[i]
                val minH = min(refH, cH)
                val maxH = max(refH, cH)
                val overlap = min(lBottom, c.bottom) - max(lTop, c.top)
                val baseDelta = abs(lineBaselines[i] - c.baseline)
                val shares = baseDelta <= 0.35 * minH || (overlap >= LINE_Y_OVERLAP_RATIO * minH && baseDelta <= 0.45 * maxH)
                if (!shares) continue
                val overlapsStacked = lines[i].any { g ->
                    val gH = (g.bottom - g.top).coerceAtLeast(1.0)
                    c.left < g.right - 0.1 * cH &&
                        c.right > g.left + 0.1 * cH &&
                        abs(g.baseline - c.baseline) > 0.25 * min(gH, cH)
                }
                if (overlapsStacked) continue
                if (baseDelta < bestDelta) {
                    bestDelta = baseDelta
                    matched = i
                }
            }
            if (matched >= 0) {
                lines[matched] += c
                lineTops[matched] = min(lineTops[matched], c.top)
                lineBottoms[matched] = max(lineBottoms[matched], c.bottom)
                val n = lines[matched].size
                lineBaselines[matched] = lineBaselines[matched] + (c.baseline - lineBaselines[matched]) / n
            } else {
                lines += mutableListOf(c)
                lineTops += c.top
                lineBottoms += c.bottom
                lineBaselines += c.baseline
                lineRefHeights += cH
            }
        }
        for (line in lines) line.sortBy { it.left }
        return lines
    }

    /** Group one line's left-to-right glyphs into [PdfWord]s, breaking on whitespace or wide gaps. */
    private fun groupLineWords(line: List<CharBox>): List<PdfWord> {
        val words = ArrayList<PdfWord>()
        var current = ArrayList<CharBox>()
        fun flush() {
            if (current.isEmpty()) return
            words += PdfWord(
                text = buildString { current.forEach { append(it.ch) } },
                left = current.minOf { it.left },
                top = current.minOf { it.top },
                right = current.maxOf { it.right },
                bottom = current.maxOf { it.bottom },
                chars = current.toList(),
                baseline = current.map { it.baseline }.sorted()[current.size / 2],
            )
            current = ArrayList()
        }
        var prev: CharBox? = null
        for (c in line) {
            if (c.ch.isWhitespace()) {
                flush()
                prev = null
                continue
            }
            val p = prev
            if (p != null) {
                val h = max(p.bottom - p.top, c.bottom - c.top).coerceAtLeast(1.0)
                val gap = c.left - p.right
                if (gap > WORD_GAP_RATIO * h) flush()
            }
            current += c
            prev = c
        }
        flush()
        return words
    }
}
