package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.format.model.LineStyle

/** Active palette fed to inspector colour pickers from the shell's user pen palette. */
internal val LocalInspectorPalette = compositionLocalOf { PenPalette.COLORS.take(COLOUR_SWATCHES) }

/** Human-friendly label for a classic swatch colour or uppercase hex code. */
internal fun inspectorColourLabel(colour: Int?): String {
    if (colour == null) return "None"
    val rgb = colour and 0xFFFFFF
    return when (rgb) {
        0x000000 -> "Black"
        0x008000 -> "Green"
        0xFF0000 -> "Red"
        0x0000FF, 0x3333CC -> "Blue"
        0xFF8000 -> "Orange"
        0xFFFF00 -> "Yellow"
        0xFF00FF -> "Magenta"
        0xFFFFFF -> "White"
        0x808080 -> "Gray"
        else -> String.format(java.util.Locale.ROOT, "#%06X", rgb)
    }
}

/** Quiet 26 dp tonal colour well (`[ chip  Name ]`) opening an A1 swatch (+ optional line-style) popover. */
@Composable
internal fun InspectorColorWell(
    current: Int?,
    modifier: Modifier = Modifier.fillMaxWidth(),
    showNone: Boolean = false,
    onClear: (() -> Unit)? = null,
    palette: List<Int> = LocalInspectorPalette.current,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val borderColor = when {
        open || showFocus -> DesktopTheme.accent
        hovered -> DesktopTheme.inspectorWellHoverBorder
        else -> Color.Transparent
    }
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(INSPECTOR_WELL_HEIGHT)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
                .border(1.dp, borderColor, DesktopTheme.controlShape)
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                ) {
                    if (open) open = false
                    else if (guard.mayOpen(Unit)) open = true
                }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ColourChipSquare(current)
            Text(
                text = inspectorColourLabel(current),
                color = if (current == null) DesktopTheme.inkMuted else DesktopTheme.ink,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (open) {
            InspectorPalettePopover(
                current = current,
                showNone = showNone,
                onClear = onClear?.let { clear -> { clear(); open = false } },
                palette = palette,
                lineStyle = null,
                onPickLineStyle = null,
                onPick = { picked -> onPick(picked); open = false },
                onDismiss = { guard.closed(Unit); open = false },
            )
        }
    }
}

/** Compact circular colour dot trigger for plot equation rows with colour + line-style popover. */
@Composable
internal fun InspectorEquationDot(
    colour: Int,
    lineStyle: LineStyle? = null,
    onPickLineStyle: ((LineStyle) -> Unit)? = null,
    onPickColour: (Int) -> Unit,
    onOpen: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (hovered || open) DesktopTheme.hoverSlot else Color.Transparent, CircleShape)
                .border(1.dp, if (showFocus || open) DesktopTheme.accent else Color.Transparent, CircleShape)
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                ) {
                    onOpen()
                    if (open) open = false
                    else if (guard.mayOpen(Unit)) open = true
                }
                .semantics { contentDescription = "Curve colour" },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(11.dp)
                    .background(Color(colour), CircleShape)
                    .border(1.dp, DesktopTheme.ink.copy(alpha = 0.28f), CircleShape),
            )
        }
        if (open) {
            InspectorPalettePopover(
                current = colour,
                showNone = false,
                onClear = null,
                palette = LocalInspectorPalette.current,
                lineStyle = lineStyle,
                onPickLineStyle = onPickLineStyle,
                onPick = { picked -> onPickColour(picked); open = false },
                onDismiss = { guard.closed(Unit); open = false },
            )
        }
    }
}

@Composable
internal fun InspectorPalettePopover(
    current: Int?,
    showNone: Boolean,
    onClear: (() -> Unit)?,
    palette: List<Int>,
    lineStyle: LineStyle?,
    onPickLineStyle: ((LineStyle) -> Unit)?,
    onCustom: (() -> Unit)? = null,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val dropPx = with(LocalDensity.current) { (INSPECTOR_WELL_HEIGHT + 4.dp).roundToPx() }
    val provider = remember(dropPx) { ClampedDropdownBelowProvider(dropPx) }
    GlassPopup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = FloatingSurface,
    ) {
        Column(
            Modifier
                .glassSurface()
                .width(204.dp)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ColourRow(
                current = current,
                showNone = showNone,
                onClear = onClear,
                palette = palette,
                onCustom = onCustom,
                onPick = onPick,
            )
            if (lineStyle != null && onPickLineStyle != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.seam))
                val choices = listOf(LineStyle.PLAIN, LineStyle.DASHED, LineStyle.DOTTED)
                InspectorTonalSegment(
                    options = choices,
                    selected = if (lineStyle in choices) lineStyle else LineStyle.PLAIN,
                    optionLabel = {
                        when (it) {
                            LineStyle.PLAIN -> "Solid"
                            LineStyle.DASHED -> "Dashed"
                            LineStyle.DOTTED -> "Dotted"
                            LineStyle.DASH_DOT -> "Dash-dot"
                        }
                    },
                    compact = true,
                    onSelect = { onPickLineStyle(it); onDismiss() },
                )
            }
        }
    }
}

/** Compact 26×26 dp swatch trigger (no stretched dark well) opening the user's palette popover. */
@Composable
internal fun InspectorCompactColorTrigger(
    current: Int,
    palette: List<Int> = LocalInspectorPalette.current,
    onCustom: (() -> Unit)? = null,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val borderColor = when {
        open || showFocus -> DesktopTheme.accent
        hovered -> DesktopTheme.inspectorWellHoverBorder
        else -> DesktopTheme.border
    }
    Box {
        Box(
            Modifier
                .size(INSPECTOR_WELL_HEIGHT)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered) DesktopTheme.hoverSlot else DesktopTheme.control, DesktopTheme.controlShape)
                .border(1.dp, borderColor, DesktopTheme.controlShape)
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(interactionSource = interactions, indication = null, role = Role.Button) {
                    if (open) open = false else if (guard.mayOpen(Unit)) open = true
                }
                .semantics { contentDescription = "Formula ink colour: ${inspectorColourLabel(current)}" },
            contentAlignment = Alignment.Center,
        ) {
            ColourChipSquare(current)
        }
        if (open) {
            InspectorPalettePopover(
                current = current,
                showNone = false,
                onClear = null,
                palette = palette,
                lineStyle = null,
                onPickLineStyle = null,
                onCustom = onCustom?.let { openCustom -> { open = false; openCustom() } },
                onPick = { picked -> onPick(picked); open = false },
                onDismiss = { guard.closed(Unit); open = false },
            )
        }
    }
}

@Composable
private fun ColourChipSquare(colour: Int?) {
    val danger = DesktopTheme.danger
    if (colour == null) {
        Box(
            Modifier
                .size(13.dp)
                .clip(DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
        ) {
            Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                drawLine(danger, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.4.dp.toPx())
            }
        }
    } else {
        Box(
            Modifier
                .size(13.dp)
                .background(Color(colour), DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.ink.copy(alpha = 0.28f), DesktopTheme.controlShape),
        )
    }
}

/**
 * The palette, as a row of keyboard-focusable 20 dp square swatches with a double-separation
 * selection ring and optional leading `None` swatch for clearable fills.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColourRow(
    current: Int? = null,
    showNone: Boolean = false,
    onClear: (() -> Unit)? = null,
    palette: List<Int> = LocalInspectorPalette.current,
    onCustom: (() -> Unit)? = null,
    onPick: (Int) -> Unit,
) {
    val answer = rememberUpdatedState(onPick)
    val clearAction = rememberUpdatedState(onClear)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space1 + 2.dp),
        verticalArrangement = Arrangement.spacedBy(DesktopSpacing.space1 + 2.dp),
    ) {
        if (showNone && onClear != null) {
            NoneSwatch(selected = current == null) { clearAction.value?.invoke() }
        }
        for (colour in palette) {
            val picked = current != null && (colour or 0xFF000000.toInt()) == current
            PaletteSwatch(colour = colour, picked = picked) { answer.value(colour) }
        }
        if (onCustom != null) {
            CustomAddSwatch(onClick = onCustom)
        }
    }
}

@Composable
private fun CustomAddSwatch(onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box(
        Modifier
            .size(COLOUR_SWATCH_SIZE)
            .clip(DesktopTheme.controlShape)
            .background(if (hovered) DesktopTheme.hoverSlot else DesktopTheme.control, DesktopTheme.controlShape)
            .border(1.dp, if (hovered) DesktopTheme.inkMuted else DesktopTheme.borderStrong.copy(alpha = 0.6f), DesktopTheme.controlShape)
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Pick custom colour" },
        contentAlignment = Alignment.Center,
    ) {
        Text("+", color = DesktopTheme.ink, style = DesktopTheme.label)
    }
}

@Composable
private fun PaletteSwatch(colour: Int, picked: Boolean, onClick: () -> Unit) {
    val interactions = remember(colour) { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember(colour) { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember(colour) { Any() }
    val hex = remember(colour) { String.format(java.util.Locale.ROOT, "#%06X", colour and 0xFFFFFF) }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box {
        Box(
            Modifier
                .size(COLOUR_SWATCH_SIZE)
                .then(
                    if (picked || showFocus) {
                        Modifier
                            .border(2.dp, DesktopTheme.accent, DesktopTheme.controlShape)
                            .padding(2.dp)
                            .background(Color(colour), DesktopTheme.controlShape)
                    } else {
                        Modifier
                            .background(Color(colour), DesktopTheme.controlShape)
                            .border(
                                width = 1.dp,
                                color = if (hovered || pressed) DesktopTheme.inkMuted else DesktopTheme.borderStrong.copy(alpha = 0.6f),
                                shape = DesktopTheme.controlShape,
                            )
                    },
                )
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = "Colour $hex" },
        )
        DesktopTooltip(label = hex, visible = hovered)
    }
}

@Composable
private fun NoneSwatch(selected: Boolean, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val danger = DesktopTheme.danger
    Box {
        Box(
            Modifier
                .size(COLOUR_SWATCH_SIZE)
                .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
                .border(
                    width = if (selected || showFocus) 2.dp else 1.dp,
                    color = when {
                        selected || showFocus -> DesktopTheme.accent
                        hovered || pressed -> DesktopTheme.inkMuted
                        else -> DesktopTheme.borderStrong
                    },
                    shape = DesktopTheme.controlShape,
                )
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = "No fill" },
        ) {
            Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                drawLine(
                    color = danger,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
        DesktopTooltip(label = "No fill", visible = hovered)
    }
}

private const val COLOUR_SWATCHES = 8
private val COLOUR_SWATCH_SIZE = 20.dp
