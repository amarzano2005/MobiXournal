package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.DesktopCheckboxRow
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
 * **The first run's one question**: the format a new document is written in.
 *
 * The window used to answer it silently (every new page a gzip `.xopp`) while the tablet asked in its
 * tour (`OnboardingStepDocumentFormat`), so the two shells disagreed about what New makes. It is asked
 * **once**, until [DesktopSettingsState.documentFormatChosen] says it was answered, and `.mobix` is both
 * the pre-picked row and the format this app is built around (`docs/mobix-format.md`).
 *
 * A modal like every other question here ([DesktopDialogFrame]): the window's scrim, the opaque popup
 * surface, the accent on the picked row, English copy, and the answer under it. Opened notebooks keep
 * their own format regardless, which is what the subtitle says so the question does not read as a
 * conversion.
 */
@Composable
internal fun FirstRunFormatDialog(
    picked: DesktopNewDocumentFormat,
    onPick: (DesktopNewDocumentFormat) -> Unit,
    embedPdf: Boolean = true,
    onEmbedPdf: (Boolean) -> Unit = {},
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DesktopDialogFrame(
        title = "Which format do new documents use?",
        width = DialogWidth.Standard,
        subtitle = "Opened notebooks always keep their own format, and Save As switches either way at any time.",
        dismissOnEscape = false,
        onDismiss = onConfirm,
        modifier = modifier,
        footer = {
            DesktopButton(label = "Start writing", variant = DesktopButtonVariant.Primary, onClick = onConfirm)
        },
    ) {
        Column(
            Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            DesktopRadioRow(
                label = "MobiXournal (.mobix)",
                note = "One file for the ink, the figures and the audio. Recommended.",
                picked = picked == DesktopNewDocumentFormat.MOBIX,
                onPick = { onPick(DesktopNewDocumentFormat.MOBIX) },
            )
            DesktopRadioRow(
                label = "Xournal++ (.xopp)",
                note = "What desktop Xournal++ reads directly; living figures become ink.",
                picked = picked == DesktopNewDocumentFormat.XOPP,
                onPick = { onPick(DesktopNewDocumentFormat.XOPP) },
            )
            Spacer(Modifier.height(10.dp))
            // A deferred answer, so the square checkbox of the deferred-commit grammar — not a switch,
            // which says *this applies now* on the Settings pages.
            DesktopCheckboxRow(
                label = "Embed PDF backgrounds",
                note = "Keeps PDFs inside .mobix and .xopp.",
                checked = embedPdf,
                onChange = onEmbedPdf,
            )
        }
    }
}

/**
 * The shell's overlay for the question: the card, on the family's spring. The frame supplies the blocker —
 * nothing on the page behind it may take a stroke. The card takes itself away when the answer lands, so the
 * window is a window with a document in it, not one that asks again on every start.
 */
@Composable
internal fun BoxScope.FirstRunFormatHost(policy: DesktopSettingsState) {
    GlassPresence(visible = !policy.documentFormatChosen) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!policy.documentFormatChosen) {
                var picked by remember { mutableStateOf(policy.newDocumentFormat) }
                var embedPdf by remember { mutableStateOf(policy.embedPdfBackgrounds) }
                FirstRunFormatDialog(
                    picked = picked,
                    onPick = { picked = it },
                    embedPdf = embedPdf,
                    onEmbedPdf = { embedPdf = it },
                    onConfirm = {
                        policy.chooseEmbedPdfBackgrounds(embedPdf)
                        policy.chooseNewDocumentFormat(picked)
                    },
                )
            }
        }
    }
}
