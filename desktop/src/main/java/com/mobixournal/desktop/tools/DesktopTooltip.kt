package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.mobixournal.desktop.settings.DesktopTheme
import kotlinx.coroutines.delay

/** Single dwell delay shared by every desktop tooltip (never stacked twice). */
internal const val DESKTOP_TOOLTIP_DELAY_MS: Long = 350L

/** Default pixel-safe gap between anchor bounds and tooltip popup. */
internal val DESKTOP_TOOLTIP_GAP: Dp = 6.dp

/** Screen edge safety margin when clamping popups and tooltips inside the window. */
internal val DESKTOP_POPUP_MARGIN: Dp = 6.dp

/**
 * Pure position calculator for DPI-safe, viewport-clamped popups and tooltips.
 *
 * Places the popup below [anchorBounds] by default, flips above when it would overflow the bottom
 * edge, and clamps horizontally into `[marginPx, windowSize.width - popupContentSize.width - marginPx]`.
 */
internal fun computeClampedPopupOffset(
    anchorBounds: IntRect,
    windowSize: IntSize,
    popupContentSize: IntSize,
    gapPx: Int,
    marginPx: Int,
    preferRight: Boolean = false,
): IntOffset {
    val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
    val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
    if (preferRight) {
        val rightX = anchorBounds.right + gapPx
        val x = if (rightX + popupContentSize.width + marginPx <= windowSize.width) {
            rightX
        } else {
            (anchorBounds.left - gapPx - popupContentSize.width).coerceAtLeast(marginPx)
        }
        val y = anchorBounds.top.coerceIn(marginPx, maxY)
        return IntOffset(x.coerceIn(marginPx, maxX), y)
    }
    val x = anchorBounds.left.coerceIn(marginPx, maxX)
    val belowY = anchorBounds.bottom + gapPx
    val aboveY = anchorBounds.top - gapPx - popupContentSize.height
    val y = when {
        belowY + popupContentSize.height + marginPx <= windowSize.height -> belowY
        aboveY >= marginPx -> aboveY
        else -> belowY.coerceIn(marginPx, maxY)
    }
    return IntOffset(x, y)
}

/** [PopupPositionProvider] delegating to [computeClampedPopupOffset]. */
internal class ClampedPopupPositionProvider(
    private val gapPx: Int,
    private val marginPx: Int,
    private val preferRight: Boolean = false,
    private val alignEnd: Boolean = false,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        if (alignEnd && !preferRight) {
            val base = computeClampedPopupOffset(
                anchorBounds = anchorBounds,
                windowSize = windowSize,
                popupContentSize = popupContentSize,
                gapPx = gapPx,
                marginPx = marginPx,
                preferRight = false,
            )
            val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
            val endX = (anchorBounds.right - popupContentSize.width).coerceIn(marginPx, maxX)
            return IntOffset(endX, base.y)
        }
        return computeClampedPopupOffset(
            anchorBounds = anchorBounds,
            windowSize = windowSize,
            popupContentSize = popupContentSize,
            gapPx = gapPx,
            marginPx = marginPx,
            preferRight = preferRight,
        )
    }
}

/**
 * Centralized Classic GTK3 desktop tooltip: owns the single 350 ms dwell timer and viewport-clamped
 * DPI-safe placement. Callers pass live [visible] (hover state) without adding their own delay.
 */
@Composable
internal fun DesktopTooltip(
    label: String,
    shortcut: String = "",
    visible: Boolean,
    gap: Dp = DESKTOP_TOOLTIP_GAP,
    preferRight: Boolean = false,
    immediate: Boolean = false,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible, label, shortcut, immediate) {
        if (!visible) {
            shown = false
        } else if (immediate) {
            shown = true
        } else {
            shown = false
            delay(DESKTOP_TOOLTIP_DELAY_MS)
            shown = true
        }
    }
    if (!shown) return
    val density = LocalDensity.current
    val provider = remember(density, gap, preferRight) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { gap.roundToPx() },
            marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() },
            preferRight = preferRight,
        )
    }
    Popup(popupPositionProvider = provider, properties = FloatingSurface) {
        TooltipPillBody(label = label, shortcut = shortcut)
    }
}

/** Static visual body of a desktop tooltip pill. */
@Composable
internal fun TooltipPillBody(label: String, shortcut: String = "") {
    Row(
        Modifier
            .background(DesktopTheme.popupSurface, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = DesktopTheme.ink, style = DesktopTheme.label)
        if (shortcut.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(shortcut, color = DesktopTheme.accent, style = DesktopTheme.numeric)
        }
    }
}

/** Convenience wrapper that tracks pointer hover and shows a [DesktopTooltip] after 350 ms. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopTooltipBox(
    tooltip: String,
    shortcut: String = "",
    modifier: Modifier = Modifier,
    preferRight: Boolean = false,
    content: @Composable () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Box(
        modifier
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false },
    ) {
        content()
        DesktopTooltip(label = tooltip, shortcut = shortcut, visible = hovered, preferRight = preferRight)
    }
}
