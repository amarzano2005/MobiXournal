package com.mobixournal.desktop.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ProjectLinks
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.brandMark
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import kotlinx.coroutines.delay

/** **About** page: desktop build well, feedback links, and credits/license. */
@Composable
internal fun AboutSettings() {
    AboutBuildWell()
    AboutProjectGroup()
    AboutCreditsGroup()
}

@Composable
private fun AboutBuildWell() {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }
    val isDark = DesktopTheme.ink.luminance() > 0.5f
    val icon = remember(isDark) { brandMark(isDark) }
    val updateAnswer = DesktopUpdates.answerLine()
    val statusText = when {
        copied -> "Diagnostics copied to clipboard."
        updateAnswer != null -> updateAnswer
        else -> null
    }
    SettingsStudioWell(Modifier.padding(bottom = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space3),
        ) {
            if (icon != null) {
                Image(painter = icon, contentDescription = "MobiXournal", modifier = Modifier.size(48.dp))
            } else {
                Box(
                    Modifier
                        .size(48.dp)
                        .background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                        .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("MX", color = DesktopTheme.accent, style = DesktopTheme.heading)
                }
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
                ) {
                    Text("MobiXournal Desktop", color = DesktopTheme.ink, style = DesktopTheme.subtitle, maxLines = 1)
                    Box(
                        Modifier
                            .background(DesktopTheme.activeSlot, DesktopTheme.controlShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("v$DESKTOP_VERSION", color = DesktopTheme.accent, style = DesktopTheme.numeric, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Native .mobix and lossless .xopp notebooks.",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2)) {
                DesktopButton(
                    label = "Check for updates",
                    variant = DesktopButtonVariant.Secondary,
                    style = DesktopTheme.label,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    onClick = { DesktopUpdates.offerOrCheck() },
                )
                DesktopButton(
                    label = if (copied) "Copied" else "Copy diagnostics",
                    variant = DesktopButtonVariant.Secondary,
                    style = DesktopTheme.label,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    onClick = { copied = copyAppDetailsToClipboard() },
                )
            }
        }
        statusText?.let {
            Text(
                text = it,
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun AboutProjectGroup() {
    SettingsGroup("Feedback & source", summary = "Opens the project page in your browser.") {
        Box(Modifier.padding(vertical = 8.dp)) {
            SettingsAdaptiveGrid(itemCount = 2, columns = 2, spacing = 10.dp) { idx ->
                val isBug = idx == 0
                val glyph = if (isBug) DesktopChromeGlyph.DESCRIPTION else DesktopChromeGlyph.ADD
                val title = if (isBug) "Report a problem" else "Suggest an idea"
                val note = if (isBug) {
                    "Attach diagnostics and describe how to reproduce an issue."
                } else {
                    "Propose drafting tools, hardware support, or workflow improvements."
                }
                val url = ProjectLinks.newIssue(if (isBug) ProjectLinks.BUG_TEMPLATE else ProjectLinks.FEATURE_TEMPLATE)
                SettingsSchematicTile(
                    selected = false,
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClick = { openPage(url) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(16.dp)) { drawDesktopChromeGlyph(glyph, DesktopTheme.accent) }
                        Spacer(Modifier.width(8.dp))
                        Text(title, color = DesktopTheme.ink, style = DesktopTheme.heading)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                }
            }
        }
        SettingsRow(label = "Project repository", note = "Source code, releases, and documentation.") {
            DesktopButton(
                label = "Open on GitHub",
                variant = DesktopButtonVariant.Secondary,
                style = DesktopTheme.label,
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                onClick = { openProjectPage() },
            )
        }
    }
}

@Composable
private fun AboutCreditsGroup() {
    SettingsGroup("Credits & license") {
        SettingsRow(label = "Lineage", note = "Continues NeXopp by Brian Monroe (bamonroe).") {
            Text("NeXopp", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
        SettingsRow(label = "Interoperability", note = "Unofficial; not affiliated with or endorsed by Xournal++ authors.") {
            Text("Xournal++ (.xopp)", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
        SettingsRow(label = "License", note = "Free software provided without warranty.") {
            Text("GNU GPL v2 or later", color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
        }
    }
}
