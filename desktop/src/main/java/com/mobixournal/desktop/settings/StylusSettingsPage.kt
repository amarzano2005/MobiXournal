package com.mobixournal.desktop.settings

import com.mobixournal.desktop.ink.DesktopPenPreset
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.TabletArea
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.render.PressureCurve
import com.mobixournal.render.StrokePrecision
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** **Stylus & Tablet** page: live pressure curve studio, presets, stream, and active area map. */
@Composable
internal fun StylusSettingsPage(policy: DesktopSettingsState, tablet: DesktopTablet? = null) {
    val factory = DesktopPenPreset.factoryDefault()
    val pressureDirty = !policy.pressureEnabled ||
        policy.minimumPressure != factory.minimumPressure ||
        policy.pressureMultiplier != factory.pressureMultiplier

    SettingsGroup(
        title = "Pressure",
        onReset = {
            policy.choosePressureEnabled(true)
            policy.resetPressureToDefaults()
            policy.noteChange("Pressure restored to defaults")
        },
        resetEnabled = pressureDirty,
    ) {
        SettingsCheckRow(
            label = "Pressure sensitivity",
            note = "Vary line width by pen pressure; off draws uniform strokes.",
            checked = policy.pressureEnabled,
            onChange = {
                policy.choosePressureEnabled(it)
                policy.noteChange(if (it) "Pressure sensitivity enabled" else "Pressure sensitivity disabled")
            },
        )
        StylusPresetRow(policy)
        Box(Modifier.padding(vertical = 8.dp)) {
            PressureCurveStudio(policy)
        }
        SettingsFullSliderRow(
            label = "Minimum pressure",
            note = "Thinnest stroke drawn under light contact.",
            value = policy.minimumPressure,
            range = PressureCurve.MINIMUM_PRESSURE_MIN..PressureCurve.MINIMUM_PRESSURE_MAX,
            step = 0.01f,
            snapToStep = false,
            enabled = policy.pressureEnabled,
            format = { String.format(Locale.ROOT, "%.2f×", it) },
            onValue = policy::chooseMinimumPressure,
        )
        SettingsFullSliderRow(
            label = "Pressure multiplier",
            note = "Scales pressure before it changes the line width.",
            value = policy.pressureMultiplier,
            range = PressureCurve.MULTIPLIER_MIN..PressureCurve.MULTIPLIER_MAX,
            step = 0.01f,
            snapToStep = false,
            enabled = policy.pressureEnabled,
            format = { String.format(Locale.ROOT, "%.2f×", it) },
            onValue = policy::choosePressureMultiplier,
        )
    }

    HardwareStreamGroup(policy, tablet)
    ActiveAreaGroup(policy)
}

@Composable
private fun StylusPresetRow(policy: DesktopSettingsState) {
    val active = policy.penPresets.firstOrNull { it.id == policy.selectedPenPresetId } ?: policy.penPresets.first()
    val deletable = policy.penPresets.size > 1 && active.id != DesktopPenPreset.DEFAULT_ID
    Column(Modifier.fillMaxWidth().alpha(if (policy.pressureEnabled) 1f else 0.5f)) {
        SettingsRow(
            label = "Preset",
            note = "Named pressure curves saved for different pens or hands.",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsChoiceChip(
                    options = policy.penPresets,
                    picked = active,
                    optionLabel = { it.name },
                    enabled = policy.pressureEnabled,
                    onPick = { preset ->
                        policy.applyPenPreset(preset.id)
                        policy.noteChange("Loaded preset “${preset.name}”")
                    },
                )
                DesktopButton(
                    label = "+ New",
                    variant = DesktopButtonVariant.Secondary,
                    enabled = policy.pressureEnabled && policy.presetDraft == null,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = policy::beginPresetSave,
                )
                DesktopButton(
                    label = "Rename",
                    variant = DesktopButtonVariant.Secondary,
                    enabled = policy.pressureEnabled && policy.presetDraft == null,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = { policy.beginPresetRename(active.id) },
                )
                DesktopButton(
                    label = "Delete",
                    variant = DesktopButtonVariant.DestructiveOutline,
                    enabled = policy.pressureEnabled && deletable,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = { policy.deletePreset(active.id) },
                )
            }
        }
        if (policy.presetDraft != null) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PresetNameField(
                    value = policy.presetDraft.orEmpty(),
                    onValue = policy::typePresetName,
                    onCommit = policy::commitPresetSave,
                    onCancel = policy::cancelPresetSave,
                    modifier = Modifier.weight(1f),
                )
                DesktopButton(
                    label = "Save",
                    variant = DesktopButtonVariant.Primary,
                    enabled = !policy.presetDraft.isNullOrBlank(),
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = policy::commitPresetSave,
                )
                DesktopButton(
                    label = "Cancel",
                    variant = DesktopButtonVariant.Ghost,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                    onClick = policy::cancelPresetSave,
                )
            }
        }
    }
}

@Composable
private fun PressureCurveStudio(policy: DesktopSettingsState) {
    val accent = DesktopTheme.accent
    val grid = DesktopTheme.borderSubtle
    val axis = DesktopTheme.inkMuted
    val ink = if (policy.pressureEnabled) DesktopTheme.ink else DesktopTheme.inkMuted
    val field = DesktopTheme.panelField
    val enabled = policy.pressureEnabled
    val minP = policy.minimumPressure
    val mult = policy.pressureMultiplier

    SettingsStudioWell(Modifier.alpha(if (enabled) 1f else 0.48f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Canvas(Modifier.width(260.dp).height(110.dp)) {
                val left = 10.dp.toPx()
                val top = 8.dp.toPx()
                val gw = size.width - left - 8.dp.toPx()
                val gh = size.height - top - 10.dp.toPx()
                for (i in 0..4) {
                    val t = i / 4f
                    val y = top + gh * t
                    drawLine(grid.copy(alpha = 0.6f), Offset(left, y), Offset(left + gw, y), strokeWidth = 1f)
                    val x = left + gw * t
                    drawLine(grid.copy(alpha = 0.35f), Offset(x, top), Offset(x, top + gh), strokeWidth = 1f)
                }
                drawLine(axis, Offset(left, top), Offset(left, top + gh), strokeWidth = 1.2f)
                drawLine(axis, Offset(left, top + gh), Offset(left + gw, top + gh), strokeWidth = 1.2f)
                val path = Path()
                val fillPath = Path()
                val maxOut = 1.5f
                val steps = 40
                for (i in 0..steps) {
                    val p = i / steps.toFloat()
                    val factor = PressureCurve.penFactor(p, enabled, mult, minP)
                    val x = left + p * gw
                    val y = top + gh - (factor / maxOut).coerceIn(0f, 1f) * gh
                    if (i == 0) {
                        path.moveTo(x, y)
                        fillPath.moveTo(x, top + gh)
                        fillPath.lineTo(x, y)
                    } else {
                        path.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(left + gw, top + gh)
                fillPath.close()
                drawPath(fillPath, accent.copy(alpha = 0.16f))
                drawPath(path, accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Live tapered stroke preview", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(DesktopTheme.controlShape)
                        .background(field, DesktopTheme.controlShape)
                        .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                        .padding(horizontal = 10.dp),
                ) {
                    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
                        val segments = 32
                        for (i in 0 until segments) {
                            val t0 = i / segments.toFloat()
                            val t1 = (i + 1) / segments.toFloat()
                            val p = sin(PI * ((t0 + t1) / 2.0)).toFloat().coerceIn(0f, 1f)
                            val factor = PressureCurve.penFactor(p, enabled, mult, minP)
                            val strokeW = (factor * 5.2f).coerceIn(1f, 12f).dp.toPx()
                            val x0 = t0 * size.width
                            val x1 = t1 * size.width
                            val y = size.height / 2f + sin(((t0 + t1) / 2.0) * PI * 2.0).toFloat() * 5.dp.toPx()
                            drawLine(ink, Offset(x0, y), Offset(x1, y), strokeWidth = strokeW, cap = StrokeCap.Round)
                        }
                    }
                }
                Text(
                    if (enabled) String.format(Locale.ROOT, "Minimum %.2f× · Multiplier %.2f×", minP, mult)
                    else "Uniform stroke width (pressure off)",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                )
            }
        }
    }
}

@Composable
private fun HardwareStreamGroup(policy: DesktopSettingsState, tablet: DesktopTablet?) {
    val dirty = policy.penStream != PenStream.DEFAULT || policy.strokePrecision != StrokePrecision.BALANCED
    SettingsGroup(
        title = "Hardware & stream",
        onReset = {
            policy.choosePenStream(PenStream.DEFAULT)
            policy.chooseStrokePrecision(StrokePrecision.BALANCED)
            policy.noteChange("Hardware stream restored to defaults")
        },
        resetEnabled = dirty,
    ) {
        SettingsSegmentedRow(
            label = "Pen stream",
            note = "Wintab reads tablet drivers directly; Windows Ink uses Windows pen input.",
            options = PenStream.entries,
            selected = policy.penStream,
            optionLabel = { if (it == PenStream.AUTOMATIC) "Auto" else it.label },
            onSelect = {
                policy.choosePenStream(it)
                val shown = if (it == PenStream.AUTOMATIC) "Auto" else it.label
                policy.noteChange("Pen stream set to $shown")
            },
        )
        SettingsChoiceRow(
            label = "Stroke precision",
            note = "Choose how much detail freehand strokes keep.",
            options = StrokePrecision.entries,
            selected = policy.strokePrecision,
            optionLabel = { it.label },
            onSelect = {
                policy.chooseStrokePrecision(it)
                policy.noteChange("Stroke precision set to ${it.label}")
            },
        )
        SettingsRow(
            label = "Active device",
            note = "Reconnect after plugging in a tablet if pressure does not appear.",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (tablet != null) DesktopTheme.accent else DesktopTheme.inkMuted),
                )
                Text(
                    text = tablet?.status?.summary() ?: "Mouse (no tablet detected)",
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                DesktopButton(
                    label = "Reconnect",
                    onClick = {
                        tablet?.reconnect()
                        val connected = tablet != null && tablet.status.source != com.mobixournal.desktop.ink.PenSource.MOUSE
                        policy.noteChange(
                            if (connected) "Tablet reconnected" else "No graphics tablet detected",
                        )
                    },
                    variant = DesktopButtonVariant.Secondary,
                    enabled = tablet != null,
                    minHeight = SettingsMetrics.CONTROL_HEIGHT,
                    style = DesktopTheme.label,
                )
            }
        }
    }
}

@Composable
private fun ActiveAreaGroup(policy: DesktopSettingsState) {
    val dirty = policy.activeArea != TabletArea.FULL ||
        policy.areaWidthPercent != 100 ||
        policy.areaHeightPercent != 100 ||
        !policy.aspectLock
    SettingsGroup(
        title = "Active area",
        onReset = {
            policy.chooseActiveArea(TabletArea.FULL)
            policy.chooseAspectLock(true)
            policy.chooseAreaWidth(100)
            policy.noteChange("Active area reset to full surface")
        },
        resetEnabled = dirty && policy.activeArea == TabletArea.TABLET || policy.activeArea != TabletArea.FULL,
    ) {
        SettingsSegmentedRow(
            label = "Mapped surface",
            note = "Full uses the entire tablet surface; Tablet maps a centered portion.",
            options = TabletArea.entries,
            selected = policy.activeArea,
            optionLabel = { it.label },
            onSelect = {
                policy.chooseActiveArea(it)
                policy.noteChange("Mapped surface set to ${it.label}")
            },
        )
        if (policy.activeArea == TabletArea.TABLET) {
            Box(Modifier.padding(top = 6.dp, bottom = 4.dp)) {
                SettingsStudioWell {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ActiveAreaMapCanvas(policy.areaWidthPercent, policy.areaHeightPercent)
                        Column(Modifier.weight(1f)) {
                            SettingsFullSliderRow(
                                label = "Width",
                                value = policy.areaWidthPercent.toFloat(),
                                range = DesktopSettings.AREA_PERCENT_RANGE.start.toFloat()..
                                    DesktopSettings.AREA_PERCENT_RANGE.endInclusive.toFloat(),
                                step = 5f,
                                format = { String.format(Locale.ROOT, "%d%%", it.roundToInt()) },
                                onValue = { policy.chooseAreaWidth(it.roundToInt()) },
                            )
                            SettingsFullSliderRow(
                                label = "Height",
                                value = policy.areaHeightPercent.toFloat(),
                                range = DesktopSettings.AREA_PERCENT_RANGE.start.toFloat()..
                                    DesktopSettings.AREA_PERCENT_RANGE.endInclusive.toFloat(),
                                step = 5f,
                                format = { String.format(Locale.ROOT, "%d%%", it.roundToInt()) },
                                onValue = { policy.chooseAreaHeight(it.roundToInt()) },
                            )
                            SettingsCheckRow(
                                label = "Aspect lock",
                                note = "Keep the tablet's physical aspect ratio.",
                                checked = policy.aspectLock,
                                onChange = policy::chooseAspectLock,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveAreaMapCanvas(widthPct: Int, heightPct: Int) {
    val field = DesktopTheme.panelField
    val border = DesktopTheme.border
    val subtle = DesktopTheme.borderSubtle
    val active = DesktopTheme.activeSlot
    val accent = DesktopTheme.accent
    Box(Modifier.width(188.dp).height(124.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.width(188.dp).height(124.dp)) {
            drawRoundRect(field, cornerRadius = CornerRadius(6.dp.toPx()))
            drawRoundRect(border, cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(1.2.dp.toPx()))
            val pad = 10.dp.toPx()
            val bw = size.width - pad * 2f
            val bh = size.height - pad * 2f
            drawRect(subtle, Offset(pad, pad), Size(bw, bh), style = Stroke(1.dp.toPx()))
            val rw = bw * (widthPct / 100f)
            val rh = bh * (heightPct / 100f)
            val rx = pad + (bw - rw) / 2f
            val ry = pad + (bh - rh) / 2f
            drawRect(active, Offset(rx, ry), Size(rw, rh))
            drawRect(accent, Offset(rx, ry), Size(rw, rh), style = Stroke(1.8.dp.toPx()))
        }
        Text("$widthPct% × $heightPct%", color = accent, style = DesktopTheme.numeric)
    }
}
