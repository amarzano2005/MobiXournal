package com.mobixournal.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Save
import androidx.compose.runtime.Composable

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
        SettingsDivider()
        EmbedPdfBackgroundsRow(settings.embedPdfBackgrounds) {
            onChange(settings.copy(embedPdfBackgrounds = it))
        }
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

@Composable
internal fun EmbedPdfBackgroundsRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    SwitchRow(
        title = "Embed PDF backgrounds",
        subtitle = "Store imported PDFs inside .mobix and .xopp files so notebooks keep their background when moved or shared.",
        checked = checked,
        onCheckedChange = onCheckedChange,
        icon = Icons.Outlined.PictureAsPdf,
    )
}
