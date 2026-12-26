package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible

/**
 * Classic GTK3 surface, bevel border, hover step, and chrome band divider modifiers.
 * Legacy translucent tablet glass rim helpers have been purged; Android keeps its own glass edge.
 */

/** Opaque desktop popup / menu / dialog surface with the unified `4 dp` corner and `1 dp` border. */
@Composable
internal fun Modifier.glassSurface(
    fill: Color = DesktopTheme.popupSurface,
    cornerRadius: Dp = DesktopTheme.popupRadius,
): Modifier {
    val shape = if (cornerRadius == DesktopTheme.popupRadius) {
        DesktopTheme.surfaceShape
    } else if (cornerRadius == DesktopTheme.controlRadius) {
        DesktopTheme.controlShape
    } else {
        RoundedCornerShape(cornerRadius)
    }
    return clip(shape)
        .background(fill, shape)
        .border(DesignTokens.RIM_WIDTH_DP.dp, DesktopTheme.borderStrong, shape)
}

/**
 * Classic GTK3 raised bevel border: `1 dp` outer border in [border] plus a subtle `1 dp` inner top
 * highlight line in [bevelHighlight] drawn after content so raised buttons/combos feel tactile.
 */
@Composable
internal fun Modifier.gtkBevelBorder(
    border: Color = DesktopTheme.border,
    bevelHighlight: Color = DesktopTheme.bevelHighlight,
    cornerRadius: Dp = DesktopTheme.controlRadius,
    borderWidth: Dp = 1.dp,
): Modifier {
    val strokePx = with(LocalDensity.current) { borderWidth.toPx() }
    val radiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    return drawWithContent {
        drawContent()
        val inset = strokePx / 2f
        if (size.width > strokePx * 2f && size.height > strokePx * 2f) {
            drawLine(
                color = bevelHighlight,
                start = Offset(maxOf(radiusPx, strokePx + 1f), strokePx + 0.5f),
                end = Offset((size.width - maxOf(radiusPx, strokePx + 1f)).coerceAtLeast(strokePx + 1f), strokePx + 0.5f),
                strokeWidth = 1f.coerceAtLeast(strokePx * 0.8f),
            )
            drawRoundRect(
                color = border,
                topLeft = Offset(inset, inset),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(maxOf(0f, radiusPx - inset)),
                style = Stroke(width = strokePx),
            )
        }
    }
}

/** Subtle hover/press/focus state background for list rows, tabs, and toolbar buttons. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun Modifier.hoverFill(
    shape: Shape,
    active: Boolean = false,
    fill: Color = DesktopTheme.hoverSlot,
    base: Color = Color.Transparent,
    pressed: Boolean = false,
    focused: Boolean = false,
): Modifier {
    var hovered by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val wash = if (pressed) fill.copy(alpha = (fill.alpha * 1.35f).coerceAtMost(0.16f)) else fill
    val ring = if (focused && keyboard) Modifier.border(1.dp, DesktopTheme.accent, shape) else Modifier
    return this
        .onPointerEvent(PointerEventType.Enter) { hovered = true }
        .onPointerEvent(PointerEventType.Exit) { hovered = false }
        .background(if ((hovered || pressed) && !active) wash else base, shape)
        .then(ring)
}

/** Opaque chrome band fill (toolbars, sidebars, tab strip, status bar). */
@Composable
internal fun Modifier.bandSurface(fill: Color = DesktopTheme.glass): Modifier = background(fill)

/** Crisp `1 dp` structural rule drawn inside one edge of a chrome band. */
@Composable
internal fun Modifier.bandDivider(edge: BandEdge, color: Color = DesktopTheme.hairline): Modifier {
    val stroke = with(LocalDensity.current) { DesignTokens.HAIRLINE_STROKE_WIDTH_DP.dp.toPx() }
    return drawWithContent {
        drawContent()
        when (edge) {
            BandEdge.TOP -> drawRect(color, topLeft = Offset(0f, 0f), size = Size(size.width, stroke))
            BandEdge.BOTTOM -> drawRect(
                color,
                topLeft = Offset(0f, size.height - stroke),
                size = Size(size.width, stroke),
            )
            BandEdge.START -> drawRect(color, topLeft = Offset(0f, 0f), size = Size(stroke, size.height))
            BandEdge.END -> drawRect(
                color,
                topLeft = Offset(size.width - stroke, 0f),
                size = Size(stroke, size.height),
            )
        }
    }
}

/** Horizontal inset inside shortcut keycap chips. */
internal val PillTextInset: Dp = com.mobixournal.design.PanelAir.PILL_TEXT_DP.dp

/** Which side of a band carries a divider line. */
internal enum class BandEdge { TOP, BOTTOM, START, END }
