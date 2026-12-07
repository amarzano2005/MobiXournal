package com.mobixournal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderTokens
import com.mobixournal.render.OutlineDragOrder
import com.mobixournal.render.OutlineRow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class BookmarkSettle(
    val row: OutlineRow,
    val blockRows: List<OutlineRow>,
    val blockIds: Set<String>,
    val heightPx: Int,
    val startTopPx: Float,
    val targetTopPx: Float,
    val lastAnchor: OutlineDragOrder.InsertionAnchor?,
    val blockHeightPx: Float,
    val previousShown: List<OutlineRow>,
    val token: Int,
)

/** One list-owned gesture survives recycling; Live Slot shifts neighbors while carrying a card. */
@Composable
internal fun BookmarkDragList(
    all: List<OutlineRow>,
    shown: List<OutlineRow>,
    list: LazyListState,
    enabled: Boolean,
    onMove: (String, Int) -> Unit,
    ghostRow: @Composable (OutlineRow) -> Unit,
    content: @Composable (Modifier, Boolean, Set<String>, Boolean, (String) -> Float) -> Unit,
) {
    val order = remember(all) { OutlineDragOrder(all) }
    var carried by remember { mutableStateOf<OutlineRow?>(null) }
    val scope = rememberCoroutineScope()
    var settling by remember { mutableStateOf<BookmarkSettle?>(null) }
    var settleToken by remember { mutableIntStateOf(0) }
    var pendingDropScroll by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val pending = pendingDropScroll
    if (pending != null && shown !== settling?.previousShown) {
        SideEffect {
            pendingDropScroll = null
            scope.launch(start = CoroutineStart.UNDISPATCHED) { list.scrollToItem(pending.first, pending.second) }
        }
    }
    var y by remember { mutableFloatStateOf(0f) }
    var grab by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(0) }
    val move by rememberUpdatedState(onMove)
    val latestOrder by rememberUpdatedState(order)
    val latestShown by rememberUpdatedState(shown)
    fun target(): OutlineDragOrder.Move? {
        val pad = list.layoutInfo.beforeContentPadding
        val info = list.layoutInfo.visibleItemsInfo
        val over = info.firstOrNull { y < pad + it.offset + it.size } ?: info.lastOrNull()
        return carried?.let { from -> latestOrder.move(from.id, over?.key as? String ?: return null) }
    }
    val liveMove by remember { derivedStateOf { target() } }
    val liveAnchor by remember { derivedStateOf { liveMove?.let { latestOrder.insertionAnchor(latestShown, it) } } }
    val view = LocalView.current
    LaunchedEffect(liveMove?.targetId) {
        if (carried != null && liveMove != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }
    val holdingOldList = settling != null && settling!!.previousShown.isNotEmpty() && shown === settling!!.previousShown
    val holdShift = carried != null || holdingOldList
    val shiftSourceId = carried?.id ?: if (holdingOldList) settling?.row?.id else null
    val shiftAnchor = if (carried != null) liveAnchor else if (holdingOldList) settling?.lastAnchor else null
    val carriedBlock = remember(carried, shown) { bookmarkCarriedBlock(shown, carried) }
    val hiddenIds = remember(carriedBlock, settling) { bookmarkHiddenIds(carriedBlock, settling) }
    val shiftHeightPx = if (carried != null) {
        carried?.let { bookmarkBlockHeightPx(latestShown, it.id, list, height) } ?: height.toFloat()
    } else settling?.blockHeightPx ?: 0f
    BookmarkAutoScroll(carried?.id, list, { y - grab }, { height })
    Box(Modifier.fillMaxSize().clipToBounds()) {
        content(
            Modifier.fillMaxSize().bookmarkDragGesture(
                list = list, enabled = enabled, shown = { latestShown },
                onStart = { row, pointerY, grabOffset, itemHeight ->
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { list.stopScroll() }
                    settling = null; carried = row; y = pointerY; grab = grabOffset; height = itemHeight
                },
                onMovePointer = { y = it },
                onFinish = { row, released ->
                    val dropMove = if (released) target() else null
                    val dropAnchor = dropMove?.let { latestOrder.insertionAnchor(latestShown, it) }
                    if (dropMove != null) pendingDropScroll = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
                    settling = bookmarkDropSettle(latestShown, list, row, y - grab, height, dropAnchor, ++settleToken)
                    dropMove?.let { move(it.id, it.delta) }
                    carried = null
                },
            ),
            carried != null,
            hiddenIds,
            holdShift,
            { rowId ->
                if (shiftSourceId != null && shiftAnchor != null) {
                    bookmarkLiveShift(shown, rowId, shiftSourceId, shiftAnchor, shiftHeightPx)
                } else 0f
            },
        )
        BookmarkOverlayGhost(
            carried = carried, carriedBlock = carriedBlock, settling = settling, dragTopPx = { y - grab },
            list = list, currentShown = { latestShown }, ghostRow = ghostRow,
            onSettleDone = { done -> if (settling?.token == done) settling = null },
        )
    }
}

private fun bookmarkCarriedBlock(shown: List<OutlineRow>, carried: OutlineRow?): List<OutlineRow> {
    val active = carried ?: return emptyList()
    val fromIdx = shown.indexOfFirst { it.id == active.id }
    return if (fromIdx < 0) listOf(active) else shown.subList(fromIdx, bookmarkSubtreeEnd(shown, fromIdx) + 1)
}

private fun bookmarkHiddenIds(carriedBlock: List<OutlineRow>, settling: BookmarkSettle?): Set<String> = when {
    carriedBlock.isNotEmpty() -> carriedBlock.mapTo(HashSet()) { it.id }
    settling != null -> settling.blockIds
    else -> emptySet()
}

private fun bookmarkBlockHeightPx(
    shown: List<OutlineRow>,
    carriedId: String,
    list: LazyListState,
    fallbackPx: Int,
): Float {
    val fromIdx = shown.indexOfFirst { it.id == carriedId }
    if (fromIdx < 0) return fallbackPx.toFloat()
    val endIdx = bookmarkSubtreeEnd(shown, fromIdx)
    var total = 0f
    val visible = list.layoutInfo.visibleItemsInfo
    for (i in fromIdx..endIdx) {
        val id = shown[i].id
        total += (visible.firstOrNull { it.key == id }?.size ?: fallbackPx).toFloat()
    }
    return total
}

private fun bookmarkSubtreeEnd(shown: List<OutlineRow>, fromIdx: Int): Int {
    val rootDepth = shown[fromIdx].depth
    var end = fromIdx
    while (end + 1 < shown.size && shown[end + 1].depth > rootDepth) end++
    return end
}

private fun bookmarkLiveShift(
    shown: List<OutlineRow>,
    rowId: String,
    carriedId: String,
    anchor: OutlineDragOrder.InsertionAnchor,
    blockHeightPx: Float,
): Float {
    if (rowId == carriedId || blockHeightPx <= 0f) return 0f
    val fromIdx = shown.indexOfFirst { it.id == carriedId }
    val targetIdx = shown.indexOfFirst { it.id == rowId }
    val anchorIdx = shown.indexOfFirst { it.id == anchor.rowId }
    if (fromIdx < 0 || targetIdx < 0 || anchorIdx < 0) return 0f
    val blockEnd = bookmarkSubtreeEnd(shown, fromIdx)
    if (targetIdx in fromIdx..blockEnd) return 0f
    return when {
        anchorIdx > blockEnd -> {
            val lastUp = if (anchor.after) anchorIdx else anchorIdx - 1
            if (targetIdx in (blockEnd + 1)..lastUp) -blockHeightPx else 0f
        }
        anchorIdx < fromIdx -> {
            val firstDown = if (anchor.after) anchorIdx + 1 else anchorIdx
            if (targetIdx in firstDown until fromIdx) blockHeightPx else 0f
        }
        else -> 0f
    }
}

private fun bookmarkDropSettle(
    shown: List<OutlineRow>,
    list: LazyListState,
    row: OutlineRow,
    startTop: Float,
    heightPx: Int,
    anchor: OutlineDragOrder.InsertionAnchor?,
    token: Int,
): BookmarkSettle {
    val pad = list.layoutInfo.beforeContentPadding
    val visible = list.layoutInfo.visibleItemsInfo
    val fromIdx = shown.indexOfFirst { it.id == row.id }
    val blockEnd = if (fromIdx >= 0) bookmarkSubtreeEnd(shown, fromIdx) else fromIdx
    val blockRows = if (fromIdx >= 0) shown.subList(fromIdx, blockEnd + 1).toList() else listOf(row)
    val blockIds = blockRows.mapTo(HashSet()) { it.id }
    val blockH = bookmarkBlockHeightPx(shown, row.id, list, heightPx)
    val targetTop = if (anchor != null) {
        val anchorIdx = shown.indexOfFirst { it.id == anchor.rowId }
        val at = visible.firstOrNull { it.key == anchor.rowId }
        if (at != null && fromIdx >= 0 && anchorIdx >= 0) {
            val movingDown = anchorIdx > blockEnd
            (pad + at.offset + (if (anchor.after) at.size else 0)).toFloat() - (if (movingDown) blockH else 0f)
        } else startTop
    } else {
        visible.firstOrNull { it.key == row.id }?.let { (pad + it.offset).toFloat() } ?: startTop
    }
    return BookmarkSettle(
        row = row, blockRows = blockRows, blockIds = blockIds,
        heightPx = heightPx, startTopPx = startTop, targetTopPx = targetTop,
        lastAnchor = anchor, blockHeightPx = blockH,
        previousShown = if (anchor != null) shown else emptyList(), token = token,
    )
}

private fun Modifier.bookmarkDragGesture(
    list: LazyListState,
    enabled: Boolean,
    shown: () -> List<OutlineRow>,
    onStart: (row: OutlineRow, pointerY: Float, grabOffset: Float, itemHeight: Int) -> Unit,
    onMovePointer: (Float) -> Unit,
    onFinish: (row: OutlineRow, released: Boolean) -> Unit,
): Modifier = pointerInput(enabled) {
    if (!enabled) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
        if (down.position.x < size.width - DRAG_HANDLE_SIZE.toPx()) return@awaitEachGesture
        val pad = list.layoutInfo.beforeContentPadding
        val info = list.layoutInfo.visibleItemsInfo.firstOrNull {
            down.position.y >= pad + it.offset && down.position.y < pad + it.offset + it.size
        } ?: return@awaitEachGesture
        val row = shown().firstOrNull { it.id == info.key && it.id.startsWith("bkm_") }
            ?: return@awaitEachGesture
        down.consume()
        onStart(row, down.position.y, down.position.y - (pad + info.offset), info.size)
        var released = false
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                onMovePointer(change.position.y)
                if (!change.pressed) {
                    released = !change.isConsumed
                    change.consume()
                    break
                }
                change.consume()
            }
        } finally {
            onFinish(row, released)
        }
    }
}

@Composable
private fun BookmarkOverlayGhost(
    carried: OutlineRow?,
    carriedBlock: List<OutlineRow>,
    settling: BookmarkSettle?,
    dragTopPx: () -> Float,
    list: LazyListState,
    currentShown: () -> List<OutlineRow>,
    ghostRow: @Composable (OutlineRow) -> Unit,
    onSettleDone: (Int) -> Unit,
) {
    val activeSettle = if (carried == null) settling else null
    if (carried == null && activeSettle == null) return
    val rowsToDraw = if (carried != null) carriedBlock.ifEmpty { listOf(carried) } else activeSettle!!.blockRows
    val settleProgress = remember(activeSettle?.token) { Animatable(0f) }
    val pickupScale = remember { Animatable(1f) }
    val latestShown by rememberUpdatedState(currentShown)
    val latestOnDone by rememberUpdatedState(onSettleDone)
    LaunchedEffect(carried != null) {
        if (carried != null) {
            pickupScale.snapTo(1f)
            pickupScale.animateTo(1.03f, spring(ReorderTokens.SPRING_DAMPING_RATIO, 420f))
        }
    }
    LaunchedEffect(activeSettle?.token, carried == null) {
        if (carried == null && activeSettle != null) {
            settleProgress.animateTo(1f, spring(ReorderTokens.SPRING_DAMPING_RATIO, ReorderTokens.SPRING_STIFFNESS, 0.002f))
            if (activeSettle.previousShown.isNotEmpty() && latestShown() === activeSettle.previousShown) {
                withTimeoutOrNull(300L) { snapshotFlow { latestShown() }.first { it !== activeSettle.previousShown } }
            }
            latestOnDone(activeSettle.token)
        }
    }
    val density = LocalDensity.current
    val shadowPx = with(density) { DRAG_GHOST_SHADOW.toPx() }
    val cornerRadiusPx = with(density) { 8.dp.toPx() }
    val rimStrokePx = with(density) { 1.dp.toPx() }
    val progress = if (carried != null) 0f else settleProgress.value.coerceIn(0f, 1f)
    val ghostShape = RoundedCornerShape((8f * (1f - progress)).dp)
    val accent = MaterialTheme.colorScheme.primary
    val bg = lerp(MaterialTheme.colorScheme.surfaceContainerHighest, Color.Transparent, progress)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = if (carried != null) pickupScale.value else 1.03f - 0.03f * progress
                scaleX = scale
                scaleY = scale
                translationY = if (carried != null) dragTopPx() else {
                    val s = activeSettle!!
                    val liveTarget = if (s.previousShown.isNotEmpty() && latestShown() !== s.previousShown) {
                        val pad = list.layoutInfo.beforeContentPadding
                        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == s.row.id }?.let { (pad + it.offset).toFloat() }
                    } else null
                    val targetY = liveTarget ?: s.targetTopPx
                    s.startTopPx + (targetY - s.startTopPx) * progress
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
        Column(Modifier.fillMaxWidth()) {
            rowsToDraw.forEach { blockRow -> ghostRow(blockRow) }
        }
    }
}

/** Accessibility offers the same move without reintroducing commands in the overflow menu. */
@Composable
internal fun BookmarkDragHandle(row: OutlineRow, actions: List<CustomAccessibilityAction>) {
    if (!row.id.startsWith("bkm_")) { Spacer(Modifier.size(DRAG_HANDLE_SIZE)); return }
    Box(
        Modifier.size(DRAG_HANDLE_SIZE).semantics(mergeDescendants = true) {
            contentDescription = "Reorder ${row.title}"
            customActions = actions
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            ChromeGlyph.DRAG_HANDLE.imageVector(),
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The drag owns scrolling while touch scrolling is disabled; one measured delta per frame. */
@Composable
private fun BookmarkAutoScroll(id: String?, list: LazyListState, top: () -> Float, height: () -> Int) {
    val edge = with(LocalDensity.current) { AUTO_SCROLL_EDGE.toPx() }
    val speed = with(LocalDensity.current) { AUTO_SCROLL_SPEED.toPx() }
    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceIn(0f, .05f)
            last = now
            val step = autoScrollStep(top(), height().toFloat(), list.layoutInfo.viewportSize.height, edge, speed)
            if (step != 0f) list.dispatchRawDelta(step * seconds)
        }
    }
}
