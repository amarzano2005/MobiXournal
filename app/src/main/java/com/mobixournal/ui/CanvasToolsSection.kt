package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.render.MomentumCurve
import com.mobixournal.ui.theme.liquidGlassContentSize
import kotlin.math.pow

/**
 * Unified **Canvas** section (`Editor` + `Figures` + `Navigation`) with adaptive
 * schematic blocks: figure silhouettes, momentum deceleration curves, and snapping tiles.
 */
@Composable
fun CanvasToolsSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    EditorSection(settings, onChange)
    SettingsGroup("Snapping & recognition") {
        DrawingAidsGrid(settings, onChange)
        SettingsDivider()
        ShapeRecognitionControls(settings, onChange)
    }
    FiguresSection(settings, onChange)
    SettingsGroup("Navigation & momentum") {
        Column(Modifier.liquidGlassContentSize()) {
            PanSensitivitySlider(
                value = settings.panSensitivity,
                onChange = { onChange(settings.copy(panSensitivity = it)) },
            )
            SettingsDivider()
            MomentumSlider(
                value = settings.momentum,
                onChange = { onChange(settings.copy(momentum = it)) },
            )
            AnimatedVisibility(visible = settings.momentum > 0f) {
                Column(modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                    ControlHeader(
                        title = "Momentum curve",
                        subtitle = "Deceleration profile after releasing a pan flick.",
                        modifier = Modifier.settingsBlockInset().padding(bottom = 8.dp),
                    )
                    val curves = MomentumCurve.values().toList()
                    SettingsAdaptiveGrid(
                        itemCount = curves.size,
                        tabletColumns = 4,
                        phoneColumns = 2,
                        minTabletWidth = 420.dp,
                        maxTileWidth = 124.dp,
                    ) { idx ->
                        val curve = curves[idx]
                        SettingsSchematicTile(
                            selected = settings.momentumCurve == curve,
                            onClick = { onChange(settings.copy(momentumCurve = curve)) },
                        ) {
                            MomentumCurveGlyph(curve = curve, selected = settings.momentumCurve == curve)
                            Text(
                                text = curve.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (settings.momentumCurve == curve) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
        }
        val defaults = AppSettings()
        val reset = settings.copy(
            panSensitivity = defaults.panSensitivity,
            momentum = defaults.momentum,
            momentumCurve = defaults.momentumCurve,
        )
        SettingsResetFooter(enabled = reset != settings, onReset = { onChange(reset) })
    }
}

@Composable
private fun MomentumCurveGlyph(curve: MomentumCurve, selected: Boolean) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        val path = Path()
        val steps = 20
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val yNorm = when (curve) {
                MomentumCurve.LINEAR -> 1f - t
                MomentumCurve.QUADRATIC -> (1f - t).pow(2f)
                MomentumCurve.CUBIC -> (1f - t).pow(3f)
                MomentumCurve.EXPONENTIAL -> (1f - t).pow(4.5f)
            }
            val x = t * size.width
            val y = size.height * (1f - yNorm)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}
