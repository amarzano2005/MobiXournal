package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.render.StrokePrecision
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.liquidGlassContentSize
import kotlin.math.max

/**
 * Unified **Input** section (`Pressure`, `Hover`, `Pen side button`, `Touch & gestures`)
 * with adaptive schematic grids on tablet widths and stacked tiles on narrow screens.
 */
@Composable
fun PenInputSection(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onOpenFocusMode: () -> Unit = {},
) {
    PressureGroup(settings, onChange)
    SettingsGroup("Hover") {
        SwitchRow(
            title = "Hover preview",
            subtitle = "Display pointer position preview when stylus hovers above screen.",
            checked = settings.showHover,
            onCheckedChange = { onChange(settings.copy(showHover = it)) },
        )
    }
    PenSideButtonGroup(settings, onChange)
    TouchInputGroup(settings, onChange, onOpenFocusMode)
}

@Composable
private fun TouchInputGroup(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onOpenFocusMode: () -> Unit,
) {
    SettingsGroup("Touch & gestures") {
        ControlHeader(
            title = "Finger touch mode",
            subtitle = "Choose whether single-finger touch navigates the canvas or draws strokes.",
            modifier = Modifier.settingsBlockInset(),
        )
        SettingsSegmentedControl(
            options = listOf(false, true),
            selected = settings.fingerDraws,
            label = { if (it) "Draw" else "Pan only" },
            onSelect = { onChange(settings.copy(fingerDraws = it)) },
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
        SettingsAdaptiveGrid(
            itemCount = 3,
            tabletColumns = 3,
            minTabletWidth = 460.dp,
            modifier = Modifier.padding(bottom = 8.dp),
        ) { idx ->
            when (idx) {
                0 -> SettingsSchematicTile(onClick = onOpenFocusMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Double-tap",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    GestureTapIllustration(GestureTap.Double)
                    DoubleTapZonesDiagram()
                    Text(
                        "Tap to configure Focus mode",
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                1 -> SettingsSchematicTile {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "2-finger tap",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    GestureTapIllustration(GestureTap.TwoFingers)
                    QuickGestureControls(settings, GestureTrigger.TWO_FINGERS, onChange)
                }
                else -> SettingsSchematicTile {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "3-finger tap",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    GestureTapIllustration(GestureTap.ThreeFingers)
                    QuickGestureControls(settings, GestureTrigger.THREE_FINGERS, onChange)
                }
            }
        }
    }
}

@Composable
private fun DoubleTapZonesDiagram() {
    val shape = SettingsActionShape
    val rim = ModernTheme.hairlineBorder(chromeIsDark())
    val thickness = DesignTokens.RIM_WIDTH_DP.dp
    val labels = listOf("‹ Prev", "Focus", "Next ›")
    Row(
        Modifier.fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(thickness, rim, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            if (index > 0) VerticalDivider(thickness = thickness, color = rim)
            Text(
                text = label,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun PenSideButtonGroup(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Pen side button") {
        Column(Modifier.liquidGlassContentSize()) {
            PenSideButtonIllustration(Modifier.padding(top = 6.dp, bottom = 14.dp))
            SettingsAdaptiveGrid(
                itemCount = 2,
                tabletColumns = 2,
                modifier = Modifier.padding(bottom = 8.dp),
            ) { idx ->
                if (idx == 0) {
                    SettingsSchematicTile {
                        Text("While held", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        HeldGestureControls(settings, onChange)
                    }
                } else {
                    SettingsSchematicTile {
                        Text("Double-click", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        QuickGestureControls(settings, GestureTrigger.DOUBLE_CLICK, onChange)
                    }
                }
            }
        }
    }
}

@Composable
private fun PressureGroup(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Pressure") {
        Column(Modifier.liquidGlassContentSize()) {
            SwitchRow(
                title = "Pressure sensitivity",
                subtitle = "Vary stroke width based on pen pressure; off draws uniform strokes.",
                checked = settings.pressureEnabled,
                onCheckedChange = { onChange(settings.copy(pressureEnabled = it)) },
            )
            if (!settings.pressureEnabled) {
                SettingsDivider()
                SettingsNote("Uniform fixed stroke width active — pressure curve controls hidden.")
            }
            AnimatedVisibility(visible = settings.pressureEnabled) {
                SettingsAccentBlock {
                    PressureCurvePreview(
                        minPressure = settings.minimumPressure,
                        multiplier = settings.pressureMultiplier,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    PenPresetsRow(
                        presets = settings.penPresets,
                        selectedPresetId = settings.selectedPenPresetId,
                        currentMinPressure = settings.minimumPressure,
                        currentMultiplier = settings.pressureMultiplier,
                        onSelectPreset = { preset ->
                            onChange(
                                settings.copy(
                                    selectedPenPresetId = preset.id,
                                    minimumPressure = preset.minimumPressure,
                                    pressureMultiplier = preset.pressureMultiplier,
                                ),
                            )
                        },
                        onUpdatePresets = { updated, newSelectedId ->
                            val nextSelectedId = newSelectedId ?: settings.selectedPenPresetId
                            val active = updated.firstOrNull { it.id == nextSelectedId }
                            onChange(
                                settings.copy(
                                    penPresets = updated,
                                    selectedPenPresetId = nextSelectedId,
                                    minimumPressure = active?.minimumPressure ?: settings.minimumPressure,
                                    pressureMultiplier = active?.pressureMultiplier ?: settings.pressureMultiplier,
                                ),
                            )
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    MinimumPressureSlider(
                        value = settings.minimumPressure,
                        enabled = true,
                        onChange = { newMinP ->
                            val updatedPresets = settings.penPresets.map { preset ->
                                if (preset.id == settings.selectedPenPresetId) {
                                    preset.copy(minimumPressure = newMinP)
                                } else {
                                    preset
                                }
                            }
                            onChange(settings.copy(minimumPressure = newMinP, penPresets = updatedPresets))
                        },
                    )
                    PressureMultiplierSlider(
                        value = settings.pressureMultiplier,
                        enabled = true,
                        onChange = { newMult ->
                            val updatedPresets = settings.penPresets.map { preset ->
                                if (preset.id == settings.selectedPenPresetId) {
                                    preset.copy(pressureMultiplier = newMult)
                                } else {
                                    preset
                                }
                            }
                            onChange(settings.copy(pressureMultiplier = newMult, penPresets = updatedPresets))
                        },
                    )
                }
            }
        }
        val defaults = settings.resetPressureCurve()
        SettingsNote("Restore the pressure curve for the active preset.")
        SettingsResetFooter(
            enabled = defaults != settings,
            onReset = { onChange(defaults) },
        )
    }
}

@Composable
private fun PressureCurvePreview(
    minPressure: Float,
    multiplier: Float,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.10f)
    val inkColor = MaterialTheme.colorScheme.onSurface
    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
    val bgColor = MaterialTheme.colorScheme.surface
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(bgColor)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            val nominalY = size.height * (1f - 1f / 1.5f)
            drawLine(
                color = guideColor,
                start = Offset(0f, nominalY),
                end = Offset(size.width, nominalY),
                strokeWidth = 1.5f,
                pathEffect = dash,
            )
            val strokePath = Path()
            val fillPath = Path()
            val steps = 32
            var startY = size.height
            var endY = 0f
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val widthFactor = max(minPressure, t * multiplier).coerceIn(0f, 1.5f)
                val x = t * size.width
                val y = size.height * (1f - widthFactor / 1.5f)
                if (i == 0) {
                    startY = y
                    strokePath.moveTo(x, y)
                    fillPath.moveTo(x, size.height)
                    fillPath.lineTo(x, y)
                } else {
                    strokePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
                if (i == steps) endY = y
            }
            fillPath.lineTo(size.width, size.height)
            fillPath.close()
            drawPath(fillPath, color = fillColor)
            drawPath(strokePath, color = lineColor, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
            drawCircle(color = lineColor, radius = 6f, center = Offset(0f, startY))
            drawCircle(color = lineColor, radius = 6f, center = Offset(size.width, endY))
        }
        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .padding(horizontal = 4.dp),
        ) {
            val cy = size.height / 2f
            val minR = (minPressure * 4.5f).coerceIn(1.2f, 5.5f)
            val maxR = (multiplier * 4.2f).coerceIn(minR, 6.5f)
            val taper = Path().apply {
                moveTo(minR, cy - minR)
                lineTo(size.width - maxR, cy - maxR)
                lineTo(size.width - maxR, cy + maxR)
                lineTo(minR, cy + minR)
                close()
            }
            drawPath(taper, color = inkColor.copy(alpha = 0.85f))
            drawCircle(color = inkColor.copy(alpha = 0.85f), radius = minR, center = Offset(minR, cy))
            drawCircle(color = inkColor.copy(alpha = 0.85f), radius = maxR, center = Offset(size.width - maxR, cy))
        }
    }
}
