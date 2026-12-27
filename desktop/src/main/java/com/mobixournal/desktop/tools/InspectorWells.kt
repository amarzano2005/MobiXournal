package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys
import java.awt.Cursor
import kotlin.math.round

/** Quiet borderless tonal container: transparent border at rest, subtle hover ring, accent on focus. */
@Composable
internal fun InspectorWell(
    modifier: Modifier = Modifier,
    height: Dp = INSPECTOR_WELL_HEIGHT,
    focused: Boolean = false,
    hovered: Boolean = false,
    horizontalPadding: Dp = 8.dp,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val borderColor = when {
        focused -> DesktopTheme.accent
        hovered -> DesktopTheme.inspectorWellHoverBorder
        else -> Color.Transparent
    }
    Box(
        modifier
            .height(height)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .border(1.dp, borderColor, DesktopTheme.controlShape)
            .padding(horizontal = horizontalPadding),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** Quiet borderless numeric input with scrubbable muted prefix (`ew-resize`) and right-aligned value. */
@Composable
internal fun InspectorNumericWell(
    prefix: String,
    value: Double,
    modifier: Modifier = Modifier.fillMaxWidth(),
    suffix: String? = null,
    step: Double = 1.0,
    min: Double = Double.NEGATIVE_INFINITY,
    max: Double = Double.POSITIVE_INFINITY,
    onCommit: (Double) -> Unit,
) {
    var text by remember(value) { mutableStateOf(formatNumber(value)) }
    var focused by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }

    fun commitText() {
        val parsed = parseNumber(text)
        if (parsed != null) {
            val clamped = parsed.coerceIn(min, max)
            text = formatNumber(clamped)
            onCommit(clamped)
        } else {
            text = formatNumber(value)
        }
    }

    InspectorWell(modifier = modifier, focused = focused, hovered = hovered) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            ScrubPrefix(prefix = prefix, startValue = value, step = step, min = min, max = max) { next ->
                text = formatNumber(next)
                onCommit(next)
            }
            BasicTextField(
                value = text,
                onValueChange = { entered ->
                    if (entered.isEmpty() || entered == "-" || entered == "." || parseNumber(entered) != null) {
                        text = entered
                    }
                },
                singleLine = true,
                interactionSource = interactions,
                textStyle = DesktopTheme.field.copy(color = DesktopTheme.ink, textAlign = TextAlign.End),
                cursorBrush = SolidColor(DesktopTheme.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commitText() }),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focus ->
                        val had = focused
                        focused = focus.isFocused
                        WindowKeys.focusField(owner, focus.isFocused)
                        if (had && !focus.isFocused) commitText()
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                            text = formatNumber(value)
                            true
                        } else false
                    },
            )
            if (!suffix.isNullOrEmpty()) {
                Text(suffix, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
            }
        }
    }
}

/** Quiet borderless draft numeric input for pending placements (writes live as typed/scrubbed). */
@Composable
internal fun InspectorDraftNumericWell(
    prefix: String,
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    suffix: String? = null,
    step: Double = 1.0,
    onDraft: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }
    val parsedNow = parseNumber(value) ?: 0.0

    InspectorWell(modifier = modifier, focused = focused, hovered = hovered) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            ScrubPrefix(prefix, parsedNow, step, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY) { next ->
                onDraft(formatNumber(next))
            }
            BasicTextField(
                value = value,
                onValueChange = { entered ->
                    if (entered.isEmpty() || entered == "-" || entered == "." || parseNumber(entered) != null) {
                        onDraft(entered)
                    }
                },
                singleLine = true,
                interactionSource = interactions,
                textStyle = DesktopTheme.field.copy(color = DesktopTheme.ink, textAlign = TextAlign.End),
                cursorBrush = SolidColor(DesktopTheme.accent),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focus ->
                        focused = focus.isFocused
                        WindowKeys.focusField(owner, focus.isFocused)
                    },
            )
            if (!suffix.isNullOrEmpty()) {
                Text(suffix, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ScrubPrefix(
    prefix: String,
    startValue: Double,
    step: Double,
    min: Double,
    max: Double,
    onScrub: (Double) -> Unit,
) {
    var latest by remember(startValue) { mutableStateOf(startValue) }
    var accum by remember { mutableStateOf(0f) }
    Box(
        Modifier
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
            .pointerInput(step, min, max) {
                detectHorizontalDragGestures(
                    onDragStart = { accum = 0f },
                ) { change, dragAmount ->
                    change.consume()
                    accum += dragAmount
                    val ticks = (accum / 6f).toInt()
                    if (ticks != 0) {
                        accum -= ticks * 6f
                        val next = round((latest + ticks * step) * 100.0) / 100.0
                        latest = next.coerceIn(min, max)
                        onScrub(latest)
                    }
                }
            },
    ) {
        Text(
            text = prefix,
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
        )
    }
}

/** Quiet borderless text input (single-line `26 dp` or top-aligned `76 dp` multiline). */
@Composable
internal fun InspectorTextWell(
    value: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    prefix: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    multiline: Boolean = false,
    monospace: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
    placeholder: String = "",
    onDraft: (String) -> Unit = {},
    onFocused: () -> Unit = {},
    onCommit: (String) -> Unit = {},
) {
    var text by remember(value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }
    val baseStyle = DesktopTheme.field.copy(
        color = DesktopTheme.ink,
        textAlign = textAlign,
        fontFamily = if (monospace) FontFamily.Monospace else DesktopTheme.field.fontFamily,
    )

    InspectorWell(
        modifier = modifier,
        height = if (multiline) 76.dp else INSPECTOR_WELL_HEIGHT,
        focused = focused,
        hovered = hovered,
        contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxWidth().then(if (multiline) Modifier.fillMaxHeight().padding(vertical = 6.dp) else Modifier),
            verticalAlignment = if (multiline) Alignment.Top else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            leading?.invoke()
            if (!prefix.isNullOrEmpty()) {
                Text(prefix, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
            }
            Box(Modifier.weight(1f).then(if (multiline) Modifier.fillMaxHeight() else Modifier)) {
                if (text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, color = DesktopTheme.inkMuted, style = baseStyle, maxLines = 1)
                }
                BasicTextField(
                    value = text,
                    onValueChange = { entered ->
                        text = entered
                        onDraft(entered)
                    },
                    singleLine = !multiline,
                    interactionSource = interactions,
                    textStyle = baseStyle,
                    cursorBrush = SolidColor(DesktopTheme.accent),
                    keyboardOptions = KeyboardOptions(imeAction = if (multiline) ImeAction.Default else ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (!multiline) onCommit(text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (multiline) Modifier.fillMaxHeight() else Modifier)
                        .then(if (placeholder.isNotEmpty()) Modifier.semantics { contentDescription = placeholder } else Modifier)
                        .onFocusChanged { focus ->
                            val had = focused
                            focused = focus.isFocused
                            WindowKeys.focusField(owner, focus.isFocused)
                            if (focus.isFocused && !had) onFocused()
                            if (had && !focus.isFocused) onCommit(text)
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                text = value
                                onDraft(value)
                                true
                            } else false
                        },
                )
            }
            trailing?.invoke()
        }
    }
}

/** Quiet borderless dropdown well opening a universal A1 `GlassPopup` list menu. */
@Composable
internal fun <T> InspectorSelectWell(
    prefix: String,
    options: List<T>,
    picked: T,
    optionLabel: (T) -> String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val guard = remember { DismissGuard() }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val dropPx = with(LocalDensity.current) { (INSPECTOR_WELL_HEIGHT + 4.dp).roundToPx() }
    val provider = remember(dropPx) { ClampedDropdownBelowProvider(dropPx) }

    Box(modifier) {
        InspectorWell(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusNavigation(owner, it.isFocused)
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                ) {
                    if (open) open = false else if (guard.mayOpen(Unit)) open = true
                },
            focused = open || showFocus,
            hovered = hovered,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(prefix, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text(optionLabel(picked), color = DesktopTheme.ink, style = DesktopTheme.label, maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Canvas(Modifier.size(9.dp)) {
                    drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, DesktopTheme.inkMuted)
                }
            }
        }
        if (open) {
            GlassPopup(
                popupPositionProvider = provider,
                onDismissRequest = { guard.closed(Unit); open = false },
                properties = MenuSurface,
            ) {
                Column(
                    Modifier
                        .glassSurface()
                        .widthIn(min = 132.dp)
                        .padding(DesktopTheme.popupInset),
                ) {
                    options.forEach { option ->
                        val active = option == picked
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .clip(DesktopTheme.popupRowShape)
                                .hoverFill(DesktopTheme.popupRowShape)
                                .clickable(role = Role.Button) {
                                    onPick(option)
                                    open = false
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = optionLabel(option),
                                color = if (active) DesktopTheme.accent else DesktopTheme.ink,
                                style = DesktopTheme.label,
                                modifier = Modifier.weight(1f),
                            )
                            if (active) {
                                Canvas(Modifier.size(10.dp)) {
                                    drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Quiet tonal segmented switcher (`LaTeX | Typst`, `0° | 90° | 180° | 270°`, etc.). */
@Composable
internal fun <T> InspectorTonalSegment(
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    compact: Boolean = false,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier
            .height(if (compact) 22.dp else INSPECTOR_WELL_HEIGHT)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val active = option == selected
            val interactions = remember(option) { MutableInteractionSource() }
            val hovered by interactions.collectIsHoveredAsState()
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(DesktopTheme.controlShape)
                    .background(if (active) DesktopTheme.controlHover else Color.Transparent, DesktopTheme.controlShape)
                    .clickable(
                        interactionSource = interactions,
                        indication = null,
                        role = Role.Tab,
                    ) { onSelect(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = optionLabel(option),
                    color = if (active || hovered) DesktopTheme.ink else DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Quiet borderless `26 dp` tonal action button inside the calm inspector. */
@Composable
internal fun InspectorTonalButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val fill = when {
        !enabled -> DesktopTheme.inspectorWell
        destructive && (hovered || pressed) -> DesktopTheme.danger.copy(alpha = 0.16f)
        hovered || pressed -> DesktopTheme.controlHover
        else -> DesktopTheme.inspectorWell
    }
    val ink = when {
        !enabled -> DesktopTheme.inkMuted
        destructive && (hovered || pressed) -> DesktopTheme.danger
        else -> DesktopTheme.ink
    }
    Box(
        modifier
            .height(INSPECTOR_WELL_HEIGHT)
            .clip(DesktopTheme.controlShape)
            .background(fill, DesktopTheme.controlShape)
            .border(1.dp, if (showFocus) DesktopTheme.accent else Color.Transparent, DesktopTheme.controlShape)
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusControl(owner, it.isFocused)
            }
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, style = DesktopTheme.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
