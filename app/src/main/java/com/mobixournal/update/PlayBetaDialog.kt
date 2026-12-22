package com.mobixournal.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mobixournal.BuildConfig
import com.mobixournal.design.ProjectLinks
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingDialog

/**
 * One-time **Google Play closed beta** notice for the `github` flavor only.
 *
 * Play Store builds ship with `BuildConfig.ENABLE_IN_APP_UPDATER = false` and never show this card.
 * Closed testing requires three steps with the same Google account, so each step has its own button.
 */
@Composable
fun PlayBetaNoticeDialog() {
    if (!BuildConfig.ENABLE_IN_APP_UPDATER) return
    val context = LocalContext.current
    val prefs = remember(context) { UpdatePreferences(context) }
    var visible by remember { mutableStateOf(!prefs.playBetaNoticeSeen()) }
    val show = visible && !AppUpdates.dialog

    val dismiss = {
        prefs.markPlayBetaNoticeSeen()
        visible = false
    }

    DialogPresence(show) {
        FloatingDialog(
            onDismissRequest = dismiss,
            modifier = Modifier.widthIn(max = 440.dp),
            title = { Text("MobiXournal is now on Google Play") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Join the closed beta in 3 steps using the same Google account:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(
                        onClick = { openUrl(context, ProjectLinks.PLAY_TESTERS_GROUP) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("1. Join testers group")
                    }
                    OutlinedButton(
                        onClick = { openUrl(context, ProjectLinks.PLAY_OPT_IN) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("2. Become a tester on the web")
                    }
                    OutlinedButton(
                        onClick = { openUrl(context, ProjectLinks.PLAY_STORE) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("3. Open Google Play")
                    }
                    Text(
                        "Updating from v2.7.1 or earlier on GitHub? Uninstall once before installing — " +
                            "files saved outside the app stay safe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(onClick = dismiss) {
                    Text("Got it")
                }
            },
        )
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
