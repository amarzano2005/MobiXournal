package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.bandClosingEdge
import com.mobixournal.ui.theme.rememberChromeColor
import com.mobixournal.ui.theme.rememberGlassSurfaceColor

/**
 * Borderless workspace-aligned split tab strip seated directly above both split canvases inside
 * the monolithic header/rail slab (zero top, side, or center divider rules; soft closing-edge fade).
 *
 * Uses the exact same [splitPaneSpans] width calculation as [SplitLayout] across the usable
 * workspace width so Pane 0's and Pane 1's tabs stay pixel-aligned with their canvases even when
 * the navigation sidebar opens. Pane 1's tab strip slides horizontally in lockstep with
 * [splitProgressProvider] while Pane 0's fades in gently.
 */
@Composable
internal fun SplitTabRow(
    tabs: List<TabsUiState>,
    fraction: Float,
    splitProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    if (tabs.size < 2) return
    val p = splitProgressProvider().coerceIn(0f, 1f)
    val density = LocalDensity.current
    var rowWidthPx by remember { mutableFloatStateOf(1f) }
    val handlePx = with(density) { SPLIT_HANDLE_WIDTH.toPx() }
    val (firstPx, secondPx) = splitPaneSpans(
        totalSpan = rowWidthPx.coerceAtLeast(handlePx + 2f),
        fraction = fraction,
        handleSpan = handlePx,
    )
    val firstDp = with(density) { firstPx.toDp() }
    val secondDp = with(density) { secondPx.toDp() }
    val overlaySpanPx = secondPx + handlePx
    val slideInYPx = with(density) { 8.dp.toPx() }
    val slabColor = rememberGlassSurfaceColor().compositeOver(rememberChromeColor())

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(SPLIT_TAB_BAR_HEIGHT * p)
            .clipToBounds()
            .background(slabColor)
            .bandClosingEdge(alpha = p)
            .blockCanvasPointers()
            .onSizeChanged { if (it.width > 0) rowWidthPx = it.width.toFloat() },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(SPLIT_TAB_BAR_HEIGHT),
        ) {
            TabStrip(
                state = tabs[0],
                borderless = true,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(firstDp)
                    .fillMaxHeight()
                    .padding(start = TAB_STRIP_LEAD_IN)
                    .graphicsLayer {
                        alpha = ((p - 0.18f) / 0.65f).coerceIn(0f, 1f)
                        translationY = -(1f - p) * slideInYPx
                    },
            )
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(SPLIT_HANDLE_WIDTH + secondDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = (1f - p) * overlaySpanPx
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(SPLIT_HANDLE_WIDTH).fillMaxHeight())
                TabStrip(
                    state = tabs[1],
                    borderless = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = TAB_STRIP_LEAD_IN),
                )
            }
        }
    }
}
