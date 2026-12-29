package com.mobixournal.ui

import androidx.compose.runtime.Composable

/** Audio export and storage budgets: standalone recordings, PDF cache limit, and text import limit. */
@Composable
fun StorageSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Audio") {
        SwitchRow(
            title = "Save standalone audio recordings",
            subtitle = "Export standalone .m4a copies to Music/Recordings for external playback.",
            checked = settings.saveStandaloneAudio,
            onCheckedChange = { onChange(settings.copy(saveStandaloneAudio = it)) },
        )
    }
    SettingsGroup("Storage") {
        OptionGroup(
            title = "Background PDF cache",
            subtitle = "Maximum memory kept for rendered PDF page tiles.",
            options = AppSettings.PDF_CACHE_LIMIT_CHOICES,
            selected = settings.pdfCacheLimitMb,
            label = { "$it MB" },
            onSelect = { onChange(settings.copy(pdfCacheLimitMb = it)) },
        )
        SettingsDivider()
        OptionGroup(
            title = "Text import limit",
            subtitle = "Maximum size of a plain text or Markdown file to import.",
            options = AppSettings.TEXT_IMPORT_LIMIT_CHOICES,
            selected = settings.textImportLimitMb,
            label = { "$it MB" },
            onSelect = { onChange(settings.copy(textImportLimitMb = it)) },
        )
    }
}
