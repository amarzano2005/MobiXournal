package com.mobixournal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderTokens
import com.mobixournal.format.model.Page
import com.mobixournal.render.DrawingSurfaceView
import kotlin.math.roundToInt

/** How far the carried page reads as lifted off the list. */
internal val DRAG_GHOST_SHADOW = 8.dp

/**
 * The drag of one page, held **by the list** rather than by the row's handle.
 */
internal suspend fun PointerInputScope.pageListDragGesture(
    drag: PageListDrag,
    listState: LazyListState,
    rowHeightPx: Float,
    pageCount: Int,
    onDrop: (from: Int, to: Int) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
        val pad = listState.layoutInfo.beforeContentPadding
        val scroll = scrollPxOf(listState, rowHeightPx)
        val index = ((down.position.y - pad + scroll) / rowHeightPx).toInt()
        val inBand = down.position.x >= size.width - DRAG_HANDLE_SIZE.toPx()
        if (!inBand || index !in 0 until pageCount) return@awaitEachGesture
        down.consume()
        drag.start(index, scrollPxOf(listState, rowHeightPx))
        try {
            var released = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    released = true
                    change.consume()
                    break
                }
                val dy = change.positionChange().y
                if (dy != 0f) {
                    drag.by(dy)
                    change.consume()
                }
            }
            val from = drag.from
            val to = if (released) drag.landing(scrollPxOf(listState, rowHeightPx), pageCount) else null
            if (from != null && to != null) onDrop(from, to)
        } finally {
            drag.cancel()
        }
    }
}

/**
 * The page being carried, drawn **over** the list at the finger's height ([PageListDrag.liftedTop]).
 * Uses an opaque [Surface] and reads [PageListDrag.liftedTop] inside `.offset {}` so pointer travel
 * never recomposes the list or flashes the thumbnail.
 */
@Composable
internal fun PageDragGhost(
    drag: PageListDrag,
    listState: LazyListState,
    rowHeightPx: Float,
    pages: List<Page>,
    surface: DrawingSurfaceView?,
    thumbCache: MutableMap<Pair<Page, Int>, android.graphics.Bitmap>,
    picked: Set<Int>,
) {
    val from = drag.from ?: return
    val carrying = if (from in picked && picked.size > 1) "${picked.size} pages" else "${from + 1}"
    val accent = MaterialTheme.colorScheme.primary
    val ghostShape = RoundedCornerShape(8.dp)
    Surface(
        shape = ghostShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 0.dp,
        shadowElevation = DRAG_GHOST_SHADOW,
        border = BorderStroke(1.dp, accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(PAGE_ROW_HEIGHT)
            .offset {
                val top = drag.liftedTop(from, scrollPxOf(listState, rowHeightPx))
                IntOffset(0, top.roundToInt())
            },
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.width(PAGE_NUMBER_WIDTH).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    carrying,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                PageListPreview(page = pages.getOrNull(from), surface = surface, onGoTo = {}, thumbCache = thumbCache)
            }
            Box(Modifier.width(DRAG_HANDLE_SIZE).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Icon(
                    ChromeGlyph.DRAG_HANDLE.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
