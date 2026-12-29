package com.mobixournal.desktop.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopSettingsGlyph
import com.mobixournal.desktop.glyphs.drawDesktopSettingsGlyph
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import java.util.Locale

/** **Wheel & Dial** page: live status well, 6-tool Windows radial preview strip, and behavior rows. */
@Composable
internal fun WheelDialSettings(policy: DesktopSettingsState, tablet: DesktopTablet? = null) {
    val dial = policy.dial
    val statusText = tablet?.dialStatusSummary() ?: "Ready. Turn the dial to detect."
    val connected = tablet?.isDialConnected == true

    SettingsStudioWell(Modifier.padding(bottom = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (connected) DesktopTheme.accent else DesktopTheme.inkMuted),
            )
            Text(statusText, color = DesktopTheme.ink, style = DesktopTheme.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Text("${DialMode.RADIAL_MENU_MODES.size} tools registered", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
        }
    }

    DialRadialMenuGroup(policy, dial)
    DialBehaviorGroup(policy, dial)
}

@Composable
private fun DialRadialMenuGroup(policy: DesktopSettingsState, dial: DesktopDialState) {
    SettingsGroup(
        title = "Windows radial menu",
        onReset = {
            dial.chooseDefaultMode(DialMode.ZOOM)
            policy.noteChange("Dial launch default reset to Zoom")
        },
        resetEnabled = dial.defaultMode != DialMode.ZOOM,
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (mode in DialMode.RADIAL_MENU_MODES) {
                    val active = mode == dial.defaultMode
                    val interactions = remember { MutableInteractionSource() }
                    val hovered by interactions.collectIsHoveredAsState()
                    var focused by remember { mutableStateOf(false) }
                    val keyboard = LocalKeyboardFocusVisible.current
                    val bg = when {
                        active -> DesktopTheme.activeSlot
                        hovered -> DesktopTheme.controlHover
                        else -> DesktopTheme.groupSurface
                    }
                    val borderColor = when {
                        focused && keyboard -> DesktopTheme.accent
                        active -> DesktopTheme.accent
                        else -> DesktopTheme.borderSubtle
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(DesktopTheme.controlShape)
                            .background(bg, DesktopTheme.controlShape)
                            .border(if (focused && keyboard) 2.dp else 1.dp, borderColor, DesktopTheme.controlShape)
                            .onFocusChanged { focused = it.isFocused }
                            .semantics { selectedSemantics = active }
                            .clickable(
                                interactionSource = interactions,
                                indication = null,
                                role = Role.RadioButton,
                                onClick = {
                                    dial.chooseDefaultMode(mode)
                                    policy.noteChange("Launch default set to ${mode.label}")
                                },
                            )
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Canvas(Modifier.size(16.dp)) {
                            drawDesktopSettingsGlyph(
                                radialGlyph(mode),
                                if (active) DesktopTheme.accent else DesktopTheme.inkSecondary,
                            )
                        }
                        Text(
                            mode.label,
                            color = if (active) DesktopTheme.ink else DesktopTheme.inkSecondary,
                            style = DesktopTheme.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            if (active) "Launch" else "",
                            color = DesktopTheme.accent,
                            style = DesktopTheme.slotBadge,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Default tool at launch, and active mode for wheel controllers.",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
            )
        }
    }
}

@Composable
private fun DialBehaviorGroup(policy: DesktopSettingsState, dial: DesktopDialState) {
    SettingsGroup(
        title = "Behavior",
        onReset = {
            dial.resetBehaviorToDefaults()
            policy.noteChange("Dial behavior restored to defaults")
        },
        resetEnabled = !dial.isBehaviorDefault,
    ) {
        SettingsChoiceRow(
            label = "Button click",
            note = "Action triggered by a short press on the wheel or dial button.",
            options = DialClickAction.entries,
            selected = dial.clickAction,
            optionLabel = { it.label },
            onSelect = dial::chooseClickAction,
        )
        SettingsSegmentedRow(
            label = "Zoom anchor",
            note = "Point kept stationary while zooming with the wheel or dial.",
            options = DialZoomAnchor.entries,
            selected = dial.zoomAnchor,
            optionLabel = { if (it == DialZoomAnchor.CURSOR) "Cursor" else "Center" },
            onSelect = dial::chooseZoomAnchor,
        )
        SettingsFullSliderRow(
            label = "Sensitivity",
            note = "Rotation speed multiplier across all dial tools.",
            value = dial.sensitivity,
            range = DesktopDialStore.SENSITIVITY_MIN..DesktopDialStore.SENSITIVITY_MAX,
            step = DesktopDialStore.SENSITIVITY_STEP,
            format = { String.format(Locale.ROOT, "%.1f×", it) },
            onValue = dial::chooseSensitivity,
        )
        SettingsCheckRow(
            label = "Invert rotation",
            note = "Reverse clockwise and counter-clockwise input direction.",
            checked = dial.invertRotation,
            onChange = dial::chooseInvertRotation,
        )
        SettingsCheckRow(
            label = "Haptic detents",
            note = "Tactile clicks on stepped tools for supported Windows dials.",
            checked = dial.hapticDetents,
            onChange = dial::chooseHapticDetents,
        )
    }
}

private fun radialGlyph(mode: DialMode): DesktopSettingsGlyph = when (mode) {
    DialMode.ZOOM -> DesktopSettingsGlyph.DIAL
    DialMode.PEN_SIZE -> DesktopSettingsGlyph.STYLUS
    DialMode.SCROLL -> DesktopSettingsGlyph.NAVIGATION
    DialMode.UNDO_REDO -> DesktopSettingsGlyph.BACKUP
    DialMode.TOOL_CYCLE -> DesktopSettingsGlyph.TOOLBAR
    DialMode.PAGE_NAV -> DesktopSettingsGlyph.PAGE
}
