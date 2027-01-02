package com.mobixournal

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.io.ReadBack
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.InWindowFloatingDialog
import com.mobixournal.ui.theme.rememberClosingArgument

/** Recovery backup offer raised after a failed/mismatched SAF save or failed open. */
internal data class SafRestorePrompt(
    val uri: Uri,
    val name: String,
    val reason: String,
)

internal fun MainActivity.promptSafRestore(uri: Uri, reason: String) {
    pendingSafRestore.value = SafRestorePrompt(uri, displayName(uri), reason)
}

@Composable
internal fun MainActivity.PendingSafRestoreCard() {
    val active = pendingSafRestore.value
    DialogPresence(active != null) {
        val prompt = rememberClosingArgument(active) ?: return@DialogPresence
        InWindowFloatingDialog(onDismissRequest = { pendingSafRestore.value = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Restore backup?", style = MaterialTheme.typography.titleMedium)
                Text("\"${prompt.name}\"", style = MaterialTheme.typography.bodyMedium)
                Text(prompt.reason, style = MaterialTheme.typography.bodyMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { pendingSafRestore.value = null }) {
                        Text("Cancel")
                    }
                    TextButton(onClick = {
                        pendingSafRestore.value = null
                        inBackground("Restoring backup…", {
                            io.restoreSafBackup(prompt.uri)
                        }) { result ->
                            result.onSuccess { readBack ->
                                if (readBack == ReadBack.MISMATCH) {
                                    toast("The restored backup read back different from what was written.")
                                } else {
                                    toast("Backup restored.")
                                    openDocument(prompt.uri)
                                }
                            }.onFailure { failure ->
                                toast("Could not restore backup: ${failure.message ?: "unknown error"}")
                            }
                        }
                    }) {
                        Text("Restore backup")
                    }
                }
            }
        }
    }
}
