package com.mobixournal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Onboarding's second step: which format a **new** document is written in.
 *
 * The one question the format policy deliberately asks the user rather than answering for them
 * (`docs/mobix-format.md`, *Which format a document is written in*): the format is the boundary of
 * what the app can do, so the trade-off is shown here, once, instead of being discovered when a file
 * reaches a laptop. The choice is [AppSettings.newDocumentFormat], written straight through like the
 * handedness step before it, so it is answered as much by reading as by tapping — and it is asked
 * exactly once, because [EditorScreen] only shows the tour until `hasSeenOnboarding` is set.
 */
@Composable
internal fun OnboardingStepDocumentFormat(
    selected: NewDocumentFormat,
    onSelect: (NewDocumentFormat) -> Unit,
    embedPdf: Boolean = true,
    onEmbedPdf: (Boolean) -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "Default document format",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Text(
            text = "Choose a format for new documents.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        DocumentFormatChoices(selected, onSelect, allowSideBySide = true)
        SettingsDivider()
        EmbedPdfBackgroundsRow(embedPdf, onEmbedPdf)

        Text(
            text = "Change this anytime under New documents in Settings.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
