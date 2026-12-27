package com.mobixournal.desktop.io

import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.desktopSurfaceFade
import com.mobixournal.desktop.tools.pointerBarrier

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * A failed open, shown **over the document you already have** instead of in place of it.
 *
 * Uses the desktop popup surface with a muted refusal-red border, selectable error text for copying,
 * and an explicit close button (`Esc` also dismisses).
 */
@Composable
internal fun OpenFailureCard(failure: OpenFailure, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val barrier = pointerBarrier()
    Column(
        modifier
            .then(barrier)
            .widthIn(max = 520.dp)
            .desktopSurfaceFade()
            .clip(DesktopTheme.surfaceShape)
            .background(DesktopTheme.popupSurface)
            .border(
                1.dp,
                DesktopTheme.danger.copy(alpha = FAILURE_RIM_ALPHA),
                DesktopTheme.surfaceShape,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SelectionContainer {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = failure.title,
                        color = DesktopTheme.ink,
                        style = DesktopTheme.heading,
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 420.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    DesktopIconButton(
                        description = "Dismiss error",
                        onClick = onDismiss,
                        size = 24.dp,
                        tooltip = "Dismiss",
                        shortcut = "Esc",
                    ) {
                        Canvas(Modifier.size(12.dp)) {
                            drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.inkSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = failure.detail,
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.body,
                )
            }
        }
        val actionLabel = failure.actionLabel
        val onAction = failure.onAction
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            DesktopButton(
                label = actionLabel,
                onClick = onAction,
                variant = DesktopButtonVariant.Secondary,
            )
        }
    }
}

/** The failure card's rim: the refusal red, taken down to a hairline's weight. */
private const val FAILURE_RIM_ALPHA = 0.40f
