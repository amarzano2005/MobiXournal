package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys

/**
 * Classic GTK3 raised combo box with a scrollable, viewport-clamped dropdown, full keyboard
 * navigation, and isolated `Esc` dismissal (closing only the dropdown, never the parent dialog).
 */
@Composable
internal fun <T> DesktopComboBox(
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 28.dp,
    linked: Boolean = false,
    alignMenuEnd: Boolean = false,
    maxMenuHeight: Dp = 240.dp,
    minMenuWidth: Dp = 150.dp,
    maxMenuWidth: Dp = 340.dp,
) {
    var open by remember { mutableStateOf(false) }
    var anchorSize by remember { mutableStateOf(IntSize.Zero) }
    val guard = remember { DismissGuard() }
    val currentSelect = rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val labels = remember(options, optionLabel) { options.map(optionLabel) }
    val menuWidth = measureComboMenuWidth(labels, minMenuWidth, maxMenuWidth)
    val provider = remember(density, alignMenuEnd) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { 2.dp.roundToPx() },
            marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() },
            alignEnd = alignMenuEnd,
        )
    }

    Box(modifier) {
        DesktopComboTrigger(
            text = optionLabel(selected),
            open = open,
            enabled = enabled,
            height = height,
            linked = linked,
            onToggle = { if (enabled) open = !open && guard.mayOpen(Unit) },
            onStep = { delta ->
                if (enabled && options.isNotEmpty()) {
                    val idx = options.indexOf(selected).coerceAtLeast(0)
                    currentSelect.value(options[Math.floorMod(idx + delta, options.size)])
                }
            },
            onSize = { anchorSize = it },
        )
        if (open) {
            GlassPopup(
                popupPositionProvider = provider,
                onDismissRequest = {
                    guard.closed(Unit)
                    open = false
                },
                properties = MenuSurface,
            ) {
                val anchorDp = with(density) { anchorSize.width.toDp() }
                DesktopComboMenu(
                    options = options,
                    selected = selected,
                    optionLabel = optionLabel,
                    width = maxOf(menuWidth, anchorDp),
                    maxHeight = maxMenuHeight,
                    onPick = { opt ->
                        currentSelect.value(opt)
                        guard.closed(Unit)
                        open = false
                    },
                    onDismiss = {
                        guard.closed(Unit)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun DesktopComboTrigger(
    text: String,
    open: Boolean,
    enabled: Boolean,
    height: Dp,
    linked: Boolean,
    onToggle: () -> Unit,
    onStep: (Int) -> Unit,
    onSize: (IntSize) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }

    val fill = when {
        open || pressed -> DesktopTheme.controlPressed
        hovered && enabled -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    val showFocus = focused && keyboard && enabled
    val borderColor = if (showFocus) DesktopTheme.accent else DesktopTheme.border
    val showBevel = enabled && !open && !pressed
    val bevelColor = DesktopTheme.bevelHighlight
    val shapeMod = if (linked) {
        Modifier
            .background(fill)
            .drawBehind {
                if (showBevel) {
                    val stroke = 1.dp.toPx()
                    drawLine(bevelColor, Offset(0f, stroke / 2f), Offset(size.width, stroke / 2f), strokeWidth = stroke)
                }
            }
            .then(if (showFocus) Modifier.border(1.dp, DesktopTheme.accent) else Modifier)
    } else {
        Modifier
            .clip(DesktopTheme.controlShape)
            .background(fill, DesktopTheme.controlShape)
            .then(
                if (showBevel) {
                    Modifier.gtkBevelBorder(borderColor, bevelColor, DesktopTheme.controlRadius)
                } else {
                    Modifier.border(1.dp, borderColor, DesktopTheme.controlShape)
                },
            )
    }

    Row(
        Modifier
            .height(height)
            .onSizeChanged(onSize)
            .then(shapeMod)
            .focusable(enabled)
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusControl(owner, it.isFocused)
            }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> { onToggle(); true }
                    Key.DirectionUp, Key.DirectionLeft -> { onStep(-1); true }
                    Key.DirectionDown, Key.DirectionRight -> { onStep(1); true }
                    else -> false
                }
            }
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.DropdownList,
                onClick = onToggle,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .padding(
                start = if (linked) 7.dp else 10.dp,
                end = if (linked) 5.dp else 7.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = DesktopTheme.ink,
            style = if (height <= 24.dp) DesktopTheme.label else DesktopTheme.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(if (linked) 5.dp else 8.dp))
        Canvas(Modifier.size(if (linked) 10.dp else 12.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, DesktopTheme.inkSecondary)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun <T> DesktopComboMenu(
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    width: Dp,
    maxHeight: Dp = 240.dp,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    var highlighted by remember(options, selected) {
        mutableIntStateOf(options.indexOf(selected).coerceAtLeast(0))
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Box(
        Modifier
            .width(width)
            .heightIn(max = maxHeight)
            .glassSurface(fill = DesktopTheme.popupSurface, cornerRadius = DesktopTheme.popupRadius)
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> { onDismiss(); true }
                    Key.DirectionDown -> {
                        if (options.isNotEmpty()) highlighted = (highlighted + 1).coerceAtMost(options.lastIndex)
                        true
                    }
                    Key.DirectionUp -> {
                        if (options.isNotEmpty()) highlighted = (highlighted - 1).coerceAtLeast(0)
                        true
                    }
                    Key.MoveHome -> { highlighted = 0; true }
                    Key.MoveEnd -> { if (options.isNotEmpty()) highlighted = options.lastIndex; true }
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                        options.getOrNull(highlighted)?.let(onPick)
                        true
                    }
                    else -> false
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(DesktopTheme.popupInset),
        ) {
            options.forEachIndexed { index, option ->
                val chosen = option == selected
                val isHighlighted = index == highlighted
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = DesktopTheme.popupRowHeight)
                        .clip(DesktopTheme.popupRowShape)
                        .background(
                            if (isHighlighted) DesktopTheme.hoverSlot else Color.Transparent,
                            DesktopTheme.popupRowShape,
                        )
                        .onPointerEvent(PointerEventType.Enter) { highlighted = index }
                        .clickable { onPick(option) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(16.dp), contentAlignment = Alignment.CenterStart) {
                        if (chosen) Canvas(Modifier.size(12.dp)) {
                            drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent)
                        }
                    }
                    Text(
                        text = optionLabel(option),
                        color = if (chosen) DesktopTheme.accent else DesktopTheme.ink,
                        style = DesktopTheme.body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (scroll.maxValue > 0) {
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(scroll),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun measureComboMenuWidth(labels: List<String>, minWidth: Dp, maxWidth: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, density, minWidth, maxWidth) {
        val widest = labels.maxOfOrNull { measurer.measure(it, DesktopTheme.body).size.width } ?: 0
        (with(density) { widest.toDp() } + 40.dp + DesktopTheme.popupInset * 2).coerceIn(minWidth, maxWidth)
    }
}
