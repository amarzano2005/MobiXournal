package com.mobixournal.desktop.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.DialClickAction
import com.mobixournal.desktop.ink.DialMode
import com.mobixournal.desktop.ink.DialZoomAnchor
import java.util.Locale

/** Classic GTK3 **Wheel & Dial** settings group shown inside `Settings → Input`. */
@Composable
internal fun WheelDialSettings(policy: DesktopSettingsState, tablet: DesktopTablet? = null) {
    val dial = policy.dial
    SettingsGroup("Wheel & Dial") {
        SettingsChoiceRow(
            label = "Default mode",
            note = "Initial tool selected on launch (and active mode for Raw Input wheels). Changing it does not override the current Windows radial menu tool.",
            options = DialMode.entries,
            selected = dial.defaultMode,
            optionLabel = { it.label },
            onSelect = dial::chooseDefaultMode,
        )
        SettingsChoiceRow(
            label = "Button click",
            note = "Action for a short press on the dial centre button.",
            options = DialClickAction.entries,
            selected = dial.clickAction,
            optionLabel = { it.label },
            onSelect = dial::chooseClickAction,
        )
        SettingsChoiceRow(
            label = "Zoom anchor",
            note = "Zoom around the pointer/pen position or the centre of the page.",
            options = DialZoomAnchor.entries,
            selected = dial.zoomAnchor,
            optionLabel = { it.label },
            onSelect = dial::chooseZoomAnchor,
        )
        SettingsCheckRow(
            label = "Invert rotation",
            note = "Reverse clockwise and counter-clockwise dial direction.",
            checked = dial.invertRotation,
            onChange = dial::chooseInvertRotation,
        )
        SettingsFullSliderRow(
            label = "Sensitivity",
            note = "Multiplier applied to dial rotation and wheel notches. Default: 1.0×.",
            value = dial.sensitivity,
            range = DesktopDialStore.SENSITIVITY_MIN..DesktopDialStore.SENSITIVITY_MAX,
            step = DesktopDialStore.SENSITIVITY_STEP,
            format = { String.format(Locale.ROOT, "%.1f\u00D7", it) },
            onValue = dial::chooseSensitivity,
        )
        SettingsCheckRow(
            label = "Haptic detents",
            note = "Tactile clicks on stepped tools (Pen size, Undo / Redo, Tools) for Windows Wheel devices.",
            checked = dial.hapticDetents,
            onChange = dial::chooseHapticDetents,
        )
        SettingsRow(
            label = "Dial status",
            note = "Detected channel for your tablet dial or wheel. Turn the dial once to confirm hardware.",
        ) {
            Text(
                text = tablet?.dialStatusSummary() ?: "Ready \u2014 turn dial to detect",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SettingsResetFooter(
            enabled = !dial.isDefault,
            note = "Restore all Wheel & Dial options to their defaults.",
            onReset = dial::resetToDefaults,
        )
    }
}
