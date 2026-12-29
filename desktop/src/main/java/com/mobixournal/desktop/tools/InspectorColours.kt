package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ColorPaletteSource
import com.mobixournal.design.ColorPickerRules
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.ink.DesktopColorPickerRequest
import com.mobixournal.desktop.ink.LocalDesktopColorPicker
import com.mobixournal.desktop.ink.LocalDesktopEyedropper
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.format.model.LineStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Active palette fed to inspector colour pickers from the shell's user pen palette. */
internal val LocalInspectorPalette = compositionLocalOf { PenPalette.COLORS }

/** Human-friendly label for a colour value (delegated to shared `mobix-core` rules). */
internal fun inspectorColourLabel(colour: Int?): String = ColorPickerRules.colorDisplayLabel(colour)

/** Quiet 26 dp tonal colour well (`[ chip  Name ]`) opening the unified A1 swatch popover. */
@Composable
internal fun InspectorColorWell(
    current: Int?,
    modifier: Modifier = Modifier.fillMaxWidth(),
    showNone: Boolean = false,
    onClear: (() -> Unit)? = null,
    palette: List<Int> = LocalInspectorPalette.current,
    spec: ColorSlotSpec = if (showNone) {
        ColorSlotSpec.SHAPE_FILL
    } else {
        ColorSlotSpec.PEN_INK
    },
    lineStyle: LineStyle? = null,
    onPickLineStyle: ((LineStyle) -> Unit)? = null,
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
    val displayLabel = if (spec.allowOpacity && current != null) {
        val pct = ((((current ushr 24) and 0xFF) / 255f) * 100f).roundToInt()
        "${inspectorColourLabel(current)} · $pct%"
    } else inspectorColourLabel(current)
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
                text = displayLabel,
                color = if (current == null) DesktopTheme.inkMuted else DesktopTheme.ink,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (open) {
            val stayOpen = spec.allowOpacity || lineStyle != null
            InspectorPalettePopover(
                current = current,
                showNone = showNone,
                onClear = onClear?.let { clear -> { clear(); open = false } },
                palette = palette,
                spec = spec,
                lineStyle = lineStyle,
                onPickLineStyle = onPickLineStyle,
                onPick = { picked ->
                    onPick(picked)
                    if (!stayOpen) open = false
                },
                onDismiss = { guard.closed(Unit); open = false },
            )
        }
    }
}

/** Compact circular colour dot trigger for plot equation rows with colour + 4-way line-style popover. */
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
            val stayOpen = lineStyle != null
            InspectorPalettePopover(
                current = colour,
                showNone = false,
                onClear = null,
                palette = LocalInspectorPalette.current,
                spec = ColorSlotSpec.STROKE_WITH_STYLE,
                lineStyle = lineStyle,
                onPickLineStyle = onPickLineStyle,
                onPick = { picked ->
                    onPickColour(picked)
                    if (!stayOpen) open = false
                },
                onDismiss = { guard.closed(Unit); open = false },
            )
        }
    }
}

/**
 * Canonical Desktop unified colour popover (`MobixColorPopover`):
 * header (`Your palette` + `#RRGGBB`), optional `None`, live user swatches (right-click edits),
 * **Eyedropper**, **`+` Custom** (via root [LocalDesktopColorPicker]), optional inline **Opacity**
 * slider, and optional 4-way **LineStyle** switcher.
 */
@Composable
internal fun InspectorPalettePopover(
    current: Int?,
    showNone: Boolean,
    onClear: (() -> Unit)?,
    palette: List<Int>,
    lineStyle: LineStyle? = null,
    onPickLineStyle: ((LineStyle) -> Unit)? = null,
    onCustom: (() -> Unit)? = null,
    spec: ColorSlotSpec = ColorSlotSpec.PEN_INK,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    showHeader: Boolean = true,
) {
    val dropPx = with(LocalDensity.current) { (INSPECTOR_WELL_HEIGHT + 4.dp).roundToPx() }
    val provider = remember(dropPx) { ClampedDropdownBelowProvider(dropPx) }
    val eyedropper = LocalDesktopEyedropper.current
    val colorPicker = LocalDesktopColorPicker.current
    val livePalette = colorPicker?.paletteFor(spec.paletteSource) ?: palette
    val hexReadout = if (current == null) "None" else String.format(Locale.ROOT, "#%06X", current and 0xFFFFFF)

    val customAction: (() -> Unit)? = when {
        onCustom != null -> onCustom
        colorPicker != null -> {
            {
                onDismiss()
                colorPicker.open(
                    DesktopColorPickerRequest(
                        title = "Pick colour",
                        initialArgb = current ?: PenPalette.BLACK,
                        spec = spec,
                        onApply = { picked, _ -> onPick(picked) },
                    ),
                )
            }
        }
        else -> null
    }
    val eyedropperAction: (() -> Unit)? = eyedropper?.let { state ->
        {
            onDismiss()
            state.start(onPicked = { sampled ->
                val result = if (spec.allowOpacity) {
                    val alpha = current?.let { (it ushr 24) and 0xFF }?.takeIf { it in 1..255 } ?: spec.defaultAlpha
                    ColorPickerRules.withAlphaByte(sampled, alpha)
                } else sampled
                onPick(result)
            })
        }
    }

    GlassPopup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = FloatingSurface,
    ) {
        InspectorPalettePopoverContent(
            current = current,
            hexReadout = hexReadout,
            showHeader = showHeader,
            showNone = showNone,
            onClear = onClear,
            palette = livePalette,
            spec = spec,
            lineStyle = lineStyle,
            onPickLineStyle = onPickLineStyle,
            onEyedropper = eyedropperAction,
            onCustom = customAction,
            onEditSwatch = colorPicker?.let { cp ->
                { idx ->
                    onDismiss()
                    cp.openEditSwatch(idx, spec.paletteSource)
                }
            },
            onPick = onPick,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun InspectorPalettePopoverContent(
    current: Int?,
    hexReadout: String,
    showHeader: Boolean,
    showNone: Boolean,
    onClear: (() -> Unit)?,
    palette: List<Int>,
    spec: ColorSlotSpec,
    lineStyle: LineStyle?,
    onPickLineStyle: ((LineStyle) -> Unit)?,
    onEyedropper: (() -> Unit)?,
    onCustom: (() -> Unit)?,
    onEditSwatch: ((Int) -> Unit)?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val activeAlpha = current?.let { (it ushr 24) and 0xFF }?.takeIf { it in 1..255 } ?: spec.defaultAlpha
    Column(Modifier.glassSurface().width(236.dp).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHeader) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Your palette", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                Text(hexReadout, color = DesktopTheme.inkSecondary, style = DesktopTheme.numeric)
            }
        }
        ColourRow(
            current = current?.let { it or 0xFF000000.toInt() },
            showNone = showNone,
            onClear = onClear,
            palette = palette,
            onEyedropper = onEyedropper,
            onCustom = onCustom,
            onEditSwatch = onEditSwatch,
            onPick = { picked ->
                val out = if (spec.allowOpacity) ColorPickerRules.withAlphaByte(picked, activeAlpha) else picked
                onPick(out)
            },
        )
        if (spec.allowOpacity) {
            InlineOpacitySlider(current ?: PenPalette.BLACK, activeAlpha, current != null) { nextAlpha ->
                current?.let { onPick(ColorPickerRules.withAlphaByte(it, nextAlpha)) }
            }
        }
        if (lineStyle != null && onPickLineStyle != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.seam))
            val choices = listOf(LineStyle.PLAIN, LineStyle.DASHED, LineStyle.DASH_DOT, LineStyle.DOTTED)
            InspectorTonalSegment(
                options = choices,
                selected = lineStyle,
                optionLabel = {
                    when (it) {
                        LineStyle.PLAIN -> "Solid"
                        LineStyle.DASHED -> "Dash"
                        LineStyle.DASH_DOT -> "Dot-d"
                        LineStyle.DOTTED -> "Dot"
                    }
                },
                compact = true,
                onSelect = { onPickLineStyle(it); if (!spec.allowOpacity) onDismiss() },
            )
        }
        val showDone = spec.allowOpacity || (lineStyle != null && onPickLineStyle != null)
        if (onEditSwatch != null || showDone) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (onEditSwatch != null) Text("Right-click swatch to edit", color = DesktopTheme.inkMuted, style = DesktopTheme.eyebrow, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                if (showDone) {
                    Spacer(Modifier.width(8.dp))
                    InspectorTonalButton("Done", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun InlineOpacitySlider(argb: Int, alphaByte: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val latestOnChange by rememberUpdatedState(onChange)
    val pct = if (enabled) ((alphaByte / 255f) * 100f).roundToInt().coerceIn(5, 100) else 0
    val base = Color(argb or 0xFF000000.toInt())
    val trackAlpha = if (enabled) 1f else 0.35f
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Opacity", color = DesktopTheme.inkMuted.copy(alpha = if (enabled) 1f else 0.55f), style = DesktopTheme.label)
        Canvas(
            Modifier.weight(1f).height(18.dp).pointerInput(enabled) {
                if (!enabled) return@pointerInput
                fun emitAt(x: Float) = latestOnChange(((x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 1f) * 255f).roundToInt())
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume(); emitAt(down.position.x)
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change != null && change.pressed) { change.consume(); emitAt(change.position.x) }
                    } while (event.changes.any { it.id == down.id && it.pressed })
                }
            },
        ) {
            val barH = 8.dp.toPx(); val top = (size.height - barH) / 2f; val corner = CornerRadius(barH / 2f, barH / 2f)
            drawRoundRect(Color(0xFF888888).copy(alpha = 0.22f * trackAlpha), Offset(0f, top), Size(size.width, barH), corner)
            drawRoundRect(Brush.horizontalGradient(listOf(base.copy(alpha = 0f), base.copy(alpha = trackAlpha))), Offset(0f, top), Size(size.width, barH), corner)
            drawRoundRect(DesktopTheme.hairline.copy(alpha = trackAlpha), Offset(0f, top), Size(size.width, barH), corner, Stroke(1.dp.toPx()))
            if (enabled) {
                val r = 6.dp.toPx(); val x = r + (alphaByte / 255f).coerceIn(0.05f, 1f) * (size.width - r * 2f).coerceAtLeast(1f)
                drawCircle(Color.White, r, Offset(x, size.height / 2f))
                drawCircle(Color.Black.copy(alpha = 0.55f), r, Offset(x, size.height / 2f), style = Stroke(1.dp.toPx()))
            }
        }
        Text(if (enabled) "$pct%" else "—", color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted.copy(alpha = 0.55f), style = DesktopTheme.numeric, modifier = Modifier.width(34.dp))
    }
}

/** Compact 26×26 dp swatch trigger opening the user's unified palette popover. */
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
        Box(Modifier.size(13.dp).clip(DesktopTheme.controlShape).border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)) {
            Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                drawLine(danger, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.4.dp.toPx())
            }
        }
    } else {
        Box(Modifier.size(13.dp).background(Color(colour), DesktopTheme.controlShape).border(1.dp, DesktopTheme.ink.copy(alpha = 0.28f), DesktopTheme.controlShape))
    }
}

/**
 * The palette as a wrapping row of 20 dp square swatches with optional leading `None`,
 * trailing **Eyedropper**, and trailing **`+` Custom**. Right-clicking any swatch edits it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColourRow(
    current: Int? = null,
    showNone: Boolean = false,
    onClear: (() -> Unit)? = null,
    palette: List<Int> = LocalInspectorPalette.current,
    onEyedropper: (() -> Unit)? = null,
    onCustom: (() -> Unit)? = null,
    onEditSwatch: ((Int) -> Unit)? = null,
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
        palette.forEachIndexed { index, colour ->
            val picked = current != null && (colour or 0xFF000000.toInt()) == (current or 0xFF000000.toInt())
            PaletteSwatch(
                colour = colour,
                picked = picked,
                onEdit = onEditSwatch?.let { edit -> { edit(index) } },
            ) { answer.value(colour) }
        }
        if (onEyedropper != null) {
            ActionGlyphSwatch(DesktopChromeGlyph.EYEDROPPER, "Pick colour from page", DesktopTheme.accent, onEyedropper)
        }
        if (onCustom != null) {
            ActionGlyphSwatch(DesktopChromeGlyph.ADD, "Pick custom colour", DesktopTheme.ink, onCustom)
        }
    }
}

@Composable
private fun ActionGlyphSwatch(
    glyph: DesktopChromeGlyph,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    Box(
        Modifier
            .size(COLOUR_SWATCH_SIZE)
            .clip(DesktopTheme.controlShape)
            .background(if (hovered) DesktopTheme.hoverSlot else DesktopTheme.control, DesktopTheme.controlShape)
            .border(1.dp, if (hovered) DesktopTheme.inkMuted else DesktopTheme.borderStrong.copy(alpha = 0.6f), DesktopTheme.controlShape)
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp)) { drawDesktopChromeGlyph(glyph, tint) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PaletteSwatch(
    colour: Int,
    picked: Boolean,
    onEdit: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interactions = remember(colour) { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember(colour) { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember(colour) { Any() }
    val hex = remember(colour) { String.format(Locale.ROOT, "#%06X", colour and 0xFFFFFF) }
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
                .then(
                    if (onEdit != null) {
                        Modifier.onPointerEvent(PointerEventType.Press) { event ->
                            if (event.buttons.isSecondaryPressed) {
                                event.changes.forEach { it.consume() }
                                onEdit()
                            }
                        }
                    } else Modifier,
                )
                .onFocusChanged { focused = it.isFocused; WindowKeys.focusControl(owner, it.isFocused) }
                .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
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
                .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "No fill" },
        ) {
            Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                drawLine(danger, Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.5.dp.toPx())
            }
        }
        DesktopTooltip(label = "No fill", visible = hovered)
    }
}

private val COLOUR_SWATCH_SIZE = 20.dp
