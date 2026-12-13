package com.mobixournal.desktop.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ProjectLinks
import com.mobixournal.desktop.glyphs.brandMark
import com.mobixournal.desktop.glyphs.drawChromeGlyph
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
    val isDark = DesktopTheme.ink.luminance() > 0.5f
    val icon = remember(isDark) { brandMark(isDark) }
    val updateAnswer = DesktopUpdates.answerLine()
    val statusText = when {
        copied -> "Copied to the clipboard — paste it into your report."
        updateAnswer != null -> updateAnswer
        else -> null
    }
    SettingsGroup("MobiXournal Desktop") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(DesktopSpacing.space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space4),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space3),
            ) {
                if (icon != null) {
                    Image(
                        painter = icon,
                        contentDescription = "MobiXournal",
                        modifier = Modifier.size(56.dp),
                    )
                } else {
                    Box(
                        Modifier
                            .size(56.dp)
                            .background(DesktopTheme.accent.copy(alpha = 0.14f), DesktopTheme.controlShape)
                            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("MX", color = DesktopTheme.accent, style = DesktopTheme.heading)
                    }
                }
                Column {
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
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
            ) {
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
                AnimatedVisibility(
                    visible = statusText != null,
                    enter = expandVertically(tween(140)) + fadeIn(tween(140)),
                    exit = shrinkVertically(tween(100)) + fadeOut(tween(100)),
                ) {
                    statusText?.let {
                        Text(
                            text = it,
                            color = DesktopTheme.inkMuted,
                            style = DesktopTheme.label,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutProjectGroup() {
    SettingsGroup("Tell the project", summary = "Each card opens the project's own page in your browser.") {
        Column(Modifier.fillMaxWidth().padding(horizontal = ROW_INSET, vertical = 14.dp)) {
            SettingsAdaptiveGrid(itemCount = 2, columns = 2) { idx ->
                val isBug = idx == 0
                val glyph = if (isBug) ChromeGlyph.DESCRIPTION else ChromeGlyph.ADD
                val title = if (isBug) "Report a problem" else "Suggest an idea"
                val note = if (isBug) {
                    "Opens the bug form: what you did, what happened, and the build in hand."
                } else {
                    "Opens the feature form: something you want to do that the app cannot do yet."
                }
                val url = ProjectLinks.newIssue(if (isBug) ProjectLinks.BUG_TEMPLATE else ProjectLinks.FEATURE_TEMPLATE)
                SettingsSchematicTile(
                    selected = false,
                    onClick = { openPage(url) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(16.dp)) { drawChromeGlyph(glyph, DesktopTheme.accent) }
                        Spacer(Modifier.width(8.dp))
                        Text(title, color = DesktopTheme.ink, style = DesktopTheme.subtitle)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                }
            }
        }
        SettingsRow(
            label = "Project repository",
            note = "Source code, release downloads, and every report already filed.",
        ) {
            DesktopButton(
                label = "Open on GitHub",
                variant = com.mobixournal.desktop.tools.DesktopButtonVariant.Secondary,
                style = DesktopTheme.label,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                onClick = { openProjectPage() },
            )
        }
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
