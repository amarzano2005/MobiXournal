package com.mobixournal.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Save
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Unified **Files** section (`Documents` + `Storage` + `Backup`) with visual new-document
 * format cards, cache budget indicator, storage limits, and JSON backup/reset actions.
 */
@Composable
fun FilesDataSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("New documents") {
        DocumentFormatChoices(
            selected = settings.newDocumentFormat,
            onSelect = { onChange(settings.copy(newDocumentFormat = it)) },
            allowSideBySide = true,
        )
        Spacer(Modifier.height(12.dp))
        EmbedPdfBackgroundsSubOption(
            checked = settings.embedPdfBackgrounds,
            onCheckedChange = { onChange(settings.copy(embedPdfBackgrounds = it)) },
        )
        Spacer(Modifier.height(10.dp))
        SettingsDivider()
        SwitchRow(
            title = "Save automatically",
            subtitle = "Writes the document a few seconds after you stop writing (only for named files).",
            checked = settings.autoSave,
            onCheckedChange = { onChange(settings.copy(autoSave = it)) },
            icon = Icons.Outlined.Save,
        )
    }
    StorageSection(settings, onChange)
    BackupSection(settings, onChange)
}
