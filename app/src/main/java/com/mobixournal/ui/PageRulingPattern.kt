package com.mobixournal.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/** Render a miniature paper ruling pattern preview inside a settings swatch or picker card. */
internal fun DrawScope.drawRulingPattern(
    style: String,
    lineColor: Color,
    rulingMm: Double,
    width: Float,
    height: Float,
) {
    val step = (rulingMm.toFloat() * 1.6f).coerceIn(5f, 16f).dp.toPx()
    when (style) {
        "lined", "ruled" -> {
            var y = step
            while (y < height - 2f) {
                drawLine(lineColor, Offset(2f, y), Offset(width - 2f, y), 0.9.dp.toPx())
                y += step
            }
            if (style == "ruled") {
                val marginX = width * 0.22f
                drawLine(Color(DEFAULT_RULED_MARGIN_ARGB).copy(alpha = 0.7f), Offset(marginX, 0f), Offset(marginX, height), 0.9.dp.toPx())
            }
        }
        "graph" -> {
            var y = step
            while (y < height) {
                drawLine(lineColor, Offset(0f, y), Offset(width, y), 0.75.dp.toPx())
                y += step
            }
            var x = step
            while (x < width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, height), 0.75.dp.toPx())
                x += step
            }
        }
        "dotted" -> {
            var y = step
            while (y < height - 2f) {
                var x = step
                while (x < width - 2f) {
                    drawCircle(lineColor, radius = 0.9.dp.toPx(), center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        "isograph" -> {
            val d = step * 1.3f
            var i = -height
            while (i < width + height) {
                drawLine(lineColor, Offset(i, 0f), Offset(i + height * 0.58f, height), 0.7.dp.toPx())
                drawLine(lineColor, Offset(i, 0f), Offset(i - height * 0.58f, height), 0.7.dp.toPx())
                i += d
            }
        }
    }
}

/** Preview overlay of the drawn Cornell rule layer before the user commits Page setup. */
internal fun DrawScope.drawCornellPreviewOverlay(lineColor: Color, width: Float, height: Float) {
    val stroke = 1.dp.toPx()
    val topY = height * 0.14f
    val bottomY = height * 0.80f
    val cueX = width * 0.28f
    drawLine(lineColor, Offset(0f, topY), Offset(width, topY), stroke)
    drawLine(lineColor, Offset(cueX, topY), Offset(cueX, bottomY), stroke)
    drawLine(lineColor, Offset(0f, bottomY), Offset(width, bottomY), stroke)
}
