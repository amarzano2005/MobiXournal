package com.mobixournal.render

import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.Tool
import kotlin.math.max

/**
 * Compiles a rich or wrapped [TextElement] into `.xopp`-compatible positioned `<text>` elements
 * and highlight/underline/strikethrough `<stroke>`s so external `.xopp` viewers render it accurately.
 * Legacy plain [TextElement]s are returned 1:1 unchanged.
 */
object RichTextInk {

    fun of(element: TextElement): List<Element> {
        if (!element.isRichOrWrapped) return listOf(element)
        val layout = RichTextLayout.layout(element)
        val out = mutableListOf<Element>()

        for (line in layout.lines) {
            val lineY = element.y + line.topOffsetPt
            if (line.prefix != null) {
                out += TextElement(
                    font = element.font,
                    size = element.size,
                    x = element.x,
                    y = lineY,
                    color = element.color,
                    content = line.prefix,
                )
            }
            for (seg in line.segments) {
                if (seg.text.isEmpty()) continue
                val segX = element.x + line.lineXOffsetPt + seg.xOffsetPt
                if (seg.highlightColor != null && seg.text.isNotBlank()) {
                    val hlY = lineY + seg.size * 0.62
                    val hlW = max(1.0, seg.size * 1.05)
                    out += Stroke(
                        tool = Tool.HIGHLIGHTER,
                        color = seg.highlightColor,
                        capStyle = "butt",
                        points = listOf(
                            StrokePoint(segX, hlY, hlW),
                            StrokePoint(segX + seg.widthPt, hlY, hlW),
                        ),
                        uniformWidth = true,
                    )
                }
                if (seg.text.isNotBlank()) {
                    out += TextElement(
                        font = pangoFont(seg.font, seg.bold, seg.italic),
                        size = seg.size,
                        x = segX,
                        y = lineY,
                        color = seg.color,
                        content = seg.text,
                    )
                    val lineStrokeW = max(0.6, seg.size * 0.06)
                    if (seg.underline) {
                        val uY = lineY + seg.size * 1.04
                        out += Stroke(
                            tool = Tool.PEN,
                            color = seg.color,
                            capStyle = "round",
                            points = listOf(
                                StrokePoint(segX, uY, lineStrokeW),
                                StrokePoint(segX + seg.widthPt, uY, lineStrokeW),
                            ),
                            uniformWidth = true,
                        )
                    }
                    if (seg.strikethrough) {
                        val sY = lineY + seg.size * 0.56
                        out += Stroke(
                            tool = Tool.PEN,
                            color = seg.color,
                            capStyle = "round",
                            points = listOf(
                                StrokePoint(segX, sY, lineStrokeW),
                                StrokePoint(segX + seg.widthPt, sY, lineStrokeW),
                            ),
                            uniformWidth = true,
                        )
                    }
                }
            }
        }

        if (out.isEmpty()) {
            out += element.copy(
                widthPt = null,
                runs = null,
                align = TextAlign.LEFT,
                lineSpacing = 1.0,
                listKind = TextListKind.NONE,
            )
        }
        return out
    }

    private fun pangoFont(baseFont: String, bold: Boolean, italic: Boolean): String {
        val parts = mutableListOf(baseFont.ifBlank { "Sans" })
        if (bold && !baseFont.contains("Bold", ignoreCase = true)) parts += "Bold"
        if (italic && !baseFont.contains("Italic", ignoreCase = true)) parts += "Italic"
        return parts.joinToString(" ")
    }
}
