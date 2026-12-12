package com.mobixournal.desktop.tools

import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * **A group's heading — the window's one recipe**, used by the Settings page, the inspector lane, the
 * Pages menu, the dialogs that hold a group of answers, and the entry screen.
 *
 * Neutral ink (`DesktopTheme.ink` or `DesktopTheme.inkSecondary` in compact panels) at `13 sp` Medium so the
 * single accent colour remains reserved for interactive state, focus, and primary commits.
 *
 * **A group never folds.** Content is always shown, so a heading is a sign and not a control.
 */
@Composable
internal fun GroupHeading(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    ink: Color = DesktopTheme.ink,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = ink,
                style = DesktopTheme.heading,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        if (!summary.isNullOrBlank()) {
            Spacer(Modifier.height(DesktopSpacing.space1))
            Text(
                text = summary,
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
            )
        }
    }
}
