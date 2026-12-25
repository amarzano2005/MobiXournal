package com.mobixournal.desktop.shell

import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopRadioRow
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * **Export As** — the menu's one question with two answers, in a card over the sheet.
 *
 * The answers are a decision about a file that is about to be written, so they are asked here rather than
 * unfolding inside the menu: a menu that grows a submenu is still a menu, and the reader who opened this by
 * mistake puts it away with one `Cancel` instead of closing two panels. It is the window's own modal
 * ([DesktopDialogFrame]): the scrim, the opaque popup surface, the accent on the primary answer, English
 * copy (`docs/interface-contract.md`).
 *
 * The two answers are the page as a **raster** (PNG) and the page as a **vector** (SVG). They are a
 * **choice**, so they are the shared radio row and the footer commits the picked one — a row that wrote a
 * file the moment it was clicked would be a command with no confirmation, beside a footer that only said
 * `Cancel` (`docs/interface-contract.md`, the dialog action model).
 */
@Composable
internal fun ExportAsDialog(
    onPng: () -> Unit,
    onSvg: () -> Unit,
    onCancel: () -> Unit,
) {
    var picked by remember { mutableStateOf(ExportAsFormat.PNG) }
    DesktopDialogFrame(
        title = "Export As",
        width = DialogWidth.Standard,
        subtitle = "Format",
        onDismiss = onCancel,
        footer = {
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onCancel)
            DesktopButton(
                label = "Export",
                variant = DesktopButtonVariant.Primary,
                onClick = { if (picked == ExportAsFormat.PNG) onPng() else onSvg() },
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            DesktopRadioRow(
                label = "PNG",
                note = "One raster image per page, 2 px per point.",
                picked = picked == ExportAsFormat.PNG,
                onPick = { picked = ExportAsFormat.PNG },
            )
            DesktopRadioRow(
                label = "SVG",
                note = "One vector file per page.",
                picked = picked == ExportAsFormat.SVG,
                onPick = { picked = ExportAsFormat.SVG },
            )
        }
    }
}

/** The two formats this card writes: the page as pixels, or the page as vectors. */
private enum class ExportAsFormat { PNG, SVG }

/**
 * The shell's overlay for the card: the card itself, on the family's spring. The frame supplies the
 * blocker — nothing on the page behind a question may take a stroke.
 */
@Composable
internal fun BoxScope.ExportAsHost(
    state: DesktopShellState,
    onPng: () -> Unit,
    onSvg: () -> Unit,
) {
    GlassPresence(visible = state.exportAsOpen) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExportAsDialog(
                onPng = { state.closeExportAs(); onPng() },
                onSvg = { state.closeExportAs(); onSvg() },
                onCancel = state::closeExportAs,
            )
        }
    }
}
