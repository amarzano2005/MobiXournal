package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.SmoothExpandVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence

@Composable
internal fun BackupSettings(policy: DesktopSettingsState) {
    BackupActions(
        onExport = { policy.pickBackupFile?.invoke(true) { file -> file?.let(policy::exportBackup) } },
        onImport = { policy.pickBackupFile?.invoke(false) { file -> file?.let(policy::importBackup) } },
        onReset = { policy.confirmingSettingsReset = true },
        notice = policy.backupNotice ?: policy.resetNotice,
    )
}

@Composable
internal fun BackupActions(onExport: () -> Unit, onImport: () -> Unit, onReset: () -> Unit, notice: String? = null) {
    SettingsGroup("Settings backup & reset") {
        SettingsRow(
            label = "Export settings",
            note = "Save a portable backup file with your preferences, palettes, and shortcuts.",
        ) {
            DesktopButton(
                label = "Export settings…",
                variant = DesktopButtonVariant.Secondary,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = onExport,
            )
        }
        SettingsRow(
            label = "Import settings",
            note = "Replace current desktop settings from an exported backup file.",
        ) {
            DesktopButton(
                label = "Import settings…",
                variant = DesktopButtonVariant.Secondary,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = onImport,
            )
        }
        SettingsRow(
            label = "Reset all settings",
            note = "Restore every preference on this device to factory defaults. Notebooks stay intact.",
        ) {
            DesktopButton(
                label = "Reset all settings…",
                variant = DesktopButtonVariant.DestructiveOutline,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = onReset,
            )
        }
        SmoothExpandVisibility(visible = notice != null) {
            notice?.let { SettingsAnswer(it) }
        }
    }
}

@Composable
internal fun GlobalResetConfirmation(show: Boolean, onCancel: () -> Unit, onReset: () -> Unit) {
    GlassPresence(show) {
        val cancel = remember { FocusRequester() }
        val reset = remember { FocusRequester() }
        DesktopDialogFrame(
            title = "Reset all settings?",
            width = DialogWidth.Compact,
            subtitle = "This restores the app settings on this device to their defaults. Your notebook files stay intact.",
            onDismiss = onCancel,
            initialFocus = cancel,
            footer = {
                DesktopButton(
                    "Cancel", variant = DesktopButtonVariant.Secondary, enabled = show, onClick = onCancel,
                    modifier = Modifier.focusRequester(cancel).focusProperties { next = reset; previous = reset },
                )
                DesktopButton(
                    "Reset all settings", variant = DesktopButtonVariant.Destructive, enabled = show, onClick = onReset,
                    modifier = Modifier.focusRequester(reset).focusProperties { next = cancel; previous = cancel },
                )
            },
        ) {}
    }
}
