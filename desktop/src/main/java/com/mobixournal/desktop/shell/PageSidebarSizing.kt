package com.mobixournal.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.tools.hoverFill

internal val SIDEBAR_DEFAULT_WIDTH = 240.dp
internal val SIDEBAR_MIN_WIDTH = 180.dp
internal val SIDEBAR_MAX_WIDTH = 340.dp

/** Window-owned width state for the left navigation sidebar (never modifies document state). */
class SidebarSizing {
    var width by mutableStateOf(SIDEBAR_DEFAULT_WIDTH)
        private set

    fun resize(delta: Dp) {
        width = (width + delta).coerceIn(SIDEBAR_MIN_WIDTH, SIDEBAR_MAX_WIDTH)
    }

    fun reset() {
        width = SIDEBAR_DEFAULT_WIDTH
    }

    fun effective(available: Dp): Dp = minOf(width, (available * 0.45f).coerceAtLeast(0.dp))
}

/** Crisp 5 dp resize gutter on the sidebar's right edge with a single 1 dp hairline divider. */
@Composable
internal fun SidebarResizeHandle(sizing: SidebarSizing) {
    val density = LocalDensity.current
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    var dragging by remember { mutableStateOf(false) }
    val focusOwner = remember { Any() }
    DisposableEffect(focusOwner) { onDispose { WindowKeys.focusControl(focusOwner, false) } }
    Box(
        Modifier
            .width(5.dp)
            .fillMaxHeight()
            .background(DesktopTheme.sidebarBand)
            .hoverFill(DesktopTheme.controlShape)
            .drawBehind {
                val stroke = if (showFocus || dragging) 2.dp.toPx() else 1.dp.toPx()
                val x = size.width - stroke / 2f
                drawLine(
                    color = if (showFocus || dragging) DesktopTheme.accent else DesktopTheme.hairline,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = stroke,
                )
            }
            .semantics { contentDescription = "Resize sidebar. Left and Right adjust width; Home resets." }
            .pointerHoverIcon(PointerIcon(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.E_RESIZE_CURSOR)))
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusNavigation(focusOwner, focused)
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                    Key.DirectionRight -> { sizing.resize(16.dp); true }
                    Key.DirectionLeft -> { sizing.resize((-16).dp); true }
                    Key.Home, Key.MoveHome -> { sizing.reset(); true }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(sizing, density) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, delta ->
                    change.consume()
                    sizing.resize(with(density) { delta.toDp() })
                }
            },
    )
}
