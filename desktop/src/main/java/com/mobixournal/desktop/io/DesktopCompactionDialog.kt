package com.mobixournal.desktop.io

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.SettingsGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawSettingsGlyph
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.format.mobix.CompactionAvailability

/** Confirmation dialog previewing reclaimed bytes before cleaning unused files from a `.mobix`. */
@Composable
internal fun DesktopCompactionDialog(
    prompt: DesktopCompactionPrompt,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DesktopDialogFrame(
        title = CompactionAvailability.confirmTitle(),
        width = DialogWidth.Standard,
        subtitle = prompt.tab.title,
        onDismiss = onDismiss,
        modifier = modifier,
        footer = {
            Spacer(Modifier.weight(1f))
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onDismiss)
            DesktopButton(
                label = CompactionAvailability.confirmButtonLabel(prompt.willSaveFirst),
                variant = DesktopButtonVariant.Primary,
                onClick = onConfirm,
            )
        },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Canvas(Modifier.padding(top = 2.dp).size(22.dp)) {
                drawSettingsGlyph(SettingsGlyph.STORAGE, DesktopTheme.accent)
            }
            Text(
                text = CompactionAvailability.confirmBody(
                    removedCount = prompt.offer.removableCount,
                    bytesReclaimed = prompt.offer.bytesToReclaim,
                    willSaveFirst = prompt.willSaveFirst,
                ),
                color = DesktopTheme.ink,
                style = DesktopTheme.body,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Root-mounted host for the desktop Free up space confirmation card. */
@Composable
internal fun BoxScope.DesktopCompactionDialogHost(state: DesktopShellState) {
    val scope = rememberCoroutineScope()
    val prompt = DesktopCompactionState.pendingPrompt
    val lastPrompt = remember { arrayOfNulls<DesktopCompactionPrompt>(1) }
    if (prompt != null) lastPrompt[0] = prompt
    GlassPresence(visible = prompt != null) {
        val shown = prompt ?: lastPrompt[0]
        if (shown != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DesktopCompactionDialog(
                    prompt = shown,
                    onConfirm = { state.confirmCompact(scope) },
                    onDismiss = { DesktopCompactionState.pendingPrompt = null },
                )
            }
        }
    }
}
