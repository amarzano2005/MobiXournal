package com.mobixournal.desktop.tools

import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.design.PenPalette

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Active palette fed to inspector colour pickers from the shell's user pen palette. */
internal val LocalInspectorPalette = compositionLocalOf { PenPalette.COLORS.take(COLOUR_SWATCHES) }

/**
 * The palette, as a row of keyboard-focusable 22 dp square swatches with a double-separation
 * selection ring and optional leading `None` swatch for clearable fills.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ColourRow(
    current: Int? = null,
    showNone: Boolean = false,
    onClear: (() -> Unit)? = null,
    palette: List<Int> = LocalInspectorPalette.current,
    onPick: (Int) -> Unit,
) {
    val answer = rememberUpdatedState(onPick)
    val clearAction = rememberUpdatedState(onClear)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
        verticalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
    ) {
        if (showNone && onClear != null) {
            NoneSwatch(selected = current == null) { clearAction.value?.invoke() }
        }
        for (colour in palette) {
            val picked = current != null && (colour or 0xFF000000.toInt()) == current
            PaletteSwatch(colour = colour, picked = picked) { answer.value(colour) }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PaletteSwatch(colour: Int, picked: Boolean, onClick: () -> Unit) {
    var hovered by remember(colour) { mutableStateOf(false) }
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
                                color = if (hovered) DesktopTheme.inkMuted else DesktopTheme.borderStrong,
                                shape = DesktopTheme.controlShape,
                            )
                    },
                )
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "Colour $hex" },
        )
        DesktopTooltip(label = hex, visible = hovered)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NoneSwatch(selected: Boolean, onClick: () -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val danger = DesktopTheme.danger
    Box {
        Box(
            Modifier
                .size(COLOUR_SWATCH_SIZE)
                .background(DesktopTheme.control, DesktopTheme.controlShape)
                .border(
                    width = if (selected || showFocus) 2.dp else 1.dp,
                    color = when {
                        selected || showFocus -> DesktopTheme.accent
                        hovered -> DesktopTheme.inkMuted
                        else -> DesktopTheme.borderStrong
                    },
                    shape = DesktopTheme.controlShape,
                )
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "No fill" },
        ) {
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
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
private val COLOUR_SWATCH_SIZE = 22.dp
