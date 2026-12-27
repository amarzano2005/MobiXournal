package com.mobixournal.desktop.tools

import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.cancelClose
import com.mobixournal.desktop.shell.confirmCloseDiscard
import com.mobixournal.desktop.shell.requestCloseSave

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme

/**
 * GNOME HIG / Classic GTK3 confirmation dialog before closing a tab with unsaved edits.
 *
 * Isolates `Discard` on the far left (neutral bevel at rest, danger accent on hover/press) and
 * groups `Cancel` + primary `Save` on the right.
 */
@Composable
internal fun CloseConfirmDialog(
    tabTitle: String,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DesktopDialogFrame(
        title = "Save changes?",
        width = DialogWidth.Standard,
        subtitle = null,
        onDismiss = onCancel,
        modifier = modifier,
        footer = {
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onCancel)
            Spacer(Modifier.weight(1f))
            DesktopButton(label = "Discard", variant = DesktopButtonVariant.DestructiveFilled, onClick = onDiscard)
            DesktopButton(label = "Save", variant = DesktopButtonVariant.Primary, onClick = onSave)
        },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Canvas(Modifier.padding(top = 2.dp).size(24.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.WARNING, DesktopTheme.guide)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Save changes to \u201C$tabTitle\u201D before closing?",
                    color = DesktopTheme.ink,
                    style = DesktopTheme.heading,
                )
                Text(
                    text = "Your unsaved edits will be lost if you close without saving.",
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.body,
                )
            }
        }
    }
}

/** The shell's overlay: the card, held for the exit the spring draws — the frame draws its own scrim. */
@Composable
internal fun BoxScope.CloseDialogHost(state: DesktopShellState) {
    var lastTitle by remember { mutableStateOf("") }
    val request = state.closeRequest
    SideEffect { if (request != null) lastTitle = request.tab.title }
    GlassPresence(visible = request != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CloseConfirmDialog(
                tabTitle = request?.tab?.title ?: lastTitle,
                onSave = { state.requestCloseSave() },
                onDiscard = { state.confirmCloseDiscard() },
                onCancel = { state.cancelClose() },
            )
        }
    }
}
