package com.mobixournal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DocumentNavigationLayout
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens
import com.mobixournal.format.mobix.PageSource
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.PageListView
import com.mobixournal.render.DrawingSurfaceView

/**
 * Stable, guaranteed-unique identity keys for page rows across reorders.
 * Reads ids via [PageSource.pageId] so lazy `.mobix` archives are never decoded just to key rows,
 * and deduplicates colliding/duplicate ids (e.g. legacy files saved before `PageOps.freshPage`
 * minted a fresh id) so Compose `LazyColumn` can never crash with duplicate keys.
 */
internal fun pageRowKeys(pages: List<Page>, pageCount: Int): List<Any> {
    val source = PageSource.of(pages)
    val seen = HashSet<Any>(pageCount * 2)
    return List(pageCount) { index ->
        val raw = rawPageRowKey(pages, source, index)
        if (seen.add(raw)) raw else uniquePageRowKey(raw, index, seen)
    }
}

private fun rawPageRowKey(pages: List<Page>, source: PageSource, index: Int): Any {
    source.pageId(index)?.let { return it }
    loadedPageOrNull(pages, index)?.let { return System.identityHashCode(it) }
    return index
}

private fun loadedPageOrNull(pages: List<Page>, index: Int): Page? {
    var current = pages
    var i = index
    while (current is PageListView) {
        val inherited = current.sourcePage(i) ?: return current.getOrNull(i)
        current = inherited.first
        i = inherited.second
    }
    return PageSource.of(current).loadedPage(i)
}

private fun uniquePageRowKey(raw: Any, index: Int, seen: MutableSet<Any>): Any {
    var attempt = 0
    while (true) {
        val candidate = if (attempt == 0) "$raw#$index" else "$raw#$index:$attempt"
        if (seen.add(candidate)) return candidate
        attempt++
    }
}

/** How far the carried page reads as lifted off the list. */
internal val DRAG_GHOST_SHADOW = 8.dp

internal data class PageDropSettle(
    val page: Page?,
    val carryingLabel: String,
    val multiCount: Int = 0,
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
        val target = ReorderMath.groupDragTarget(acting, from, to, pageCount) ?: from
        (target + run.indexOf(from).coerceAtLeast(0)).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    } else {
        to
    }
    return PageDropSettle(
        page = pages.getOrNull(from),
        carryingLabel = "${landedIndex + 1}",
        multiCount = if (isMulti) acting.size else 0,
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
 * Continuously mounted GPU-translated drag + drop-settle ghost over the Pages list.
 * Reads drag/settle progress inside [graphicsLayer] and [drawWithContent] so pointer travel and
 * drop landing cause zero layout passes, zero unmount flicker, and zero preview shift.
 */
@Composable
internal fun PageOverlayGhost(
    drag: PageListDrag,
    settling: PageDropSettle?,
    listState: LazyListState,
    rowHeightPx: Float,
    pages: List<Page>,
    surface: DrawingSurfaceView?,
    thumbCache: MutableMap<Pair<Page, Int>, ImageBitmap>,
    picked: Set<Int>,
    onSettleDone: (Int) -> Unit,
) {
    val from = drag.from
    val activeSettle = if (from == null) settling else null
    if (from == null && activeSettle == null) return

    val activePage = if (from != null) pages.getOrNull(from) else activeSettle?.page
    val activeLabel = if (from != null) "${from + 1}" else activeSettle?.carryingLabel.orEmpty()
    val activeMultiCount = when {
        from != null && from in picked && picked.size > 1 -> picked.size
        from != null -> 0
        else -> activeSettle?.multiCount ?: 0
    }
    val settleProgress = remember(activeSettle?.token) { Animatable(0f) }
    val pickupScale = remember { Animatable(1f) }
    val latestOnDone by rememberUpdatedState(onSettleDone)
    LaunchedEffect(from) {
        if (from != null) {
            pickupScale.snapTo(1f)
            pickupScale.animateTo(1.03f, spring(ReorderTokens.SPRING_DAMPING_RATIO, 420f))
        }
    }
    LaunchedEffect(activeSettle?.token, from) {
        if (from == null && activeSettle != null) {
            settleProgress.animateTo(
                1f,
                spring(ReorderTokens.SPRING_DAMPING_RATIO, ReorderTokens.SPRING_STIFFNESS, 0.002f),
            )
            latestOnDone(activeSettle.token)
        }
    }
    val density = LocalDensity.current
    val shadowPx = with(density) { DRAG_GHOST_SHADOW.toPx() }
    val cornerRadiusPx = with(density) { 8.dp.toPx() }
    val rimStrokePx = with(density) { 1.dp.toPx() }
    val progress = if (from != null) 0f else settleProgress.value.coerceIn(0f, 1f)
    val ghostShape = RoundedCornerShape((8f * (1f - progress)).dp)
    val accent = MaterialTheme.colorScheme.primary
    val bg = lerp(
        MaterialTheme.colorScheme.surfaceContainerHighest,
        MaterialTheme.colorScheme.primaryContainer,
        progress,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(PAGE_ROW_HEIGHT)
            .graphicsLayer {
                val scale = if (from != null) pickupScale.value else 1.03f - 0.03f * progress
                scaleX = scale
                scaleY = scale
                translationY = if (from != null) {
                    drag.liftedTop(from, scrollPxOf(listState, rowHeightPx))
                } else {
                    val s = activeSettle!!
                    val liveTargetTop = s.settledIndex * rowHeightPx - scrollPxOf(listState, rowHeightPx)
                    s.startTopPx + (liveTargetTop - s.startTopPx) * progress
                }
                shadowElevation = shadowPx * (1f - progress)
                shape = ghostShape
                clip = true
            }
            .background(bg, ghostShape)
            .drawWithContent {
                drawContent()
                val rimAlpha = ReorderTokens.LIFT_RIM_ALPHA * (1f - progress)
                if (rimAlpha > 0.001f) {
                    val inset = rimStrokePx / 2f
                    val radius = cornerRadiusPx * (1f - progress)
                    drawRoundRect(
                        color = accent.copy(alpha = rimAlpha),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - rimStrokePx, size.height - rimStrokePx),
                        cornerRadius = CornerRadius(radius, radius),
                        style = Stroke(width = rimStrokePx),
                    )
                }
            },
    ) {
        PageOverlayGhostRow(activeLabel, activeMultiCount, activePage, surface, thumbCache, accent)
    }
}

@Composable
private fun PageOverlayGhostRow(
    label: String,
    multiCount: Int,
    page: Page?,
    surface: DrawingSurfaceView?,
    thumbCache: MutableMap<Pair<Page, Int>, ImageBitmap>,
    accent: androidx.compose.ui.graphics.Color,
) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.width(PAGE_NUMBER_WIDTH).fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                maxLines = 1,
                softWrap = false,
            )
        }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            PageListPreview(page = page, surface = surface, onGoTo = {}, thumbCache = thumbCache)
            if (multiCount > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "$multiCount pages",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Spacer(Modifier.width(DocumentNavigationLayout.PAGE_CONTROL_DP.dp))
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
