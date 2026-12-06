package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.hoverFill

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val SegmentedTrackShape = RoundedCornerShape(10.dp)
private val SegmentedPillShape = RoundedCornerShape(7.dp)
private val SchematicTileShape = RoundedCornerShape(10.dp)

/**
 * Mobile-style segmented pill selector: all options stay visible and directly clickable in one bar,
 * instead of hiding 2–4 choices inside a dropdown menu.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun <T> SettingsSegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(SegmentedTrackShape)
            .background(DesktopTheme.panelField)
            .border(1.dp, DesktopTheme.hairline, SegmentedTrackShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { option ->
            val picked = option == selected
            val fill by animateColorAsState(
                if (picked) DesktopTheme.activeSlot else Color.Transparent,
                tween(120),
            )
            val textInk by animateColorAsState(
                if (picked) DesktopTheme.accent else DesktopTheme.inkSecondary,
                tween(120),
            )
            val rim = if (picked) DesktopTheme.accent.copy(alpha = 0.55f) else Color.Transparent
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(SegmentedPillShape)
                    .background(fill)
                    .border(1.dp, rim, SegmentedPillShape)
                    .then(if (picked) Modifier else Modifier.hoverFill(SegmentedPillShape))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(option) },
                    )
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    color = textInk,
                    style = DesktopTheme.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Full-width segmented choice inside a settings card: title + explanation on top, interactive
 * segmented bar underneath.
 */
@Composable
internal fun <T> SettingsSegmentedRow(
    label: String,
    note: String? = null,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .reportHelp(note)
            .padding(horizontal = ROW_INSET, vertical = 12.dp),
    ) {
        Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
        }
        Spacer(Modifier.height(10.dp))
        SettingsSegmentedControl(
            options = options,
            selected = selected,
            label = optionLabel,
            onSelect = onSelect,
        )
    }
}

/**
 * Full-width interactive slider row (matching mobile's `MomentumSlider` / `PressureSlider`):
 * title + explanation on the left, live numeric readout on the right, and a full-width slider bar below.
 */
@Composable
internal fun SettingsFullSliderRow(
    label: String,
    note: String? = null,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    onValue: (Float) -> Unit,
    snapToStep: Boolean = true,
    enabled: Boolean = true,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .reportHelp(note)
            .padding(horizontal = ROW_INSET, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
                if (!note.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                format(value),
                color = if (enabled) DesktopTheme.accent else DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        SettingsSliderTrack(
            value = value,
            range = range,
            step = step,
            snapToStep = snapToStep,
            enabled = enabled,
            onValue = onValue,
        )
    }
}

/**
 * Multi-column adaptive grid of compact interactive tiles (matching mobile's `SettingsAdaptiveGrid`).
 */
@Composable
internal fun SettingsAdaptiveGrid(
    itemCount: Int,
    columns: Int = 2,
    spacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (itemCount <= 0) return
    val cols = columns.coerceAtLeast(1)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val useCols = if (maxWidth >= 420.dp) cols else 1
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            var idx = 0
            while (idx < itemCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    for (c in 0 until useCols) {
                        val current = idx + c
                        Box(Modifier.weight(1f)) {
                            if (current < itemCount) itemContent(current)
                        }
                    }
                }
                idx += useCols
            }
        }
    }
}

/**
 * Interactive schematic tile inside [SettingsAdaptiveGrid], with tonal fill, selection border and hover step.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsSchematicTile(
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val fill by animateColorAsState(
        if (selected) DesktopTheme.activeSlot else DesktopTheme.panelField,
        tween(120),
    )
    val rim = if (selected) DesktopTheme.accent else DesktopTheme.hairline
    val base = modifier
        .fillMaxWidth()
        .clip(SchematicTileShape)
        .background(fill)
        .border(1.dp, rim, SchematicTileShape)
        .then(if (onClick != null && !selected) Modifier.hoverFill(SchematicTileShape) else Modifier)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
            } else {
                Modifier
            },
        )
    Column(modifier = base.padding(12.dp), content = content)
}
