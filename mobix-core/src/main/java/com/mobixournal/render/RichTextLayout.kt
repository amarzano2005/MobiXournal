package com.mobixournal.render

import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import kotlin.math.max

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
)

/** Full laid-out geometry for a [TextElement]. */
data class RichTextLayoutResult(
    val lines: List<RichTextVisualLine>,
    val boxWidthPt: Double,
    val boxHeightPt: Double,
)

/**
 * Pure JVM rich-text word-wrap, alignment, list-prefix, and line-metrics layout for [TextElement].
 * Uses [TextAdvance] for glyph width estimation so layout and bounds match across shells and exports.
 */
object RichTextLayout {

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
        val indentPt: Double,
        val pieces: List<StyledPiece>,
    )

    fun layout(element: TextElement): RichTextLayoutResult {
        val runs = element.runs ?: listOf(TextRun(text = element.content))
        val paragraphs = splitIntoParagraphs(runs)
        val baseSize = max(1.0, element.size)
        val rawLines = mutableListOf<RawLine>()

        paragraphs.forEachIndexed { pIdx, pRuns ->
            val prefix = when (element.listKind) {
                TextListKind.NONE -> null
                TextListKind.BULLET -> "• "
                TextListKind.NUMBERED -> "${pIdx + 1}. "
            }
            val prefixWidth = if (prefix != null) TextAdvance.pt(prefix, baseSize) else 0.0
            val indentPt = if (prefix != null) max(prefixWidth, baseSize * 1.1) else 0.0
            val pieces = tokenizeRuns(pRuns, element)
            val wrapped = wrapParagraph(pieces, element.widthPt, indentPt)
            wrapped.forEachIndexed { lIdx, linePieces ->
                rawLines += RawLine(
                    paragraphIndex = pIdx,
                    isFirstLine = lIdx == 0,
                    isLastLineOfParagraph = lIdx == wrapped.lastIndex,
                    prefix = if (lIdx == 0) prefix else null,
                    prefixWidthPt = if (lIdx == 0) prefixWidth else 0.0,
                    indentPt = indentPt,
                    pieces = linePieces,
                )
            }
        }

        val maxContentWidth = rawLines.maxOfOrNull { line ->
            line.indentPt + line.pieces.sumOf { it.widthPt }
        } ?: TextAdvance.pt(" ", baseSize)
        val boxWidthPt = element.widthPt ?: max(baseSize, maxContentWidth)

        var yCursor = 0.0
        val visualLines = mutableListOf<RichTextVisualLine>()
        val spacing = if (element.lineSpacing > 0.0) element.lineSpacing else 1.0

        for (raw in rawLines) {
            val maxLineSize = max(baseSize, raw.pieces.maxOfOrNull { it.size } ?: baseSize)
            val lineHeightPt = maxLineSize * InkTokens.FIGURE_LABEL_LINE_H * spacing
            val contentWidthPt = raw.pieces.sumOf { it.widthPt }
            val availWidth = max(1.0, boxWidthPt - raw.indentPt)
            val extraSpace = max(0.0, availWidth - contentWidthPt)

            val alignOffset = when (element.align) {
                TextAlign.LEFT, TextAlign.JUSTIFY -> raw.indentPt
                TextAlign.CENTER -> raw.indentPt + extraSpace / 2.0
                TextAlign.RIGHT -> raw.indentPt + extraSpace
            }

            val segments = buildSegments(
                pieces = raw.pieces,
                justify = element.align == TextAlign.JUSTIFY && !raw.isLastLineOfParagraph && element.widthPt != null,
                extraSpace = extraSpace,
            )

            visualLines += RichTextVisualLine(
                paragraphIndex = raw.paragraphIndex,
                isFirstLineOfParagraph = raw.isFirstLine,
                prefix = raw.prefix,
                prefixWidthPt = raw.prefixWidthPt,
                segments = segments,
                lineXOffsetPt = alignOffset,
                topOffsetPt = yCursor,
                baselineYOffsetPt = yCursor + maxLineSize * 0.85,
                lineHeightPt = lineHeightPt,
                maxFontSizePt = maxLineSize,
                contentWidthPt = contentWidthPt,
            )
            yCursor += lineHeightPt
        }

        val boxHeightPt = max(baseSize * InkTokens.FIGURE_LABEL_LINE_H * spacing, yCursor)
        return RichTextLayoutResult(
            lines = visualLines,
            boxWidthPt = boxWidthPt,
            boxHeightPt = boxHeightPt,
        )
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

    private fun tokenizeRuns(runs: List<TextRun>, defaults: TextElement): List<StyledPiece> {
        val out = mutableListOf<StyledPiece>()
        for (run in runs) {
            val font = run.font ?: defaults.font
            val size = max(1.0, run.size ?: defaults.size)
            val color = run.color ?: defaults.color
            val boldFactor = if (run.bold) 1.05 else 1.0
            var i = 0
            while (i < run.text.length) {
                val isWs = run.text[i].isWhitespace()
                var j = i + 1
                while (j < run.text.length && run.text[j].isWhitespace() == isWs) j++
                val token = run.text.substring(i, j)
                out += StyledPiece(
                    text = token,
                    isWhitespace = isWs,
                    bold = run.bold,
                    italic = run.italic,
                    underline = run.underline,
                    strikethrough = run.strikethrough,
                    color = color,
                    highlightColor = run.highlightColor,
                    font = font,
                    size = size,
                    widthPt = TextAdvance.pt(token, size) * boldFactor,
                )
                i = j
            }
        }
        return out
    }

    private fun wrapParagraph(
        pieces: List<StyledPiece>,
        widthPt: Double?,
        indentPt: Double,
    ): List<List<StyledPiece>> {
        if (pieces.isEmpty()) return listOf(emptyList())
        if (widthPt == null) return listOf(pieces)

        val maxLineW = max(12.0, widthPt - indentPt)
        val lines = mutableListOf<List<StyledPiece>>()
        var current = mutableListOf<StyledPiece>()
        var currentW = 0.0

        for (piece in pieces) {
            if (current.isNotEmpty() && currentW + piece.widthPt > maxLineW) {
                if (piece.isWhitespace) {
                    lines += current
                    current = mutableListOf()
                    currentW = 0.0
                    continue
                }
                lines += trimTrailingWhitespace(current)
                current = mutableListOf()
                currentW = 0.0
            }

            if (piece.widthPt > maxLineW && !piece.isWhitespace && piece.text.length > 1) {
                for (ch in piece.text) {
                    val chStr = ch.toString()
                    val chW = TextAdvance.pt(chStr, piece.size) * if (piece.bold) 1.05 else 1.0
                    if (current.isNotEmpty() && currentW + chW > maxLineW) {
                        lines += current
                        current = mutableListOf()
                        currentW = 0.0
                    }
                    current += piece.copy(text = chStr, widthPt = chW)
                    currentW += chW
                }
            } else {
                current += piece
                currentW += piece.widthPt
            }
        }
        if (current.isNotEmpty() || lines.isEmpty()) {
            lines += current
        }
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
    ): List<RichTextVisualSegment> {
        if (pieces.isEmpty()) return emptyList()
        val wsCount = if (justify) pieces.count { it.isWhitespace } else 0
        val extraPerWs = if (wsCount > 0) extraSpace / wsCount else 0.0

        val segments = mutableListOf<RichTextVisualSegment>()
        var x = 0.0
        for (p in pieces) {
            val w = p.widthPt + if (p.isWhitespace) extraPerWs else 0.0
            val last = segments.lastOrNull()
            if (last != null && !p.isWhitespace && sameStyle(last, p) && extraPerWs == 0.0) {
                segments[segments.lastIndex] = last.copy(
                    text = last.text + p.text,
                    widthPt = last.widthPt + w,
                )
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
            }
            x += w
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
