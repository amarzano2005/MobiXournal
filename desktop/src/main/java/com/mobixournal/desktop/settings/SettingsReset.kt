package com.mobixournal.desktop.settings

import androidx.compose.runtime.Composable
import com.mobixournal.desktop.tools.DesktopButtonVariant

/** Last action of the group whose values it restores. */
@Composable
internal fun SettingsResetFooter(enabled: Boolean, note: String? = null, onReset: () -> Unit) {
    SettingsCommand(
        label = "Restore to defaults",
        note = note,
        enabled = enabled,
        variant = DesktopButtonVariant.DestructiveOutline,
        onClick = onReset,
    )
}
