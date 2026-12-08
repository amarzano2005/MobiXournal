package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.render.StrokePrecision
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.liquidGlassContentSize
import kotlin.math.max

/**
 * Unified **Input** section (`Pressure`, `Ink`, `Hover`, `Pen side button`, `Touch & gestures`)
 * with adaptive schematic grids on tablet widths and stacked tiles on narrow screens.
 */
@Composable
fun PenInputSection(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    penDiagnostics: Boolean = false,
    onPenDiagnostics: (Boolean) -> Unit = {},
    onOpenFocusMode: () -> Unit = {},
) {
    PressureGroup(settings, onChange)
    InkPrecisionGroup(settings, onChange)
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
    SettingsGroup("Diagnostics") {
        SwitchRow(
            title = "Pen diagnostics",
            subtitle = "Float the raw stylus stream over the page: tool types, buttons, pressure, tilt, azimuth and input devices.",
            checked = penDiagnostics,
            onCheckedChange = { onPenDiagnostics(it) },
        )
    }
}

@Composable
private fun InkPrecisionGroup(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
) {
    SettingsGroup("Ink") {
        ControlHeader(
            title = "Stroke precision",
            subtitle = "How much digitiser detail freehand strokes keep.",
            modifier = Modifier.settingsBlockInset().padding(bottom = 8.dp),
        )
        val precisions = StrokePrecision.values().toList()
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            var minGridHeightPx by remember(maxWidth) { mutableIntStateOf(0) }
            val minGridHeightDp = with(density) { minGridHeightPx.toDp() }
            SettingsAdaptiveGrid(
                itemCount = precisions.size,
                tabletColumns = 4,
                phoneColumns = 2,
                minTabletWidth = 420.dp,
                maxTileWidth = 148.dp,
                modifier = Modifier
                    .heightIn(min = minGridHeightDp)
                    .onSizeChanged { size ->
                        if (size.height > minGridHeightPx) minGridHeightPx = size.height
                    },
            ) { idx ->
                val precision = precisions[idx]
                val selected = settings.strokePrecision == precision
                SettingsSchematicTile(
                    selected = selected,
                    onClick = { onChange(settings.copy(strokePrecision = precision)) },
                ) {
                    Text(
                        text = precision.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    // Keep glyph and AnimatedVisibility in a zero-spaced Column so SettingsSchematicTile's
                    // 6.dp spacedBy gap doesn't snap away when the exit animation completes.
                    Column(modifier = Modifier.fillMaxWidth()) {
                        StrokePrecisionGlyph(precision = precision, selected = selected)
                        AnimatedVisibility(
                            visible = selected,
                            enter = expandVertically(
                                animationSpec = tween<IntSize>(durationMillis = 200, easing = LinearEasing),
                                expandFrom = Alignment.Top,
                            ) + scaleIn(
                                animationSpec = tween(durationMillis = 200, easing = LinearEasing),
                                initialScale = 0.94f,
                                transformOrigin = TransformOrigin(0.5f, 0f),
                            ) + fadeIn(animationSpec = tween(durationMillis = 200, easing = LinearEasing)),
                            exit = shrinkVertically(
                                animationSpec = tween<IntSize>(durationMillis = 200, easing = LinearEasing),
                                shrinkTowards = Alignment.Top,
                            ) + scaleOut(
                                animationSpec = tween(durationMillis = 200, easing = LinearEasing),
                                targetScale = 0.94f,
                                transformOrigin = TransformOrigin(0.5f, 0f),
                            ) + fadeOut(animationSpec = tween(durationMillis = 200, easing = LinearEasing)),
                        ) {
                            StrokePrecisionMetrics(precision = precision)
                        }
                    }
                }
            }
        }
    }
}

private data class PrecisionMetrics(
    val detailLevel: Int,
    val detailLabel: String,
    val sizeLevel: Int,
    val sizeLabel: String,
)

private fun metricsFor(precision: StrokePrecision): PrecisionMetrics = when (precision) {
    StrokePrecision.ECONOMY -> PrecisionMetrics(1, "0.70 px", 1, "~0.5× pts")
    StrokePrecision.BALANCED -> PrecisionMetrics(2, "0.35 px", 2, "1.0× pts")
    StrokePrecision.HIGH -> PrecisionMetrics(3, "0.18 px", 3, "~1.7× pts")
    StrokePrecision.MAXIMUM -> PrecisionMetrics(4, "0.09 px", 4, "~2.5× pts")
}

@Composable
private fun StrokePrecisionMetrics(precision: StrokePrecision) {
    val metrics = metricsFor(precision)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        MetricBarRow(
            label = "Detail",
            value = metrics.detailLabel,
            level = metrics.detailLevel,
            fillColor = MaterialTheme.colorScheme.primary,
        )
        MetricBarRow(
            label = "Size",
            value = metrics.sizeLabel,
            level = metrics.sizeLevel,
            fillColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MetricBarRow(
    label: String,
    value: String,
    level: Int,
    fillColor: androidx.compose.ui.graphics.Color,
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (i in 1..4) {
                Spacer(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (i <= level) fillColor else trackColor),
                )
            }
        }
    }
}

@Composable
private fun StrokePrecisionGlyph(precision: StrokePrecision, selected: Boolean) {
    val lineColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val dotColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
    val sampleCount = when (precision) {
        StrokePrecision.ECONOMY -> 4
        StrokePrecision.BALANCED -> 7
        StrokePrecision.HIGH -> 10
        StrokePrecision.MAXIMUM -> 16
    }
    val dotRadiusDp = when (precision) {
        StrokePrecision.ECONOMY -> 2.3.dp
        StrokePrecision.BALANCED -> 1.9.dp
        StrokePrecision.HIGH -> 1.5.dp
        StrokePrecision.MAXIMUM -> 1.2.dp
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        val path = Path()
        val dotRadius = dotRadiusDp.toPx()
        val centers = ArrayList<Offset>(sampleCount)
        for (i in 0 until sampleCount) {
            val t = i / (sampleCount - 1).toFloat()
            val wave = kotlin.math.sin(t * kotlin.math.PI * 1.85).toFloat()
            val x = t * size.width
            val y = size.height * (0.5f - 0.38f * wave)
            val pt = Offset(x, y)
            centers.add(pt)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        for (pt in centers) {
            drawCircle(color = dotColor, radius = dotRadius, center = pt)
        }
    }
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
                            fontWeight = FontWeight.Medium,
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
                            fontWeight = FontWeight.Medium,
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
                            fontWeight = FontWeight.Medium,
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
                        Text("While held", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        HeldGestureControls(settings, onChange)
                    }
                } else {
                    SettingsSchematicTile {
                        Text("Double-click", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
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
                    val defaults = settings.resetPressureCurve()
                    SettingsResetFooter(
                        enabled = defaults != settings,
                        onReset = { onChange(defaults) },
                    )
                }
            }
        }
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
