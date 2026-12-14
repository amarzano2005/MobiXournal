package com.mobixournal.render

import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import kotlin.math.max

/**
 * Font metrics provider for [RichTextLayout]. Platform PDF emitters supply a measurer backed by the
 * embedded `PDFont`s so line wrapping, segment offsets, highlights, and vertical baselines match the
 * rendered glyphs 1:1.
 */
interface RichTextMeasurer {
    fun widthPt(text: String, font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double

    fun ascentPt(font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double =
        sizePt * RichTextLayout.DEFAULT_ASCENT_RATIO

    fun naturalLineHeightPt(font: String, bold: Boolean, italic: Boolean, sizePt: Double): Double =
        sizePt * RichTextLayout.naturalLineHeightRatio(font)
}

/** One styled visual segment placed on a single [RichTextVisualLine]. */
data class RichTextVisualSegment(
    val text: String,
    val xOffsetPt: Double,
    val widthPt: Double,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strikethrough: Boolean,
    val color: Int,
    val highlightColor: Int?,
    val font: String,
    val size: Double,
)

/** One visual line produced by [RichTextLayout]. */
data class RichTextVisualLine(
    val paragraphIndex: Int,
    val isFirstLineOfParagraph: Boolean,
    val prefix: String?,
    val prefixWidthPt: Double,
    val segments: List<RichTextVisualSegment>,
    val lineXOffsetPt: Double,
    val topOffsetPt: Double,
    val baselineYOffsetPt: Double,
    val lineHeightPt: Double,
    val maxFontSizePt: Double,
    val contentWidthPt: Double,
    val ascentPt: Double = baselineYOffsetPt - topOffsetPt,
    val naturalLineHeightPt: Double = lineHeightPt,
)

/** Full laid-out geometry for a [TextElement]. */
data class RichTextLayoutResult(
    val lines: List<RichTextVisualLine>,
    val boxWidthPt: Double,
    val boxHeightPt: Double,
)

/**
 * Pure JVM rich-text word-wrap, alignment, list-prefix, and line-metrics layout for [TextElement].
 * Uses [DEFAULT_MEASURER] ([TextAdvance]) for pure geometry/bounds and accepts a font-backed
 * [RichTextMeasurer] for 1:1 PDF layout.
 */
object RichTextLayout {

    const val DEFAULT_ASCENT_RATIO = 0.92
    const val DEFAULT_LINE_HEIGHT_RATIO = 1.17

    fun naturalLineHeightRatio(font: String): Double {
        return when (FontDescription.parse(font).family.trim().lowercase()) {
            "inter" -> 1.210
            "sans", "sans-serif", "dejavu sans", "dejavusans",
            "monospace", "mono", "dejavu sans mono", "dejavusansmono" -> 1.164
            "arial", "liberation sans", "liberationsans", "segoe ui", "calibri" -> 1.150
            "serif", "times", "times new roman", "georgia", "cambria",
            "liberation serif", "liberationserif" -> 1.150
            "courier new", "courier", "jetbrains mono", "consolas",
            "liberation mono", "liberationmono" -> 1.133
            else -> DEFAULT_LINE_HEIGHT_RATIO
        }
    }

    val DEFAULT_MEASURER: RichTextMeasurer = object : RichTextMeasurer {
        override fun widthPt(
            text: String,
            font: String,
            bold: Boolean,
            italic: Boolean,
            sizePt: Double,
        ): Double = TextAdvance.pt(text, sizePt) * if (bold) 1.05 else 1.0
    }

    private data class StyledPiece(
        val text: String,
        val isWhitespace: Boolean,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val strikethrough: Boolean,
        val color: Int,
        val highlightColor: Int?,
        val font: String,
        val size: Double,
        val widthPt: Double,
    )

    private data class RawLine(
        val paragraphIndex: Int,
        val isFirstLine: Boolean,
        val isLastLineOfParagraph: Boolean,
        val prefix: String?,
        val prefixWidthPt: Double,
        val pieces: List<StyledPiece>,
    )

    private data class PreparedLine(
        val raw: RawLine,
        val justify: Boolean,
        val segments: List<RichTextVisualSegment>?,
        val contentWidthPt: Double,
    )

    fun layout(
        element: TextElement,
        measurer: RichTextMeasurer = DEFAULT_MEASURER,
    ): RichTextLayoutResult {
        val baseFd = FontDescription.parse(element.font)
        val runs = element.runs ?: listOf(TextRun(text = element.content, bold = baseFd.bold, italic = baseFd.italic))
        val paragraphs = splitIntoParagraphs(runs)
        val baseSize = max(1.0, element.size)
        val rawLines = buildRawLines(paragraphs, element, baseFd, baseSize, measurer)

        val prepared = rawLines.map { raw ->
            val justify = element.align == TextAlign.JUSTIFY && !raw.isLastLineOfParagraph && element.widthPt != null
            if (justify) {
                PreparedLine(raw, true, null, raw.pieces.sumOf { it.widthPt })
            } else {
                val segs = buildSegments(raw.pieces, justify = false, extraSpace = 0.0, measurer = measurer)
                PreparedLine(raw, false, segs, segs.sumOf { it.widthPt })
            }
        }

        val maxContentWidth = prepared.maxOfOrNull { it.raw.prefixWidthPt + it.contentWidthPt }
            ?: measurer.widthPt(" ", element.font, baseFd.bold, baseFd.italic, baseSize)
        val boxWidthPt = element.widthPt ?: max(baseSize, maxContentWidth)
        val spacing = if (element.lineSpacing > 0.0) element.lineSpacing else 1.0
        val baseAscent = measurer.ascentPt(element.font, baseFd.bold, baseFd.italic, baseSize)
        val baseNatH = measurer.naturalLineHeightPt(element.font, baseFd.bold, baseFd.italic, baseSize)

        var yCursor = 0.0
        val visualLines = prepared.map { item ->
            val raw = item.raw
            val maxLineSize = max(baseSize, raw.pieces.maxOfOrNull { it.size } ?: baseSize)
            val lineAscentPt = max(
                baseAscent,
                raw.pieces.maxOfOrNull { measurer.ascentPt(it.font, it.bold, it.italic, it.size) } ?: baseAscent,
            )
            val naturalLineH = max(
                baseNatH,
                raw.pieces.maxOfOrNull { measurer.naturalLineHeightPt(it.font, it.bold, it.italic, it.size) } ?: baseNatH,
            )
            val lineHeightPt = naturalLineH * spacing
            val extraSpace = max(0.0, boxWidthPt - (raw.prefixWidthPt + item.contentWidthPt))
            val prefixX = when (element.align) {
                TextAlign.LEFT, TextAlign.JUSTIFY -> 0.0
                TextAlign.CENTER -> extraSpace / 2.0
                TextAlign.RIGHT -> extraSpace
            }
            val segments = item.segments ?: buildSegments(raw.pieces, justify = true, extraSpace = extraSpace, measurer = measurer)
            val visual = RichTextVisualLine(
                paragraphIndex = raw.paragraphIndex,
                isFirstLineOfParagraph = raw.isFirstLine,
                prefix = raw.prefix,
                prefixWidthPt = raw.prefixWidthPt,
                segments = segments,
                lineXOffsetPt = prefixX + raw.prefixWidthPt,
                topOffsetPt = yCursor,
                baselineYOffsetPt = yCursor + lineAscentPt,
                lineHeightPt = lineHeightPt,
                maxFontSizePt = maxLineSize,
                contentWidthPt = item.contentWidthPt,
                ascentPt = lineAscentPt,
                naturalLineHeightPt = naturalLineH,
            )
            yCursor += lineHeightPt
            visual
        }

        val boxHeightPt = max(baseNatH * spacing, yCursor)
        return RichTextLayoutResult(
            lines = visualLines,
            boxWidthPt = boxWidthPt,
            boxHeightPt = boxHeightPt,
        )
    }

    private fun buildRawLines(
        paragraphs: List<List<TextRun>>,
        element: TextElement,
        baseFd: FontDescription,
        baseSize: Double,
        measurer: RichTextMeasurer,
    ): List<RawLine> {
        val rawLines = mutableListOf<RawLine>()
        paragraphs.forEachIndexed { pIdx, pRuns ->
            val prefix = when (element.listKind) {
                TextListKind.NONE -> null
                TextListKind.BULLET -> "• "
                TextListKind.NUMBERED -> "${pIdx + 1}. "
            }
            val prefixWidth = if (prefix != null) {
                measurer.widthPt(prefix, element.font, baseFd.bold, baseFd.italic, baseSize)
            } else {
                0.0
            }
            val pieces = tokenizeRuns(pRuns, element, measurer)
            val wrapped = wrapParagraph(pieces, element.widthPt, prefixWidth, measurer)
            wrapped.forEachIndexed { lIdx, linePieces ->
                rawLines += RawLine(
                    paragraphIndex = pIdx,
                    isFirstLine = lIdx == 0,
                    isLastLineOfParagraph = lIdx == wrapped.lastIndex,
                    prefix = if (lIdx == 0) prefix else null,
                    prefixWidthPt = if (lIdx == 0) prefixWidth else 0.0,
                    pieces = linePieces,
                )
            }
        }
        return rawLines
    }

    private fun splitIntoParagraphs(runs: List<TextRun>): List<List<TextRun>> {
        if (runs.isEmpty()) return listOf(emptyList())
        val paragraphs = mutableListOf<MutableList<TextRun>>(mutableListOf())
        for (run in runs) {
            val parts = run.text.split('\n')
            parts.forEachIndexed { idx, part ->
                if (idx > 0) paragraphs += mutableListOf<TextRun>()
                if (part.isNotEmpty()) {
                    paragraphs.last() += run.copy(text = part)
                }
            }
        }
        return paragraphs
    }

    private fun tokenizeRuns(
        runs: List<TextRun>,
        defaults: TextElement,
        measurer: RichTextMeasurer,
    ): List<StyledPiece> {
        val out = mutableListOf<StyledPiece>()
        for (run in runs) {
            val font = run.font ?: defaults.font
            val desc = FontDescription.parse(font)
            val isBold = run.bold || (run.font != null && desc.bold)
            val isItalic = run.italic || (run.font != null && desc.italic)
            val size = max(1.0, run.size ?: defaults.size)
            val color = run.color ?: defaults.color
            var i = 0
            while (i < run.text.length) {
                val isWs = run.text[i].isWhitespace()
                var j = i + 1
                while (j < run.text.length && run.text[j].isWhitespace() == isWs) j++
                val token = run.text.substring(i, j)
                out += StyledPiece(
                    text = token,
                    isWhitespace = isWs,
                    bold = isBold,
                    italic = isItalic,
                    underline = run.underline,
                    strikethrough = run.strikethrough,
                    color = color,
                    highlightColor = run.highlightColor,
                    font = font,
                    size = size,
                    widthPt = measurer.widthPt(token, font, isBold, isItalic, size),
                )
                i = j
            }
        }
        return out
    }

    private sealed interface WrapToken {
        data class Space(val piece: StyledPiece) : WrapToken
        data class Word(val pieces: List<StyledPiece>, val widthPt: Double) : WrapToken
    }

    private fun groupClusters(pieces: List<StyledPiece>): List<WrapToken> {
        val tokens = mutableListOf<WrapToken>()
        var word = mutableListOf<StyledPiece>()
        var wordW = 0.0
        for (p in pieces) {
            if (p.isWhitespace) {
                if (word.isNotEmpty()) {
                    tokens += WrapToken.Word(word, wordW)
                    word = mutableListOf()
                    wordW = 0.0
                }
                tokens += WrapToken.Space(p)
            } else {
                word += p
                wordW += p.widthPt
            }
        }
        if (word.isNotEmpty()) tokens += WrapToken.Word(word, wordW)
        return tokens
    }

    private fun wrapParagraph(
        pieces: List<StyledPiece>,
        widthPt: Double?,
        firstLinePrefixWidthPt: Double,
        measurer: RichTextMeasurer,
    ): List<List<StyledPiece>> {
        if (pieces.isEmpty()) return listOf(emptyList())
        if (widthPt == null) return listOf(pieces)

        val fullLineW = max(12.0, widthPt)
        var maxLineW = max(12.0, widthPt - firstLinePrefixWidthPt)
        val lines = mutableListOf<List<StyledPiece>>()
        var current = mutableListOf<StyledPiece>()
        var currentW = 0.0

        for (token in groupClusters(pieces)) {
            when (token) {
                is WrapToken.Space -> {
                    val ws = token.piece
                    if (current.isNotEmpty() && currentW + ws.widthPt > maxLineW) {
                        lines += current
                        current = mutableListOf()
                        currentW = 0.0
                        maxLineW = fullLineW
                    } else {
                        current += ws
                        currentW += ws.widthPt
                    }
                }
                is WrapToken.Word -> {
                    if (current.isNotEmpty() && currentW + token.widthPt > maxLineW) {
                        lines += trimTrailingWhitespace(current)
                        current = mutableListOf()
                        currentW = 0.0
                        maxLineW = fullLineW
                    }
                    if (token.widthPt > maxLineW) {
                        for (piece in token.pieces) {
                            for (ch in piece.text) {
                                val chStr = ch.toString()
                                val chW = measurer.widthPt(chStr, piece.font, piece.bold, piece.italic, piece.size)
                                if (current.isNotEmpty() && currentW + chW > maxLineW) {
                                    lines += current
                                    current = mutableListOf()
                                    currentW = 0.0
                                    maxLineW = fullLineW
                                }
                                current += piece.copy(text = chStr, widthPt = chW)
                                currentW += chW
                            }
                        }
                    } else {
                        current.addAll(token.pieces)
                        currentW += token.widthPt
                    }
                }
            }
        }
        if (current.isNotEmpty() || lines.isEmpty()) lines += current
        return lines
    }

    private fun trimTrailingWhitespace(pieces: MutableList<StyledPiece>): List<StyledPiece> {
        while (pieces.isNotEmpty() && pieces.last().isWhitespace) {
            pieces.removeAt(pieces.lastIndex)
        }
        return pieces
    }

    private fun buildSegments(
        pieces: List<StyledPiece>,
        justify: Boolean,
        extraSpace: Double,
        measurer: RichTextMeasurer,
    ): List<RichTextVisualSegment> {
        if (pieces.isEmpty()) return emptyList()
        val wsCount = if (justify) pieces.count { it.isWhitespace } else 0
        val extraPerWs = if (wsCount > 0) extraSpace / wsCount else 0.0

        val segments = mutableListOf<RichTextVisualSegment>()
        var x = 0.0
        for (p in pieces) {
            val w = p.widthPt + if (p.isWhitespace) extraPerWs else 0.0
            val last = segments.lastOrNull()
            if (last != null && sameStyle(last, p) && extraPerWs == 0.0) {
                val mergedText = last.text + p.text
                val mergedWidth = measurer.widthPt(mergedText, last.font, last.bold, last.italic, last.size)
                val delta = mergedWidth - last.widthPt
                segments[segments.lastIndex] = last.copy(
                    text = mergedText,
                    widthPt = mergedWidth,
                )
                x += delta
            } else {
                segments += RichTextVisualSegment(
                    text = p.text,
                    xOffsetPt = x,
                    widthPt = w,
                    bold = p.bold,
                    italic = p.italic,
                    underline = p.underline,
                    strikethrough = p.strikethrough,
                    color = p.color,
                    highlightColor = p.highlightColor,
                    font = p.font,
                    size = p.size,
                )
                x += w
            }
        }
        return segments
    }

    private fun sameStyle(seg: RichTextVisualSegment, p: StyledPiece): Boolean =
        seg.bold == p.bold &&
            seg.italic == p.italic &&
            seg.underline == p.underline &&
            seg.strikethrough == p.strikethrough &&
            seg.color == p.color &&
            seg.highlightColor == p.highlightColor &&
            seg.font == p.font &&
            seg.size == p.size
}
