package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.LineStyle
import com.mobixournal.ui.theme.glassControlBorder

/** Line-style labels, paired with their [LineStyle] — the set the pop-ups offer. */
internal val LINE_STYLE_LABELS: List<Pair<LineStyle, String>> = listOf(
    LineStyle.PLAIN to "Solid",
    LineStyle.DASHED to "Dashed",
    LineStyle.DASH_DOT to "Dash-dot",
    LineStyle.DOTTED to "Dotted",
)

/**
 * The four line styles as one compact row of glyph-only controls with hairline `glassControlBorder`
 * framing and accessible labels. Used by both the Colour & size pop-up and the selection bar's
 * combined Width & line style pop-up.
 */
@Composable
internal fun LineStyleGlyphRow(
    lineStyle: LineStyle?,
    onLineStyle: (LineStyle) -> Unit,
    modifier: Modifier = Modifier,
    equalWidth: Boolean = false,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((style, label) in LINE_STYLE_LABELS) {
            val isSelected = style == lineStyle
            val ink = if (isSelected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .then(if (equalWidth) Modifier.weight(1f) else Modifier.size(width = 34.dp, height = 30.dp))
                    .height(30.dp)
                    .clip(shape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                    )
                    .glassControlBorder(shape, selected = isSelected, accentAlpha = 0.55f)
                    .semantics {
                        contentDescription = label
                        selected = isSelected
                    }
                    .clickable(role = Role.RadioButton) { onLineStyle(style) },
            ) {
                LineStyleGlyph(style = style, tint = ink)
            }
        }
    }
}

@Composable
private fun LineStyleGlyph(style: LineStyle, tint: Color) {
    Canvas(modifier = Modifier.size(width = 22.dp, height = 10.dp)) {
        val y = size.height / 2f
        val stroke = 2.dp.toPx()
        val effect = when (style) {
            LineStyle.PLAIN -> null
            LineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()), 0f)
            LineStyle.DASH_DOT -> PathEffect.dashPathEffect(
                floatArrayOf(6.dp.toPx(), 2.5.dp.toPx(), 1.5.dp.toPx(), 2.5.dp.toPx()),
                0f,
            )
            LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 3.dp.toPx()), 0f)
        }
        drawLine(
            color = tint,
            start = Offset(stroke / 2f, y),
            end = Offset(size.width - stroke / 2f, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
            pathEffect = effect,
        )
    }
}

