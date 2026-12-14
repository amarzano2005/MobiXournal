package com.mobixournal.render

import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextElement

/**
 * Compiles rich or wrapped [TextElement]s into ordered PDF ops (`PdfFill` highlights underneath,
 * `PdfText` runs on top, then `PdfPath` underlines/strikethroughs) using [RichTextLayout].
 */
internal object PdfRichTextOps {

    fun emit(
        tx: TextElement,
        t: PdfPageTransform,
        ops: MutableList<PdfOp>,
        measurer: RichTextMeasurer?,
    ) {
        val activeMeasurer = measurer ?: RichTextLayout.DEFAULT_MEASURER
        val layout = RichTextLayout.layout(tx, activeMeasurer)
        val baseFd = FontDescription.parse(tx.font)

        for (line in layout.lines) {
            val baselineY = tx.y + line.baselineYOffsetPt
            emitHighlights(tx, t, ops, line, baselineY, activeMeasurer)
            emitTextRuns(tx, t, ops, line, baselineY, baseFd)
            emitDecorations(tx, t, ops, line, baselineY)
        }
    }

    private fun emitHighlights(
        tx: TextElement,
        t: PdfPageTransform,
        ops: MutableList<PdfOp>,
        line: RichTextVisualLine,
        baselineY: Double,
        measurer: RichTextMeasurer,
    ) {
        for (seg in line.segments) {
            val hlColor = seg.highlightColor ?: continue
            if (seg.widthPt <= 0.0 || seg.text.isEmpty()) continue
            val segX = tx.x + line.lineXOffsetPt + seg.xOffsetPt
            val segAscent = measurer.ascentPt(seg.font, seg.bold, seg.italic, seg.size)
            val segNatH = measurer.naturalLineHeightPt(seg.font, seg.bold, seg.italic, seg.size)
            val hlTop = baselineY - segAscent
            val hlBottom = hlTop + segNatH
            ops += PdfFill(
                points = listOf(
                    PdfPoint(t.x(segX), t.y(hlTop)),
                    PdfPoint(t.x(segX + seg.widthPt), t.y(hlTop)),
                    PdfPoint(t.x(segX + seg.widthPt), t.y(hlBottom)),
                    PdfPoint(t.x(segX), t.y(hlBottom)),
                ),
                colour = hlColor,
                alpha = ((hlColor ushr 24) and 0xFF) / 255f,
                multiply = false,
            )
        }
    }

    private fun emitTextRuns(
        tx: TextElement,
        t: PdfPageTransform,
        ops: MutableList<PdfOp>,
        line: RichTextVisualLine,
        baselineY: Double,
        baseFd: FontDescription,
    ) {
        if (line.prefix != null) {
            val prefixLines = listOf(line.prefix)
            val prefixX = tx.x + line.lineXOffsetPt - line.prefixWidthPt
            ops += PdfText(
                lines = prefixLines,
                font = PdfFontRef.Named(
                    family = baseFd.family,
                    bold = baseFd.bold,
                    italic = baseFd.italic,
                    fallback = PdfFontRef.forRun(prefixLines, PdfFontFace.of(tx.font)),
                ),
                size = tx.size,
                colour = tx.color,
                x = t.x(prefixX),
                y = t.y(baselineY),
                lineHeight = line.lineHeightPt,
            )
        }
        for (seg in line.segments) {
            if (seg.text.isBlank()) continue
            val segX = tx.x + line.lineXOffsetPt + seg.xOffsetPt
            val segLines = listOf(seg.text)
            val segFd = FontDescription.parse(seg.font)
            val segFace = PdfFontFace.of(segFd.copy(bold = seg.bold, italic = seg.italic).compose())
            ops += PdfText(
                lines = segLines,
                font = PdfFontRef.Named(
                    family = segFd.family,
                    bold = seg.bold,
                    italic = seg.italic,
                    fallback = PdfFontRef.forRun(segLines, segFace),
                ),
                size = seg.size,
                colour = seg.color,
                x = t.x(segX),
                y = t.y(baselineY),
                lineHeight = line.lineHeightPt,
            )
        }
    }

    private fun emitDecorations(
        tx: TextElement,
        t: PdfPageTransform,
        ops: MutableList<PdfOp>,
        line: RichTextVisualLine,
        baselineY: Double,
    ) {
        for (seg in line.segments) {
            if (seg.widthPt <= 0.0 || seg.text.isEmpty()) continue
            val segX = tx.x + line.lineXOffsetPt + seg.xOffsetPt
            val ruleWidth = maxOf(0.5, seg.size * 0.06)
            if (seg.underline) {
                val uY = baselineY + seg.size * 0.12
                ops += PdfPath(
                    points = listOf(
                        PdfPoint(t.x(segX), t.y(uY)),
                        PdfPoint(t.x(segX + seg.widthPt), t.y(uY)),
                    ),
                    colour = seg.color,
                    alpha = 1f,
                    multiply = false,
                    width = ruleWidth,
                )
            }
            if (seg.strikethrough) {
                val sY = baselineY - seg.size * 0.28
                ops += PdfPath(
                    points = listOf(
                        PdfPoint(t.x(segX), t.y(sY)),
                        PdfPoint(t.x(segX + seg.widthPt), t.y(sY)),
                    ),
                    colour = seg.color,
                    alpha = 1f,
                    multiply = false,
                    width = ruleWidth,
                )
            }
        }
    }
}
