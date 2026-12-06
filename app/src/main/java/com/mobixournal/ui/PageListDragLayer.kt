package com.mobixournal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderTokens
import com.mobixournal.format.model.Page
import com.mobixournal.render.DrawingSurfaceView
import kotlin.math.roundToInt

/** How far the carried page reads as lifted off the list. */
internal val DRAG_GHOST_SHADOW = 8.dp

internal data class PageDropSettle(
    val page: Page?,
    val carryingLabel: String,
    val startTopPx: Float,
    val targetTopPx: Float,
    val settledIndex: Int,
    val token: Int,
)

internal fun pageDropSettle(
    drag: PageListDrag,
    listState: LazyListState,
    rowHeightPx: Float,
    from: Int,
    to: Int,
    pages: List<Page>,
    acting: Set<Int>,
    pageCount: Int,
    token: Int,
): PageDropSettle {
    val scroll = scrollPxOf(listState, rowHeightPx)
    val startTop = drag.liftedTop(from, scroll)
    val isMulti = from in acting && acting.size > 1
    val landedIndex = if (isMulti) {
        val run = acting.filter { it in 0 until pageCount }.sorted()
        val target = pickedMoveTarget(acting, to - from, pageCount) ?: from
        (target + run.indexOf(from).coerceAtLeast(0)).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    } else {
        to
    }
    val label = if (isMulti) "${acting.size} pages" else "${landedIndex + 1}"
    return PageDropSettle(
        page = pages.getOrNull(from),
        carryingLabel = label,
        startTopPx = startTop,
        targetTopPx = landedIndex * rowHeightPx - scroll,
        settledIndex = landedIndex,
        token = token,
    )
}

/**
 * The drag of one page, held **by the list** rather than by the row's handle.
 */
internal suspend fun PointerInputScope.pageListDragGesture(
    drag: PageListDrag,
    listState: LazyListState,
    rowHeightPx: Float,
    pageCount: () -> Int,
    onDragStart: () -> Unit = {},
    onDrop: (from: Int, to: Int) -> Unit,
    onCancel: (from: Int) -> Unit = {},
) {
    awaitEachGesture {
        val count = pageCount()
        val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
        val pad = listState.layoutInfo.beforeContentPadding
        val scroll = scrollPxOf(listState, rowHeightPx)
        val index = ((down.position.y - pad + scroll) / rowHeightPx).toInt()
        val inBand = down.position.x >= size.width - DRAG_HANDLE_SIZE.toPx()
        if (!inBand || index !in 0 until count) return@awaitEachGesture
        down.consume()
        onDragStart()
        drag.start(index, scrollPxOf(listState, rowHeightPx))
        var handled = false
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
            val to = if (released) drag.landing(scrollPxOf(listState, rowHeightPx), count) else null
            if (from != null && to != null) {
                onDrop(from, to)
                handled = true
            }
        } finally {
            if (!handled) drag.from?.let(onCancel)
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
    PageGhostSurface(
        page = pages.getOrNull(from),
        carrying = carrying,
        surface = surface,
        thumbCache = thumbCache,
        elevationDp = DRAG_GHOST_SHADOW,
        rimAlpha = ReorderTokens.LIFT_RIM_ALPHA,
        topPx = { drag.liftedTop(from, scrollPxOf(listState, rowHeightPx)) },
    )
}

@Composable
internal fun PageSettlingGhost(
    settle: PageDropSettle,
    surface: DrawingSurfaceView?,
    thumbCache: MutableMap<Pair<Page, Int>, android.graphics.Bitmap>,
    onDone: (Int) -> Unit,
) {
    val progress = remember(settle.token) { Animatable(0f) }
    val latestOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(settle.token) {
        progress.animateTo(
            1f,
            spring(ReorderTokens.SPRING_DAMPING_RATIO, ReorderTokens.SPRING_STIFFNESS, 0.002f),
        )
        latestOnDone(settle.token)
    }
    val p = progress.value
    val top = settle.startTopPx + (settle.targetTopPx - settle.startTopPx) * p
    PageGhostSurface(
        page = settle.page,
        carrying = settle.carryingLabel,
        surface = surface,
        thumbCache = thumbCache,
        elevationDp = (DRAG_GHOST_SHADOW.value * (1f - p)).dp,
        rimAlpha = ReorderTokens.LIFT_RIM_ALPHA * (1f - p),
        topPx = { top },
    )
}

@Composable
private fun PageGhostSurface(
    page: Page?,
    carrying: String,
    surface: DrawingSurfaceView?,
    thumbCache: MutableMap<Pair<Page, Int>, android.graphics.Bitmap>,
    elevationDp: Dp,
    rimAlpha: Float,
    topPx: () -> Float,
) {
    val accent = MaterialTheme.colorScheme.primary
    val ghostShape = RoundedCornerShape(8.dp)
    Surface(
        shape = ghostShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 0.dp,
        shadowElevation = elevationDp,
        border = if (rimAlpha > 0.001f) BorderStroke(1.dp, accent.copy(alpha = rimAlpha)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(PAGE_ROW_HEIGHT)
            .offset { IntOffset(0, topPx().roundToInt()) },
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
                PageListPreview(page = page, surface = surface, onGoTo = {}, thumbCache = thumbCache)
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
