package com.mobixournal.desktop.tools

import androidx.compose.ui.geometry.Offset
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
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.render.LatexLayout
import com.mobixournal.render.MathBlockInk
import com.mobixournal.render.MathSourceParser

/**
 * A `<teximage>` — and a living math block, which compiles to exactly one — painted as **typeset math**
 * through `mobix-core`'s [LatexLayout].
 *
 * Uses the bundled Liberation Serif face (italic for variables, upright for digits/operators/functions,
 * Liberation Sans/Mono when requested), centres the typeset formula horizontally in its box to match
 * Android's `LatexRenderer`, and strokes [LatexLayout]'s vector paths (radical hooks, curved delimiters,
 * curly braces) with rounded caps and joins.
 */
internal fun DrawScope.drawTexImage(tex: TexImageElement, scale: Float, measurer: TextMeasurer) {
    if (tex.latex.isBlank()) return
    val boxW = (tex.right - tex.left).coerceAtLeast(1.0)
    val boxH = (tex.bottom - tex.top).coerceAtLeast(1.0)
    val layout = LatexLayout.layout(
        MathSourceParser.parse(tex.latex, tex.extraAttrs[MathBlockInk.FLAVOR_ATTR]),
        boxH,
        boxW,
    )
    val ink = Color(tex.color)
    val offsetX = ((boxW - layout.widthPt) / 2.0).coerceAtLeast(0.0)
    val originX = tex.left + offsetX
    for (glyph in layout.glyphs) {
        if (glyph.text.isBlank()) continue
        val family = when {
            glyph.mono -> DesktopFontFiles.liberationMono
            glyph.sans -> DesktopFontFiles.liberationSans
            else -> DesktopFontFiles.liberationSerif
        }
        val measured = measurer.measure(
            text = glyph.text,
            // [scale] is pixels per point, so `.toSp()` cancels display density and matches the box.
            style = TextStyle(
                color = ink,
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
                ((tex.top + glyph.y) * scale).toFloat() - measured.firstBaseline,
            ),
        )
    }
    for (rule in layout.rules) {
        drawLine(
            color = ink,
            start = Offset(((originX + rule.x1) * scale).toFloat(), ((tex.top + rule.y1) * scale).toFloat()),
            end = Offset(((originX + rule.x2) * scale).toFloat(), ((tex.top + rule.y2) * scale).toFloat()),
            strokeWidth = (rule.widthPt * scale).toFloat().coerceIn(0.8f, 6f),
            cap = StrokeCap.Round,
        )
    }
    for (pathSpec in layout.paths) {
        if (pathSpec.points.size < 2) continue
        val path = Path().apply {
            val first = pathSpec.points.first()
            moveTo(((originX + first.x) * scale).toFloat(), ((tex.top + first.y) * scale).toFloat())
            for (k in 1 until pathSpec.points.size) {
                val pt = pathSpec.points[k]
                lineTo(((originX + pt.x) * scale).toFloat(), ((tex.top + pt.y) * scale).toFloat())
            }
        }
        drawPath(
            path = path,
            color = ink,
            style = Stroke(
                width = (pathSpec.widthPt * scale).toFloat().coerceIn(0.8f, 6f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}
