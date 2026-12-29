package com.mobixournal.desktop.math

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.mobixournal.desktop.tools.DesktopFontFiles
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.render.LatexLayout
import com.mobixournal.render.MathBlockInk
import com.mobixournal.render.MathSourceParser

/**
 * Paints a `<teximage>` or living [MathBlockElement] as **typeset math** through `mobix-core`'s
 * [LatexLayout], using bundled `STIX Two Math` for math glyphs and Liberation faces for prose runs.
 */
internal fun DrawScope.drawTexImage(tex: TexImageElement, scale: Float, measurer: TextMeasurer) {
    if (tex.latex.isBlank()) return
    drawFormulaBox(
        source = tex.latex,
        flavor = MathSourceParser.flavorOf(tex.extraAttrs[MathBlockInk.FLAVOR_ATTR]),
        leftPt = tex.left,
        topPt = tex.top,
        widthPt = (tex.right - tex.left).coerceAtLeast(1.0),
        heightPt = (tex.bottom - tex.top).coerceAtLeast(1.0),
        colorArgb = tex.color,
        align = MathBlockInk.alignOf(tex.extraAttrs[MathBlockInk.ALIGN_ATTR]),
        fontSizePt = MathBlockInk.fontSizeOf(tex.extraAttrs[MathBlockInk.FONT_SIZE_ATTR]),
        backgroundColorArgb = MathBlockInk.bgColorOf(tex.extraAttrs[MathBlockInk.BG_COLOR_ATTR]),
        scale = scale,
        measurer = measurer,
    )
}

internal fun DrawScope.drawMathBlock(block: MathBlockElement, scale: Float, measurer: TextMeasurer) {
    if (block.source.isBlank()) return
    drawFormulaBox(
        source = block.source,
        flavor = block.flavor,
        leftPt = block.left,
        topPt = block.top,
        widthPt = (block.right - block.left).coerceAtLeast(1.0),
        heightPt = (block.bottom - block.top).coerceAtLeast(1.0),
        colorArgb = block.color,
        align = block.align,
        fontSizePt = block.fontSizePt,
        backgroundColorArgb = block.backgroundColor,
        scale = scale,
        measurer = measurer,
    )
}

internal fun DrawScope.drawFormulaBox(
    source: String,
    flavor: MathFlavor,
    leftPt: Double,
    topPt: Double,
    widthPt: Double,
    heightPt: Double,
    colorArgb: Int,
    align: MathAlign = MathAlign.CENTER,
    fontSizePt: Double? = null,
    backgroundColorArgb: Int? = null,
    scale: Float,
    measurer: TextMeasurer,
) {
    backgroundColorArgb?.let { bg ->
        if ((bg ushr 24) and 0xFF > 0) {
            drawRoundRect(
                color = Color(bg),
                topLeft = Offset((leftPt * scale).toFloat(), (topPt * scale).toFloat()),
                size = Size((widthPt * scale).toFloat(), (heightPt * scale).toFloat()),
                cornerRadius = CornerRadius((4f * scale).coerceIn(2f, 12f)),
            )
        }
    }
    val layout = LatexLayout.layout(
        MathSourceParser.parse(source, flavor),
        heightPt,
        widthPt,
        fixedFontSizePt = fontSizePt,
    )
    val originX = leftPt + LatexLayout.alignedOffsetX(widthPt, layout.widthPt, align)
    for (glyph in layout.glyphs) {
        if (glyph.text.isBlank()) continue
        val family = when {
            glyph.mathFont -> DesktopFontFiles.stixTwoMath
            glyph.mono -> DesktopFontFiles.liberationMono
            glyph.sans -> DesktopFontFiles.liberationSans
            else -> DesktopFontFiles.liberationSerif
        }
        val measured = measurer.measure(
            text = glyph.text,
            style = TextStyle(
                color = Color(glyph.colorArgb ?: colorArgb),
                fontSize = (glyph.size * scale).toFloat().toSp(),
                fontFamily = family,
                fontStyle = if (glyph.italic) FontStyle.Italic else FontStyle.Normal,
                fontWeight = if (glyph.bold) FontWeight.Bold else FontWeight.Normal,
            ),
        )
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                ((originX + glyph.x) * scale).toFloat(),
                ((topPt + glyph.y) * scale).toFloat() - measured.firstBaseline,
            ),
        )
    }
    for (rule in layout.rules) {
        drawLine(
            color = Color(rule.colorArgb ?: colorArgb),
            start = Offset(((originX + rule.x1) * scale).toFloat(), ((topPt + rule.y1) * scale).toFloat()),
            end = Offset(((originX + rule.x2) * scale).toFloat(), ((topPt + rule.y2) * scale).toFloat()),
            strokeWidth = (rule.widthPt * scale).toFloat().coerceIn(0.8f, 6f),
            cap = StrokeCap.Round,
        )
    }
    for (pathSpec in layout.paths) {
        if (pathSpec.points.size < 2) continue
        val path = Path().apply {
            val first = pathSpec.points.first()
            moveTo(((originX + first.x) * scale).toFloat(), ((topPt + first.y) * scale).toFloat())
            for (k in 1 until pathSpec.points.size) {
                val pt = pathSpec.points[k]
                lineTo(((originX + pt.x) * scale).toFloat(), ((topPt + pt.y) * scale).toFloat())
            }
        }
        drawPath(
            path = path,
            color = Color(pathSpec.colorArgb ?: colorArgb),
            style = Stroke(
                width = (pathSpec.widthPt * scale).toFloat().coerceIn(0.8f, 6f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}
