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
    SettingsGroup("Shape recognition") {
        // One row, one answer: the two triggers are exclusive, so two switches let a reader turn both on
        // and have a stroke a hold already snapped read again at the lift.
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
    SettingsGroup("Default size") { DefaultFigureSize(settings, onChange) }
    SettingsGroup("Proportions") {
        OptionGroup(
            title = "Default lock",
            subtitle = "Initial proportion lock state for newly inserted figures.",
            options = listOf(true, false),
            selected = settings.defaultFigureAspectLock,
            label = { if (it) "Locked (closed)" else "Unlocked (open)" },
            onSelect = { onChange(settings.copy(defaultFigureAspectLock = it)) },
        )
    }
    SettingsGroup("Triangle") { TriangleGeometry(settings, onChange) }
    SettingsGroup("Trapezoid") { TrapezoidGeometry(settings, onChange) }
    SettingsGroup("Table") { TableDefaults(settings, onChange) }
}

/** The pen width slot a new figure starts at. */
@Composable
private fun DefaultFigureSize(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsNote("Figure tools draw at fixed widths and ignore stylus pressure.")
    val widths = settings.penWidths
    SettingsAdaptiveGrid(
        itemCount = widths.size,
        tabletColumns = 3,
        phoneColumns = 3,
        minTabletWidth = 300.dp,
        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
    ) { i ->
        val name = PEN_WIDTH_LABELS.getOrNull(i) ?: "${i + 1}"
        val pt = widths.getOrElse(i) { 0f }
        val selected = settings.defaultShapeSlot == i
        SettingsSchematicTile(
            selected = selected,
            onClick = { onChange(settings.copy(defaultShapeSlot = i, shapeWidth = pt)) },
        ) {
            val dotColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .size(26.dp)
                    .align(Alignment.CenterHorizontally),
            ) {
                val radius = (pt * 2.2f).coerceIn(2.5f, 11f).dp.toPx() / 2f
                drawCircle(color = dotColor, radius = radius)
            }
            Text(
                text = "$name · $pt pt",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                maxLines = 1,
            )
        }
    }
}

/** Default rows/columns for inserted tables, and the relational header line. */
@Composable
private fun TableDefaults(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    ControlHeader("Grid", "Default number of data rows and columns for inserted tables.", Modifier.settingsBlockInset())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Stepper("Rows", settings.tableRows, "rows") { onChange(settings.copy(tableRows = it)) }
        Spacer(Modifier.width(16.dp))
        Stepper("Cols", settings.tableCols, "columns") { onChange(settings.copy(tableCols = it)) }
    }
    SettingsDivider()
    SwitchRow(
        title = "Header row",
        subtitle = "Adds a bold row above the grid, under a double line.",
        checked = settings.tableHeader,
        onCheckedChange = { onChange(settings.copy(tableHeader = it)) },
    )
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
