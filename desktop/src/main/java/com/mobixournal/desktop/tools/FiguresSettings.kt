package com.mobixournal.desktop.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.SettingsCheckRow
import com.mobixournal.desktop.settings.SettingsChoiceRow
import com.mobixournal.desktop.settings.SettingsFullSliderRow
import com.mobixournal.desktop.settings.SettingsGroup
import com.mobixournal.desktop.settings.SettingsMetrics
import com.mobixournal.desktop.settings.SettingsRow
import com.mobixournal.desktop.settings.SettingsSegmentedRow
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.ShapeRecognizer
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind
import com.mobixournal.settings.SharedSettings
import java.util.Locale

/** **Shapes & geometry** groups inside Settings ▸ Shapes & Navigation. */
@Composable
internal fun FiguresSettings(policy: DesktopSettingsState) {
    FigureRecognitionGroup(policy)
    GeometryDefaultsGroup(policy)
}

@Composable
private fun FigureRecognitionGroup(policy: DesktopSettingsState) {
    val defaultRecog = when {
        SharedSettings.bool("figure.recognizeShapes") -> ShapeRecognition.ON_LIFT
        SharedSettings.bool("figure.recognizeOnHold") -> ShapeRecognition.ON_HOLD
        else -> ShapeRecognition.OFF
    }
    SettingsGroup(
        title = "Shape recognition",
        onReset = {
            policy.figures.chooseRecognition(defaultRecog)
            policy.figures.chooseRecognitionSensitivity(ShapeRecognizer.DEFAULT_SENSITIVITY)
            policy.figures.resetCalibration()
            policy.noteChange("Shape recognition reset")
        },
        resetEnabled = policy.figures.recognition != defaultRecog ||
            policy.figures.recognitionSensitivity != ShapeRecognizer.DEFAULT_SENSITIVITY ||
            !policy.figures.shapeCalibration.isDefault(),
    ) {
        SettingsSegmentedRow(
            label = "Snap when",
            note = "Automatically straighten hand-drawn lines, ellipses, and polygons.",
            options = ShapeRecognition.entries.toList(),
            selected = policy.figures.recognition,
            optionLabel = { it.label },
            onSelect = {
                policy.figures.chooseRecognition(it)
                policy.noteChange("Shape recognition set to ${it.label}")
            },
        )
        if (policy.figures.recognition != ShapeRecognition.OFF) {
            SettingsFullSliderRow(
                label = "Recognition sensitivity",
                note = "Lower is stricter against false positives; 1.0× is balanced.",
                value = policy.figures.recognitionSensitivity,
                range = ShapeRecognizer.MIN_SENSITIVITY..ShapeRecognizer.MAX_SENSITIVITY,
                step = 0.1f,
                format = { v -> "${String.format(Locale.ROOT, "%.1f", v)}×" },
                onValue = policy.figures::chooseRecognitionSensitivity,
            )
        }
        SettingsRow(
            label = "Local calibration",
            note = if (policy.figures.shapeCalibration.isDefault()) {
                "All shape classes use balanced defaults."
            } else {
                "Adapted locally from your kept ink and undo choices."
            },
        ) {
            DesktopButton(
                label = "Reset calibration",
                variant = DesktopButtonVariant.Secondary,
                enabled = !policy.figures.shapeCalibration.isDefault(),
                minHeight = SettingsMetrics.CONTROL_HEIGHT,
                style = DesktopTheme.label,
                onClick = {
                    policy.figures.resetCalibration()
                    policy.noteChange("Shape calibration reset")
                },
            )
        }
    }
}

@Composable
private fun GeometryDefaultsGroup(policy: DesktopSettingsState) {
    val shape = policy.figures.shape
    val geoDirty = shape.snapToGrid ||
        !policy.figures.defaultAspectLock ||
        shape.triangleKind != TriangleKind.EQUILATERAL ||
        shape.trapezoidKind != TrapezoidKind.ISOSCELES
    SettingsGroup(
        title = "Geometry defaults",
        onReset = {
            policy.figures.chooseShape(
                shape.copy(
                    snapToGrid = false,
                    triangleKind = TriangleKind.EQUILATERAL,
                    trapezoidKind = TrapezoidKind.ISOSCELES,
                ),
            )
            policy.figures.chooseDefaultAspectLock(true)
            policy.noteChange("Geometry defaults restored")
        },
        resetEnabled = geoDirty,
    ) {
        SettingsCheckRow(
            label = "Snap to grid",
            note = "Align figure and circuit endpoints to the page grid.",
            checked = shape.snapToGrid,
            onChange = { policy.figures.chooseShape(shape.copy(snapToGrid = it)) },
        )
        SettingsSegmentedRow(
            label = "Default proportion lock",
            note = "Initial proportion lock state for newly inserted figures.",
            options = listOf(true, false),
            selected = policy.figures.defaultAspectLock,
            optionLabel = { if (it) "Locked" else "Unlocked" },
            onSelect = policy.figures::chooseDefaultAspectLock,
        )
        SettingsRow(
            label = "Default triangle",
            note = "Starting variant when placing a triangle from the toolbar.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shape.triangleKind == TriangleKind.SCALENE) {
                    DesktopButton(
                        label = "Customize angles…",
                        variant = DesktopButtonVariant.Secondary,
                        minHeight = SettingsMetrics.CONTROL_HEIGHT,
                        style = DesktopTheme.label,
                        onClick = { policy.figures.openDialog(DesktopTool.TRIANGLE) },
                    )
                }
                com.mobixournal.desktop.settings.SettingsChoiceChip(
                    options = TriangleKind.entries.toList(),
                    picked = shape.triangleKind,
                    optionLabel = { it.label },
                    onPick = { policy.figures.chooseShape(shape.copy(triangleKind = it)) },
                )
            }
        }
        SettingsRow(
            label = "Default trapezoid",
            note = "Starting variant when placing a trapezoid from the toolbar.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shape.trapezoidKind == TrapezoidKind.SCALENE) {
                    DesktopButton(
                        label = "Customize angles…",
                        variant = DesktopButtonVariant.Secondary,
                        minHeight = SettingsMetrics.CONTROL_HEIGHT,
                        style = DesktopTheme.label,
                        onClick = { policy.figures.openDialog(DesktopTool.TRAPEZOID) },
                    )
                }
                com.mobixournal.desktop.settings.SettingsChoiceChip(
                    options = TrapezoidKind.entries.toList(),
                    picked = shape.trapezoidKind,
                    optionLabel = { it.label },
                    onPick = { policy.figures.chooseShape(shape.copy(trapezoidKind = it)) },
                )
            }
        }
    }
}
