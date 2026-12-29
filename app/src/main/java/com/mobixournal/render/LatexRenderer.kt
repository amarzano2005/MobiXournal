package com.mobixournal.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.mobixournal.format.model.MathAlign
import kotlin.math.max
import kotlin.math.min

/**
 * Draws a parsed [LatexNode] tree onto an Android [Canvas] using the shared [LatexLayout].
 *
 * Always lays out in **page points** (avoiding the 48 pt clamp on zoomed/high-DPI screens) and
 * scales cleanly to screen pixels. Uses bundled `STIX Two Math` for math glyphs and Liberation
 * Serif/Sans/Mono for prose `\text{...}` runs, honoring [MathAlign], optional explicit font size,
 * callout box background fill, and per-glyph/rule/path colours.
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
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()

    private companion object {
        const val MIN_FONT = 1f
        const val RULE_SHARE = 0.05f
    }

    /**
     * Paint [node] inside [bounds] (screen px) laid out in page points ([boxWidthPt] × [boxHeightPt]).
     * When [boxWidthPt]/[boxHeightPt] are omitted, [bounds] is divided by [renderScale].
     */
    fun draw(
        canvas: Canvas,
        node: LatexNode,
        bounds: RectF,
        color: Int,
        maxFontSize: Float,
        renderScale: Float = 1f,
        boxWidthPt: Double = (bounds.width() / renderScale.coerceAtLeast(0.01f)).toDouble(),
        boxHeightPt: Double = (bounds.height() / renderScale.coerceAtLeast(0.01f)).toDouble(),
        align: MathAlign = MathAlign.CENTER,
        fontSizePt: Double? = null,
        backgroundColor: Int? = null,
    ) {
        if (bounds.width() <= 0f || bounds.height() <= 0f) return
        val safeW = boxWidthPt.coerceAtLeast(1.0)
        val safeH = boxHeightPt.coerceAtLeast(1.0)
        backgroundColor?.let { bg ->
            if ((bg ushr 24) and 0xFF > 0) {
                fillPaint.color = bg
                val radius = (4f * renderScale).coerceIn(2f, 16f)
                canvas.drawRoundRect(bounds, radius, radius, fillPaint)
            }
        }
        val layout = LatexLayout.layout(node, safeH, safeW, fixedFontSizePt = fontSizePt)
        val largestPt = layout.glyphs.maxOfOrNull { it.size }
            ?: layout.rules.firstOrNull()?.widthPt?.div(RULE_SHARE)
            ?: return
        val pxScale = min(bounds.width() / safeW.toFloat(), bounds.height() / safeH.toFloat())
        val maxPtScale = if (fontSizePt == null && maxFontSize > 0f) (maxFontSize / (largestPt * pxScale)).toFloat() else 1f
        val scale = (pxScale * min(1f, maxPtScale)).coerceAtLeast(0f)
        if (scale <= 0f) return

        val originXPt = LatexLayout.alignedOffsetX(safeW, layout.widthPt, align).toFloat()
        val left = bounds.left + originXPt * scale
        val top = bounds.top + ((bounds.height() - safeH.toFloat() * scale) / 2f).coerceAtLeast(0f)
        for (glyph in layout.glyphs) {
            if (glyph.text.isBlank()) continue
            textPaint.color = glyph.colorArgb ?: color
            textPaint.typeface = typefaceFor(glyph)
            textPaint.textSize = (glyph.size * scale).toFloat().coerceAtLeast(MIN_FONT)
            canvas.drawText(glyph.text, left + glyph.x.toFloat() * scale, top + glyph.y.toFloat() * scale, textPaint)
        }
        for (rule in layout.rules) {
            rulePaint.color = rule.colorArgb ?: color
            rulePaint.strokeWidth = max(0.9f, rule.widthPt.toFloat() * scale)
            canvas.drawLine(
                left + rule.x1.toFloat() * scale, top + rule.y1.toFloat() * scale,
                left + rule.x2.toFloat() * scale, top + rule.y2.toFloat() * scale,
                rulePaint,
            )
        }
        for (pathSpec in layout.paths) {
            if (pathSpec.points.size < 2) continue
            path.reset()
            val first = pathSpec.points.first()
            path.moveTo(left + first.x.toFloat() * scale, top + first.y.toFloat() * scale)
            for (k in 1 until pathSpec.points.size) {
                val pt = pathSpec.points[k]
                path.lineTo(left + pt.x.toFloat() * scale, top + pt.y.toFloat() * scale)
            }
            rulePaint.color = pathSpec.colorArgb ?: color
            rulePaint.strokeWidth = max(0.9f, pathSpec.widthPt.toFloat() * scale)
            canvas.drawPath(path, rulePaint)
        }
    }

    private fun typefaceFor(glyph: MathGlyph): Typeface {
        if (glyph.mathFont) {
            BundledTextFonts.mathTypeface()?.let { return it }
        }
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
