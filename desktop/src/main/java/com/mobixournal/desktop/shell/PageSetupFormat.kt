package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.SettingsSegmentedControl
import com.mobixournal.desktop.tools.DesktopComboBox
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopSpinBox
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.decimalText
import kotlin.math.abs

/** A dimension in the dialog's notation — [decimalText]'s one-decimal rule. */
internal fun formatDimension(value: Double): String = decimalText(value)

/** The smallest and largest sheet the fields accept, in points — 1 in to 200 in. */
internal const val MIN_PAGE_PT = 72.0
internal const val MAX_PAGE_PT = 14_400.0

/** Compact GTK3 segmented toggle for Portrait vs Landscape orientation. */
@Composable
internal fun PageOrientationToggle(
    landscape: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSegmentedControl(
        options = listOf(false, true),
        selected = landscape,
        optionLabel = { if (it) "Landscape" else "Portrait" },
        onSelect = onSelect,
        modifier = modifier,
    )
}

/**
 * Compact Classic GTK3 dimensions form shared by the `Page setup` dialog and `Preferences ▸ Page & Paper`.
 *
 * Uses intrinsic desktop widths (`Format` 124 dp, `Unit` 66 dp or segmented control, `Width / Height`
 * 96–98 dp spin boxes) instead of wrapping chip walls.
 */
@Composable
internal fun FormatSection(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    customMode: Boolean,
    showUnitCombo: Boolean = true,
    spinWidth: Dp = 98.dp,
    onUnit: (PageSizeUnit) -> Unit = {},
    onSize: (Double, Double, Boolean) -> Unit,
) {
    val landscape = widthPt > heightPt
    val presetLabels = PageSetup.PRESETS.map { it.label } + "Custom"
    val selectedPreset = if (customMode) {
        "Custom"
    } else {
        PageSetup.PRESETS.firstOrNull { matchesSize(widthPt, heightPt, it.widthPt, it.heightPt) }?.label ?: "Custom"
    }
    val step = when (unit) {
        PageSizeUnit.IN -> 0.5
        PageSizeUnit.MM -> 10.0
        PageSizeUnit.PT -> 20.0
    }
    val decimals = if (unit == PageSizeUnit.IN) 1 else 0
    val minVal = unit.fromPt(MIN_PAGE_PT)
    val maxVal = unit.fromPt(MAX_PAGE_PT)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FormatPresetRow(
            presetLabels = presetLabels,
            selectedPreset = selectedPreset,
            unit = unit,
            showUnitCombo = showUnitCombo,
            onSelectPreset = { label ->
                val preset = PageSetup.PRESETS.firstOrNull { it.label == label }
                if (preset != null) {
                    if (landscape) onSize(preset.heightPt, preset.widthPt, false)
                    else onSize(preset.widthPt, preset.heightPt, false)
                } else {
                    onSize(widthPt, heightPt, true)
                }
            },
            onUnit = onUnit,
        )
        FormatSizeRow(
            widthPt = widthPt,
            heightPt = heightPt,
            unit = unit,
            customMode = customMode,
            spinWidth = spinWidth,
            range = minVal..maxVal,
            step = step,
            decimals = decimals,
            onSize = onSize,
        )
    }
}

@Composable
private fun FormatPresetRow(
    presetLabels: List<String>,
    selectedPreset: String,
    unit: PageSizeUnit,
    showUnitCombo: Boolean,
    onSelectPreset: (String) -> Unit,
    onUnit: (PageSizeUnit) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Format",
            color = DesktopTheme.inkSecondary,
            style = DesktopTheme.label,
            modifier = Modifier.width(62.dp),
        )
        DesktopComboBox(
            options = presetLabels,
            selected = selectedPreset,
            optionLabel = { it },
            onSelect = onSelectPreset,
            minMenuWidth = 124.dp,
            modifier = Modifier.width(124.dp),
        )
        if (showUnitCombo) {
            Spacer(Modifier.width(4.dp))
            Text(text = "Unit", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
            DesktopComboBox(
                options = PageSizeUnit.entries,
                selected = unit,
                optionLabel = { it.label },
                onSelect = onUnit,
                minMenuWidth = 66.dp,
                modifier = Modifier.width(66.dp),
            )
        } else {
            Spacer(Modifier.width(4.dp))
            SettingsSegmentedControl(
                options = PageSizeUnit.entries,
                selected = unit,
                optionLabel = { it.label },
                onSelect = onUnit,
            )
        }
    }
}

@Composable
private fun FormatSizeRow(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    customMode: Boolean,
    spinWidth: Dp,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    decimals: Int,
    onSize: (Double, Double, Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Size",
            color = DesktopTheme.inkSecondary,
            style = DesktopTheme.label,
            modifier = Modifier.width(62.dp),
        )
        DesktopSpinBox(
            value = unit.fromPt(widthPt),
            onValueChange = { next ->
                val pt = unit.toPt(next).coerceIn(MIN_PAGE_PT, MAX_PAGE_PT)
                val stillPreset = PageSetup.PRESETS.any { matchesSize(pt, heightPt, it.widthPt, it.heightPt) }
                onSize(pt, heightPt, !stillPreset)
            },
            range = range,
            step = step,
            decimals = decimals,
            suffix = unit.label,
            modifier = Modifier.width(spinWidth),
        )
        DesktopIconButton(
            description = "Swap width and height",
            onClick = { onSize(heightPt, widthPt, customMode) },
            size = 26.dp,
        ) {
            Canvas(Modifier.size(14.dp)) {
                drawChromeGlyph(ChromeGlyph.SWAP_HORIZ, DesktopTheme.inkSecondary)
            }
        }
        DesktopSpinBox(
            value = unit.fromPt(heightPt),
            onValueChange = { next ->
                val pt = unit.toPt(next).coerceIn(MIN_PAGE_PT, MAX_PAGE_PT)
                val stillPreset = PageSetup.PRESETS.any { matchesSize(widthPt, pt, it.widthPt, it.heightPt) }
                onSize(widthPt, pt, !stillPreset)
            },
            range = range,
            step = step,
            decimals = decimals,
            suffix = unit.label,
            modifier = Modifier.width(spinWidth),
        )
    }
}

/** A page size against a preset, in either orientation, with one point of slack. */
internal fun matchesSize(width: Double, height: Double, presetW: Double, presetH: Double): Boolean {
    fun near(a: Double, b: Double) = abs(a - b) <= 1.0
    return (near(width, presetW) && near(height, presetH)) ||
        (near(width, presetH) && near(height, presetW))
}
