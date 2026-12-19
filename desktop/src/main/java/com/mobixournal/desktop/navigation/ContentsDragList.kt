package com.mobixournal.desktop.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderTokens
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.render.OutlineDragOrder
import com.mobixournal.render.OutlineRow
import com.mobixournal.render.OutlineSiblingOrder
import kotlin.math.roundToInt

/** Same row highlight, insertion rule and edge scrolling as Pages; one gesture survives recycling. */
@Composable
internal fun ContentsDragList(
    all: List<OutlineRow>,
    shown: List<OutlineRow>,
    list: LazyListState,
    enabled: Boolean,
    onMove: (String, Int) -> Unit,
    content: @Composable (Modifier, (OutlineRow) -> Modifier, Boolean) -> Unit,
) {
    val moves = remember(all) { OutlineSiblingOrder.of(all) }
    val order = remember(all) { OutlineDragOrder(all) }
    var carried by remember { mutableStateOf<OutlineRow?>(null) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var grab by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(0) }
    val move by rememberUpdatedState(onMove)
    val latestShown by rememberUpdatedState(shown)
    val latestOrder by rememberUpdatedState(order)
    val edge = with(LocalDensity.current) { PageDragMetrics.EDGE.toPx() }
    val step = with(LocalDensity.current) { PageDragMetrics.MAX_STEP.toPx() }
    ContentsAutoScroll(carried?.id, list, { pointerY }, edge, step)
    DisposableEffect(shown, enabled) { onDispose { carried = null } }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        content(
            Modifier.fillMaxSize()
                .pointerInput(list, enabled) {
                    if (!enabled) return@pointerInput
                    desktopContentsGesture(
                        list = list,
                        shown = { latestShown },
                        onStart = { row, y, grabPx, heightPx ->
                            carried = row; pointerY = y; grab = grabPx; height = heightPx
                        },
                        onDrag = { y -> pointerY = y },
                        onDrop = {
                            val from = carried ?: return@desktopContentsGesture
                            val pad = list.layoutInfo.beforeContentPadding
                            val info = list.layoutInfo.visibleItemsInfo
                            val over = info.firstOrNull { pointerY < pad + it.offset + it.size } ?: info.lastOrNull()
                            val overKey = over?.key as? String ?: return@desktopContentsGesture
                            latestOrder.move(from.id, overKey)?.let { move(it.id, it.delta) }
                        },
                        onEnd = { carried = null },
                    )
                }
                .drawWithContent {
                    drawContent()
                    val from = carried ?: return@drawWithContent
                    val pad = list.layoutInfo.beforeContentPadding
                    val info = list.layoutInfo.visibleItemsInfo
                    val over = info.firstOrNull { pointerY < pad + it.offset + it.size } ?: info.lastOrNull()
                    val overKey = over?.key as? String ?: return@drawWithContent
                    val dropMove = latestOrder.move(from.id, overKey) ?: return@drawWithContent
                    val anchor = latestOrder.insertionAnchor(latestShown, dropMove)
                    val at = info.firstOrNull { it.key == anchor.rowId } ?: return@drawWithContent
                    val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
                    val rawY = if (anchor.after) (pad + at.offset + at.size).toFloat() else (pad + at.offset).toFloat()
                    val maxY = (size.height - linePx / 2f).coerceAtLeast(linePx / 2f)
                    val lineY = rawY.coerceIn(linePx / 2f, maxY)
                    drawLine(DesktopTheme.accent, Offset(0f, lineY), Offset(size.width, lineY), linePx)
                },
            contentsRowModifier(carried?.id, moves, move),
            carried != null,
        )
        carried?.let { row -> ContentsDragGhost(row, { pointerY - grab }, height) }
    }
}

private fun contentsRowModifier(
    carriedId: String?,
    moves: Map<String, OutlineSiblingOrder.Moves>,
    move: (String, Int) -> Unit,
): (OutlineRow) -> Modifier = { row ->
    val base = if (carriedId == row.id) Modifier.graphicsLayer { alpha = 0.28f } else Modifier
    if (!row.id.startsWith("bkm_")) {
        base
    } else {
        base.semantics {
            customActions = buildList {
                if (moves[row.id]?.up == true) add(CustomAccessibilityAction("Move up") { move(row.id, -1); true })
                if (moves[row.id]?.down == true) add(CustomAccessibilityAction("Move down") { move(row.id, 1); true })
            }
        }.onPreviewKeyEvent { event ->
            val delta = when (event.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
            if (event.type == KeyEventType.KeyDown && event.isAltPressed && delta != 0) {
                move(row.id, delta); true
            } else false
        }
    }
}

private suspend fun PointerInputScope.desktopContentsGesture(
    list: LazyListState,
    shown: () -> List<OutlineRow>,
    onStart: (OutlineRow, Float, Float, Int) -> Unit,
    onDrag: (Float) -> Unit,
    onDrop: () -> Unit,
    onEnd: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val pad = list.layoutInfo.beforeContentPadding
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull {
            down.position.y >= pad + it.offset && down.position.y < pad + it.offset + it.size
        } ?: return@awaitEachGesture
        val key = item.key as? String ?: return@awaitEachGesture
        val row = shown().firstOrNull { it.id == key && it.id.startsWith("bkm_") } ?: return@awaitEachGesture
        var active = false
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (active) {
                        val released = !change.isConsumed
                        change.consume()
                        if (released) onDrop()
                    }
                    break
                }
                if (!active && kotlin.math.abs(change.position.y - down.position.y) > viewConfiguration.touchSlop) {
                    active = true
                    onStart(row, change.position.y, down.position.y - (pad + item.offset), item.size)
                } else if (active) {
                    onDrag(change.position.y)
                }
                if (active) change.consume()
            }
        } finally {
            if (active) onEnd()
        }
    }
}

@Composable
private fun ContentsAutoScroll(
    carriedId: String?,
    list: LazyListState,
    pointerY: () -> Float,
    edge: Float,
    maxStep: Float,
) {
    LaunchedEffect(carriedId) {
        if (carriedId == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val step = PageReorder.scrollStep(pointerY(), list.layoutInfo.viewportSize.height.toFloat(), edge, maxStep)
            if (step != 0f) list.dispatchRawDelta(step)
        }
    }
}

@Composable
private fun ContentsDragGhost(row: OutlineRow, topPx: () -> Float, heightPx: Int) {
    val density = LocalDensity.current
    Surface(
        shape = DesktopTheme.controlShape,
        color = DesktopTheme.popupSurface,
        shadowElevation = ReorderTokens.LIFT_ELEVATION_DP.dp,
        border = BorderStroke(1.dp, DesktopTheme.accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(with(density) { heightPx.coerceAtLeast(1).toDp() })
            .offset { IntOffset(0, topPx().roundToInt()) },
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.title,
                color = DesktopTheme.ink,
                style = DesktopTheme.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            row.page?.let {
                Spacer(Modifier.width(8.dp))
                Text(text = "${it + 1}", color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
            }
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.size(16.dp)) { drawChromeGlyph(ChromeGlyph.DRAG_HANDLE, DesktopTheme.inkSecondary) }
        }
    }
}
