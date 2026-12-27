package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingPlacement
import com.mobixournal.render.MathBlockInk

/**
 * Live typeset preview for a pending formula placement inside the calm inspector well.
 */
@Composable
internal fun MathQuestionPreview(pending: PendingPlacement) {
    MathPreview(source = pending.mathSource, flavour = pending.mathFlavor)
}

/** Theme-adapted formula preview used by both Create and Edit modes of the Formula inspector. */
@Composable
internal fun MathPreview(source: String, flavour: MathFlavor) {
    val measurer = rememberTextMeasurer()
    val wellBg = if (DesktopTheme.isLight) DesktopTheme.previewPaper else DesktopTheme.inspectorWell
    val inkArgb = if (DesktopTheme.isLight) DesktopTheme.ink.toArgb() else DesktopTheme.ink.toArgb()
    Box(
        Modifier
            .fillMaxWidth()
            .height(MATH_PREVIEW_HEIGHT)
            .background(wellBg, DesktopTheme.controlShape)
            .padding(6.dp),
    ) {
        if (source.isBlank()) {
            Text(
                "Type a formula to preview",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                modifier = Modifier.align(Alignment.Center),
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

private val MATH_PREVIEW_HEIGHT = 74.dp
