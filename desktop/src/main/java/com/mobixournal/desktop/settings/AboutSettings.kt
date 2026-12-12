package com.mobixournal.desktop.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ProjectLinks
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant

/**
 * **About**: build summary card (version, formats, update check & diagnostics copy), project feedback
 * links, and credits/license inside unified tonal property groups.
 */
@Composable
internal fun AboutSettings() {
    AboutBuildGroup()
    AboutProjectGroup()
    AboutCreditsGroup()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutBuildGroup() {
    var copied by remember { mutableStateOf(false) }
    SettingsGroup("MobiXournal Desktop") {
        Column(Modifier.fillMaxWidth().padding(DesktopSpacing.space4)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space3),
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(DesktopTheme.accent.copy(alpha = 0.14f), DesktopTheme.controlShape)
                        .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("MX", color = DesktopTheme.accent, style = DesktopTheme.heading)
                }
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
                    ) {
                        Text("MobiXournal Desktop", color = DesktopTheme.ink, style = DesktopTheme.heading)
                        Box(
                            Modifier
                                .background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text("v$DESKTOP_VERSION", color = DesktopTheme.ink, style = DesktopTheme.numeric)
                        }
                    }
                    Spacer(Modifier.height(DesktopSpacing.space1))
                    Text(
                        "Reads & writes .xopp and .mobix",
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.label,
                    )
                }
            }
            Spacer(Modifier.height(DesktopSpacing.space3))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
                verticalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
            ) {
                DesktopButton(
                    label = "Check for updates",
                    variant = DesktopButtonVariant.Secondary,
                    style = DesktopTheme.label,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    onClick = { DesktopUpdates.offerOrCheck() },
                    modifier = Modifier.reportHelp("Asks GitHub whether a newer window is published."),
                )
                DesktopButton(
                    label = "Copy app details",
                    variant = DesktopButtonVariant.Ghost,
                    style = DesktopTheme.label,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    onClick = { copied = copyAppDetailsToClipboard() },
                    modifier = Modifier.reportHelp("Version, Windows build and formats — the facts a report asks for."),
                )
            }
        }
        val updateAnswer = DesktopUpdates.answerLine()
        AnimatedVisibility(
            visible = updateAnswer != null,
            enter = expandVertically(tween(140)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(100)) + fadeOut(tween(100)),
        ) {
            updateAnswer?.let { SettingsAnswer(it) }
        }
        AnimatedVisibility(
            visible = copied,
            enter = expandVertically(tween(140)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(100)) + fadeOut(tween(100)),
        ) {
            SettingsAnswer("Copied to the clipboard — paste it into your report.")
        }
    }
}

@Composable
private fun AboutProjectGroup() {
    SettingsGroup("Tell the project", summary = "Each command opens the project's own page in your browser.") {
        SettingsCommandRow(
            SettingsCommandAction(
                label = "Report a problem",
                note = "Opens the bug report form: what you did, what happened, and the build in hand.",
                onClick = { openPage(ProjectLinks.newIssue(ProjectLinks.BUG_TEMPLATE)) },
            ),
            SettingsCommandAction(
                label = "Suggest an idea",
                note = "Opens the feature request form: something you want to do that the window cannot do yet.",
                onClick = { openPage(ProjectLinks.newIssue(ProjectLinks.FEATURE_TEMPLATE)) },
            ),
            SettingsCommandAction(
                label = "Open the project on GitHub",
                note = "Source code, release downloads, and every report already filed.",
                onClick = { openProjectPage() },
            ),
            spacing = DesktopSpacing.space3,
        )
    }
}

@Composable
private fun AboutCreditsGroup() {
    SettingsGroup("Credits & License") {
        SettingsRow(
            label = "Lineage",
            note = "Continues NeXopp by Brian Monroe (bamonroe). Original portions copyright Brian Monroe.",
        ) {
            Text("NeXopp", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
        SettingsRow(
            label = "Interoperability",
            note = "Reads and writes the .xopp format. Unofficial; not affiliated with or endorsed by Xournal++ authors.",
        ) {
            Text("Xournal++", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
        SettingsRow(
            label = "License",
            note = "Free software provided without warranty.",
        ) {
            Text("GNU GPL v2 or later", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
    }
}
