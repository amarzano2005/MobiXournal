package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.Stationery
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.chromeIsDark
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Unified **Page setup** dialog opened from the toolbar's Pages popup: edits format, orientation,
 * unit, paper ruling, rule spacing, tint, and stationery templates in the shared Open Sheet Studio
 * grammar.
 */
@Composable
internal fun PageSetupDialog(
    open: Boolean,
    initialWidthPt: Double,
    initialHeightPt: Double,
    defaultWidthPt: Double,
    defaultHeightPt: Double,
    unit: PageSizeUnit,
    backgroundStyle: String?,
    backgroundConfig: String?,
    backgroundColor: Int,
    onUnit: (PageSizeUnit) -> Unit,
    onApply: (widthPt: Double, heightPt: Double, style: String?, config: String?, color: Int) -> Unit,
    onSaveAsDefault: (widthPt: Double, heightPt: Double, style: String?, rulingMm: Double, color: Int) -> Unit,
    onStationery: (Stationery) -> Unit,
    onDismiss: () -> Unit,
) {
    DialogPresence(open) {
        val parsedRulingMm = remember(backgroundConfig) {
            val pt = BackgroundRuling.parse(backgroundConfig).number(BackgroundRuling.KEY_SPACING)
            if (pt != null) sanitizeDefaultPageRulingMm(pt * 25.4 / 72.0) else DEFAULT_PAGE_RULING_MM
        }
        var widthPt by remember { mutableDoubleStateOf(initialWidthPt) }
        var heightPt by remember { mutableDoubleStateOf(initialHeightPt) }
        var activeUnit by remember { mutableStateOf(unit) }
        var style by remember { mutableStateOf(backgroundStyle ?: DEFAULT_PAGE_STYLE) }
        var rulingMm by remember { mutableDoubleStateOf(parsedRulingMm) }
        var rulingTouched by remember { mutableStateOf(false) }
        var colorArgb by remember { mutableIntStateOf(backgroundColor) }
        var customMode by remember {
            mutableStateOf(PAGE_PRESETS.none { matchesPageSize(initialWidthPt, initialHeightPt, it.widthPt, it.heightPt) })
        }

        FloatingDialog(
            onDismissRequest = onDismiss,
            title = {
                PageSetupDialogTitle {
                    onSaveAsDefault(widthPt, heightPt, if (backgroundStyle != null) style else null, rulingMm, colorArgb)
                }
            },
            text = {
                PageSetupDialogBody(
                    widthPt = widthPt,
                    heightPt = heightPt,
                    defaultWidthPt = defaultWidthPt,
                    defaultHeightPt = defaultHeightPt,
                    unit = activeUnit,
                    isSolid = backgroundStyle != null,
                    style = style,
                    rulingMm = rulingMm,
                    colorArgb = colorArgb,
                    customMode = customMode,
                    onSizeChange = { w, h, isCustom ->
                        widthPt = w
                        heightPt = h
                        customMode = isCustom
                    },
                    onUnitChange = { u ->
                        activeUnit = u
                        onUnit(u)
                    },
                    onStyleChange = { style = it },
                    onRulingChange = { mm ->
                        rulingMm = mm
                        rulingTouched = true
                    },
                    onColorChange = { colorArgb = it },
                    onStationery = onStationery,
                )
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        val nextConfig = when {
                            backgroundStyle == null -> backgroundConfig
                            style == "plain" -> null
                            rulingTouched || backgroundConfig != null -> {
                                BackgroundRuling.parse(backgroundConfig)
                                    .withPt(BackgroundRuling.KEY_SPACING, rulingMm * 72.0 / 25.4)
                                    .text()
                            }
                            else -> backgroundConfig
                        }
                        onApply(widthPt, heightPt, if (backgroundStyle != null) style else null, nextConfig, colorArgb)
                    },
                ) { Text("Apply") }
            },
        )
    }
}

@Composable
private fun PageSetupDialogTitle(onSaveAsDefault: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Page setup")
        Text(
            "Save as default",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onSaveAsDefault)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PageSetupDialogBody(
    widthPt: Double,
    heightPt: Double,
    defaultWidthPt: Double,
    defaultHeightPt: Double,
    unit: PageSizeUnit,
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    customMode: Boolean,
    onSizeChange: (Double, Double, Boolean) -> Unit,
    onUnitChange: (PageSizeUnit) -> Unit,
    onStyleChange: (String) -> Unit,
    onRulingChange: (Double) -> Unit,
    onColorChange: (Int) -> Unit,
    onStationery: (Stationery) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 460.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SetupStageColumn(widthPt, heightPt, unit, isSolid, style, rulingMm, colorArgb, { onSizeChange(heightPt, widthPt, customMode) }, onUnitChange, onColorChange, Modifier.width(156.dp))
                    SetupControlsColumn(widthPt, heightPt, defaultWidthPt, defaultHeightPt, unit, isSolid, style, rulingMm, colorArgb, customMode, onSizeChange, onStyleChange, onRulingChange, onStationery, Modifier.weight(1f))
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    SetupStageColumn(widthPt, heightPt, unit, isSolid, style, rulingMm, colorArgb, { onSizeChange(heightPt, widthPt, customMode) }, onUnitChange, onColorChange, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(14.dp))
                    SetupControlsColumn(widthPt, heightPt, defaultWidthPt, defaultHeightPt, unit, isSolid, style, rulingMm, colorArgb, customMode, onSizeChange, onStyleChange, onRulingChange, onStationery, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SetupStageColumn(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    onRotate: () -> Unit,
    onUnitChange: (PageSizeUnit) -> Unit,
    onColorChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = chromeIsDark()
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FloatingSheetPreview(
            widthPt = widthPt,
            heightPt = heightPt,
            style = if (isSolid) style else null,
            rulingMm = rulingMm,
            colorArgb = colorArgb,
            dark = dark,
            boxSize = 144.dp,
            maxSheetSide = 128.dp,
            onRotate = onRotate,
        )
        Spacer(Modifier.height(8.dp))
        StageDimensionsRow(widthPt, heightPt, unit, dark, onUnitChange)
        if (isSolid) {
            Spacer(Modifier.height(10.dp))
            StageTintDots(colorArgb, dark, onColorChange)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupControlsColumn(
    widthPt: Double,
    heightPt: Double,
    defaultWidthPt: Double,
    defaultHeightPt: Double,
    unit: PageSizeUnit,
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    customMode: Boolean,
    onSizeChange: (Double, Double, Boolean) -> Unit,
    onStyleChange: (String) -> Unit,
    onRulingChange: (Double) -> Unit,
    onStationery: (Stationery) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPortrait = widthPt <= heightPt
    Column(modifier = modifier) {
        Text("Format", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val isDefault = !customMode && matchesPageSize(widthPt, heightPt, defaultWidthPt, defaultHeightPt)
            StudioPill(label = DEFAULT_PAGE_PRESET, selected = isDefault, dashed = false) {
                onSizeChange(defaultWidthPt, defaultHeightPt, false)
            }
            for (preset in PAGE_PRESETS) {
                val selected = !customMode && matchesPageSize(widthPt, heightPt, preset.widthPt, preset.heightPt)
                val w = if (isPortrait) min(preset.widthPt, preset.heightPt) else max(preset.widthPt, preset.heightPt)
                val h = if (isPortrait) max(preset.widthPt, preset.heightPt) else min(preset.widthPt, preset.heightPt)
                StudioPill(label = preset.name, selected = selected, dashed = false) {
                    onSizeChange(w, h, false)
                }
            }
            StudioPill(label = "Custom…", selected = customMode, dashed = true) {
                onSizeChange(widthPt, heightPt, true)
            }
        }
        AnimatedVisibility(visible = customMode, enter = smoothReveal(), exit = smoothHide()) {
            DialogCustomFormatInputs(widthPt, heightPt, unit, { w, h -> onSizeChange(w, h, true) }, Modifier.padding(top = 12.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Paper", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!isSolid) {
            Spacer(Modifier.height(4.dp))
            Text("PDF or image background — paper ruling unavailable.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Spacer(Modifier.height(8.dp))
            PaperPatternRow(selectedStyle = style, tint = pageTintForColor(colorArgb), enabled = true, tabletColumns = 6, onSelect = onStyleChange)
            AnimatedVisibility(visible = style != "plain", enter = smoothReveal(), exit = smoothHide()) {
                RuleSpacingSlider(rulingMm, Modifier.padding(top = 12.dp), onRulingChange)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Stationery", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (kind in Stationery.entries) {
                val enabled = isSolid || kind == Stationery.CORNELL
                if (enabled) {
                    StudioPill(label = kind.label, selected = false, dashed = false) { onStationery(kind) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogCustomFormatInputs(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    onSizeChange: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(widthPt))) }
    var heightText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(heightPt))) }
    LaunchedEffect(widthPt, heightPt, unit) {
        val pw = widthText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
        val ph = heightText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
        if (pw == null || abs(pw - widthPt) > 0.5) widthText = fmtDim(unit.fromPt(widthPt))
        if (ph == null || abs(ph - heightPt) > 0.5) heightText = fmtDim(unit.fromPt(heightPt))
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UnderlineNumericField("W", widthText, null, { entered ->
            widthText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onSizeChange(unit.toPt(v).coerceIn(72.0, 14400.0), heightPt)
            }
        }, Modifier.align(Alignment.CenterVertically))
        IconButton(onClick = { onSizeChange(heightPt, widthPt) }, modifier = Modifier.align(Alignment.CenterVertically).size(32.dp)) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap width and height", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        UnderlineNumericField("H", heightText, unit.label, { entered ->
            heightText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onSizeChange(widthPt, unit.toPt(v).coerceIn(72.0, 14400.0))
            }
        }, Modifier.align(Alignment.CenterVertically))
    }
}
