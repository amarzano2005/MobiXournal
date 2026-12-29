package com.mobixournal.desktop.settings

import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.ClampedPopupPositionProvider
import com.mobixournal.desktop.tools.DESKTOP_POPUP_MARGIN
import com.mobixournal.desktop.tools.DesktopComboMenu
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.gtkBevelBorder
import com.mobixournal.desktop.tools.hoverFill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Settings row backed by the Classic GTK3 scrollable, viewport-clamped combo box. */
@Composable
internal fun <T> SettingsSelect(
    label: String,
    note: String? = null,
    options: List<T>,
    picked: T,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit,
) {
    SettingsRow(label = label, note = note) {
        SettingsChoiceChip(options = options, picked = picked, optionLabel = optionLabel, onPick = onPick)
    }
}

/**
 * Raised GTK3 choice control opening a scrollable, keyboard-navigable dropdown whose `Esc` key
 * closes only the dropdown without dismissing the parent Settings window.
 */
@Composable
internal fun <T> SettingsChoiceChip(
    options: List<T>,
    picked: T,
    optionLabel: (T) -> String,
    enabled: Boolean = true,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(IntSize.Zero) }
    val guard = remember { DismissGuard() }
    val pick = rememberUpdatedState(onPick)
    val density = LocalDensity.current
    val menuWidth = selectMenuWidth(options.map(optionLabel))
    val provider = remember(density) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { DesktopTheme.popupInset.roundToPx() },
            marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() },
            alignEnd = true,
        )
    }
    Box {
        SettingsSelectCapsule(
            text = optionLabel(picked),
            open = open && enabled,
            enabled = enabled,
            onToggle = { if (enabled) open = !open && guard.mayOpen(Unit) },
            onStep = { delta -> if (enabled) pick.value(nextChoice(options, picked, delta)) },
            onSize = { anchor = it },
        )
        if (open && enabled) {
            GlassPopup(
                popupPositionProvider = provider,
                onDismissRequest = {
                    guard.closed(Unit)
                    open = false
                },
                properties = MenuSurface,
            ) {
                val anchorDp = with(density) { anchor.width.toDp() }
                DesktopComboMenu(
                    options = options,
                    selected = picked,
                    optionLabel = optionLabel,
                    width = maxOf(menuWidth, anchorDp),
                    onPick = { option ->
                        pick.value(option)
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
private fun SettingsSelectCapsule(
    text: String,
    open: Boolean,
    enabled: Boolean = true,
    onToggle: () -> Unit,
    onStep: (Int) -> Unit,
    onSize: (IntSize) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusNavigation(owner, false) } }
    val fill = when {
        !enabled -> DesktopTheme.control.copy(alpha = 0.45f)
        open || pressed -> DesktopTheme.controlPressed
        hovered -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    val borderColor = if (focused && keyboard && enabled) DesktopTheme.accent else DesktopTheme.border
    Row(
        Modifier
            .height(SettingsMetrics.CONTROL_HEIGHT)
            .onSizeChanged(onSize)
            .alpha(if (enabled) 1f else 0.6f)
            .clip(DesktopTheme.controlShape)
            .background(fill, DesktopTheme.controlShape)
            .then(
                if (!open && !pressed) {
                    Modifier.gtkBevelBorder(borderColor, DesktopTheme.bevelHighlight, DesktopTheme.controlRadius)
                } else {
                    Modifier.border(1.dp, borderColor, DesktopTheme.controlShape)
                },
            )
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusNavigation(owner, enabled && it.isFocused)
            }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> { onToggle(); true }
                    Key.DirectionLeft, Key.DirectionUp -> { onStep(-1); true }
                    Key.DirectionRight, Key.DirectionDown -> { onStep(1); true }
                    else -> false
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactions,
                indication = null,
                role = Role.DropdownList,
                onClick = onToggle,
            )
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = DesktopTheme.ink,
            style = DesktopTheme.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(6.dp))
        Canvas(Modifier.size(12.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, DesktopTheme.inkSecondary)
        }
    }
}

/** Opaque dropdown menu body kept public for direct pixel coverage tests (`DesktopPopupMaterialTest`). */
@Composable
internal fun <T> SettingsSelectMenu(
    options: List<T>,
    picked: T,
    optionLabel: (T) -> String,
    width: Dp,
    onPick: (T) -> Unit,
) {
    Column(
        Modifier
            .width(width)
            .glassSurface(fill = DesktopTheme.popupSurface)
            .padding(DesktopTheme.popupInset),
    ) {
        for (option in options) {
            val chosen = option == picked
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = DesktopTheme.popupRowHeight)
                    .hoverFill(DesktopTheme.popupRowShape, base = Color.Transparent)
                    .pointerInput(option) { detectTapGestures { onPick(option) } }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(16.dp), contentAlignment = Alignment.CenterStart) {
                    if (chosen) Canvas(Modifier.size(12.dp)) {
                        drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent)
                    }
                }
                Text(
                    optionLabel(option),
                    color = if (chosen) DesktopTheme.accent else DesktopTheme.ink,
                    style = DesktopTheme.body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun selectMenuWidth(labels: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(labels, density) {
        val widest = labels.maxOfOrNull { measurer.measure(it, DesktopTheme.body).size.width } ?: 0
        selectMenuWidthFor(with(density) { widest.toDp() })
    }
}

internal fun selectMenuWidthFor(widest: Dp): Dp =
    (widest + 16.dp + SELECT_ROW_INSET * 2 + SELECT_MENU_AIR * 2).coerceIn(SELECT_MIN_WIDTH, SELECT_MAX_WIDTH)

internal fun <T> nextChoice(options: List<T>, picked: T, delta: Int): T {
    val index = options.indexOf(picked)
    if (options.isEmpty()) return picked
    if (index < 0) return options.first()
    val next = Math.floorMod(index + delta, options.size)
    return options[next]
}

private val SELECT_ROW_INSET = 8.dp
private val SELECT_MENU_AIR = DesktopTheme.popupInset
private val SELECT_MIN_WIDTH = 150.dp
private val SELECT_MAX_WIDTH = 340.dp
