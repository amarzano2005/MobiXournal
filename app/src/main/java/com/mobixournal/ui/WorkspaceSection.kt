package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.MobiXournalApp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.SmoothExpandVisibility
import com.mobixournal.ui.theme.chromeIsDark

/**
 * Unified **Appearance & Toolbars** section: visual 3-card theme picker, display toggles,
 * segmented tool-rail side selector, and collapsible toolbar button customization.
 */
@Composable
fun WorkspaceSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val context = LocalContext.current
    var buttonsExpanded by remember { mutableStateOf(false) }

    SettingsGroup("Theme") {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                ThemePreviewCard(
                    mode = mode,
                    selected = settings.themeMode == mode,
                    onClick = {
                        if (mode != settings.themeMode) {
                            onChange(settings.copy(themeMode = mode))
                            MobiXournalApp.applyNightMode(context, mode)
                        }
                    },
                    modifier = Modifier.weight(1f, fill = false).widthIn(max = 148.dp),
                )
            }
        }
    }

    SettingsGroup("Display") {
        DisplaySwitches(settings, onChange)
    }

    val selectedSide = if (settings.toolbarPosition == ToolbarPosition.RIGHT) {
        ToolbarPosition.RIGHT
    } else {
        ToolbarPosition.LEFT
    }
    ToolbarsSettingsGroup(settings, selectedSide, buttonsExpanded, onToggleExpanded = { buttonsExpanded = !buttonsExpanded }, onChange = onChange)
}

@Composable
private fun DisplaySwitches(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SwitchRow(
        title = "Keep screen on",
        subtitle = "Prevent the screen from sleeping while taking notes.",
        checked = settings.keepScreenOn,
        onCheckedChange = { onChange(settings.copy(keepScreenOn = it)) },
    )
    SettingsDivider()
    SwitchRow(
        title = "Hide system navigation bar",
        subtitle = "Auto-hide Android navigation controls while editing.",
        checked = settings.hideNavigationBar,
        onCheckedChange = { onChange(settings.copy(hideNavigationBar = it)) },
    )
}

@Composable
private fun ToolbarsSettingsGroup(
    settings: AppSettings,
    selectedSide: ToolbarPosition,
    buttonsExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onChange: (AppSettings) -> Unit,
) {
    val visibleRailCount = orderedRailItems(settings.railOrder)
        .filterNot { it.id in PINNED_RAIL_IDS || isDividerId(it.id) }
        .count { it.id !in settings.railHidden }
    val visibleTopCount = visibleTopBarItems(settings.topBarOrder, settings.topBarHidden, settings.shapeHidden)
        .count { !isDividerId(it.id) }
    SettingsGroup("Toolbars") {
        val reach = LocalSettingsCardInset.current
        Column(Modifier.fullBleedRow(reach).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = reach)) {
                ControlHeader(
                    title = "Main rail side",
                    subtitle = "Place opposite your writing hand (Left for right-handed, Right for left-handed).",
                    modifier = Modifier.settingsBlockInset(),
                )
                SettingsSegmentedControl(
                    options = listOf(ToolbarPosition.LEFT, ToolbarPosition.RIGHT),
                    selected = selectedSide,
                    label = { it.label },
                    onSelect = { onChange(settings.copy(toolbarPosition = it)) },
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
                SettingsDivider()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { stateDescription = if (buttonsExpanded) "Expanded" else "Collapsed" }
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = reach, vertical = settingsCellInset(reach)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                ControlHeader(
                    title = "Customize rail & figure buttons",
                    subtitle = "${visibleRailCount + visibleTopCount} buttons visible.",
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = ChromeGlyph.CHEVRON_RIGHT.imageVector(),
                    contentDescription = if (buttonsExpanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(if (buttonsExpanded) 90f else 0f),
                )
            }
            SmoothExpandVisibility(visible = buttonsExpanded) {
                Column(Modifier.fillMaxWidth().padding(horizontal = reach)) {
                    ToolbarButtonSettings(settings, onChange)
                }
            }
        }
    }
}

@Composable
private fun ToolbarButtonSettings(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    Column {
        SettingsDivider()
        ControlHeader("Main Toolbar", null, Modifier.settingsBlockInset())
        MainToolbarButtons(settings, onChange)
        SettingsDivider()
        ControlHeader("Secondary Toolbar", null, Modifier.settingsBlockInset())
        SecondaryToolbarButtons(settings, onChange)
        val defaults = settings.resetToolbarButtons()
        SettingsResetFooter(
            enabled = defaults != settings,
            onReset = { onChange(defaults) },
        )
    }
}

@Composable
private fun ThemePreviewCard(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = chromeIsDark()
    val shape = RoundedCornerShape(12.dp)
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val fill = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f)
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, borderColor, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(10.dp),
    ) {
        ThemeSwatchPreview(mode, dark)
        Spacer(Modifier.height(8.dp))
        Text(
            text = mode.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ThemeSwatchPreview(mode: ThemeMode, dark: Boolean) {
    val swatchShape = RoundedCornerShape(7.dp)
    val border = ModernTheme.hairlineBorder(dark)
    val lightTone = MaterialTheme.colorScheme.surfaceContainerHighest.takeIf { !dark }
        ?: MaterialTheme.colorScheme.inverseSurface
    val darkTone = MaterialTheme.colorScheme.surfaceContainerLowest.takeIf { dark }
        ?: MaterialTheme.colorScheme.inverseSurface
    when (mode) {
        ThemeMode.LIGHT -> Box(
            Modifier.fillMaxWidth().height(26.dp).clip(swatchShape).background(lightTone).border(1.dp, border, swatchShape),
        )
        ThemeMode.DARK -> Box(
            Modifier.fillMaxWidth().height(26.dp).clip(swatchShape).background(darkTone).border(1.dp, border, swatchShape),
        )
        ThemeMode.SYSTEM -> Row(
            Modifier.fillMaxWidth().height(26.dp).clip(swatchShape).border(1.dp, border, swatchShape),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight().background(lightTone))
            Box(Modifier.weight(1f).fillMaxHeight().background(darkTone))
        }
    }
}
