package com.mobixournal.desktop.settings

import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.GroupHeading
import com.mobixournal.desktop.tools.drawGtkSlider

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Settings row primitives: Classic GTK3 property groups, rows, checkboxes, sliders and commands. */

/** The surface's measures, in one place on a strict 4 dp grid. */
internal object SettingsMetrics {

    val PANEL_MAX_WIDTH = 920.dp
    val PANEL_MAX_HEIGHT = 640.dp

    /** The index column: clean section glyphs and names without truncation. */
    val INDEX_WIDTH = 216.dp

    /** One setting is one compact desktop row: 40 dp minimum height. */
    val ROW_HEIGHT = 40.dp

    /** The standard desktop compact control height inside a row. */
    val CONTROL_HEIGHT = 28.dp

    /** The page's own column, capped at 660 dp so ultrawide monitors keep a crisp reading measure. */
    val PAGE_MAX_WIDTH = 660.dp

    /** The index's row: compact 32 dp height on desktop. */
    val INDEX_ROW_HEIGHT = 32.dp

    val GROUP_NAME_ABOVE = 18.dp
}

/**
 * Flat desktop settings group: a neutral [GroupHeading] with an optional right-aligned `Reset`
 * link over a crisp `1 dp` bottom divider — no outer box around ordinary rows.
 */
@Composable
internal fun SettingsGroup(
    title: String,
    summary: String? = null,
    onReset: (() -> Unit)? = null,
    resetEnabled: Boolean = false,
    resetLabel: String = "Reset",
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = SettingsMetrics.GROUP_NAME_ABOVE)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawLine(
                        color = DesktopTheme.borderSubtle,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) {
                GroupHeading(title)
            }
            if (trailing != null) {
                trailing()
            } else if (onReset != null && resetEnabled) {
                DesktopTextAction(
                    label = resetLabel,
                    onClick = onReset,
                    tone = DesktopTheme.accent,
                    style = DesktopTheme.label,
                    minHeight = 22.dp,
                    chip = false,
                    showUnderline = false,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                )
            }
        }
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            )
        }
        SettingsGroupContainer(content)
    }
}

/** Recessed container reserved strictly for interactive visual studios (curves, maps, previews, ring). */
@Composable
internal fun SettingsStudioWell(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.groupSurface, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(12.dp),
        content = content,
    )
}

@Composable
private fun SettingsGroupContainer(content: @Composable () -> Unit) {
    val dividerOffsets = remember { mutableListOf<Float>() }
    val dividerColor = DesktopTheme.borderSubtle.copy(alpha = 0.45f)
    androidx.compose.ui.layout.Layout(
        content = content,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val stroke = 1.dp.toPx()
                for (y in dividerOffsets) {
                    drawLine(
                        color = dividerColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                    )
                }
            },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = constraints.maxWidth, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val visible = placeables.filter { it.height > 0 }
        val totalHeight = visible.sumOf { it.height }
        dividerOffsets.clear()
        layout(constraints.maxWidth, totalHeight) {
            var y = 0
            for ((idx, placeable) in visible.withIndex()) {
                if (idx > 0) dividerOffsets += y.toFloat()
                placeable.placeRelative(0, y)
                y += placeable.height
            }
        }
    }
}

/** Classic GTK3 left-aligned checkbox row: square checkbox on the left, label and note on the right. */
@Composable
internal fun SettingsCheckRow(
    label: String,
    note: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val currentChange = rememberUpdatedState(onChange)
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val searchQuery = LocalSettingsSearchQuery.current
    val searchHit = remember(searchQuery, label, note) {
        if (searchQuery.isBlank()) {
            false
        } else {
            val haystack = "$label ${note.orEmpty()}".lowercase()
            searchQuery.trim().lowercase().split(Regex("\\s+")).all { it in haystack }
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp)
            .background(
                if (searchHit) DesktopTheme.activeSlot.copy(alpha = 0.35f) else Color.Transparent,
                PropertyControlShape,
            )
            .drawBehind {
                if (searchHit) {
                    drawLine(
                        DesktopTheme.accent,
                        Offset(2.dp.toPx(), 6.dp.toPx()),
                        Offset(2.dp.toPx(), size.height - 6.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
            .padding(horizontal = ROW_INSET, vertical = 2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .alpha(if (enabled) 1f else 0.5f)
                .border(1.dp, if (focused && keyboard && enabled) DesktopTheme.accent else Color.Transparent, PropertyControlShape)
                .onFocusChanged { focused = it.isFocused }
                .reportHelp(note)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Checkbox,
                    onValueChange = { currentChange.value(it) },
                )
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PropertyCheckmark(checked, hovered = (hovered || pressed) && enabled)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
                if (!note.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        note,
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.label,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A desktop property row: readable label/help on the left and a stable control column on the right. */
@Composable
internal fun SettingsRow(
    label: String,
    note: String? = null,
    onClick: (() -> Unit)? = null,
    checked: Boolean? = null,
    control: @Composable () -> Unit,
) {
    val press = rememberUpdatedState(onClick)
    var focused by remember { mutableStateOf(false) }
    // The ring belongs to the keyboard: a row clicked with the mouse kept a blue capsule around itself after
    // the click, which read as a selected list item. A pointer click is answered by the control it landed on.
    val keyboard = LocalKeyboardFocusVisible.current
    val searchQuery = LocalSettingsSearchQuery.current
    val searchHit = remember(searchQuery, label, note) {
        if (searchQuery.isBlank()) {
            false
        } else {
            val haystack = "$label ${note.orEmpty()}".lowercase()
            searchQuery.trim().lowercase().split(Regex("\\s+")).all { it in haystack }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsMetrics.ROW_HEIGHT)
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
            .border(1.dp, if (focused && keyboard) DesktopTheme.accent else Color.Transparent, PropertyControlShape)
            .onFocusChanged { focused = it.isFocused }
            .reportHelp(note)
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    // **The row does not light under the pointer.** It used to paint a rounded wash, which
                    // turned the list into a stack of mobile list items: a filled capsule around the words
                    // that ended nowhere and said the row was a button, while the control at its end is the
                    // answer. The switch answers the pointer itself, and the focus ring below marks the row
                    // the keyboard is on (`docs/interface-contract.md`, Settings rows).
                    Modifier
                        .then(if (checked != null) Modifier.toggleable(checked,
                            interactionSource = remember { MutableInteractionSource() }, indication = null,
                            role = Role.Checkbox, onValueChange = { press.value?.invoke() })
                        else Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { press.value?.invoke() })
                },
            )
            .padding(horizontal = ROW_INSET, vertical = DesktopSpacing.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
            if (!note.isNullOrBlank()) {
                Spacer(Modifier.height(DesktopSpacing.space1))
                Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(DesktopSpacing.space4))
        // The answer takes **its own** width and nothing more, hugging its words at the row's right edge.
        // The old split gave the control a fixed 45 % of the row whatever it held, which wrapped a two-line
        // explanation beside an 18 dp checkbox and left a short select floating in air.
        Box(contentAlignment = Alignment.CenterEnd) { control() }
    }
}

/** A command row: a desktop button aligned to the group's left inset. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsCommand(
    label: String,
    note: String? = null,
    spacing: Dp = DesktopSpacing.space2,
    enabled: Boolean = true,
    variant: DesktopButtonVariant = DesktopButtonVariant.Secondary,
    onClick: () -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().reportHelp(note).padding(horizontal = ROW_INSET, vertical = spacing),
        contentAlignment = Alignment.CenterStart,
    ) {
        DesktopButton(label, onClick, variant = variant, enabled = enabled, style = DesktopTheme.body)
    }
}

/** One action descriptor used by Backup actions. */
internal data class SettingsCommandAction(
    val label: String,
    val note: String? = null,
    val variant: DesktopButtonVariant = DesktopButtonVariant.Secondary,
    val onClick: () -> Unit,
)

/** Composition local feeding row descriptions to the Preferences footer help bar. */
internal val LocalSettingsHelp = compositionLocalOf<MutableState<String>?> { null }

/** Active search query used to highlight matching rows on the open page. */
internal val LocalSettingsSearchQuery = compositionLocalOf { "" }

/** Reports this row's help sentence while hovered, without overwriting a newly entered row. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Modifier.reportHelp(note: String?): Modifier {
    val help = LocalSettingsHelp.current ?: return this
    val sentence = note.orEmpty()
    return this
        .onPointerEvent(PointerEventType.Enter) { help.value = sentence }
        .onPointerEvent(PointerEventType.Exit) { if (help.value == sentence) help.value = "" }
}

/** Inline result message shown below a command row. */
@Composable
internal fun SettingsAnswer(text: String) {
    Text(
        text,
        color = DesktopTheme.inkSecondary,
        style = DesktopTheme.body,
        modifier = Modifier.padding(horizontal = ROW_INSET, vertical = DesktopSpacing.space1),
    )
}

/** A sentence under a group: what an answer does, or what it deliberately does not. */
@Composable
internal fun SettingsNote(text: String) {
    Spacer(Modifier.height(DesktopSpacing.space2))
    Text(
        text,
        color = DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        modifier = Modifier.padding(horizontal = ROW_INSET).widthIn(max = 560.dp),
    )
}

/** A row's own horizontal inset inside its group box, shared by its readouts too. */
internal val ROW_INSET = 4.dp

/** How wide a slider draws inside a row — proportioned for desktop cards. */
private val SLIDER_WIDTH = 200.dp

/** A choice along a range: 4 dp track, accent fill, crisp knob, and tabular readout. */
@Composable
internal fun SettingsSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    onValue: (Float) -> Unit,
    width: Dp = SLIDER_WIDTH,
    snapToStep: Boolean = true,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            format(value),
            color = if (enabled) DesktopTheme.ink else DesktopTheme.inkSecondary,
            style = DesktopTheme.numeric,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 48.dp),
        )
        Spacer(Modifier.width(DesktopSpacing.space3))
        SettingsSliderTrack(
            value = value,
            range = range,
            step = step,
            snapToStep = snapToStep,
            enabled = enabled,
            onValue = onValue,
            modifier = Modifier.width(width),
        )
    }
}

/** Shared interactive slider track with drag, tap, hover, focus and keyboard stepping. */
@Composable
internal fun SettingsSliderTrack(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    snapToStep: Boolean,
    enabled: Boolean,
    onValue: (Float) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val set = rememberUpdatedState(onValue)
    var trackPx by remember { mutableStateOf(1f) }
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    fun pickAt(px: Float) {
        val t = (px / trackPx).coerceIn(0f, 1f)
        val raw = range.start + (range.endInclusive - range.start) * t
        val snapped = if (snapToStep) range.start + ((raw - range.start) / step).roundToInt() * step else raw
        set.value(snapped.coerceIn(range.start, range.endInclusive))
    }
    fun nudge(direction: Int) {
        set.value((value + direction * step).coerceIn(range.start, range.endInclusive))
    }
    Box(
        modifier
            .height(SettingsMetrics.CONTROL_HEIGHT)
            .onSizeChanged { trackPx = it.width.toFloat().coerceAtLeast(1f) }
            // **No wash around the track.** The pointer's answer is the knob that follows it; a steel halo
            // around the whole control read as a white selection band across the slider.
            .then(if (enabled) Modifier else Modifier.alpha(0.5f).semantics { disabled() })
            .focusable(enabled)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionRight, Key.DirectionUp -> {
                        nudge(1); true
                    }
                    Key.DirectionLeft, Key.DirectionDown -> {
                        nudge(-1); true
                    }
                    Key.MoveHome -> {
                        set.value(range.start); true
                    }
                    Key.MoveEnd -> {
                        set.value(range.endInclusive); true
                    }
                    else -> false
                }
            }
            .pointerInput(range, step, snapToStep, enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        pressed = true
                        pickAt(it.x)
                    },
                    onDragEnd = { pressed = false },
                    onDragCancel = { pressed = false },
                ) { change, _ -> pickAt(change.position.x) }
            }
            .pointerInput(range, step, snapToStep, enabled) {
                if (enabled) detectTapGestures { pickAt(it.x) }
            },
    ) {
        val groove = DesktopTheme.panelField
        val accent = DesktopTheme.accent
        val border = DesktopTheme.border
        val bevel = DesktopTheme.bevelHighlight
        val thumbFill = if (pressed) DesktopTheme.controlPressed else DesktopTheme.control
        Canvas(Modifier.fillMaxSize()) {
            drawGtkSlider(
                fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f),
                groove = groove,
                accent = accent,
                border = border,
                thumbFill = thumbFill,
                bevel = bevel,
                focused = focused && keyboard,
                pressed = pressed,
            )
        }
    }
}



/**
 * A **preset name** inside a preset chip: unfilled text action so the enclosing chip container owns
 * the single 1 dp border and accent tint without drawing an internal dividing line.
 */
@Composable
internal fun SettingsPill(text: String, selected: Boolean, onPick: () -> Unit) {
    DesktopTextAction(
        text,
        onPick,
        picked = selected,
        role = androidx.compose.ui.semantics.Role.Tab,
        style = DesktopTheme.label,
        minHeight = 28.dp,
        chip = false,
        showUnderline = false,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = DesktopSpacing.space2,
            vertical = 0.dp,
        ),
    )
}

/** Desktop square 16 dp checkbox; SettingsRow owns the hit target and checked semantics. */
@Composable
internal fun SettingsSwitch(on: Boolean) {
    PropertyCheckmark(on)
}

/** A textual command uses ink and a narrow underline rather than a filled state layer. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsTextAction(
    text: String,
    enabled: Boolean = true,
    tone: Color = DesktopTheme.accent,
    onClick: () -> Unit,
) {
    DesktopTextAction(text, onClick, enabled = enabled, tone = tone)

}

/** Two chevron buttons that move a row up or down by one slot. */
@Composable
internal fun SettingsStepButtons(
    upEnabled: Boolean,
    downEnabled: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(DesktopChromeGlyph.CHEVRON_UP, "Move up", upEnabled, onUp)
        StepButton(DesktopChromeGlyph.CHEVRON_DOWN, "Move down", downEnabled, onDown)
    }
}

/** One chevron of [SettingsStepButtons]: Classic GTK3 bevel button with clean disabled state. */
@Composable
private fun StepButton(
    glyph: DesktopChromeGlyph,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val click = rememberUpdatedState(onClick)
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val fill = when {
        !enabled -> DesktopTheme.control.copy(alpha = 0.45f)
        pressed -> DesktopTheme.controlPressed
        hovered -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    Box(
        Modifier
            .size(SettingsMetrics.CONTROL_HEIGHT)
            .clip(PropertyControlShape)
            .background(fill, PropertyControlShape)
            .border(
                width = 1.dp,
                color = if (focused && keyboard && enabled) DesktopTheme.accent else DesktopTheme.border,
                shape = PropertyControlShape,
            )
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusControl(owner, it.isFocused)
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || !enabled) return@onPreviewKeyEvent false
                if (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar) {
                    click.value()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = { click.value() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            drawDesktopChromeGlyph(glyph, if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted)
        }
    }
}



