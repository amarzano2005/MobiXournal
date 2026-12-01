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
        val h = (p.bottom - p.top).coerceAtLeast(1.0)
        val gap = c.left - p.right
        val verticalShift = kotlin.math.abs(c.top - p.top)
        return gap > GAP_RATIO * h || verticalShift > LINE_RATIO * h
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
        /** Create an index populated on-demand per page via [loader] (and/or incremental [setPageWords]). */
        fun lazy(pageCount: Int, loader: ((Int) -> List<PdfWord>)? = null): PdfTextIndex =
            PdfTextIndex(pageCount.coerceAtLeast(0), null, loader)
    }

    private val lock = Any()
    private val pageSlots = arrayOfNulls<List<PdfWord>>(pageCount)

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
        synchronized(lock) { pageSlots[page] = words }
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
     * Index of the word to anchor a selection at [x],[y] (page-local pt): the word under the point,
     * else the nearest word by centre distance. Null only when the page has no text.
     */
    fun anchorWord(page: Int, x: Double, y: Double): Int? {
        val ws = words(page)
        if (ws.isEmpty()) return null
        ws.indexOfFirst { it.contains(x, y) }.let { if (it >= 0) return it }
        var bestSameLine = -1
        var bestSameLineDist = Double.MAX_VALUE
        var best = 0
        var bestScore = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            val h = (w.bottom - w.top).coerceAtLeast(1.0)
            val dx = when {
                x < w.left -> w.left - x
                x > w.right -> x - w.right
                else -> 0.0
            }
            val dy = when {
                y < w.top -> w.top - y
                y > w.bottom -> y - w.bottom
                else -> 0.0
            }
            if (y >= w.top - 0.35 * h && y <= w.bottom + 0.35 * h) {
                val score = dx * dx + 0.25 * kotlin.math.abs(w.centerY - y)
                if (score < bestSameLineDist) {
                    bestSameLineDist = score
                    bestSameLine = i
                }
            }
            val score = 16.0 * dy * dy + dx * dx
            if (score < bestScore) {
                bestScore = score
                best = i
            }
        }
        return if (bestSameLine >= 0) bestSameLine else best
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
     * Strict hit: the index of the word under ([x], [y]) — exact containment (preferring smallest word)
     * first, else closest box edge within [tolerancePt] (or null on whitespace).
     */
    fun hitWord(page: Int, x: Double, y: Double, tolerancePt: Double = 0.0): Int? {
        val ws = words(page)
        if (ws.isEmpty()) return null
        var contained = -1
        var containedArea = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            if (w.contains(x, y)) {
                val area = (w.right - w.left).coerceAtLeast(1.0) * (w.bottom - w.top).coerceAtLeast(1.0)
                if (area < containedArea) { containedArea = area; contained = i }
            }
        }
        if (contained >= 0) return contained
        val slack = tolerancePt.coerceIn(0.0, PdfHitTolerance.MAX_PT)
        if (slack <= 0.0) return null
        var best = -1
        var bestD = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            val h = (w.bottom - w.top).coerceAtLeast(1.0)
            val t = slack.coerceAtMost(maxOf(PdfHitTolerance.MIN_WORD_SLACK_PT, PdfHitTolerance.WORD_HEIGHT_RATIO * h))
            val dx = when {
                x < w.left -> w.left - x
                x > w.right -> x - w.right
                else -> 0.0
            }
            val dy = when {
                y < w.top -> w.top - y
                y > w.bottom -> y - w.bottom
                else -> 0.0
            }
            if (dx > t || dy > t) continue
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = i }
        }
        return if (best >= 0) best else null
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
