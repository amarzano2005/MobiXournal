package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.render.ShapeCalibration
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.ShapeRecognizer
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.SmoothExpandVisibility
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The figure (shape) tools: whether a freehand stroke snaps to a figure, the default size a new figure
 * starts at, and each tool's default variant. The recognition row opens the page because it decides
 * what a drawn stroke *becomes* before any of the figures below are picked — the same place it holds
 * under the window's **Figures** page.
 *
 * The default size lives here because a figure is drawn at its set width with **no** pressure, while
 * a pen stroke thins with pressure — so with the pen's pressure sensitivity on, a figure can read
 * thicker than a light pen stroke. Picking a smaller slot here closes that gap; switching pressure
 * sensitivity off (under **Stylus**) makes the pen draw at the set width too, so the two match exactly.
 *
 * Which figures the Shapes submenu shows, and in what order, is **not** here: it is the Secondary
 * Toolbar's own subject, so it lives once under **Toolbar** (see `ToolbarSection`) rather than being
 * edited from two places.
 */
@Composable
fun FiguresSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Figures") {
        FigureProportionLockControl(
            locked = settings.defaultFigureAspectLock,
            onSelect = { onChange(settings.copy(defaultFigureAspectLock = it)) },
        )
        Spacer(Modifier.height(12.dp))
        SettingsDivider()
        SettingsAdaptiveGrid(
            itemCount = 2,
            tabletColumns = 2,
            phoneColumns = 1,
            minTabletWidth = 440.dp,
            maxTileWidth = Dp.Unspecified,
            horizontalSpacing = 28.dp,
            verticalSpacing = 20.dp,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        ) { idx ->
            when (idx) {
                0 -> Column {
                    ControlHeader("Triangle", "Default variant for the triangle tool.")
                    Spacer(Modifier.height(6.dp))
                    TriangleGeometry(settings, onChange)
                }
                else -> Column {
                    ControlHeader("Trapezoid", "Default variant for the trapezoid tool.")
                    Spacer(Modifier.height(6.dp))
                    TrapezoidGeometry(settings, onChange)
                }
            }
        }
    }
    SettingsGroup("Table") {
        TableDefaults(settings, onChange)
    }
}

@Composable
internal fun ShapeRecognitionControls(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val enabled = settings.shapeRecognition != ShapeRecognition.OFF
    val defaults = AppSettings()
    Column(modifier = Modifier.fillMaxWidth()) {
        SnapWhenSection(
            selected = settings.shapeRecognition,
            onSelect = { onChange(settings.withShapeRecognition(it)) },
        )
        SettingsDivider()
        ShapeSensitivitySlider(
            value = settings.shapeRecognitionSensitivity,
            enabled = enabled,
            onChange = { onChange(settings.copy(shapeRecognitionSensitivity = it)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        )
        SettingsDivider()
        ShapeCalibrationRow(settings, onChange)
        val resetTarget = settings.copy(
            recognizeShapes = defaults.recognizeShapes,
            recognizeOnHold = defaults.recognizeOnHold,
            shapeRecognitionSensitivity = defaults.shapeRecognitionSensitivity,
            shapeCalibration = defaults.shapeCalibration,
        )
        SettingsResetFooter(
            enabled = resetTarget != settings,
            onReset = { onChange(resetTarget) },
        )
    }
}

@Composable
private fun SnapWhenSection(
    selected: ShapeRecognition,
    onSelect: (ShapeRecognition) -> Unit,
) {
    val hint = when (selected) {
        ShapeRecognition.OFF -> "Recognition disabled. Freehand strokes stay exactly as drawn."
        ShapeRecognition.ON_HOLD -> "Hold stylus still for ~300 ms to preview and adjust geometry."
        ShapeRecognition.ON_LIFT -> "Large shapes and lines (\u2265 40 pt) straighten automatically on lift."
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Snap when",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        SettingsSegmentedControl(
            options = ShapeRecognition.entries.toList(),
            selected = selected,
            label = { it.label },
            onSelect = onSelect,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun com.mobixournal.render.DrawingSurfaceView.bindShapeCalibration(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
) {
    shapeCandidates.onCalibrationFeedback = { kind, accepted ->
        val next = ShapeCalibration.decode(settings.shapeCalibration).record(kind, accepted).encode()
        if (next != settings.shapeCalibration) {
            onChange(settings.copy(shapeCalibration = next))
        }
    }
}

@Composable
private fun ShapeCalibrationRow(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val calibration = ShapeCalibration.decode(settings.shapeCalibration)
    val adaptedCount = calibration.adaptedClassCount()
    val isDefault = calibration.isDefault()
    val pillBg = if (isDefault) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer
    val pillInk = if (isDefault) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer
    val pillLabel = if (adaptedCount > 0) "$adaptedCount adapted" else "Default"
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Local calibration",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(shape = RoundedCornerShape(999.dp), color = pillBg) {
                    Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = pillInk,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = if (isDefault) {
                    "All shape classes use balanced 1.0\u00D7 defaults."
                } else {
                    "Adapted on this device from kept ink and immediate undo choices."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        androidx.compose.material3.OutlinedButton(
            onClick = { onChange(settings.copy(shapeCalibration = "")) },
            enabled = !isDefault,
            shape = RoundedCornerShape(9.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text("Reset calibration", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Default rows/columns for inserted tables, with a live schematic preview and relational header line. */
@Composable
private fun TableDefaults(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TablePreviewDiagram(
            rows = settings.tableRows,
            cols = settings.tableCols,
            hasHeader = settings.tableHeader,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ControlHeader(
                "Grid dimensions",
                "Default data rows and columns for newly inserted tables.",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Stepper("Rows", settings.tableRows, "rows") { onChange(settings.copy(tableRows = it)) }
                Stepper("Cols", settings.tableCols, "columns") { onChange(settings.copy(tableCols = it)) }
            }
        }
    }
    SettingsDivider()
    SwitchRow(
        title = "Header row",
        subtitle = "Adds a bold row above the grid, under a double line.",
        checked = settings.tableHeader,
        onCheckedChange = { onChange(settings.copy(tableHeader = it)) },
        icon = Icons.Outlined.TableChart,
    )
}

@Composable
private fun TablePreviewDiagram(rows: Int, cols: Int, hasHeader: Boolean) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val headerFill = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    val accentColor = MaterialTheme.colorScheme.primary
    val displayCols = cols.coerceIn(1, 4)
    val displayRows = rows.coerceIn(1, 4)

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(modifier = Modifier.size(width = 84.dp, height = 62.dp)) {
            val totalRows = displayRows + if (hasHeader) 1 else 0
            val cellW = size.width / displayCols
            val cellH = size.height / totalRows

            if (hasHeader) {
                drawRect(
                    color = headerFill,
                    topLeft = Offset.Zero,
                    size = Size(size.width, cellH),
                )
            }
            drawRect(
                color = lineColor,
                topLeft = Offset.Zero,
                size = size,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            for (c in 1 until displayCols) {
                val x = c * cellW
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            }
            for (r in 1 until totalRows) {
                val y = r * cellH
                if (hasHeader && r == 1) {
                    val gap = 1.8.dp.toPx()
                    drawLine(accentColor, Offset(0f, y - gap), Offset(size.width, y - gap), strokeWidth = 1.4.dp.toPx())
                    drawLine(accentColor, Offset(0f, y + gap), Offset(size.width, y + gap), strokeWidth = 1.4.dp.toPx())
                } else {
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Text(
                text = "$rows × $cols",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/**
 * A label with −/+ buttons stepping [value] within [min]..[max] — 1..50 by default, which is what a
 * table's rows and columns want; a figure bounded tighter brings its own ends.
 */
@Composable
private fun Stepper(
    label: String,
    value: Int,
    noun: String,
    min: Int = 1,
    max: Int = 50,
    onValue: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 2.dp),
        ) {
            Text(
                text = "$label: $value",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            IconButton(
                onClick = { onValue((value - 1).coerceAtLeast(min)) },
                enabled = value > min,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Fewer $noun", modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { onValue((value + 1).coerceAtMost(max)) },
                enabled = value < max,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "More $noun", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** The triangle tool's default variant, with the custom-angles dialog for scalene. */
@Composable
private fun TriangleGeometry(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    DialogPresence(showDialog) {
        ScaleneAnglesDialog(
            angleA = settings.scaleneAngleA,
            angleB = settings.scaleneAngleB,
            angleC = settings.scaleneAngleC,
            onConfirm = { a, b, c ->
                showDialog = false
                onChange(
                    settings.copy(
                        triangleKind = TriangleKind.SCALENE,
                        scaleneAngleA = a,
                        scaleneAngleB = b,
                        scaleneAngleC = c,
                    )
                )
            },
            onDismiss = { showDialog = false },
        )
    }
    val kinds = TriangleKind.values().toList()
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            kinds.forEach { kind ->
                val selected = settings.triangleKind == kind
                SettingsSchematicTile(
                    selected = selected,
                    onClick = { onChange(settings.copy(triangleKind = kind)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = triangleKindIcon(kind),
                        contentDescription = kind.label,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp).align(Alignment.CenterHorizontally),
                    )
                    Text(
                        text = kind.label,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        SmoothExpandVisibility(visible = settings.triangleKind == TriangleKind.SCALENE) {
            CustomAnglesRow(
                listOf(
                    "A" to "${settings.scaleneAngleA.roundToInt()}°",
                    "B" to "${settings.scaleneAngleB.roundToInt()}°",
                    "C" to "${settings.scaleneAngleC.roundToInt()}°",
                ),
            ) { showDialog = true }
        }
    }
}

/** The trapezoid tool's default variant, with the custom-angles dialog for scalene. */
@Composable
private fun TrapezoidGeometry(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    DialogPresence(showDialog) {
        TrapezoidAnglesDialog(
            angleA = settings.trapezoidAngleA,
            angleB = settings.trapezoidAngleB,
            onConfirm = { a, b ->
                showDialog = false
                onChange(
                    settings.copy(
                        trapezoidKind = TrapezoidKind.SCALENE,
                        trapezoidAngleA = a,
                        trapezoidAngleB = b,
                    )
                )
            },
            onDismiss = { showDialog = false },
        )
    }
    val kinds = TrapezoidKind.values().toList()
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            kinds.forEach { kind ->
                val selected = settings.trapezoidKind == kind
                SettingsSchematicTile(
                    selected = selected,
                    onClick = { onChange(settings.copy(trapezoidKind = kind)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = trapezoidKindIcon(kind),
                        contentDescription = kind.label,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp).align(Alignment.CenterHorizontally),
                    )
                    Text(
                        text = kind.label,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        SmoothExpandVisibility(visible = settings.trapezoidKind == TrapezoidKind.SCALENE) {
            CustomAnglesRow(
                listOf(
                    "Left" to "${settings.trapezoidAngleA.roundToInt()}°",
                    "Right" to "${settings.trapezoidAngleB.roundToInt()}°",
                ),
            ) { showDialog = true }
        }
    }
}

/**
 * The current custom angles, one compact chip per reading, and the action that opens their editor.
 *
 * A sentence ("Angles: A=40°, B=60°, C=80°") could not share a tablet's half-width figure column with
 * a button without wrapping mid-list, which left the button and the summary fighting over the row. The
 * chips wrap one reading at a time instead, and the action keeps its own place at the end.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomAnglesRow(angles: List<Pair<String, String>>, onEdit: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            angles.forEach { (label, degrees) -> AngleChip(label, degrees) }
        }
        TextButton(
            onClick = onEdit,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Customize")
        }
    }
}

/** One angle reading: what it names ("A", "Left") muted, its degrees in the reading colour. */
@Composable
private fun AngleChip(label: String, degrees: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = degrees,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ShapeSensitivitySlider(
    value: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = ShapeRecognizer.clampSensitivity(value)
    Column(modifier = modifier.alpha(if (enabled) 1f else 0.4f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Recognition sensitivity",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Lower reduces false snaps; higher accepts looser strokes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = String.format(Locale.ROOT, "%.1f\u00D7", clamped),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
            contentAlignment = Alignment.Center,
        ) {
            AppSlider(
                value = clamped,
                onValueChange = { raw ->
                    val snapped = (raw * 10f).roundToInt() / 10f
                    onChange(ShapeRecognizer.clampSensitivity(snapped))
                },
                enabled = enabled,
                valueRange = ShapeRecognizer.MIN_SENSITIVITY..ShapeRecognizer.MAX_SENSITIVITY,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0.6\u00D7 Strict", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("1.0\u00D7 Balanced", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("1.4\u00D7 Loose", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
