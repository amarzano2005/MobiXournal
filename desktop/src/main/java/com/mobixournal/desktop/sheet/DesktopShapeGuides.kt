package com.mobixournal.desktop.sheet

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.render.ShapeSnapGuide

/**
 * Draws the live dashed angular detent line and degree pill during post-snap adjustment
 * (`ShapeAdjuster.adjustWithGuide`), matching Android's `AndroidShapeGuides`.
 */
internal fun DrawScope.paintShapeSnapGuide(
    guide: ShapeSnapGuide?,
    viewport: Viewport,
    density: Float,
    measurer: TextMeasurer,
) {
    if (guide == null) return
    val scale = viewport.zoom * density
    val ox = viewport.offsetX * density
    val oy = viewport.offsetY * density
    val p1 = Offset((guide.x1 * scale + ox).toFloat(), (guide.y1 * scale + oy).toFloat())
    val p2 = Offset((guide.x2 * scale + ox).toFloat(), (guide.y2 * scale + oy).toFloat())
    val dash = 5.dp.toPx()
    val gap = 4.dp.toPx()

    drawLine(
        color = DesktopTheme.accent.copy(alpha = 0.8f),
        start = p1,
        end = p2,
        strokeWidth = 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f),
    )

    val layout = measurer.measure(
        text = guide.label,
        style = DesktopTheme.numeric.copy(color = DesktopTheme.onAccent),
    )
    val padH = 7.dp.toPx()
    val padV = 3.5.dp.toPx()
    val pillW = layout.size.width + padH * 2f
    val pillH = layout.size.height + padV * 2f
    val bx = (guide.badgeX * scale + ox).toFloat()
    val by = (guide.badgeY * scale + oy).toFloat()
    val margin = 6.dp.toPx()
    val left = (bx - pillW / 2f).coerceIn(margin, (size.width - margin - pillW).coerceAtLeast(margin))
    val top = (by - pillH - 8.dp.toPx()).coerceIn(margin, (size.height - margin - pillH).coerceAtLeast(margin))
    val topLeft = Offset(left, top)
    drawRoundRect(
        color = DesktopTheme.accent.copy(alpha = 0.9f),
        topLeft = topLeft,
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(topLeft.x + padH, topLeft.y + padV),
    )
}
