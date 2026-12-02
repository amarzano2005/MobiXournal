package com.mobixournal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mobixournal.MainActivity
import com.mobixournal.analyzePdfInBackground
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.pdfSheetInView
import com.mobixournal.render.pdfTextAvailability
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberChromeInk
import com.mobixournal.ui.theme.rememberClosingArgument

/**
 * **What Select text (PDF) can do on this page**, said where the reader is looking: a pill over the sheet with
 * the one sentence its state owes and — when a read broke — a **Try again**.
 *
 * Uses the contract's `FloatingSurface` (`floatingPanelAlpha` + `floatingRim` at 20 dp corner) and animates
 * smoothly via [DialogPresence] + [liquidGlassSpringAnimation].
 */
@Composable
internal fun BoxScope.PdfTextReadinessNotice(ui: EditorUiState, pane: PaneState) {
    val surface = pane.surface
    val active = ui.tool == EditorTool.TEXT_SELECT || pane.pdfTextEntryMissed
    val availability = if (active) surface?.pdfTextAvailability() else null
    val sentence = if (availability != null && surface != null) {
        availability.notice(pageShowsPdf = surface.pdfSheetInView() != null)
    } else {
        null
    }
    val context = LocalContext.current
    val heldRetrySurface = remember { arrayOfNulls<DrawingSurfaceView?>(1) }
    val heldCanRetry = remember { BooleanArray(1) }
    if (sentence != null && availability != null) {
        heldCanRetry[0] = availability.canRetry
        heldRetrySurface[0] = surface
    }
    DialogPresence(sentence != null) {
        val shownSentence = rememberClosingArgument(sentence) ?: return@DialogPresence
        val showRetry = heldCanRetry[0]
        val retrySurface = heldRetrySurface[0]
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp, start = 12.dp, end = 12.dp),
        ) {
            FloatingSurface(
                modifier = Modifier.liquidGlassSpringAnimation(
                    origin = TransformOrigin(0.5f, 0f),
                ),
            ) {
                Row(
                    Modifier.padding(start = 8.dp, top = 2.dp, bottom = 2.dp, end = if (showRetry) 2.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = shownSentence,
                        style = MaterialTheme.typography.labelLarge,
                        color = rememberChromeInk().copy(alpha = 0.85f),
                    )
                    if (showRetry && retrySurface != null) {
                        TextButton(
                            onClick = {
                                val file = retrySurface.pdfSourceFile() ?: return@TextButton
                                (context as? MainActivity)?.analyzePdfInBackground(file, retrySurface)
                            },
                        ) { Text("Try again") }
                    }
                }
            }
        }
    }
}
