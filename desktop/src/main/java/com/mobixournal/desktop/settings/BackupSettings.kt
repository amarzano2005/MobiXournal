package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.SmoothExpandVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.tools.DesktopButton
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
        notice = policy.backupNotice,
    )
}

@Composable
internal fun BackupActions(onExport: () -> Unit, onImport: () -> Unit, onReset: () -> Unit, notice: String? = null) {
    SettingsGroup("Backup & reset") {
        val actions = listOf(
            SettingsCommandAction("Export", "Save all settings to a backup file.", onClick = onExport),
            SettingsCommandAction("Import", "Restore settings from a backup file.", onClick = onImport),
            SettingsCommandAction("Reset all settings…", variant = DesktopButtonVariant.DestructiveOutline, onClick = onReset),
        )
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = ROW_INSET, vertical = 12.dp)) {
            if (maxWidth >= 440.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { action ->
                        BackupButton(action, Modifier.weight(1f))
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { action ->
                        BackupButton(action, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        SmoothExpandVisibility(visible = notice != null) {
            notice?.let { SettingsAnswer(it) }
        }
    }
}

@Composable
private fun BackupButton(action: SettingsCommandAction, modifier: Modifier) {
    DesktopButton(
        label = action.label,
        onClick = action.onClick,
        variant = action.variant,
        modifier = modifier.reportHelp(action.note),
    )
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
