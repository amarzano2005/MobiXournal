package com.mobixournal.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.runtime.Composable

/** Audio export, storage budgets and PDF handling: standalone recordings, largest text import and
 * how much of the background-PDF cache to keep. */
@Composable
fun StorageSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Audio") {
        SwitchRow(
            title = "Save standalone audio recordings",
            subtitle = "Export standalone .m4a copies to Music/Recordings for external playback.",
            checked = settings.saveStandaloneAudio,
            onCheckedChange = { onChange(settings.copy(saveStandaloneAudio = it)) },
            icon = Icons.Outlined.Mic,
        )
    }
}
