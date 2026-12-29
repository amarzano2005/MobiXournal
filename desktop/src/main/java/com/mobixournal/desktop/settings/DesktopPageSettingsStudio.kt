package com.mobixournal.desktop.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.shell.FormatSection
import com.mobixournal.desktop.shell.PagePreviewWell
import com.mobixournal.desktop.shell.PaperPatternTile
import com.mobixournal.desktop.shell.PaperTintDots
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.DesktopSpinBox
import com.mobixournal.format.model.Background
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import kotlin.math.abs

/** **Page & Paper** section inside Preferences sharing the compact GTK3 controls of `Page setup`. */
@Composable
internal fun DefaultSheetSettingsStudio(policy: DesktopSettingsState) {
    val d = policy.pageDefaults
    val unit = policy.pageSizeUnit
    var pickingTint by remember { mutableStateOf(false) }
    var customMode by remember { mutableStateOf(PageSetupSpecs.presetFor(d.widthPt, d.heightPt) == null) }
    val first = PageSetupSpecs.PRESETS.first()
    val atDefaults = abs(d.widthPt - first.widthPt) <= 1.0 &&
        abs(d.heightPt - first.heightPt) <= 1.0 &&
        d.style == PageSetupSpecs.DEFAULT_STYLE &&
        abs(d.rulingMm - PageSetupSpecs.DEFAULT_RULING_MM) < 0.05 &&
        d.colorArgb == PageSetupSpecs.DEFAULT_COLOR &&
        unit == PageSizeUnit.MM
    val stepModified = abs(d.stepMm - PageSizeStep.DEFAULT_MM) >= 0.05

    SettingsGroup(
        title = "Default new page",
        onReset = {
            val savedStep = d.stepMm
            d.reset()
            if (abs(savedStep - PageSizeStep.DEFAULT_MM) >= 0.05) {
                d.pickStepMm(savedStep)
            }
            policy.pickPageSizeUnit(PageSizeUnit.MM)
            pickingTint = false
            customMode = false
            policy.noteChange("Default sheet restored")
        },
        resetEnabled = !atDefaults,
    ) {
        Box(Modifier.padding(vertical = 8.dp)) {
            SettingsStudioWell {
                DefaultSheetStudioBody(
                    d = d,
                    unit = unit,
                    customMode = customMode,
                    pickingTint = pickingTint,
                    onUnit = policy::pickPageSizeUnit,
                    onCustomMode = { customMode = it },
                    onPickingTint = { pickingTint = it },
                )
            }
        }
    }

    SettingsGroup(
        title = "Page resizing",
        onReset = {
            d.pickStepMm(PageSizeStep.DEFAULT_MM)
            policy.noteChange("Quick-size step restored")
        },
        resetEnabled = stepModified,
    ) {
        SettingsRow(
            label = "Quick-size step",
            note = "Increment used by the Page menu width and height +/- buttons.",
        ) {
            DesktopSpinBox(
                value = d.stepMm,
                onValueChange = { d.pickStepMm(PageSizeStep.clampMm(it)) },
                range = 5.0..250.0,
                step = 5.0,
                decimals = 0,
                suffix = "mm",
                modifier = Modifier.width(96.dp),
            )
        }
    }

    Text(
        "Applies to newly created pages and documents. Existing notebooks keep their original page geometry.",
        color = DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun DefaultSheetStudioBody(
    d: DesktopPageDefaultsState,
    unit: PageSizeUnit,
    customMode: Boolean,
    pickingTint: Boolean,
    onUnit: (PageSizeUnit) -> Unit,
    onCustomMode: (Boolean) -> Unit,
    onPickingTint: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val bg = Background.Solid(
                color = d.colorArgb,
                style = d.style,
                config = PageSetupSpecs.rulingConfig(d.style, d.rulingMm),
            )
            PagePreviewWell(
                widthPt = d.widthPt,
                heightPt = d.heightPt,
                background = bg,
                showCornellOverlay = false,
                unit = unit,
                wellHeight = 162.dp,
                onOrientation = { landscape ->
                    val minDim = minOf(d.widthPt, d.heightPt)
                    val maxDim = maxOf(d.widthPt, d.heightPt)
                    d.setSize(if (landscape) maxDim else minDim, if (landscape) minDim else maxDim)
                },
                modifier = Modifier.width(160.dp),
            )
            DefaultSheetControls(
                d = d,
                unit = unit,
                customMode = customMode,
                onUnit = onUnit,
                onCustomMode = onCustomMode,
                onPickCustomTint = { onPickingTint(!pickingTint) },
                modifier = Modifier.weight(1f),
            )
        }
        if (pickingTint) {
            ColourPickerPanel(
                title = "Paper tint",
                initial = d.colorArgb,
                onSet = { picked ->
                    onPickingTint(false)
                    d.setBackground(d.style, d.rulingMm, picked)
                },
                onCancel = { onPickingTint(false) },
            )
        }
    }
}

@Composable
private fun DefaultSheetControls(
    d: DesktopPageDefaultsState,
    unit: PageSizeUnit,
    customMode: Boolean,
    onUnit: (PageSizeUnit) -> Unit,
    onCustomMode: (Boolean) -> Unit,
    onPickCustomTint: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacingEnabled = d.style != "plain"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FormatSection(
            widthPt = d.widthPt,
            heightPt = d.heightPt,
            unit = unit,
            customMode = customMode,
            showUnitCombo = false,
            spinWidth = 96.dp,
            onUnit = onUnit,
            onSize = { w, h, custom ->
                onCustomMode(custom)
                d.setSize(w, h)
            },
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Paper ruling", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for ((value, label) in PageSetupSpecs.STYLES) {
                    PaperPatternTile(
                        style = value,
                        label = label,
                        picked = d.style == value,
                        onClick = { d.setBackground(value, d.rulingMm, d.colorArgb) },
                        modifier = Modifier.weight(1f),
                        tintArgb = d.colorArgb,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().alpha(if (spacingEnabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Rule spacing",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                modifier = Modifier.width(80.dp),
            )
            DesktopSpinBox(
                value = d.rulingMm,
                onValueChange = { d.setBackground(d.style, PageSetupSpecs.sanitizeRulingMm(it), d.colorArgb) },
                range = 1.0..25.0,
                step = 0.5,
                decimals = 1,
                suffix = "mm",
                enabled = spacingEnabled,
                modifier = Modifier.width(92.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Background",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                modifier = Modifier.width(80.dp),
            )
            PaperTintDots(
                colorArgb = d.colorArgb,
                onSelect = { d.setBackground(d.style, d.rulingMm, it) },
                onPickCustom = onPickCustomTint,
            )
        }
    }
}
