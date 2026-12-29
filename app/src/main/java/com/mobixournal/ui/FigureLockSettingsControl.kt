package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark

/**
 * Underline-tab selector + live visual schematic showing the difference between **Locked**
 * (proportional resize with fixed vertices) and **Unlocked** (free individual vertex editing).
 */
@Composable
internal fun FigureProportionLockControl(
    locked: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val hairline = ModernTheme.hairlineBorder(chromeIsDark())

    Column(modifier = modifier.fillMaxWidth().padding(top = 4.dp)) {
        ControlHeader(
            title = "Default proportion lock",
            subtitle = "Initial lock state for newly inserted figures.",
            modifier = Modifier.settingsBlockInset(),
        )
        SettingsSegmentedControl(
            options = listOf(true, false),
            selected = locked,
            label = { if (it) "Locked" else "Unlocked" },
            onSelect = onSelect,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsCardShape)
                .background(colors.surfaceContainerLow)
                .border(1.dp, hairline, SettingsCardShape)
                .padding(16.dp),
        ) {
            if (maxWidth >= 380.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    FigureLockSchematic(locked = locked)
                    FigureLockExplanation(locked = locked, modifier = Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FigureLockSchematic(locked = locked)
                    FigureLockExplanation(locked = locked, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun FigureLockExplanation(locked: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (locked) "Uniform scaling (vertices stay fixed)" else "Unlocked (drag any vertex freely)",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
        )
        Text(
            text = if (locked) {
                "Dragging resizes the whole figure proportionally while keeping angles intact."
            } else {
                "Vertex handles stay active so you can reshape angles and corners independently."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun FigureLockSchematic(locked: Boolean) {
    val colors = MaterialTheme.colorScheme
    val frameShape = RoundedCornerShape(8.dp)

    Box(
        modifier = Modifier
            .size(width = 180.dp, height = 108.dp)
            .clip(frameShape)
            .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawFigureLockDiagram(
                locked = locked,
                primary = colors.primary,
                muted = colors.onSurfaceVariant,
                surface = colors.surface,
            )
        }
        val badgeShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(badgeShape)
                .background(colors.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = colors.primary,
            )
        }
    }
}

private fun DrawScope.drawFigureLockDiagram(
    locked: Boolean,
    primary: Color,
    muted: Color,
    surface: Color,
) {
    val w = size.width
    val h = size.height
    val left = Offset(w * 0.27f, h * 0.76f)
    val right = Offset(w * 0.73f, h * 0.76f)
    val apex = if (locked) Offset(w * 0.50f, h * 0.24f) else Offset(w * 0.61f, h * 0.25f)

    val poly = Path().apply {
        moveTo(apex.x, apex.y)
        lineTo(left.x, left.y)
        lineTo(right.x, right.y)
        close()
    }
    drawPath(poly, color = primary.copy(alpha = 0.14f))
    drawPath(poly, color = primary, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))

    if (locked) {
        val boxLeft = w * 0.24f
        val boxTop = h * 0.20f
        val boxRight = w * 0.76f
        val boxBottom = h * 0.80f
        drawRoundRect(
            color = primary.copy(alpha = 0.45f),
            topLeft = Offset(boxLeft, boxTop),
            size = Size(boxRight - boxLeft, boxBottom - boxTop),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(width = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))),
        )
        val cornerSize = 5.dp.toPx()
        val half = cornerSize / 2f
        listOf(
            Offset(boxLeft, boxTop),
            Offset(boxRight, boxTop),
            Offset(boxLeft, boxBottom),
            Offset(boxRight, boxBottom),
        ).forEach { c ->
            drawRect(surface, topLeft = Offset(c.x - half, c.y - half), size = Size(cornerSize, cornerSize))
            drawRect(primary, topLeft = Offset(c.x - half, c.y - half), size = Size(cornerSize, cornerSize), style = Stroke(1.4.dp.toPx()))
        }
        drawCornerScaleArrows(boxLeft, boxTop, boxRight, boxBottom, primary)
        listOf(apex, left, right).forEach { v ->
            drawCircle(color = muted, radius = 3.dp.toPx(), center = v)
        }
    } else {
        val originApex = Offset(w * 0.48f, h * 0.20f)
        drawLine(
            color = primary.copy(alpha = 0.55f),
            start = originApex,
            end = apex,
            strokeWidth = 1.3.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)),
        )
        listOf(left, right).forEach { v ->
            drawCircle(color = surface, radius = 4.5.dp.toPx(), center = v)
            drawCircle(color = primary, radius = 4.5.dp.toPx(), center = v, style = Stroke(1.8.dp.toPx()))
        }
        drawCircle(color = primary.copy(alpha = 0.20f), radius = 9.5.dp.toPx(), center = apex)
        drawCircle(color = primary, radius = 5.dp.toPx(), center = apex)
        drawCircle(color = surface, radius = 2.dp.toPx(), center = apex)
    }
}

private fun DrawScope.drawCornerScaleArrows(
    boxLeft: Float,
    boxTop: Float,
    boxRight: Float,
    boxBottom: Float,
    color: Color,
) {
    val reach = 8.dp.toPx()
    val head = 5.dp.toPx()
    val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val trStart = Offset(boxRight + 2.dp.toPx(), boxTop - 2.dp.toPx())
    val trEnd = Offset(trStart.x + reach, trStart.y - reach)
    drawPath(
        Path().apply {
            moveTo(trStart.x, trStart.y)
            lineTo(trEnd.x, trEnd.y)
            moveTo(trEnd.x - head, trEnd.y)
            lineTo(trEnd.x, trEnd.y)
            lineTo(trEnd.x, trEnd.y + head)
        },
        color = color,
        style = stroke,
    )
    val blStart = Offset(boxLeft - 2.dp.toPx(), boxBottom + 2.dp.toPx())
    val blEnd = Offset(blStart.x - reach, blStart.y + reach)
    drawPath(
        Path().apply {
            moveTo(blStart.x, blStart.y)
            lineTo(blEnd.x, blEnd.y)
            moveTo(blEnd.x + head, blEnd.y)
            lineTo(blEnd.x, blEnd.y)
            lineTo(blEnd.x, blEnd.y - head)
        },
        color = color,
        style = stroke,
    )
}
