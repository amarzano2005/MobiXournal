package com.mobixournal.render

/**
 * The positioned text layer of an imported PDF, and the pure geometry a text-selection tool needs.
 * All boxes are in **page-local points** (origin top-left, y-down — the same frame `.xopp` geometry
 * uses), so they map to the screen through a [PageBox] exactly like strokes. Extraction (PDFBox) is
 * a thin glue layer in [PdfTextExtractor]; everything here is Android-free and JVM-tested.
 */

/** One glyph from the PDF text layer, its box in page-local points. */
data class CharBox(
    val ch: Char,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
)

/**
 * The glyphs of one PDFBox string as page-local boxes: [bottom] is the glyph's own bottom edge (PDFBox's
 * `yDirAdj`, top-left origin, y-down) and [height] its own height, so the top sits one height above it.
 *
 * **This arithmetic is the shared half of extraction.** Both shells glue their own PDFBox flavour to it
 * (the tablet's `com.tom_roush` port, the window's `org.apache.pdfbox`), and the trap is the same in both:
 * using the reported y as the *top* shifts every box down a line — so the rule is written once, here, rather
 * than in each adapter.
 */
fun glyphBoxes(text: String, left: Double, bottom: Double, width: Double, height: Double): List<CharBox> {
    if (text.isEmpty()) return emptyList()
    val top = bottom - height
    if (text.length == 1) return listOf(CharBox(text[0], left, top, left + width, bottom))
    val step = width / text.length
    return text.mapIndexed { idx, ch ->
        val charLeft = left + idx * step
        CharBox(ch, charLeft, top, charLeft + step, bottom)
    }
}

/** A whole word (whitespace-delimited) with the union box of its glyphs, in page-local points. */
data class PdfWord(
    val text: String,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val chars: List<CharBox> = emptyList(),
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
        )
    }
}

/**
 * How far a press may sit outside a word's box and still count as a press on that word, in page points.
 *
 * A finger or a mouse never lands on a glyph's exact box, so *entering* a selection gets a small slack —
 * bounded twice, because an unbounded slack turns "press on text" into "select the nearest paragraph".
 * [ofScreenPx] converts a screen-space press radius into page points at the view's zoom and caps it at
 * [MAX_PT]; [PdfTextIndex.hitWord] then caps each word's own slack at [WORD_HEIGHT_RATIO] of its height.
 * Bounded this way, a press far from any text is a **miss** — which is what lets a direct-entry gesture
 * decide the press was not about text at all — while a press on the edge of a letter still hits it.
 */
object PdfHitTolerance {
    /** The press radius a direct text gesture gets, in screen dp — one number for both shells. */
    const val PRESS_SLOP_DP = 8.0

    /** The widest slack any press is given, in page points. */
    const val MAX_PT = 6.0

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
    )
}

/**
 * Per-page positioned words extracted from an imported PDF, in reading order. Backs the text-select
 * tool: pointer positions (page-local pt) resolve to word indices, and an index range yields the
 * selected boxes (to highlight) and text (to copy). Reading order is PDFBox's position sort.
 */
class PdfTextIndex(private val pages: List<List<PdfWord>>) {

    fun words(page: Int): List<PdfWord> = pages.getOrElse(page) { emptyList() }

    /** True when at least one page carried an extractable text layer (i.e. not a scanned image PDF). */
    val hasAnyText: Boolean = pages.any { it.isNotEmpty() }

    /**
     * Index of the word to anchor a selection at [x],[y] (page-local pt): the word under the point,
     * else the nearest word by centre distance. Null only when the page has no text.
     */
    fun anchorWord(page: Int, x: Double, y: Double): Int? {
        val ws = words(page)
        if (ws.isEmpty()) return null
        ws.indexOfFirst { it.contains(x, y) }.let { if (it >= 0) return it }
        // Prefer words on the same horizontal line band so dragging horizontally never jumps lines.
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

    /**
     * Strict hit: the index of the word under ([x], [y]) — inside its box, or within [tolerancePt] of it —
     * or null when the point lands in whitespace. This is the **entering** query: a press on empty paper
     * must not start a selection on the nearest word from across the page.
     *
     * [tolerancePt] is bounded, not trusted ([PdfHitTolerance]), and a word's slack is capped by its own
     * height, so a generous press radius can never reach a word across the gutter. When two boxes are within
     * one slack of the point the nearer centre answers, so the result never depends on list order.
     */
    fun hitWord(page: Int, x: Double, y: Double, tolerancePt: Double = 0.0): Int? {
        val ws = words(page)
        if (ws.isEmpty()) return null
        val slack = tolerancePt.coerceIn(0.0, PdfHitTolerance.MAX_PT)
        var best = -1
        var bestD = Double.MAX_VALUE
        for (i in ws.indices) {
            val w = ws[i]
            val h = (w.bottom - w.top).coerceAtLeast(1.0)
            val t = slack.coerceAtMost(PdfHitTolerance.WORD_HEIGHT_RATIO * h)
            if (x < w.left - t || x > w.right + t || y < w.top - t || y > w.bottom + t) continue
            val dx = w.centerX - x
            val dy = w.centerY - y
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
