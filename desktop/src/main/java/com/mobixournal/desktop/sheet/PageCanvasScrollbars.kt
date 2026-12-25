package com.mobixournal.desktop.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.PageIndexScroll
import com.mobixournal.desktop.tools.pointerBarrier
import kotlin.math.roundToInt

/** Pure geometry of one canvas scrollbar thumb along its track. */
internal data class ScrollbarThumb(
    val startPx: Float,
    val lengthPx: Float,
    val trackLengthPx: Float,
    val range: ClosedFloatingPointRange<Float>,
)

/**
 * Computes the thumb position and length for one axis, or `null` when the content fits inside the
 * viewport (with [marginDp] on each side). Pure arithmetic, JVM-testable.
 */
internal fun scrollbarThumbMetrics(
    offset: Float,
    contentDp: Float,
    viewDp: Float,
    trackLengthPx: Float,
    minThumbPx: Float,
    marginDp: Float = PAGE_MARGIN_DP,
): ScrollbarThumb? {
    if (contentDp <= 0f || viewDp <= 0f || trackLengthPx <= 0f) return null
    val range = PageIndexScroll.range(contentDp, viewDp, marginDp)
    val span = range.endInclusive - range.start
    if (span <= 0.5f) return null
    val totalDp = contentDp + marginDp.coerceAtLeast(0f) * 2f
    val ratio = (viewDp / totalDp).coerceIn(0f, 1f)
    val thumbLen = (trackLengthPx * ratio).coerceIn(minThumbPx.coerceAtMost(trackLengthPx), trackLengthPx)
    val maxStart = (trackLengthPx - thumbLen).coerceAtLeast(0f)
    // At offset == range.endInclusive (top/left margin) thumb sits at 0; at range.start at maxStart.
    val fraction = ((range.endInclusive - offset) / span).coerceIn(0f, 1f)
    return ScrollbarThumb(
        startPx = maxStart * fraction,
        lengthPx = thumbLen,
        trackLengthPx = trackLengthPx,
        range = range,
    )
}

/** Maps a thumb drag delta in pixels back into the clamped viewport offset along that axis. */
internal fun offsetForThumbDelta(currentOffset: Float, deltaPx: Float, thumb: ScrollbarThumb): Float {
    val maxStart = (thumb.trackLengthPx - thumb.lengthPx).coerceAtLeast(1f)
    val span = thumb.range.endInclusive - thumb.range.start
    val nextOffset = currentOffset - (deltaPx / maxStart) * span
    return nextOffset.coerceIn(thumb.range.start, thumb.range.endInclusive)
}

/** Maps a click on the track (in pixels) to the viewport offset that centres the thumb there. */
internal fun offsetForTrackClick(clickPx: Float, thumb: ScrollbarThumb): Float {
    val maxStart = (thumb.trackLengthPx - thumb.lengthPx).coerceAtLeast(1f)
    val targetStart = (clickPx - thumb.lengthPx / 2f).coerceIn(0f, maxStart)
    val span = thumb.range.endInclusive - thumb.range.start
    return (thumb.range.endInclusive - (targetStart / maxStart) * span)
        .coerceIn(thumb.range.start, thumb.range.endInclusive)
}

private val SCROLLBAR_TRACK_SIZE = 10.dp
private val SCROLLBAR_THUMB_SIZE = 6.dp
private val SCROLLBAR_MIN_THUMB = 28.dp

/**
 * Slim Classic GTK3 vertical and horizontal canvas scrollbars, mounted only when the zoomed page
 * (plus [marginDp] breathing room) exceeds the viewport.
 */
@Composable
internal fun BoxScope.CanvasScrollbars(
    sheet: SheetLayout,
    onViewport: (Viewport) -> Unit,
    marginDp: Float = PAGE_MARGIN_DP,
) {
    val contentW = sheet.pageW * sheet.zoom
    val contentH = sheet.pageH * sheet.zoom
    val showV = contentH + marginDp * 2f > sheet.viewH + 0.5f
    val showH = contentW + marginDp * 2f > sheet.viewW + 0.5f
    if (!showV && !showH) return
    val currentSheet by rememberUpdatedState(sheet)
    val currentOnViewport by rememberUpdatedState(onViewport)
    if (showV) {
        CanvasAxisScrollbar(
            vertical = true,
            contentDp = contentH,
            viewDp = sheet.viewH,
            offsetDp = sheet.viewport.offsetY,
            marginDp = marginDp,
            cornerInset = showH,
            onOffset = { nextY -> currentOnViewport(currentSheet.viewport.copy(offsetY = nextY)) },
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
    if (showH) {
        CanvasAxisScrollbar(
            vertical = false,
            contentDp = contentW,
            viewDp = sheet.viewW,
            offsetDp = sheet.viewport.offsetX,
            marginDp = marginDp,
            cornerInset = showV,
            onOffset = { nextX -> currentOnViewport(currentSheet.viewport.copy(offsetX = nextX)) },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CanvasAxisScrollbar(
    vertical: Boolean,
    contentDp: Float,
    viewDp: Float,
    offsetDp: Float,
    marginDp: Float,
    cornerInset: Boolean,
    onOffset: (Float) -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val minThumbPx = with(density) { SCROLLBAR_MIN_THUMB.toPx() }
    var trackLenPx by remember { mutableStateOf(0f) }
    var hovered by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val currentOffset by rememberUpdatedState(offsetDp)
    val currentOnOffset by rememberUpdatedState(onOffset)
    val thumb = scrollbarThumbMetrics(offsetDp, contentDp, viewDp, trackLenPx, minThumbPx, marginDp)
    val currentThumb by rememberUpdatedState(thumb)

    val trackColor = if (hovered || dragging) DesktopTheme.bandAlt.copy(alpha = 0.55f) else Color.Transparent
    val thumbColor = when {
        dragging -> DesktopTheme.inkSecondary
        hovered -> DesktopTheme.inkMuted
        else -> DesktopTheme.inkMuted.copy(alpha = 0.65f)
    }
    val sizeMod = if (vertical) {
        Modifier
            .fillMaxHeight()
            .width(SCROLLBAR_TRACK_SIZE)
            .padding(bottom = if (cornerInset) SCROLLBAR_TRACK_SIZE else 0.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .height(SCROLLBAR_TRACK_SIZE)
            .padding(end = if (cornerInset) SCROLLBAR_TRACK_SIZE else 0.dp)
    }
    val barrier = pointerBarrier()
    Box(
        modifier
            .then(sizeMod)
            .then(barrier)
            .background(trackColor)
            .onSizeChanged { trackLenPx = (if (vertical) it.height else it.width).toFloat() }
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .pointerInput(vertical) {
                detectTapGestures { pos ->
                    val activeThumb = currentThumb ?: return@detectTapGestures
                    val clickPx = if (vertical) pos.y else pos.x
                    currentOnOffset(offsetForTrackClick(clickPx, activeThumb))
                }
            }
            .pointerInput(vertical) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onDrag = { change, amount ->
                        val activeThumb = currentThumb ?: return@detectDragGestures
                        change.consume()
                        val deltaPx = if (vertical) amount.y else amount.x
                        currentOnOffset(offsetForThumbDelta(currentOffset, deltaPx, activeThumb))
                    },
                )
            },
        contentAlignment = if (vertical) Alignment.TopCenter else Alignment.CenterStart,
    ) {
        if (thumb != null) {
            val startPx = thumb.startPx.roundToInt()
            val lengthDp = with(density) { thumb.lengthPx.toDp() }
            val thumbMod = if (vertical) {
                Modifier.offset { IntOffset(0, startPx) }.width(SCROLLBAR_THUMB_SIZE).height(lengthDp)
            } else {
                Modifier.offset { IntOffset(startPx, 0) }.height(SCROLLBAR_THUMB_SIZE).width(lengthDp)
            }
            Box(thumbMod.background(thumbColor, DesktopTheme.controlShape))
        }
    }
}
