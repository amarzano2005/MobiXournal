package com.mobixournal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark

@Composable
internal fun SettingsResetFooter(enabled: Boolean, onReset: () -> Unit) {
    SettingsActionBar {
        SettingsResetButton(enabled, onReset)
    }
}

@Composable
internal fun SettingsResetButton(enabled: Boolean, onReset: () -> Unit) {
    val danger = ModernTheme.danger(chromeIsDark())
    OutlinedButton(
        onClick = onReset,
        enabled = enabled,
        shape = SettingsActionShape,
        contentPadding = SettingsCommandPadding,
        modifier = Modifier.heightIn(min = DesignTokens.COMPACT_BUTTON_SIZE_DP.dp),
        border = BorderStroke(DesignTokens.RIM_WIDTH_DP.dp, danger.copy(alpha = if (enabled) 0.45f else 0.20f)),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = danger,
            disabledContentColor = danger.copy(alpha = 0.38f),
        ),
    ) {
        Text("Restore to defaults")
    }
}

@Composable
internal fun ResetAllSettingsDialog(show: Boolean, onCancel: () -> Unit, onReset: () -> Unit) {
    val dark = chromeIsDark()
    DialogPresence(show) {
        FloatingDialog(
            onDismissRequest = onCancel,
            containerColor = ModernTheme.floatingSurface(dark),
            shape = RoundedCornerShape(ModernTheme.panelCornerRadiusDp),
            title = { Text("Reset all settings?") },
            text = { Text("This restores the app settings on this device to their defaults. Your notebook files stay intact.") },
            confirmButton = {
                TextButton(
                    onClick = onReset,
                    enabled = show,
                    colors = ButtonDefaults.textButtonColors(contentColor = ModernTheme.danger(dark)),
                ) { Text("Reset all settings") }
            },
            dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
        )
    }
}
