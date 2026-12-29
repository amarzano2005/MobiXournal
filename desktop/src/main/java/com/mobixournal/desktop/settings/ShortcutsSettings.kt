package com.mobixournal.desktop.settings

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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.PillTextInset
import com.mobixournal.desktop.tools.TOGGLE_COMMANDS
import com.mobixournal.desktop.tools.gtkBevelBorder

private enum class ShortcutFilterTab(val label: String) {
    ALL("All"),
    TOOLS("Tools"),
    VIEW("View"),
    DOCUMENT("Document"),
    EDIT("Edit"),
    MODIFIED("Modified"),
}

/** **Shortcuts** page with filter tabs, clean conflict notice, and per-row Reset/Clear. */
@Composable
internal fun ShortcutsSettings(policy: DesktopSettingsState) {
    var filter by remember { mutableStateOf(ShortcutFilterTab.ALL) }
    val families = remember { ShortcutFamilies.of(ShortcutTable.entries) }
    val defaults = remember { ShortcutTable.defaults() }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) {
                SettingsSegmentedControl(
                    options = ShortcutFilterTab.entries,
                    selected = filter,
                    optionLabel = { it.label },
                    onSelect = { filter = it },
                )
            }
            DesktopButton(
                label = "Reset all keys",
                variant = DesktopButtonVariant.DestructiveOutline,
                enabled = policy.shortcuts.isNotEmpty(),
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = {
                    policy.cancelArmed()
                    policy.restoreShortcuts()
                },
            )
        }

        policy.shortcutConflict?.let { lost ->
            val reason = policy.shortcutConflictReason ?: "${lost.label} lost its key."
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .background(DesktopTheme.groupSurface, DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
                    .drawBehind {
                        drawLine(
                            color = DesktopTheme.danger,
                            start = Offset(1.dp.toPx(), 4.dp.toPx()),
                            end = Offset(1.dp.toPx(), size.height - 4.dp.toPx()),
                            strokeWidth = 3.dp.toPx(),
                        )
                    }
                    .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(reason, color = DesktopTheme.danger, style = DesktopTheme.label, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                DesktopButton(
                    label = "Dismiss",
                    variant = DesktopButtonVariant.Ghost,
                    minHeight = 24.dp,
                    style = DesktopTheme.label,
                    onClick = policy::clearShortcutConflict,
                )
            }
        }

        val shown = families
            .map { family ->
                family.copy(entries = family.entries.filter { matchesFilter(filter, family.title, it, policy, defaults) })
            }
            .filter { it.entries.isNotEmpty() }

        if (shown.isEmpty()) {
            Text(
                "No shortcuts match this filter.",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.body,
                modifier = Modifier.padding(vertical = 20.dp),
            )
        } else {
            for (family in shown) {
                SettingsGroup(family.title) {
                    for (entry in family.entries) {
                        val variant: (@Composable () -> Unit)? = if (entry.command in TOGGLE_COMMANDS) {
                            { ToggleVariant(entry, policy) }
                        } else null
                        ShortcutRow(entry, policy, modified = entry.id in policy.shortcuts, variant = variant)
                    }
                }
            }
        }

        Text(
            "Click any binding to record a new key combination. Press Esc to cancel recording.",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun matchesFilter(
    tab: ShortcutFilterTab,
    familyTitle: String,
    entry: ShortcutEntry,
    policy: DesktopSettingsState,
    defaults: Map<String, String>,
): Boolean {
    val t = familyTitle.lowercase()
    return when (tab) {
        ShortcutFilterTab.ALL -> true
        ShortcutFilterTab.MODIFIED -> entry.id in policy.shortcuts &&
            ShortcutTable.key(policy.shortcutTable, entry.id) != defaults[entry.id].orEmpty()
        ShortcutFilterTab.DOCUMENT -> "document" in t || "file" in t
        ShortcutFilterTab.EDIT -> "edit" in t
        ShortcutFilterTab.VIEW -> "view" in t || "page" in t || "navigation" in t
        ShortcutFilterTab.TOOLS -> "document" !in t && "file" !in t && "edit" !in t && "view" !in t && "navigation" !in t
    }
}

@Composable
private fun ToggleVariant(entry: ShortcutEntry, policy: DesktopSettingsState) {
    when (entry.command) {
        ShellCommand.TOGGLE_ERASER -> SettingsChoiceChip(
            options = ERASER_TOGGLES,
            picked = policy.toggleEraserTool,
            optionLabel = { if (it == DesktopTool.ERASER_WHOLE) "Whole stroke" else "Partial" },
            onPick = policy::chooseToggleEraser,
        )
        ShellCommand.TOGGLE_SELECTION -> SettingsChoiceChip(
            options = SELECTION_TOGGLES,
            picked = policy.toggleSelectionTool,
            optionLabel = { if (it == DesktopTool.LASSO) "Lasso" else "Marquee" },
            onPick = policy::chooseToggleSelection,
        )
        else -> Unit
    }
}

private val ERASER_TOGGLES = listOf(DesktopTool.ERASER, DesktopTool.ERASER_WHOLE)
private val SELECTION_TOGGLES = listOf(DesktopTool.MARQUEE, DesktopTool.LASSO)

@Composable
private fun ShortcutRow(
    entry: ShortcutEntry,
    policy: DesktopSettingsState,
    modified: Boolean,
    variant: (@Composable () -> Unit)? = null,
) {
    val armed = policy.armedShortcut == entry.id
    val key = ShortcutTable.key(policy.shortcutTable, entry.id)
    SettingsRow(label = entry.label, onClick = { policy.armShortcut(entry.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (variant != null) variant()
            when {
                armed -> ShortcutKeyPrompt()
                key.isEmpty() -> Text("Unassigned", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                else -> ShortcutKeyChip(key)
            }
            if (modified) {
                DesktopButton(
                    label = "Reset",
                    variant = DesktopButtonVariant.Ghost,
                    minHeight = 24.dp,
                    style = DesktopTheme.label,
                    onClick = { policy.resetShortcut(entry.id) },
                )
            }
            if (key.isNotEmpty() && !armed) {
                DesktopButton(
                    label = "Clear",
                    variant = DesktopButtonVariant.Ghost,
                    minHeight = 24.dp,
                    style = DesktopTheme.label,
                    onClick = { policy.clearShortcut(entry.id) },
                )
            }
        }
    }
}

@Composable
internal fun ShortcutKeyChip(key: String) {
    Box(
        Modifier
            .height(KEY_CHIP_HEIGHT)
            .background(DesktopTheme.control, DesktopTheme.controlShape)
            .gtkBevelBorder(DesktopTheme.border, DesktopTheme.bevelHighlight, DesktopTheme.controlRadius)
            .padding(horizontal = PillTextInset),
        contentAlignment = Alignment.Center,
    ) {
        Text(key, color = DesktopTheme.ink, style = DesktopTheme.numeric)
    }
}

@Composable
internal fun ShortcutKeyPrompt() {
    Box(
        Modifier
            .height(KEY_CHIP_HEIGHT)
            .background(DesktopTheme.accent.copy(alpha = 0.12f), DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape)
            .padding(horizontal = PillTextInset),
        contentAlignment = Alignment.Center,
    ) {
        Text("Press a key…", color = DesktopTheme.accent, style = DesktopTheme.label)
    }
}

private val KEY_CHIP_HEIGHT = 24.dp
