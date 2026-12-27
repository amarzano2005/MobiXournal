package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.desktopStateTween
import com.mobixournal.desktop.tools.gtkBevelBorder
import com.mobixournal.desktop.tools.hoverFill

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Recessed GTK segmented control well for 2–4 short mutually exclusive choices.
 */
@Composable
internal fun <T> SettingsSegmentedControl(
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(SettingsMetrics.CONTROL_HEIGHT)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (option in options) {
            val active = option == selected
            Box(
                modifier = Modifier
                    .height(22.dp)
                    .clip(DesktopTheme.controlShape)
                    .then(
                        if (active) {
                            Modifier
                                .background(DesktopTheme.control, DesktopTheme.controlShape)
                                .gtkBevelBorder(
                                    border = DesktopTheme.border,
                                    bevelHighlight = DesktopTheme.bevelHighlight,
                                    cornerRadius = DesktopTheme.controlRadius,
                                )
                        } else {
                            Modifier
                        },
                    )
                    .semantics { selectedSemantics = active }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onSelect(option) },
                    )
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = optionLabel(option),
                    color = if (active) DesktopTheme.ink else DesktopTheme.inkSecondary,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** A settings row pairing a label/note on the left with [SettingsSegmentedControl] on the right. */
@Composable
internal fun <T> SettingsSegmentedRow(
    label: String,
    note: String? = null,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    SettingsRow(label = label, note = note) {
        SettingsSegmentedControl(
            options = options,
            selected = selected,
            optionLabel = optionLabel,
            onSelect = onSelect,
        )
    }
}

/**
 * A **choice**, as a settings row: the name and its sentence at the left, the window's select at the right.
 *
 * The row used to be a phone form — the name above and a full-width bar of segmented pills below — and those
 * pills were the last chips of the window. On Windows a settings choice is a combo box (`SettingsChoiceChip`,
 * the one choice control here); a bar of pills reads as a toolbar that belongs to no row. The select keeps the
 * row's hover help and its search highlight, because the wrapper is [SettingsRow]'s.
 */
@Composable
internal fun <T> SettingsChoiceRow(
    label: String,
    note: String? = null,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    SettingsRow(label = label, note = note) {
        SettingsChoiceChip(
            options = options,
            picked = selected,
            optionLabel = optionLabel,
            onPick = onSelect,
        )
    }
}

/**
 * Desktop slider row: label and explanation on the left, compact slider track + tabular numeric
 * readout on the right (falling back to stacked layout below 420 dp).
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
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .reportHelp(note)
            .padding(horizontal = ROW_INSET, vertical = DesktopSpacing.space3),
    ) {
        val readout = format(value)
        if (maxWidth >= 420.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
                    if (!note.isNullOrBlank()) {
                        Spacer(Modifier.height(DesktopSpacing.space1))
                        Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                    }
                }
                Spacer(Modifier.width(DesktopSpacing.space4))
                Row(
                    modifier = Modifier.width(226.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsSliderTrack(
                        value = value,
                        range = range,
                        step = step,
                        snapToStep = snapToStep,
                        enabled = enabled,
                        onValue = onValue,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(DesktopSpacing.space2))
                    Box(
                        modifier = Modifier
                            .width(58.dp)
                            .height(26.dp)
                            .clip(DesktopTheme.controlShape)
                            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
                            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Text(
                            readout,
                            color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted,
                            style = DesktopTheme.numeric,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
                        if (!note.isNullOrBlank()) {
                            Spacer(Modifier.height(DesktopSpacing.space1))
                            Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                        }
                    }
                    Spacer(Modifier.width(DesktopSpacing.space3))
                    Text(
                        readout,
                        color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted,
                        style = DesktopTheme.numeric,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(DesktopSpacing.space2))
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
        if (selected) DesktopTheme.controlHover else DesktopTheme.panelField,
        desktopStateTween(),
    )
    val rim = if (selected) DesktopTheme.accent else DesktopTheme.borderSubtle
    val base = modifier
        .fillMaxWidth()
        .clip(DesktopTheme.surfaceShape)
        .background(fill)
        .border(1.dp, rim, DesktopTheme.surfaceShape)
        .then(if (onClick != null && !selected) Modifier.hoverFill(DesktopTheme.surfaceShape) else Modifier)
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
