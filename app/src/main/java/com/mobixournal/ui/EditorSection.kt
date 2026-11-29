package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.render.PageSizeStep

/**
 * Editor preferences, in the order a user meets them: what a new document starts as (page
 * size), then the aids that tidy what they draw (snapping to the grid and to 15° angles). Shape
 * recognition is a figure's own setting, so it lives under **Figures**.
 */
@Composable
fun EditorSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Page") {
        DefaultDimensionsControl(settings, onChange)
        SettingsDivider()
        PageSizeStepControl(settings, onChange)
    }
}

@Composable
internal fun DrawingAidsGrid(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsAdaptiveGrid(
        itemCount = 2,
        tabletColumns = 2,
        modifier = Modifier.padding(vertical = 6.dp),
    ) { idx ->
        if (idx == 0) {
            DrawingAidTile(
                title = "Snap to grid",
                subtitle = "Align vertices to page grid.",
                checked = settings.snapToGrid,
                onCheckedChange = { onChange(settings.copy(snapToGrid = it)) },
                glyph = { GridSnapGlyph(active = settings.snapToGrid) },
            )
        } else {
            DrawingAidTile(
                title = "Snap rotation",
                subtitle = "Step rotation in 15° increments.",
                checked = settings.snapRotation,
                onCheckedChange = { onChange(settings.copy(snapRotation = it)) },
                glyph = { RotationSnapGlyph(active = settings.snapRotation) },
            )
        }
    }
}

@Composable
private fun DrawingAidTile(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    glyph: @Composable () -> Unit,
) {
    SettingsSchematicTile(
        selected = checked,
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            glyph()
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun GridSnapGlyph(active: Boolean) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(22.dp)) {
        val step = size.width / 3f
        val stroke = 1.4.dp.toPx()
        for (i in 1..2) {
            drawLine(color.copy(alpha = 0.55f), Offset(step * i, 2f), Offset(step * i, size.height - 2f), stroke)
            drawLine(color.copy(alpha = 0.55f), Offset(2f, step * i), Offset(size.width - 2f, step * i), stroke)
        }
        drawCircle(color, radius = 2.6.dp.toPx(), center = Offset(step * 2f, step))
    }
}

@Composable
private fun RotationSnapGlyph(active: Boolean) {
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(22.dp)) {
        val o = Offset(4.dp.toPx(), size.height - 4.dp.toPx())
        val len = size.width - 6.dp.toPx()
        drawLine(color.copy(alpha = 0.5f), o, Offset(o.x + len, o.y), 1.5.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, o, Offset(o.x + len * 0.85f, o.y - len * 0.5f), 1.7.dp.toPx(), cap = StrokeCap.Round)
    }
}

/**
 * The millimetres one tap of the Pages menu's **quick size** buttons adds to, or takes from, a sheet
 * ([PageSizeStep]). Written in millimetres — the page format's own unit, and a length of paper rather
 * than of screen — and converted to the page's points when the button is pressed; the same 100 mm is
 * 3.9 in or 283 pt when the format is read in those units.
 */
@Composable
private fun PageSizeStepControl(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    var text by remember { mutableStateOf(pageSizeStepText(settings.pageSizeStepMm)) }
    // A step changed elsewhere (a restored backup) is what the field shows, not the last thing typed.
    LaunchedEffect(settings.pageSizeStepMm) { text = pageSizeStepText(settings.pageSizeStepMm) }
    Row(
        modifier = Modifier.fillMaxWidth().settingsBlockInset().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { typed ->
                text = typed.filter { it.isDigit() || it == '.' }.take(6)
                text.toDoubleOrNull()?.let { mm ->
                    onChange(settings.copy(pageSizeStepMm = PageSizeStep.clampMm(mm)))
                }
            },
            label = { Text("Step (mm)") },
            singleLine = true,
            modifier = Modifier.width(140.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = "Quick size step in Pages menu (${PageSizeStep.label(PageSizeStep.DEFAULT_MM)} by default).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * [mm] as the step field shows it: a whole step without a trailing `.0`, a fractional one **as typed**.
 *
 * No rounding, on purpose: the field echoes what was entered, so a 0.25 mm step stays `0.25` instead of
 * being published as the `0.3` the measurement notation (`decimalText`) would print. That rule is for a
 * value the app *offers* a reader; this one is a value they typed.
 */
private fun pageSizeStepText(mm: Double): String =
    if (mm == mm.toLong().toDouble()) mm.toLong().toString() else mm.toString()

/** The default page width and height controls for new documents, synchronized with the Page Format popup. */
@Composable
private fun DefaultDimensionsControl(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val paper = remember {
        PaperState(settings.defaultPageWidthPt, settings.defaultPageHeightPt, settings.pageSizeUnit)
    }
    LaunchedEffect(settings.defaultPageWidthPt, settings.defaultPageHeightPt, settings.pageSizeUnit) {
        paper.updateFromExternal(
            settings.defaultPageWidthPt,
            settings.defaultPageHeightPt,
            settings.pageSizeUnit,
        )
    }

    ControlHeader(
        "Default page dimensions",
        "Dimensions for new documents and newly created pages.",
        Modifier.settingsBlockInset(),
    )
    Column(
        modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) {
        PaperSection(
            paper = paper,
            onChanged = { w, h ->
                onChange(settings.copy(defaultPageWidthPt = w, defaultPageHeightPt = h))
            },
            onUnit = { unit -> onChange(settings.copy(pageSizeUnit = unit)) },
            fillWidth = true,
        )
    }
}
