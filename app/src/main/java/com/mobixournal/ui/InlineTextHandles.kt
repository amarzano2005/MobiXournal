package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.PageTransform
import com.mobixournal.render.edgeScrollForTextBox
import com.mobixournal.render.pageTransform
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Corner resize squares, edge resize pills, and top Move pill for an active [InlineTextBoxOverlay].
 */
@Composable
internal fun InlineTextHandles(
    sessionId: Long,
    state: InlineTextBoxState,
    surface: DrawingSurfaceView,
    transform: PageTransform,
    boxWidthPx: Float,
    boxHeightPx: Float,
    accent: Color,
    visibleBottomPx: Float = Float.MAX_VALUE,
) {
    val density = LocalDensity.current
    val hitPx = with(density) { 18.dp.toPx() }
    val halfHit = hitPx / 2f

    fun curScale(): Float = surface.pageTransform(transform.pageIndex)?.scale ?: transform.scale

    fun resizeLeft(dxPx: Float) {
        val dxPt = dxPx / curScale()
        val rightPt = state.xPt + state.widthPt
        val newX = (state.xPt + dxPt).coerceIn(0.0, (rightPt - 60.0).coerceAtLeast(0.0))
        state.widthPt = (rightPt - newX).coerceAtLeast(60.0)
        state.xPt = newX
    }

    fun resizeRight(dxPx: Float) {
        val maxW = (transform.pageWidthPt - state.xPt).coerceAtLeast(60.0)
        state.widthPt = (state.widthPt + dxPx / curScale()).coerceIn(60.0, maxW)
    }

    fun resizeTop(dyPx: Float) {
        val dyPt = dyPx / curScale()
        val baseH = max(state.baseSize * 1.4, state.minHeightPt)
        val bottomPt = state.yPt + baseH
        val newY = (state.yPt + dyPt).coerceIn(0.0, (bottomPt - 24.0).coerceAtLeast(0.0))
        state.minHeightPt = (bottomPt - newY).coerceAtLeast(24.0)
        state.yPt = newY
    }

    fun resizeBottom(dyPx: Float) {
        val curH = max(state.baseSize * 1.4, state.minHeightPt)
        val maxH = (transform.pageHeightPt - state.yPt).coerceAtLeast(24.0)
        state.minHeightPt = (curH + dyPx / curScale()).coerceIn(24.0, maxH)
    }

    CornerHandle(sessionId, -halfHit, -halfHit, accent) { dx, dy -> resizeLeft(dx); resizeTop(dy) }
    CornerHandle(sessionId, boxWidthPx - halfHit, -halfHit, accent) { dx, dy -> resizeRight(dx); resizeTop(dy) }
    CornerHandle(sessionId, -halfHit, boxHeightPx - halfHit, accent) { dx, dy -> resizeLeft(dx); resizeBottom(dy) }
    CornerHandle(sessionId, boxWidthPx - halfHit, boxHeightPx - halfHit, accent) { dx, dy -> resizeRight(dx); resizeBottom(dy) }

    MoveBoxHandle(
        sessionId = sessionId,
        centerXPx = boxWidthPx / 2f,
        accent = accent,
        edgeScroll = { winX, winY, dtSec -> surface.edgeScrollForTextBox(winX, winY, dtSec, visibleBottomPx) },
        onDrag = { dx, dy ->
            val s = curScale()
            state.xPt = (state.xPt + dx / s).coerceIn(0.0, (transform.pageWidthPt - 40.0).coerceAtLeast(0.0))
            state.yPt = (state.yPt + dy / s).coerceIn(0.0, (transform.pageHeightPt - 20.0).coerceAtLeast(0.0))
        },
    )
    EdgePillHandle(sessionId, -halfHit, boxHeightPx / 2f - halfHit, horizontal = false, accent = accent) { dx, _ -> resizeLeft(dx) }
    EdgePillHandle(sessionId, boxWidthPx - halfHit, boxHeightPx / 2f - halfHit, horizontal = false, accent = accent) { dx, _ -> resizeRight(dx) }
    EdgePillHandle(sessionId, boxWidthPx / 2f - halfHit, boxHeightPx - halfHit, horizontal = true, accent = accent) { _, dy -> resizeBottom(dy) }
}

private fun Modifier.windowDragHandle(
    sessionId: Long,
    coordsProvider: () -> LayoutCoordinates?,
    onDrag: (Float, Float) -> Unit,
    onDragState: (Boolean, Offset) -> Unit = { _, _ -> },
): Modifier = pointerInput(sessionId) {
    var lastWin = Offset.Zero
    detectDragGestures(
        onDragStart = { start ->
            lastWin = coordsProvider()?.localToWindow(start) ?: start
            onDragState(true, lastWin)
        },
        onDragEnd = { onDragState(false, Offset.Zero) },
        onDragCancel = { onDragState(false, Offset.Zero) },
        onDrag = { change, _ ->
            change.consume()
            val cur = coordsProvider()?.localToWindow(change.position) ?: change.position
            onDragState(true, cur)
            onDrag(cur.x - lastWin.x, cur.y - lastWin.y)
            lastWin = cur
        },
    )
}

@Composable
private fun CornerHandle(
    sessionId: Long,
    xPx: Float,
    yPx: Float,
    accent: Color,
    onDrag: (Float, Float) -> Unit,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .size(18.dp)
            .onGloballyPositioned { coords = it }
            .windowDragHandle(sessionId, { coords }, onDrag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(accent, RoundedCornerShape(2.5.dp))
                .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(2.5.dp)),
        )
    }
}

@Composable
private fun MoveBoxHandle(
    sessionId: Long,
    centerXPx: Float,
    accent: Color,
    edgeScroll: (winX: Float, winY: Float, dtSec: Float) -> Pair<Float, Float>,
    onDrag: (Float, Float) -> Unit,
) {
    val density = LocalDensity.current
    val yOffsetPx = with(density) { (-20).dp.roundToPx() }
    var pillWidthPx by remember { mutableStateOf(0) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var pointerWin by remember { mutableStateOf(Offset.Zero) }
    val latestEdgeScroll by rememberUpdatedState(edgeScroll)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val onAccent = MaterialTheme.colorScheme.onPrimary

    LaunchedEffect(sessionId, dragging) {
        if (!dragging) return@LaunchedEffect
        var prevNanos = 0L
        while (dragging) {
            withFrameNanos { now ->
                val dtSec = if (prevNanos == 0L) 0.016f else ((now - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                prevNanos = now
                val (dx, dy) = latestEdgeScroll(pointerWin.x, pointerWin.y, dtSec)
                if (dx != 0f || dy != 0f) latestOnDrag(dx, dy)
            }
        }
    }

    Row(
        modifier = Modifier
            .onSizeChanged { pillWidthPx = it.width }
            .offset { IntOffset((centerXPx - pillWidthPx / 2f).roundToInt(), yOffsetPx) }
            .height(22.dp)
            .clip(CircleShape)
            .background(accent, CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape)
            .padding(horizontal = 8.dp)
            .onGloballyPositioned { coords = it }
            .semantics { contentDescription = "Move text box" }
            .windowDragHandle(
                sessionId = sessionId,
                coordsProvider = { coords },
                onDrag = { dx, dy -> latestOnDrag(dx, dy) },
                onDragState = { active, win ->
                    dragging = active
                    if (active) {
                        pointerWin = win
                        latestEdgeScroll(win.x, win.y, 0f)
                    } else {
                        latestEdgeScroll(win.x, win.y, -1f)
                    }
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = ChromeGlyph.MOVE.imageVector(),
            contentDescription = null,
            tint = onAccent,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = "Move",
            color = onAccent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

@Composable
private fun EdgePillHandle(
    sessionId: Long,
    xPx: Float,
    yPx: Float,
    horizontal: Boolean,
    accent: Color,
    onDrag: (Float, Float) -> Unit,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .size(18.dp)
            .onGloballyPositioned { coords = it }
            .windowDragHandle(sessionId, { coords }, onDrag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = if (horizontal) 14.dp else 5.dp, height = if (horizontal) 5.dp else 14.dp)
                .background(accent, CircleShape)
                .border(0.75.dp, Color.White.copy(alpha = 0.9f), CircleShape),
        )
    }
}
