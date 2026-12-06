package com.mobixournal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderTokens
import com.mobixournal.render.OutlineDragOrder
import com.mobixournal.render.OutlineRow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private data class BookmarkSettle(
    val row: OutlineRow,
    val heightPx: Int,
    val startTopPx: Float,
    val targetTopPx: Float,
    val previousShown: List<OutlineRow>,
    val token: Int,
)

/** One list-owned gesture survives recycling; geometry comes from measured variable-height rows. */
@Composable
internal fun BookmarkDragList(
    all: List<OutlineRow>,
    shown: List<OutlineRow>,
    list: LazyListState,
    enabled: Boolean,
    onMove: (String, Int) -> Unit,
    content: @Composable (Modifier, Boolean, String?) -> Unit,
) {
    val order = remember(all) { OutlineDragOrder(all) }
    var carried by remember { mutableStateOf<OutlineRow?>(null) }
    var settling by remember { mutableStateOf<BookmarkSettle?>(null) }
    var settleToken by remember { mutableIntStateOf(0) }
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
    fun startSettle(row: OutlineRow, dropMove: OutlineDragOrder.Move?) {
        val pad = list.layoutInfo.beforeContentPadding
        val startTop = y - grab
        val targetTop = if (dropMove != null) {
            val anchor = latestOrder.insertionAnchor(latestShown, dropMove)
            val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchor.rowId }
            if (at != null) {
                if (anchor.after) (pad + at.offset + at.size - height).toFloat() else (pad + at.offset).toFloat()
            } else {
                startTop
            }
        } else {
            list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.id }
                ?.let { (pad + it.offset).toFloat() } ?: startTop
        }
        settling = BookmarkSettle(
            row = row,
            heightPx = height,
            startTopPx = startTop,
            targetTopPx = targetTop,
            previousShown = if (dropMove != null) latestShown else emptyList(),
            token = ++settleToken,
        )
    }
    BookmarkAutoScroll(carried?.id, list, { y - grab }, { height })
    Box(Modifier.fillMaxSize().clipToBounds()) {
        val accent = MaterialTheme.colorScheme.primary
        content(
            Modifier.fillMaxSize()
                .bookmarkDragGesture(
                    list = list,
                    enabled = enabled,
                    shown = { latestShown },
                    onStart = { row, pointerY, grabOffset, itemHeight ->
                        settling = null
                        carried = row
                        y = pointerY
                        grab = grabOffset
                        height = itemHeight
                    },
                    onMovePointer = { pointerY -> y = pointerY },
                    onFinish = { row, released ->
                        val dropMove = if (released) target() else null
                        startSettle(row, dropMove)
                        dropMove?.let { move(it.id, it.delta) }
                        carried = null
                    },
                )
                .bookmarkLandingLine(list) { target()?.let { latestOrder.insertionAnchor(latestShown, it) } to accent },
            carried != null,
            carried?.id ?: settling?.row?.id,
        )
        val activeRow = carried
        if (activeRow != null) {
            BookmarkGhostSurface(activeRow, height, DRAG_GHOST_SHADOW, ReorderTokens.LIFT_RIM_ALPHA) { y - grab }
        } else {
            settling?.let { activeSettle ->
                BookmarkSettlingGhost(activeSettle, { latestShown }) { doneToken ->
                    if (settling?.token == doneToken) settling = null
                }
            }
        }
    }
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

private fun Modifier.bookmarkLandingLine(
    list: LazyListState,
    anchorAndAccent: () -> Pair<OutlineDragOrder.InsertionAnchor?, androidx.compose.ui.graphics.Color>,
): Modifier = drawWithContent {
    drawContent()
    val (anchor, accent) = anchorAndAccent()
    if (anchor == null) return@drawWithContent
    val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == anchor.rowId } ?: return@drawWithContent
    val pad = list.layoutInfo.beforeContentPadding
    val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
    val rawY = if (anchor.after) (pad + at.offset + at.size).toFloat() else (pad + at.offset).toFloat()
    val maxY = (size.height - linePx / 2f).coerceAtLeast(linePx / 2f)
    val lineY = rawY.coerceIn(linePx / 2f, maxY)
    drawLine(accent, Offset(0f, lineY), Offset(size.width, lineY), linePx)
}

@Composable
private fun BookmarkSettlingGhost(
    settle: BookmarkSettle,
    currentShown: () -> List<OutlineRow>,
    onDone: (Int) -> Unit,
) {
    val progress = remember(settle.token) { Animatable(0f) }
    val latestShown by rememberUpdatedState(currentShown)
    val latestOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(settle.token) {
        progress.animateTo(
            1f,
            spring(ReorderTokens.SPRING_DAMPING_RATIO, ReorderTokens.SPRING_STIFFNESS, 0.002f),
        )
        if (settle.previousShown.isNotEmpty() && latestShown() === settle.previousShown) {
            withTimeoutOrNull(300L) { snapshotFlow { latestShown() }.first { it !== settle.previousShown } }
        }
        latestOnDone(settle.token)
    }
    val p = progress.value
    val top = settle.startTopPx + (settle.targetTopPx - settle.startTopPx) * p
    val shadow = (DRAG_GHOST_SHADOW.value * (1f - p)).dp
    val rimAlpha = ReorderTokens.LIFT_RIM_ALPHA * (1f - p)
    BookmarkGhostSurface(settle.row, settle.heightPx, shadow, rimAlpha) { top }
}

@Composable
private fun BookmarkGhostSurface(
    row: OutlineRow,
    heightPx: Int,
    elevationDp: Dp,
    rimAlpha: Float,
    topPx: () -> Float,
) {
    val density = LocalDensity.current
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
            .height(with(density) { heightPx.toDp() })
            .offset { IntOffset(0, topPx().roundToInt()) },
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                row.title,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                style = MaterialTheme.typography.bodyMedium,
            )
            row.page?.let { Text("${it + 1}", style = MaterialTheme.typography.labelMedium) }
            Icon(ChromeGlyph.DRAG_HANDLE.imageVector(), null, Modifier.size(DRAG_HANDLE_SIZE))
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
