package com.mobixournal.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.ink.DesktopPenPreset
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.SettingsSliderTrack
import com.mobixournal.desktop.settings.SettingsSwitch
import com.mobixournal.desktop.settings.StylusPresetCarousel
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.render.PressureCurve
import java.util.Locale

/**
 * Shell host for the floating **Pen parameters** modal, opened from `Menu -> Pen parameters…`.
 */
@Composable
internal fun BoxScope.PenParametersHost(state: DesktopShellState) {
    if (!state.penParametersOpen) return
    PenParametersModal(
        policy = state.prefs,
        onDismiss = {
            state.prefs.cancelPresetSave()
            state.penParametersOpen = false
        },
    )
}

/**
 * Compact modal dialog for adjusting pen pressure sensitivity, presets, and curve parameters
 * without opening the full Settings surface — the desktop counterpart to mobile's `PenParametersDialog`.
 */
@Composable
internal fun PenParametersModal(
    policy: DesktopSettingsState,
    onDismiss: () -> Unit,
) {
    val factory = DesktopPenPreset.factoryDefault()
    val canReset = policy.minimumPressure != factory.minimumPressure ||
        policy.pressureMultiplier != factory.pressureMultiplier

    DesktopDialogFrame(
        title = "Pen parameters",
        width = DialogWidth.Standard,
        dismissOnOutside = true,
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopButton(
                    label = "Restore defaults",
                    onClick = policy::resetPressureToDefaults,
                    variant = DesktopButtonVariant.DestructiveOutline,
                    enabled = canReset,
                )
                DesktopButton(
                    label = "Done",
                    onClick = onDismiss,
                    variant = DesktopButtonVariant.Primary,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
        ) {
            PressureToggleRow(policy)
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
            StylusPresetCarousel(policy, inset = 0.dp, verticalPadding = DesktopSpacing.space1)
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
            if (!policy.pressureEnabled) {
                Text(
                    "Inactive: turn on Pressure sensitivity to change this.",
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.label,
                )
            }
            PenSliderRow(
                label = "Minimum pressure",
                value = policy.minimumPressure,
                range = PressureCurve.MINIMUM_PRESSURE_MIN..PressureCurve.MINIMUM_PRESSURE_MAX,
                enabled = policy.pressureEnabled,
                format = { String.format(Locale.ROOT, "%.2f×", it) },
                onValue = policy::chooseMinimumPressure,
            )
            PenSliderRow(
                label = "Pressure multiplier",
                value = policy.pressureMultiplier,
                range = PressureCurve.MULTIPLIER_MIN..PressureCurve.MULTIPLIER_MAX,
                enabled = policy.pressureEnabled,
                format = { String.format(Locale.ROOT, "%.2f×", it) },
                onValue = policy::choosePressureMultiplier,
            )
        }
    }
}

@Composable
private fun PressureToggleRow(policy: DesktopSettingsState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { policy.choosePressureEnabled(!policy.pressureEnabled) },
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Pressure sensitivity", color = DesktopTheme.ink, style = DesktopTheme.body)
            Text(
                "Vary stroke width from stylus pressure",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
            )
        }
        Spacer(Modifier.width(12.dp))
        SettingsSwitch(policy.pressureEnabled)
    }
}

@Composable
private fun PenSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    format: (Float) -> String,
    onValue: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted,
                style = DesktopTheme.body,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                format(value),
                color = if (enabled) DesktopTheme.accent else DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))
        SettingsSliderTrack(
            value = value,
            range = range,
            step = 0.01f,
            snapToStep = false,
            enabled = enabled,
            onValue = onValue,
        )
    }
}
