package com.mobixournal.render

/**
 * The positioned text layer of an imported PDF, and the pure geometry a text-selection tool needs.
 * All boxes are in **page-local points** (origin top-left, y-down — the same frame `.xopp` geometry
 * uses), so they map to the screen through a [PageBox] exactly like strokes. Extraction (PDFBox) is
 * a thin glue layer in `PdfTextExtractor` / `DesktopPdfText`; everything here is Android-free and
 * JVM-tested.
 */

/** One glyph from the PDF text layer, its box in page-local points. */
data class CharBox(
    val ch: Char,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val baseline: Double = bottom,
)

/**
 * The glyphs of one PDFBox string as page-local boxes: [bottom] is the glyph's own bottom edge and
 * [height] its height, so the top sits one height above it.
 */
fun glyphBoxes(text: String, left: Double, bottom: Double, width: Double, height: Double): List<CharBox> {
    if (text.isEmpty()) return emptyList()
    val top = bottom - height
    if (text.length == 1) return listOf(CharBox(text[0], left, top, left + width, bottom, baseline = bottom))
    val step = width / text.length
    return text.mapIndexed { idx, ch ->
        val charLeft = left + idx * step
        CharBox(ch, charLeft, top, charLeft + step, bottom, baseline = bottom)
    }
}

/**
 * A whole word (whitespace-delimited) with the union box of its glyphs, in page-local points.
 */
data class PdfWord(
    val text: String,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val chars: List<CharBox> = emptyList(),
    val baseline: Double = bottom,
) {
    fun contains(x: Double, y: Double): Boolean = x in left..right && y in top..bottom
    val centerX: Double get() = (left + right) / 2
    val centerY: Double get() = (top + bottom) / 2

    /** Slice this word to [startChar]..[endChar] when glyph boxes are available. */
    fun slice(startChar: Int, endChar: Int): PdfWord {
        if (chars.size != text.length || text.isEmpty()) return this
        val lo = startChar.coerceIn(0, text.lastIndex)
        val hi = (if (endChar < 0) text.lastIndex else endChar).coerceIn(lo, text.lastIndex)
        if (lo == 0 && hi == text.lastIndex) return this
        val sub = chars.subList(lo, hi + 1)
        return PdfWord(
            text = text.substring(lo, hi + 1),
            left = sub.minOf { it.left },
            top = sub.minOf { it.top },
            right = sub.maxOf { it.right },
            bottom = sub.maxOf { it.bottom },
            chars = sub.toList(),
            baseline = sub.map { it.baseline }.sorted()[sub.size / 2],
        )
    }
}

/**
 * How far a press may sit outside a word's box and still count as a press on that word, in page points.
 */
object PdfHitTolerance {
    /** The press radius a direct text gesture gets, in screen dp — one number for both shells. */
    const val PRESS_SLOP_DP = 8.0

    /** The widest slack any press is given, in page points. */
    const val MAX_PT = 6.0

    /** Minimum touch slack in page points so tiny footnotes remain selectable by finger. */
    const val MIN_WORD_SLACK_PT = 4.2

    /** A word's own slack, as a fraction of its height — the grouper's gap ratio, so two words never merge. */
    const val WORD_HEIGHT_RATIO = 0.35

    /** [screenPx] of screen-space slop in page points, for a view where [pxPerPt] pixels are one point. */
    fun ofScreenPx(screenPx: Double, pxPerPt: Double): Double {
        if (!(pxPerPt > 0.0) || !(screenPx > 0.0)) return 0.0
        return (screenPx / pxPerPt).coerceAtMost(MAX_PT)
    }
}

/**
 * Groups a run of positioned glyphs (in reading order) into words. Breaks on whitespace glyphs and
 * — because many PDFs encode inter-word spacing as a gap rather than a space glyph — also on a wide
 * horizontal gap or a vertical line change relative to the glyph height.
 */
object PdfWordGrouper {

    /** A gap wider than this fraction of the glyph height starts a new word. */
    private const val GAP_RATIO = 0.35
    /** A vertical shift larger than this fraction of the glyph height is a new line (word break). */
    private const val LINE_RATIO = 0.6
    /** A horizontally overlapping glyph shifted vertically by this fraction belongs to a stacked line. */
    private const val STACKED_VERTICAL_RATIO = 0.35
    /** A backward line-wrap with vertical shift above this fraction starts a new stacked line. */
    private const val WRAP_VERTICAL_RATIO = 0.2

    fun group(chars: List<CharBox>): List<PdfWord> {
        val words = ArrayList<PdfWord>()
        var current = ArrayList<CharBox>()
        fun flush() {
            if (current.isNotEmpty()) { words += union(current); current = ArrayList() }
        }
        var prev: CharBox? = null
        for (c in chars) {
            if (c.ch.isWhitespace()) { flush(); prev = null; continue }
            prev?.let { if (breaksWord(it, c)) flush() }
            current.add(c)
            prev = c
        }
        flush()
        return words
    }

    private fun breaksWord(p: CharBox, c: CharBox): Boolean {
        val h = minOf(p.bottom - p.top, c.bottom - c.top).coerceAtLeast(1.0)
        val gap = c.left - p.right
        val verticalShift = kotlin.math.abs(c.top - p.top)
        return gap > GAP_RATIO * h ||
            verticalShift > LINE_RATIO * h ||
            (c.right <= p.left && (verticalShift > WRAP_VERTICAL_RATIO * h || p.left - c.right > GAP_RATIO * h)) ||
            (c.left < p.right && verticalShift > STACKED_VERTICAL_RATIO * h)
    }

    private fun union(glyphs: List<CharBox>): PdfWord = PdfWord(
        text = buildString { glyphs.forEach { append(it.ch) } },
        left = glyphs.minOf { it.left },
        top = glyphs.minOf { it.top },
        right = glyphs.maxOf { it.right },
        bottom = glyphs.maxOf { it.bottom },
        chars = glyphs.toList(),
        baseline = glyphs.map { it.baseline }.sorted()[glyphs.size / 2],
    )
}

/**
 * Per-page positioned words extracted from an imported PDF, in reading order. Supports both eager
 * lists and lazy/incremental per-page extraction so a visible page becomes selectable immediately
 * while the rest of a long document finishes in the background.
 */
class PdfTextIndex private constructor(
    val pageCount: Int,
    initialPages: List<List<PdfWord>>?,
    private val pageLoader: ((Int) -> List<PdfWord>)?,
) {
    constructor(pages: List<List<PdfWord>>) : this(pages.size, pages, null)

    companion object {
        private const val ANCHOR_LINE_TIE_PT = 0.5
        private const val EPS = 1e-6

        /** Create an index populated on-demand per page via [loader] (and/or incremental [setPageWords]). */
        fun lazy(pageCount: Int, loader: ((Int) -> List<PdfWord>)? = null): PdfTextIndex =
            PdfTextIndex(pageCount.coerceAtLeast(0), null, loader)
    }

    private val lock = Any()
    private val pageSlots = arrayOfNulls<List<PdfWord>>(pageCount)
    private val rev = java.util.concurrent.atomic.AtomicLong(0L)

    /** Monotonically incremented whenever any page's extracted words change or populate lazily. */
    val revision: Long get() = rev.get()

    init {
        if (initialPages != null) {
            for (i in 0 until minOf(initialPages.size, pageCount)) {
                pageSlots[i] = initialPages[i]
            }
        }
    }

    /** Seed or replace the words for [page] once extracted. */
    fun setPageWords(page: Int, words: List<PdfWord>) {
        if (page !in 0 until pageCount) return
        synchronized(lock) {
            pageSlots[page] = words
            rev.incrementAndGet()
        }
    }

    /** True when [page] has already been populated without needing [pageLoader]. */
    fun isPageLoaded(page: Int): Boolean {
        if (page !in 0 until pageCount) return true
        return synchronized(lock) { pageSlots[page] != null }
    }

    fun words(page: Int): List<PdfWord> {
        if (page !in 0 until pageCount) return emptyList()
        synchronized(lock) { pageSlots[page] }?.let { return it }
        val loaded = pageLoader?.invoke(page) ?: return emptyList()
        synchronized(lock) {
            pageSlots[page]?.let { return it }
            pageSlots[page] = loaded
            rev.incrementAndGet()
            return loaded
        }
    }

    /** True when at least one page carried an extractable text layer (i.e. not a scanned image PDF). */
    val hasAnyText: Boolean
        get() {
            val loaded = synchronized(lock) {
                if (pageSlots.any { it != null && it.isNotEmpty() }) return true
                pageSlots.indices.filter { pageSlots[it] == null }
            }
            if (pageLoader == null) return false
            for (i in loaded) {
                if (words(i).isNotEmpty()) return true
            }
            return false
        }

    /**
     * Index of the word to anchor a selection at [x],[y] (page-local pt): the word under the point
     * (preferring closest vertical centre when boxes overlap), else the nearest word preferring tight
     * vertical line alignment before horizontal distance. Null only when the page has no text.
     */
    fun anchorWord(page: Int, x: Double, y: Double): Int? {
        val ws = words(page)
        if (ws.isEmpty()) return null
        bestContaining(ws, x, y, preferSmallerArea = false)?.let { return it }
        val minDy = ws.minOf { it.dyBox(y) }
        var best = 0
        var bestDx = Double.MAX_VALUE
        var bestCy = Double.MAX_VALUE
        var bestCx = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            if (w.dyBox(y) > minDy + ANCHOR_LINE_TIE_PT) continue
            val dx = w.dxBox(x)
            val cy = kotlin.math.abs(w.centerY - y)
            val cx = kotlin.math.abs(w.centerX - x)
            if (isCloser(dx, cy, cx, bestDx, bestCy, bestCx)) {
                best = i; bestDx = dx; bestCy = cy; bestCx = cx
            }
        }
        return best
    }

    /** Nearest character index inside [wordIndex] at page-local [x], or null when glyph boxes are absent. */
    fun charIndexAt(page: Int, wordIndex: Int, x: Double): Int? {
        val word = words(page).getOrNull(wordIndex) ?: return null
        if (word.chars.size != word.text.length || word.chars.isEmpty()) return null
        var best = 0
        var bestD = Double.MAX_VALUE
        for (i in word.chars.indices) {
            val c = word.chars[i]
            val d = kotlin.math.abs((c.left + c.right) / 2.0 - x)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Strict hit returning `(wordIndex, charIndex)` when ([x], [y]) lands on a word, else null. */
    fun hitChar(page: Int, x: Double, y: Double, tolerancePt: Double = 0.0): Pair<Int, Int>? {
        val word = hitWord(page, x, y, tolerancePt) ?: return null
        val ch = charIndexAt(page, word, x) ?: -1
        return word to ch
    }

    /** Nearest `(wordIndex, charIndex)` on [page] for drag extension. */
    fun anchorChar(page: Int, x: Double, y: Double): Pair<Int, Int>? {
        val word = anchorWord(page, x, y) ?: return null
        val ch = charIndexAt(page, word, x) ?: -1
        return word to ch
    }

    /**
     * Inclusive `(startWord, endWord)` of the visual line (same column) under ([x], [y]), or null
     * when the press misses text.
     */
    fun lineRangeAt(page: Int, x: Double, y: Double, tolerancePt: Double = 0.0): Pair<Int, Int>? {
        val center = hitWord(page, x, y, tolerancePt) ?: return null
        val ws = words(page)
        var lo = center
        while (lo > 0 && sameVisualSegment(ws[lo - 1], ws[lo])) lo--
        var hi = center
        while (hi < ws.lastIndex && sameVisualSegment(ws[hi], ws[hi + 1])) hi++
        return lo to hi
    }

    private fun sameVisualSegment(leftWord: PdfWord, rightWord: PdfWord): Boolean {
        val h1 = (leftWord.bottom - leftWord.top).coerceAtLeast(1.0)
        val h2 = (rightWord.bottom - rightWord.top).coerceAtLeast(1.0)
        val overlap = minOf(leftWord.bottom, rightWord.bottom) - maxOf(leftWord.top, rightWord.top)
        if (overlap < PdfSelectionSpans.LINE_OVERLAP_RATIO * minOf(h1, h2)) return false
        val lineH = maxOf(h1, h2)
        val gap = rightWord.left - leftWord.right
        return gap >= -lineH * 0.5 && gap <= PdfSelectionSpans.SPACE_GAP_RATIO * lineH
    }

    /**
     * Strict hit: the index of the word under ([x], [y]) — exact containment (preferring closest
     * vertical centre, then smaller area) first, else closest box edge within [tolerancePt] (or
     * null on whitespace).
     */
    fun hitWord(page: Int, x: Double, y: Double, tolerancePt: Double = 0.0): Int? {
        val ws = words(page)
        if (ws.isEmpty()) return null
        bestContaining(ws, x, y, preferSmallerArea = true)?.let { return it }
        val slack = tolerancePt.coerceIn(0.0, PdfHitTolerance.MAX_PT)
        if (slack <= 0.0) return null
        var best = -1
        var bestDist2 = Double.MAX_VALUE
        var bestCy = Double.MAX_VALUE
        var bestCx = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            val h = (w.bottom - w.top).coerceAtLeast(1.0)
            val t = slack.coerceAtMost(maxOf(PdfHitTolerance.MIN_WORD_SLACK_PT, PdfHitTolerance.WORD_HEIGHT_RATIO * h))
            val dx = w.dxBox(x)
            val dy = w.dyBox(y)
            if (dx > t || dy > t) continue
            val dist2 = dx * dx + dy * dy
            val cy = kotlin.math.abs(w.centerY - y)
            val cx = kotlin.math.abs(w.centerX - x)
            if (isCloser(dist2, cy, cx, bestDist2, bestCy, bestCx)) {
                best = i; bestDist2 = dist2; bestCy = cy; bestCx = cx
            }
        }
        return if (best >= 0) best else null
    }

    private fun bestContaining(ws: List<PdfWord>, x: Double, y: Double, preferSmallerArea: Boolean): Int? {
        var best = -1
        var bestCy = Double.MAX_VALUE
        var bestArea = Double.MAX_VALUE
        var bestCx = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            if (!w.contains(x, y)) continue
            val cy = kotlin.math.abs(w.centerY - y)
            val area = if (preferSmallerArea) {
                (w.right - w.left).coerceAtLeast(1.0) * (w.bottom - w.top).coerceAtLeast(1.0)
            } else {
                0.0
            }
            val cx = kotlin.math.abs(w.centerX - x)
            if (isCloser(cy, area, cx, bestCy, bestArea, bestCx)) {
                best = i; bestCy = cy; bestArea = area; bestCx = cx
            }
        }
        return if (best >= 0) best else null
    }

    private fun isCloser(
        a0: Double, a1: Double, a2: Double,
        b0: Double, b1: Double, b2: Double,
    ): Boolean {
        if (a0 < b0 - EPS) return true
        if (a0 > b0 + EPS) return false
        if (a1 < b1 - EPS) return true
        if (a1 > b1 + EPS) return false
        return a2 < b2
    }

    private fun PdfWord.dxBox(x: Double): Double = when {
        x < left -> left - x
        x > right -> x - right
        else -> 0.0
    }

    private fun PdfWord.dyBox(y: Double): Double = when {
        y < top -> top - y
        y > bottom -> y - bottom
        else -> 0.0
    }

    /** The words in the inclusive reading-order range [a]..[b] (either order), optionally sliced at endpoints. */
    fun rangeBoxes(page: Int, a: Int, b: Int, startChar: Int = 0, endChar: Int = -1): List<PdfWord> {
        val ws = words(page)
        if (ws.isEmpty()) return emptyList()
        val lo = minOf(a, b).coerceIn(0, ws.lastIndex)
        val hi = maxOf(a, b).coerceIn(0, ws.lastIndex)
        if (lo == hi) return listOf(ws[lo].slice(startChar, endChar))
        val slice = ws.subList(lo, hi + 1).toMutableList()
        slice[0] = slice[0].slice(startChar, -1)
        slice[slice.lastIndex] = slice.last().slice(0, endChar)
        return slice
    }

    /** The selected text for the inclusive range [a]..[b], preserving line breaks between lines. */
    fun rangeText(page: Int, a: Int, b: Int, startChar: Int = 0, endChar: Int = -1): String {
        val boxes = rangeBoxes(page, a, b, startChar, endChar)
        if (boxes.isEmpty()) return ""
        return buildString {
            append(boxes.first().text)
            for (i in 1 until boxes.size) {
                val prev = boxes[i - 1]
                val curr = boxes[i]
                val prevH = (prev.bottom - prev.top).coerceAtLeast(1.0)
                val currH = (curr.bottom - curr.top).coerceAtLeast(1.0)
                val overlap = minOf(prev.bottom, curr.bottom) - maxOf(prev.top, curr.top)
                val sameLine = overlap >= PdfSelectionSpans.LINE_OVERLAP_RATIO * minOf(prevH, currH)
                append(if (sameLine) ' ' else '\n')
                append(curr.text)
            }
        }
    }
}
