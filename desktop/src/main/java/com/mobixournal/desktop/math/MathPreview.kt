package com.mobixournal.desktop.math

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
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.format.model.MathAlign
import com.mobixournal.format.model.MathFlavor

/** Live typeset preview for a pending formula placement rendered on paper with STIX Two Math. */
@Composable
internal fun MathQuestionPreview(pending: PendingPlacement) {
    MathPreview(
        source = pending.mathSource,
        flavour = pending.mathFlavor,
        inkArgb = pending.mathColor,
        align = pending.mathAlign,
        fontSizePt = pending.mathFontSizePt,
        backgroundColorArgb = pending.mathBackgroundColor,
    )
}

/** Paper-backed formula preview shared by Create, Edit, and Expanded dialog modes. */
@Composable
internal fun MathPreview(
    source: String,
    flavour: MathFlavor,
    inkArgb: Int = DesktopTheme.ink.toArgb(),
    align: MathAlign = MathAlign.CENTER,
    fontSizePt: Double? = null,
    backgroundColorArgb: Int? = null,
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
                drawFormulaBox(
                    source = source,
                    flavor = flavour,
                    leftPt = 0.0,
                    topPt = 0.0,
                    widthPt = size.width.toDouble(),
                    heightPt = size.height.toDouble(),
                    colorArgb = inkArgb,
                    align = align,
                    fontSizePt = fontSizePt,
                    backgroundColorArgb = backgroundColorArgb,
                    scale = 1f,
                    measurer = measurer,
                )
            }
        }
    }
}

private val MATH_PREVIEW_HEIGHT = 96.dp
