package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingPlacement
import com.mobixournal.render.MathBlockInk

/**
 * Live typeset preview for a pending formula placement, rendered in the formula's real ink colour
 * on paper so every chosen swatch reads faithfully in both dark and light desktop themes.
 */
@Composable
internal fun MathQuestionPreview(pending: PendingPlacement) {
    MathPreview(
        source = pending.mathSource,
        flavour = pending.mathFlavor,
        inkArgb = pending.mathColor,
    )
}

/** Paper-backed formula preview shared by Create, Edit, and Expanded dialog modes. */
@Composable
internal fun MathPreview(
    source: String,
    flavour: MathFlavor,
    inkArgb: Int = DesktopTheme.ink.toArgb(),
    height: Dp = MATH_PREVIEW_HEIGHT,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val measurer = rememberTextMeasurer()
    Box(
        modifier
            .height(height)
            .background(DesktopTheme.previewPaper, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (source.isBlank()) {
            Text(
                text = "x^2",
                color = DesktopTheme.inkMuted.copy(alpha = 0.45f),
                fontFamily = FontFamily.Serif,
                style = DesktopTheme.body,
            )
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val block = LivingPlacement.math(
                    bounds = Bounds(0.0, 0.0, size.width.toDouble(), size.height.toDouble()),
                    source = source,
                    flavour = flavour,
                    colour = inkArgb,
                )
                drawTexImage(MathBlockInk.texImage(block), scale = 1f, measurer = measurer)
            }
        }
    }
}

private val MATH_PREVIEW_HEIGHT = 96.dp
