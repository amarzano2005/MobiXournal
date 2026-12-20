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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.bandClosingEdge
import com.mobixournal.ui.theme.rememberChromeColor
import com.mobixournal.ui.theme.rememberGlassSurfaceColor
import kotlin.math.roundToInt

/**
 * Workspace-aligned split tab strip seated directly above both split canvases inside the monolithic
 * header/rail slab, reusing the full-view [TabStrip] chip language with zero recomposition per
 * animation frame.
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
    val density = LocalDensity.current
    val latestProgress by rememberUpdatedState(splitProgressProvider)
    var rowWidthPx by remember { mutableFloatStateOf(1f) }
    val handlePx = with(density) { SPLIT_HANDLE_WIDTH.toPx() }
    val tabBarHeightPx = with(density) { SPLIT_TAB_BAR_HEIGHT.toPx() }
    val fullHeightPx = tabBarHeightPx.roundToInt().coerceAtLeast(1)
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
            .clipToBounds()
            .background(slabColor)
            .bandClosingEdge(alphaProvider = splitProgressProvider)
            .blockCanvasPointers()
            .onSizeChanged { if (it.width > 0) rowWidthPx = it.width.toFloat() }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = fullHeightPx, maxHeight = fullHeightPx))
                val p = latestProgress().coerceIn(0f, 1f)
                val clipH = (tabBarHeightPx * p).roundToInt().coerceIn(0, fullHeightPx)
                layout(placeable.width, clipH) { placeable.placeRelative(0, clipH - fullHeightPx) }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SPLIT_TAB_BAR_HEIGHT),
        ) {
            TabStrip(
                state = tabs[0],
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(firstDp)
                    .fillMaxHeight()
                    .padding(start = TAB_STRIP_LEAD_IN)
                    .graphicsLayer {
                        val p = latestProgress().coerceIn(0f, 1f)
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
                        val p = latestProgress().coerceIn(0f, 1f)
                        translationX = (1f - p) * overlaySpanPx
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(SPLIT_HANDLE_WIDTH).fillMaxHeight())
                TabStrip(
                    state = tabs[1],
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = TAB_STRIP_LEAD_IN),
                )
            }
        }
    }
}
