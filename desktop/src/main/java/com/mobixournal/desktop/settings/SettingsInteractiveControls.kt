package com.mobixournal.desktop.settings

import com.mobixournal.desktop.tools.gtkBevelBorder
import com.mobixournal.desktop.tools.hoverFill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.shell.WindowKeys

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
    enabled: Boolean = true,
) {
    val keyboard = LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusNavigation(owner, false) } }
    Row(
        modifier = modifier
            .height(SettingsMetrics.CONTROL_HEIGHT)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
            .padding(2.dp)
            .selectableGroup()
            .onPreviewKeyEvent { event ->
                if (!enabled || options.isEmpty() || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val idx = options.indexOf(selected).coerceAtLeast(0)
                when (event.key) {
                    Key.DirectionLeft -> {
                        val next = (idx - 1 + options.size) % options.size
                        onSelect(options[next]); true
                    }
                    Key.DirectionRight -> {
                        val next = (idx + 1) % options.size
                        onSelect(options[next]); true
                    }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (option in options) {
            val active = option == selected
            val interactions = remember { MutableInteractionSource() }
            val hovered by interactions.collectIsHoveredAsState()
            var focused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .height(22.dp)
                    .clip(DesktopTheme.controlShape)
                    .then(
                        when {
                            active -> Modifier
                                .background(DesktopTheme.control, DesktopTheme.controlShape)
                                .gtkBevelBorder(
                                    border = if (focused && keyboard && enabled) DesktopTheme.accent else DesktopTheme.border,
                                    bevelHighlight = DesktopTheme.bevelHighlight,
                                    cornerRadius = DesktopTheme.controlRadius,
                                )
                            hovered && enabled -> Modifier
                                .background(DesktopTheme.hoverSlot, DesktopTheme.controlShape)
                                .border(
                                    1.dp,
                                    if (focused && keyboard && enabled) DesktopTheme.accent else Color.Transparent,
                                    DesktopTheme.controlShape,
                                )
                            focused && keyboard && enabled -> Modifier
                                .border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape)
                            else -> Modifier
                        },
                    )
                    .onFocusChanged {
                        focused = it.isFocused
                        WindowKeys.focusNavigation(owner, enabled && it.isFocused)
                    }
                    .semantics { selectedSemantics = active }
                    .clickable(
                        enabled = enabled,
                        interactionSource = interactions,
                        indication = null,
                        role = Role.Tab,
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
    val searchQuery = LocalSettingsSearchQuery.current
    val searchHit = remember(searchQuery, label, note) {
        if (searchQuery.isBlank()) {
            false
        } else {
            val haystack = "$label ${note.orEmpty()}".lowercase()
            searchQuery.trim().lowercase().split(Regex("\\s+")).all { it in haystack }
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .background(
                if (searchHit) DesktopTheme.activeSlot.copy(alpha = 0.35f) else Color.Transparent,
                PropertyControlShape,
            )
            .drawBehind {
                if (searchHit) {
                    drawLine(
                        DesktopTheme.accent,
                        Offset(2.dp.toPx(), 8.dp.toPx()),
                        Offset(2.dp.toPx(), size.height - 8.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
            .reportHelp(note)
            .padding(horizontal = ROW_INSET, vertical = DesktopSpacing.space3),
    ) {
        val readout = format(value)
        if (maxWidth >= 420.dp) {
            SliderRowWide(label, note, readout, value, range, step, snapToStep, enabled, onValue)
        } else {
            SliderRowStacked(label, note, readout, value, range, step, snapToStep, enabled, onValue)
        }
    }
}

@Composable
private fun SliderRowWide(
    label: String,
    note: String?,
    readout: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    snapToStep: Boolean,
    enabled: Boolean,
    onValue: (Float) -> Unit,
) {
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
}

@Composable
private fun SliderRowStacked(
    label: String,
    note: String?,
    readout: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    snapToStep: Boolean,
    enabled: Boolean,
    onValue: (Float) -> Unit,
) {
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
    role: Role = Role.RadioButton,
    content: @Composable ColumnScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val fill = if (selected) DesktopTheme.controlHover else DesktopTheme.panelField
    val rim = when {
        focused && keyboard -> DesktopTheme.accent
        selected -> DesktopTheme.accent
        else -> DesktopTheme.borderSubtle
    }
    val base = modifier
        .fillMaxWidth()
        .clip(DesktopTheme.surfaceShape)
        .background(fill)
        .border(if (focused && keyboard) 2.dp else 1.dp, rim, DesktopTheme.surfaceShape)
        .then(if (onClick != null && !selected) Modifier.hoverFill(DesktopTheme.surfaceShape) else Modifier)
        .then(
            if (onClick != null) {
                Modifier
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { if (role == Role.RadioButton) selectedSemantics = selected }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = role,
                        onClick = onClick,
                    )
            } else {
                Modifier
            },
        )
    Column(modifier = base.padding(12.dp), content = content)
}
