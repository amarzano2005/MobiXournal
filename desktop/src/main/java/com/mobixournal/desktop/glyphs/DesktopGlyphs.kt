package com.mobixournal.desktop.glyphs

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import java.util.concurrent.ConcurrentHashMap

/** Virtual coordinate grid shared by every desktop GTK-symbolic icon. */
internal const val DESKTOP_GLYPH_GRID: Float = 24f

/** Default optical stroke weight on the 24-unit desktop icon grid. */
internal const val DESKTOP_GLYPH_STROKE: Float = 1.6f

/** One geometric primitive inside a desktop-only GTK-symbolic icon. */
internal sealed interface DesktopGlyphPart {
    data class Line(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val dashed: Boolean = false,
        val strokeScale: Float = 1f,
    ) : DesktopGlyphPart

    data class Rect(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val filled: Boolean = false,
        val dashed: Boolean = false,
        val strokeScale: Float = 1f,
    ) : DesktopGlyphPart

    data class RoundRect(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val radius: Float,
        val filled: Boolean = false,
        val dashed: Boolean = false,
        val strokeScale: Float = 1f,
    ) : DesktopGlyphPart

    data class Circle(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        val filled: Boolean = false,
        val dashed: Boolean = false,
        val strokeScale: Float = 1f,
    ) : DesktopGlyphPart

    data class Polyline(
        val points: List<Pair<Float, Float>>,
        val closed: Boolean = false,
        val filled: Boolean = false,
        val dashed: Boolean = false,
        val strokeScale: Float = 1f,
    ) : DesktopGlyphPart

    data class SvgStroke(
        val d: String,
        val dashed: Boolean = false,
        val strokeScale: Float = 1f,
    ) : DesktopGlyphPart

    data class SvgFill(val d: String) : DesktopGlyphPart
}

/** Complete desktop icon definition on the 24-unit grid. */
internal data class DesktopGlyphArt(
    val parts: List<DesktopGlyphPart>,
    val strokeUnits: Float = DESKTOP_GLYPH_STROKE,
)

private val parsedSvgPaths = ConcurrentHashMap<String, Path>()

internal fun cachedDesktopSvgPath(data: String): Path =
    parsedSvgPaths.getOrPut(data) { svgPath(data) }

/** Draw [art] scaled to [side] inside the current [DrawScope]. */
internal fun DrawScope.drawDesktopGlyphArt(
    art: DesktopGlyphArt,
    color: Color,
    side: Float = size.minDimension,
) {
    val factor = side / DESKTOP_GLYPH_GRID
    val baseStroke = art.strokeUnits * factor
    for (part in art.parts) {
        drawDesktopPart(part, color, factor, baseStroke)
    }
}

/** Draw [art] scaled to [side] at an explicit top-left offset [at] on a larger canvas. */
internal fun DrawScope.drawDesktopGlyphArt(
    art: DesktopGlyphArt,
    color: Color,
    side: Float,
    at: Offset,
) {
    withTransform({ translate(at.x, at.y) }) {
        drawDesktopGlyphArt(art, color, side)
    }
}

private fun DrawScope.drawDesktopPart(
    part: DesktopGlyphPart,
    color: Color,
    s: Float,
    baseStroke: Float,
) {
    fun strokeStyle(dashed: Boolean, scaleMul: Float): Stroke {
        val effect = if (dashed) {
            PathEffect.dashPathEffect(floatArrayOf(2.4f * s, 2.0f * s), 0f)
        } else {
            null
        }
        return Stroke(
            width = baseStroke * scaleMul,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = effect,
        )
    }
    when (part) {
        is DesktopGlyphPart.Line -> drawLine(
            color = color,
            start = Offset(part.x1 * s, part.y1 * s),
            end = Offset(part.x2 * s, part.y2 * s),
            strokeWidth = baseStroke * part.strokeScale,
            cap = StrokeCap.Round,
            pathEffect = if (part.dashed) PathEffect.dashPathEffect(floatArrayOf(2.4f * s, 2.0f * s), 0f) else null,
        )
        is DesktopGlyphPart.Rect -> if (part.filled) {
            drawRect(color, Offset(part.x * s, part.y * s), Size(part.w * s, part.h * s))
        } else {
            drawRect(
                color,
                Offset(part.x * s, part.y * s),
                Size(part.w * s, part.h * s),
                style = strokeStyle(part.dashed, part.strokeScale),
            )
        }
        is DesktopGlyphPart.RoundRect -> if (part.filled) {
            drawRoundRect(
                color,
                Offset(part.x * s, part.y * s),
                Size(part.w * s, part.h * s),
                CornerRadius(part.radius * s),
            )
        } else {
            drawRoundRect(
                color,
                Offset(part.x * s, part.y * s),
                Size(part.w * s, part.h * s),
                CornerRadius(part.radius * s),
                style = strokeStyle(part.dashed, part.strokeScale),
            )
        }
        is DesktopGlyphPart.Circle -> if (part.filled) {
            drawCircle(color, part.radius * s, Offset(part.cx * s, part.cy * s))
        } else {
            drawCircle(
                color,
                part.radius * s,
                Offset(part.cx * s, part.cy * s),
                style = strokeStyle(part.dashed, part.strokeScale),
            )
        }
        is DesktopGlyphPart.Polyline -> drawPolylinePart(part, color, s, strokeStyle(part.dashed, part.strokeScale))
        is DesktopGlyphPart.SvgStroke -> scale(s, s, Offset.Zero) {
            drawPath(
                cachedDesktopSvgPath(part.d),
                color,
                style = Stroke(
                    width = baseStroke / s * part.strokeScale,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = if (part.dashed) PathEffect.dashPathEffect(floatArrayOf(2.4f, 2.0f), 0f) else null,
                ),
            )
        }
        is DesktopGlyphPart.SvgFill -> scale(s, s, Offset.Zero) {
            drawPath(cachedDesktopSvgPath(part.d), color)
        }
    }
}

private fun DrawScope.drawPolylinePart(
    part: DesktopGlyphPart.Polyline,
    color: Color,
    s: Float,
    stroke: Stroke,
) {
    if (part.points.isEmpty()) return
    val path = Path().apply {
        moveTo(part.points[0].first * s, part.points[0].second * s)
        for (i in 1 until part.points.size) {
            lineTo(part.points[i].first * s, part.points[i].second * s)
        }
        if (part.closed) close()
    }
    if (part.filled) drawPath(path, color) else drawPath(path, color, style = stroke)
}

/** Tiny helper to shorten polyline declarations inside art builders. */
internal fun poly(
    vararg pts: Pair<Float, Float>,
    closed: Boolean = false,
    filled: Boolean = false,
    dashed: Boolean = false,
    strokeScale: Float = 1f,
): DesktopGlyphPart.Polyline =
    DesktopGlyphPart.Polyline(pts.toList(), closed = closed, filled = filled, dashed = dashed, strokeScale = strokeScale)
