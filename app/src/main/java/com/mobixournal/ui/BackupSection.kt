package com.mobixournal.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mobixournal.MobiXournalApp
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import java.io.IOException

/**
 * Backup and restore settings: export current configuration to a JSON file or import
 * from an existing backup. An import accepts **only** a compatible backup ([AppSettingsBackup.validate])
 * and reports the reason otherwise; older backups still import, newer ones are refused rather than
 * silently downgraded.
 */
@Composable
fun BackupSection(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
) {
    val context = LocalContext.current
    val showToast = LocalShowToast.current
    var confirming by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            try {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Output stream unavailable")
                stream.use { os ->
                    os.write(AppSettingsBackup.toJson(settings).toByteArray(Charsets.UTF_8))
                }
                showToast("Settings exported.")
            } catch (_: Exception) {
                showToast("Could not save the backup file. Check available storage and try again.")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            try {
                val json = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                } ?: throw IOException("Input stream unavailable")

                when (val check = AppSettingsBackup.validate(json)) {
                    is BackupCheck.Ok -> {
                        val updated = check.settings.copy(
                            hasSeenOnboarding = settings.hasSeenOnboarding || check.settings.hasSeenOnboarding,
                        )
                        onChange(updated)
                        MobiXournalApp.applyNightMode(context, updated.themeMode)
                        showToast("Settings imported.")
                    }
                    // Anything that isn't a compatible backup is refused outright, with the reason.
                    else -> showToast(check.message)
                }
            } catch (_: Exception) {
                showToast("Could not read the backup file. Choose a valid MobiXournal settings JSON file.")
            }
        }
    }

    SettingsGroup("Backup & reset") {
        SettingsAdaptiveGrid(
            itemCount = 3,
            tabletColumns = 3,
            phoneColumns = 1,
            minTabletWidth = 540.dp,
            modifier = Modifier.padding(vertical = 4.dp),
        ) { index ->
            when (index) {
                0 -> BackupActionTile(
                    title = "Export",
                    subtitle = "Save backup file",
                    icon = Icons.Outlined.FileUpload,
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { exportLauncher.launch("mobixournal-settings.json") },
                )
                1 -> BackupActionTile(
                    title = "Import",
                    subtitle = "Restore from file",
                    icon = Icons.Outlined.FileDownload,
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                )
                else -> BackupActionTile(
                    title = "Reset all settings…",
                    subtitle = "Restore app defaults",
                    icon = Icons.Outlined.RestartAlt,
                    tint = ModernTheme.danger(chromeIsDark()),
                    dangerBorder = true,
                    onClick = { confirming = true },
                )
            }
        }
        ResetAllSettingsDialog(
            show = confirming,
            onCancel = { confirming = false },
            onReset = {
                confirming = false
                val defaults = settings.factoryDefaults()
                onChange(defaults)
                MobiXournalApp.applyNightMode(context, defaults.themeMode)
            },
        )
    }
}

@Composable
private fun BackupActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    dangerBorder: Boolean = false,
    onClick: () -> Unit,
) {
    SettingsSchematicTile(
        modifier = Modifier.heightIn(min = 72.dp),
        borderOverride = if (dangerBorder) ModernTheme.danger(chromeIsDark()).copy(alpha = 0.45f) else null,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = tint,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
