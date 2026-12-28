package com.mobixournal.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min

/**
 * Draws a parsed [LatexNode] tree onto an Android [Canvas] using the shared [LatexLayout].
 *
 * Uses the bundled Liberation Serif face (italic for variables, upright for digits/operators/functions,
 * Liberation Sans/Mono when requested), centres horizontally inside [bounds], and strokes vector
 * [MathPath] curves (radical hooks, tall delimiters, curly braces) with rounded caps and joins.
 */
class LatexRenderer {

    private val textPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG,
    ).apply { hinting = Paint.HINTING_OFF }
    private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    private companion object {
        const val MIN_FONT = 1f
        const val RULE_SHARE = 0.05f
    }

    /**
     * Paint [node] centred inside [bounds] (px), tinted [color], its type capped at [maxFontSize].
     * Draws nothing for an empty tree or an empty box.
     */
    fun draw(canvas: Canvas, node: LatexNode, bounds: RectF, color: Int, maxFontSize: Float) {
        if (bounds.width() <= 0f || bounds.height() <= 0f) return
        val layout = LatexLayout.layout(node, bounds.height().toDouble(), bounds.width().toDouble())
        val largest = layout.glyphs.maxOfOrNull { it.size }
            ?: layout.rules.firstOrNull()?.widthPt?.div(RULE_SHARE)
            ?: return
        val scale = min(1.0, maxFontSize / largest).toFloat()
        if (scale <= 0f) return

        textPaint.color = color
        rulePaint.color = color
        val left = bounds.left + (bounds.width() - layout.widthPt.toFloat() * scale) / 2f
        for (glyph in layout.glyphs) {
            if (glyph.text.isBlank()) continue
            textPaint.typeface = typefaceFor(glyph)
            textPaint.textSize = (glyph.size * scale).toFloat().coerceAtLeast(MIN_FONT)
            canvas.drawText(
                glyph.text,
                left + glyph.x.toFloat() * scale,
                bounds.top + glyph.y.toFloat() * scale,
                textPaint,
            )
        }
        for (rule in layout.rules) {
            rulePaint.strokeWidth = max(1f, rule.widthPt.toFloat() * scale)
            canvas.drawLine(
                left + rule.x1.toFloat() * scale,
                bounds.top + rule.y1.toFloat() * scale,
                left + rule.x2.toFloat() * scale,
                bounds.top + rule.y2.toFloat() * scale,
                rulePaint,
            )
        }
        for (pathSpec in layout.paths) {
            if (pathSpec.points.size < 2) continue
            path.reset()
            val first = pathSpec.points.first()
            path.moveTo(left + first.x.toFloat() * scale, bounds.top + first.y.toFloat() * scale)
            for (k in 1 until pathSpec.points.size) {
                val pt = pathSpec.points[k]
                path.lineTo(left + pt.x.toFloat() * scale, bounds.top + pt.y.toFloat() * scale)
            }
            rulePaint.strokeWidth = max(1f, pathSpec.widthPt.toFloat() * scale)
            canvas.drawPath(path, rulePaint)
        }
    }

    private fun typefaceFor(glyph: MathGlyph): Typeface {
        val familyName = when {
            glyph.mono -> "mono"
            glyph.sans -> "sans"
            else -> "serif"
        }
        BundledTextFonts.typefaceFor(familyName, glyph.bold, glyph.italic)?.let { return it }
        val base = when {
            glyph.mono -> Typeface.MONOSPACE
            glyph.sans -> Typeface.SANS_SERIF
            else -> Typeface.SERIF
        }
        val style = when {
            glyph.bold && glyph.italic -> Typeface.BOLD_ITALIC
            glyph.bold -> Typeface.BOLD
            glyph.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }
}
