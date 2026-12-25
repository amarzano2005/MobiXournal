package com.mobixournal.desktop.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme

/**
 * Classic GTK3 `GtkFrame` (`fieldset` / `legend`) container.
 *
 * Draws a crisp `1 dp` rounded frame in [DesktopTheme.borderSubtle] with a genuine open gap along
 * the top edge for [title], so it works cleanly over any surface without opaque background hacks.
 */
@Composable
internal fun DesktopGroupBox(
    title: String,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 8.dp,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val borderColor = DesktopTheme.borderSubtle
    var titleWidthPx by remember { mutableFloatStateOf(0f) }
    var titleHeightPx by remember { mutableFloatStateOf(0f) }
    var hasTitleBox by remember { mutableStateOf(false) }
    var trailingWidthPx by remember { mutableFloatStateOf(0f) }

    val cornerPx = with(density) { DesktopTheme.controlRadius.toPx() }
    val strokePx = with(density) { 1.dp.toPx() }
    val legendInsetPx = with(density) { 12.dp.toPx() }
    val legendPadPx = with(density) { 5.dp.toPx() }

    Box(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawGroupBoxFrame(
                    color = borderColor,
                    cornerPx = cornerPx,
                    strokePx = strokePx,
                    legendInsetPx = legendInsetPx,
                    legendPadPx = legendPadPx,
                    titleWidthPx = titleWidthPx,
                    titleHeightPx = titleHeightPx,
                    hasTitleBox = hasTitleBox,
                    trailingWidthPx = if (trailing != null) trailingWidthPx else 0f,
                )
            },
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    color = DesktopTheme.ink,
                    style = DesktopTheme.heading,
                    maxLines = 1,
                    modifier = Modifier.onSizeChanged {
                        titleWidthPx = it.width.toFloat()
                        titleHeightPx = it.height.toFloat() + with(density) { 12.dp.toPx() }
                        hasTitleBox = true
                    },
                )
                if (trailing != null) {
                    Box(Modifier.onSizeChanged { trailingWidthPx = it.width.toFloat() }) {
                        trailing()
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                content = content,
            )
        }
    }
}

private fun DrawScope.drawGroupBoxFrame(
    color: Color,
    cornerPx: Float,
    strokePx: Float,
    legendInsetPx: Float,
    legendPadPx: Float,
    titleWidthPx: Float,
    titleHeightPx: Float,
    hasTitleBox: Boolean,
    trailingWidthPx: Float = 0f,
) {
    val topY = if (hasTitleBox) titleHeightPx / 2f else 0f
    val w = size.width
    val h = size.height
    if (w <= cornerPx * 2f || h <= topY + cornerPx * 2f) return
    val gapStart = (legendInsetPx - legendPadPx).coerceAtLeast(cornerPx)
    val gapEnd = (legendInsetPx + titleWidthPx + legendPadPx).coerceAtMost(w - cornerPx)
    val hasRightGap = trailingWidthPx > 0f
    val rightGapStart = (w - legendInsetPx - trailingWidthPx - legendPadPx).coerceAtLeast(gapEnd + cornerPx)
    val rightGapEnd = (w - legendInsetPx + legendPadPx).coerceAtMost(w - cornerPx)
    val path = Path().apply {
        moveTo(if (hasTitleBox && gapEnd > gapStart) gapEnd else cornerPx, topY)
        if (hasRightGap && rightGapEnd > rightGapStart && rightGapStart > gapEnd) {
            lineTo(rightGapStart, topY)
            moveTo(rightGapEnd, topY)
        }
        lineTo(w - cornerPx, topY)
        arcTo(Rect(w - 2 * cornerPx, topY, w, topY + 2 * cornerPx), -90f, 90f, false)
        lineTo(w, h - cornerPx)
        arcTo(Rect(w - 2 * cornerPx, h - 2 * cornerPx, w, h), 0f, 90f, false)
        lineTo(cornerPx, h)
        arcTo(Rect(0f, h - 2 * cornerPx, 2 * cornerPx, h), 90f, 90f, false)
        lineTo(0f, topY + cornerPx)
        arcTo(Rect(0f, topY, 2 * cornerPx, topY + 2 * cornerPx), 180f, 90f, false)
        if (hasTitleBox && gapEnd > gapStart) lineTo(gapStart, topY) else close()
    }
    drawPath(path, color, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
