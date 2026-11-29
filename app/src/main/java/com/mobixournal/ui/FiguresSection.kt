package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobixournal.render.ShapeRecognition
import com.mobixournal.render.ShapeRecognizer
import com.mobixournal.render.TrapezoidKind
import com.mobixournal.render.TriangleKind
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.liquidGlassContentSize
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
        ControlHeader(
            "Default proportion lock",
            "Initial lock state for newly inserted figures.",
            Modifier.settingsBlockInset(),
        )
        SettingsAdaptiveGrid(
            itemCount = 2,
            tabletColumns = 2,
            phoneColumns = 2,
            minTabletWidth = 300.dp,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
        ) { idx ->
            val locked = idx == 0
            val selected = settings.defaultFigureAspectLock == locked
            SettingsSchematicTile(
                selected = selected,
                onClick = { onChange(settings.copy(defaultFigureAspectLock = locked)) },
            ) {
                Text(
                    text = if (locked) "Locked (closed)" else "Unlocked (open)",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    maxLines = 1,
                )
            }
        }
        SettingsDivider()
        ControlHeader("Triangle", "Default variant for the triangle tool.", Modifier.settingsBlockInset().padding(top = 6.dp))
        TriangleGeometry(settings, onChange)
        SettingsDivider()
        ControlHeader("Trapezoid", "Default variant for the trapezoid tool.", Modifier.settingsBlockInset().padding(top = 6.dp))
        TrapezoidGeometry(settings, onChange)
    }
    SettingsGroup("Table") { TableDefaults(settings, onChange) }
}

@Composable
internal fun ShapeRecognitionControls(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    Column(Modifier.liquidGlassContentSize()) {
        OptionGroup(
            title = "Snap when",
            subtitle = "A freehand stroke is snapped to the shape it resembles.",
            options = ShapeRecognition.entries.toList(),
            selected = settings.shapeRecognition,
            label = { it.label },
            onSelect = { onChange(settings.withShapeRecognition(it)) },
        )
        AnimatedVisibility(visible = settings.shapeRecognition != ShapeRecognition.OFF) {
            Column {
                SettingsDivider()
                ShapeSensitivitySlider(
                    value = settings.shapeRecognitionSensitivity,
                    onChange = { onChange(settings.copy(shapeRecognitionSensitivity = it)) },
                )
            }
        }
    }
}

/** Default rows/columns for inserted tables, and the relational header line. */
@Composable
private fun TableDefaults(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    TablePreviewDiagram(
        rows = settings.tableRows,
        cols = settings.tableCols,
        hasHeader = settings.tableHeader,
        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
    )
    SettingsAdaptiveGrid(
        itemCount = 2,
        tabletColumns = 2,
        modifier = Modifier.padding(bottom = 8.dp),
    ) { idx ->
        if (idx == 0) {
            SettingsSchematicTile {
                Text(
                    "Dimensions (${settings.tableRows} × ${settings.tableCols})",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Stepper("Rows", settings.tableRows, "rows") { onChange(settings.copy(tableRows = it)) }
                    Spacer(Modifier.width(8.dp))
                    Stepper("Cols", settings.tableCols, "columns") { onChange(settings.copy(tableCols = it)) }
                }
            }
        } else {
            SettingsSchematicTile(
                selected = settings.tableHeader,
                onClick = { onChange(settings.copy(tableHeader = !settings.tableHeader)) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Header row", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Bold top row under a double line.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.Switch(
                        checked = settings.tableHeader,
                        onCheckedChange = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun TablePreviewDiagram(
    rows: Int,
    cols: Int,
    hasHeader: Boolean,
    modifier: Modifier = Modifier,
) {
    val shownRows = rows.coerceIn(1, 5)
    val shownCols = cols.coerceIn(1, 6)
    val totalVisualRows = shownRows + if (hasHeader) 1 else 0
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val accent = MaterialTheme.colorScheme.primary
    androidx.compose.foundation.Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp),
    ) {
        val w = (size.width * 0.55f).coerceAtMost(220.dp.toPx())
        val h = size.height - 8.dp.toPx()
        val left = (size.width - w) / 2f
        val top = 4.dp.toPx()
        val cellW = w / shownCols
        val cellH = h / totalVisualRows
        val stroke = 1.2.dp.toPx()
        if (hasHeader) {
            drawRect(
                color = accent.copy(alpha = 0.14f),
                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                size = androidx.compose.ui.geometry.Size(w, cellH),
            )
        }
        drawRect(
            color = lineColor,
            topLeft = androidx.compose.ui.geometry.Offset(left, top),
            size = androidx.compose.ui.geometry.Size(w, h),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        for (c in 1 until shownCols) {
            val x = left + c * cellW
            drawLine(lineColor, androidx.compose.ui.geometry.Offset(x, top), androidx.compose.ui.geometry.Offset(x, top + h), stroke)
        }
        for (r in 1 until totalVisualRows) {
            val y = top + r * cellH
            if (hasHeader && r == 1) {
                drawLine(accent, androidx.compose.ui.geometry.Offset(left, y - 1.5.dp.toPx()), androidx.compose.ui.geometry.Offset(left + w, y - 1.5.dp.toPx()), stroke)
                drawLine(accent, androidx.compose.ui.geometry.Offset(left, y + 1.5.dp.toPx()), androidx.compose.ui.geometry.Offset(left + w, y + 1.5.dp.toPx()), stroke)
            } else {
                drawLine(lineColor, androidx.compose.ui.geometry.Offset(left, y), androidx.compose.ui.geometry.Offset(left + w, y), stroke)
            }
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
    Text("$label: $value")
    IconButton(onClick = { onValue((value - 1).coerceAtLeast(min)) }, enabled = value > min) {
        Icon(Icons.Filled.Remove, contentDescription = "Fewer $noun")
    }
    IconButton(onClick = { onValue((value + 1).coerceAtMost(max)) }, enabled = value < max) {
        Icon(Icons.Filled.Add, contentDescription = "More $noun")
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
    Column(Modifier.liquidGlassContentSize()) {
        SettingsAdaptiveGrid(
            itemCount = kinds.size,
            tabletColumns = 4,
            phoneColumns = 2,
            minTabletWidth = 440.dp,
            modifier = Modifier.padding(vertical = 6.dp),
        ) { idx ->
            val kind = kinds[idx]
            val selected = settings.triangleKind == kind
            SettingsSchematicTile(
                selected = selected,
                onClick = { onChange(settings.copy(triangleKind = kind)) },
            ) {
                Icon(
                    imageVector = triangleKindIcon(kind),
                    contentDescription = kind.label,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp).align(Alignment.CenterHorizontally),
                )
                Text(
                    text = kind.label,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    maxLines = 1,
                )
            }
        }
        AnimatedVisibility(visible = settings.triangleKind == TriangleKind.SCALENE) {
            CustomAnglesRow(
                "Angles: A=${settings.scaleneAngleA.roundToInt()}°, B=${settings.scaleneAngleB.roundToInt()}°, " +
                    "C=${settings.scaleneAngleC.roundToInt()}°",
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
    Column(Modifier.liquidGlassContentSize()) {
        SettingsAdaptiveGrid(
            itemCount = kinds.size,
            tabletColumns = 3,
            phoneColumns = 3,
            minTabletWidth = 300.dp,
            modifier = Modifier.padding(vertical = 6.dp),
        ) { idx ->
            val kind = kinds[idx]
            val selected = settings.trapezoidKind == kind
            SettingsSchematicTile(
                selected = selected,
                onClick = { onChange(settings.copy(trapezoidKind = kind)) },
            ) {
                Icon(
                    imageVector = trapezoidKindIcon(kind),
                    contentDescription = kind.label,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp).align(Alignment.CenterHorizontally),
                )
                Text(
                    text = kind.label,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    maxLines = 1,
                )
            }
        }
        AnimatedVisibility(visible = settings.trapezoidKind == TrapezoidKind.SCALENE) {
            CustomAnglesRow(
                "Base angles: left=${settings.trapezoidAngleA.roundToInt()}°, " +
                    "right=${settings.trapezoidAngleB.roundToInt()}°",
            ) { showDialog = true }
        }
    }
}

/** The current custom angles and the button that opens their editor. */
@Composable
private fun CustomAnglesRow(summary: String, onEdit: () -> Unit) {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Customize angles")
        }
    }
}

@Composable
private fun ShapeSensitivitySlider(value: Float, onChange: (Float) -> Unit) {
    val clamped = ShapeRecognizer.clampSensitivity(value)
    ControlHeader(
        title = "Recognition sensitivity",
        subtitle = "Lower is stricter against false positives; 1.0× is balanced.",
        modifier = Modifier.settingsBlockInset().padding(top = 8.dp),
    )
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = clamped,
            onValueChange = { raw ->
                val snapped = (raw * 10f).roundToInt() / 10f
                onChange(ShapeRecognizer.clampSensitivity(snapped))
            },
            valueRange = ShapeRecognizer.MIN_SENSITIVITY..ShapeRecognizer.MAX_SENSITIVITY,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = String.format(Locale.ROOT, "%.1f×", clamped),
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.End,
        )
    }
}
