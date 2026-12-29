package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark

/**
 * Editor preferences: the open [PageSheetStudio] for default sheet size, paper ruling, spacing,
 * tint, and quick resize step, plus the default startup tool.
 */
@Composable
fun EditorSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Page") {
        val defaults = AppSettings()
        val reset = settings.copy(
            defaultPageWidthPt = defaults.defaultPageWidthPt,
            defaultPageHeightPt = defaults.defaultPageHeightPt,
            pageSizeUnit = defaults.pageSizeUnit,
            pageSizeStepMm = defaults.pageSizeStepMm,
            defaultPageStyle = defaults.defaultPageStyle,
            defaultPageRulingMm = defaults.defaultPageRulingMm,
            defaultPageColor = defaults.defaultPageColor,
        )
        PageSheetStudio(
            settings = settings,
            onChange = onChange,
            canReset = reset != settings,
            onReset = { onChange(reset) },
        )
        SettingsDivider()
        OptionGroup(
            title = "Default tool",
            subtitle = "Tool selected when opening a notebook.",
            options = DEFAULT_TOOL_CHOICES,
            selected = settings.defaultTool.takeIf { it in DEFAULT_TOOL_CHOICES } ?: EditorTool.PEN,
            label = { it.label },
            onSelect = { onChange(settings.copy(defaultTool = it)) },
        )
    }
}

@Composable
internal fun DrawingAidsGrid(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsAdaptiveGrid(
        itemCount = 2,
        tabletColumns = 2,
        modifier = Modifier.padding(vertical = 12.dp),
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
    val shape = RoundedCornerShape(12.dp)
    val dark = chromeIsDark()
    val border = if (checked) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val borderWidth = if (checked) 1.5.dp else 1.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(borderWidth, border, shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        glyph()
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        AppSwitch(checked = checked, onCheckedChange = null)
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
