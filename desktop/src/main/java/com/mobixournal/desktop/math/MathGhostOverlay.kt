package com.mobixournal.desktop.math

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.rememberTextMeasurer
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.render.LivingSlot

/**
 * Draws a live dashed ghost box containing the typeset formula preview on the canvas while
 * `PendingPlacement(MATH)` is active, so authors see exact placement and proportions before Place.
 */
@Composable
internal fun MathGhostOverlay(state: DesktopShellState, tab: DesktopTab, modifier: Modifier = Modifier) {
    val pending = state.pendingPlacement?.takeIf { it.slot == LivingSlot.MATH && it.tabKey == tab.key } ?: return
    val vp = tab.viewport
    val bounds = pending.mathBounds
    val measurer = rememberTextMeasurer()
    val accent = DesktopTheme.accent
    Canvas(modifier.fillMaxSize()) {
        val scale = (vp.zoom * density).coerceAtLeast(0.05f)
        val ox = vp.offsetX * density
        val oy = vp.offsetY * density
        translate(ox, oy) {
            val leftPx = (bounds.left * scale).toFloat()
            val topPx = (bounds.top * scale).toFloat()
            val wPx = (bounds.width * scale).toFloat().coerceAtLeast(1f)
            val hPx = (bounds.height * scale).toFloat().coerceAtLeast(1f)
            drawRoundRect(
                color = accent.copy(alpha = 0.08f),
                topLeft = Offset(leftPx, topPx),
                size = Size(wPx, hPx),
                cornerRadius = CornerRadius(4f),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(leftPx, topPx),
                size = Size(wPx, hPx),
                cornerRadius = CornerRadius(4f),
                style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))),
            )
            if (pending.mathSource.isNotBlank()) {
                drawFormulaBox(
                    source = pending.mathSource,
                    flavor = pending.mathFlavor,
                    leftPt = bounds.left,
                    topPt = bounds.top,
                    widthPt = bounds.width,
                    heightPt = bounds.height,
                    colorArgb = pending.mathColor,
                    align = pending.mathAlign,
                    fontSizePt = pending.mathFontSizePt,
                    backgroundColorArgb = pending.mathBackgroundColor,
                    scale = scale,
                    measurer = measurer,
                )
            }
        }
    }
}
