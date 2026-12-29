package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark

/**
 * Structural primitives for **schematic Settings layouts**:
 * - [SettingsAdaptiveGrid] arranges compact tiles in multi-column rows on tablet widths and stacks
 *   them cleanly on narrow screens.
 * - [SettingsSchematicTile] provides a consistent tonal card surface with optional selection state
 *   and shape-clipped click feedback.
 * - [SettingsCompactSelect] embeds a compact dropdown trigger inside a tile using the shared
 *   [ToolbarMenu] and opaque settings-panel fill.
 */
@Composable
internal fun SettingsAdaptiveGrid(
    itemCount: Int,
    tabletColumns: Int = 2,
    phoneColumns: Int = 1,
    minTabletWidth: Dp = 420.dp,
    maxTileWidth: Dp = 260.dp,
    horizontalSpacing: Dp = 10.dp,
    verticalSpacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (itemCount <= 0) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isTablet = maxWidth >= minTabletWidth
        val cols = (if (isTablet) tabletColumns else phoneColumns).coerceAtLeast(1)
        val fillRow = maxTileWidth == Dp.Unspecified
        val tabletCellWidth = if (fillRow) 0.dp else ((maxWidth - horizontalSpacing * (cols - 1)) / cols).coerceAtMost(maxTileWidth)
        Column(verticalArrangement = Arrangement.spacedBy(verticalSpacing)) {
            var idx = 0
            while (idx < itemCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
                ) {
                    for (c in 0 until cols) {
                        val current = idx + c
                        val cellMod = if (isTablet && !fillRow) Modifier.width(tabletCellWidth) else Modifier.weight(1f)
                        Box(modifier = cellMod) {
                            if (current < itemCount) itemContent(current)
                        }
                    }
                }
                idx += cols
            }
        }
    }
}

@Composable
internal fun SettingsSchematicTile(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    borderOverride: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = chromeIsDark()
    val bg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = borderOverride ?: if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        ModernTheme.hairlineBorder(dark)
    }
    val base = modifier
        .fillMaxWidth()
        .clip(SettingsCardShape)
        .background(bg)
        .border(if (selected) 1.5.dp else 1.dp, border, SettingsCardShape)
    val clickable = if (onClick != null) {
        base.clickable(role = Role.Button, onClick = onClick)
    } else {
        base
    }
    Column(
        modifier = clickable.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
internal fun <T> SettingsCompactSelect(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var dismissedAtMs by remember { mutableLongStateOf(0L) }
    var rowWidthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val placement = remember(density) { SettingsSelectPositionProvider(density) }
    val maxMenuHeight = (LocalConfiguration.current.screenHeightDp.dp - SettingsSelectMargin * 2)
        .coerceAtLeast(160.dp)
    val measurer = rememberTextMeasurer()
    val answerStyle = MaterialTheme.typography.bodyLarge
    val menuWidth = if (rowWidthPx > 0) {
        remember(options, rowWidthPx, answerStyle, label) {
            val widest = options.maxOfOrNull { measurer.measure(label(it), answerStyle).size.width } ?: 0
            settingsSelectWidthFor(
                widest = with(density) { widest.toDp() },
                rowWidth = with(density) { rowWidthPx.toDp() },
            )
        }
    } else {
        null
    }
    val chipShape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { rowWidthPx = it.width },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(chipShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, ModernTheme.hairlineBorder(chromeIsDark()), chipShape)
                .clickable(role = Role.DropdownList) {
                    if (!open && android.os.SystemClock.uptimeMillis() - dismissedAtMs >= SELECT_DISMISS_COOLDOWN_MS) {
                        open = true
                    } else if (open) {
                        open = false
                    }
                }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label(selected),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                ChromeGlyph.CHEVRON_DOWN.imageVector(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        ToolbarMenu(
            expanded = open,
            onDismissRequest = {
                open = false
                dismissedAtMs = android.os.SystemClock.uptimeMillis()
            },
            modifier = Modifier.heightIn(max = maxMenuHeight),
            positionProvider = placement,
            contentWidthPx = menuWidth?.let { with(density) { it.roundToPx() } },
            fill = ModernTheme.settingsPanel(chromeIsDark())
                .compositeOver(MaterialTheme.colorScheme.background),
        ) {
            options.forEach { option ->
                OptionMenuItem(
                    label = label(option),
                    icon = null,
                    chosen = option == selected,
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
