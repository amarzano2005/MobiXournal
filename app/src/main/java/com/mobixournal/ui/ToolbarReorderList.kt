package com.mobixournal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.chromeIsDark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens
import com.mobixournal.ui.theme.ModernTheme

/** A toolbar list commits one stable-ID move on release and discards a cancelled gesture. */
@Composable
internal fun ReorderableRowList(
    items: List<RailItem>,
    hidden: Set<String>,
    onOrder: (List<String>) -> Unit,
    onHidden: (Set<String>) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val ids = items.map { it.id }
    val latestOnOrder by rememberUpdatedState(onOrder)
    val heightsById = remember { mutableStateMapOf<String, Int>() }
    val heights = ids.map { heightsById[it] ?: 0 }
    val latestHeights by rememberUpdatedState(heights)
    val viewport = LocalSettingsScrollViewport.current
    var drag by remember(ids) { mutableStateOf<ToolbarDrag?>(null) }
    // Keep drop-settle state across `ids` commits so the moved row settles cleanly at its new slot.
    var settlingId by remember { mutableStateOf<String?>(null) }
    var settleResidual by remember { mutableFloatStateOf(0f) }
    var settleToken by remember { mutableIntStateOf(0) }
    fun scroll() = viewport?.state?.value ?: 0
    fun clampedOffset(active: ToolbarDrag): Float {
        val above = latestHeights.take(active.index).sum().toFloat()
        val below = latestHeights.drop(active.index + 1).sum().toFloat()
        return active.offset(scroll()).coerceIn(-above, below)
    }

    val offset = drag?.let(::clampedOffset) ?: 0f
    val from = drag?.index ?: -1
    val target = drag?.target(heights, scroll()) ?: -1
    SettingsDragAutoScroll(viewport, drag != null) { toolbarAutoScrollTarget(drag, latestHeights, ids.lastIndex, scroll(), viewport) }

    items.forEachIndexed { index, item ->
        key(item.id) {
            val haptics = LocalHapticFeedback.current
            val carriedHeight = heights.getOrElse(from) { 0 }.toFloat()
            val shift = if (from >= 0) ReorderMath.neighborShift(index, from, target, carriedHeight) else 0f
            val settling = drag == null && settlingId == item.id
            RailItemRow(
                item = item, shown = item.id !in hidden, activeDrag = from >= 0, dragging = index == from,
                settling = settling, settleResidual = settleResidual, settleToken = settleToken,
                landing = from >= 0 && index != from && target == index, landingAfter = target > from,
                carriedOffset = if (index == from) offset else 0f, neighborShift = shift,
                onSettleDone = { if (settlingId == item.id) settlingId = null },
                onShown = { shown -> onHidden(if (shown) hidden - item.id else hidden + item.id) },
                onDelete = if (onDelete != null && isDividerId(item.id)) ({ onDelete(item.id) }) else null,
                onHeight = { heightsById[item.id] = it },
                dragHandle = Modifier.toolbarDragHandle(
                    item = item, index = index, ids = ids, viewport = viewport,
                    onMoveStep = { delta -> latestOnOrder(moveId(ids, index, delta)) },
                    onDragStart = { y -> haptics.performHapticFeedback(HapticFeedbackType.LongPress); settlingId = null; drag = ToolbarDrag(index, y, y, scroll()) },
                    onDrag = { y -> drag = drag?.copy(pointerY = y) },
                    onDragEnd = {
                        drag?.let { finished ->
                            val to = finished.target(latestHeights, scroll())
                            settleResidual = ReorderMath.settleResidual(finished.index, to, clampedOffset(finished), latestHeights)
                            settlingId = item.id; settleToken++; drag = null
                            if (to != finished.index) latestOnOrder(moveId(ids, finished.index, to - finished.index))
                        }
                    },
                    onDragCancel = {
                        drag?.let { active -> settleResidual = clampedOffset(active); settlingId = item.id; settleToken++ }
                        drag = null
                    },
                ),
            )
        }
    }
}

private fun toolbarAutoScrollTarget(
    drag: ToolbarDrag?,
    heights: List<Int>,
    lastIndex: Int,
    scrollPx: Int,
    viewport: SettingsScrollViewport?,
): Pair<Float, Float>? {
    val active = drag ?: return null
    val top = viewport?.topPx ?: return null
    val currentTarget = active.target(heights, scrollPx)
    val center = (top + viewport.bottomPx) / 2f
    return when {
        currentTarget == 0 && active.pointerY < center -> null
        currentTarget == lastIndex && active.pointerY > center -> null
        else -> active.pointerY to 0f
    }
}

private fun Modifier.toolbarDragHandle(
    item: RailItem,
    index: Int,
    ids: List<String>,
    viewport: SettingsScrollViewport?,
    onMoveStep: (Int) -> Unit,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
): Modifier = composed {
    var bounds by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val latestMove by rememberUpdatedState(onMoveStep)
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val latestCancel by rememberUpdatedState(onDragCancel)
    semantics {
        contentDescription = "Drag to reorder ${item.label}"
        customActions = buildList {
            if (index > 0) add(CustomAccessibilityAction("Move up") { latestMove(-1); true })
            if (index < ids.lastIndex) add(CustomAccessibilityAction("Move down") { latestMove(1); true })
        }
    }
        .onGloballyPositioned { bounds = it }
        .pointerInput(ids, viewport) {
            detectDragGestures(
                onDragStart = { point ->
                    bounds?.takeIf { it.isAttached }?.let { latestStart(it.localToWindow(point).y) }
                },
                onDrag = { change, _ ->
                    change.consume()
                    bounds?.takeIf { it.isAttached }?.let { latestDrag(it.localToWindow(change.position).y) }
                },
                onDragEnd = { latestEnd() },
                onDragCancel = { latestCancel() },
            )
        }
}

/**
 * One rail position in the Toolbar section: a drag handle, its name and a show/hide switch (or a
 * hairline preview and remove icon for divider entries).
 */
@Composable
private fun RailItemRow(
    item: RailItem,
    shown: Boolean,
    activeDrag: Boolean,
    dragging: Boolean,
    settling: Boolean,
    settleResidual: Float,
    settleToken: Int,
    landing: Boolean,
    landingAfter: Boolean,
    carriedOffset: Float,
    neighborShift: Float,
    onSettleDone: () -> Unit,
    onShown: (Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    onHeight: (Int) -> Unit,
    dragHandle: Modifier,
) {
    val reach = LocalSettingsCardInset.current
    val glide = rememberReorderGlide(activeDrag, dragging, neighborShift)
    val settleProgress = rememberReorderSettle(settling, settleToken, onSettleDone)
    val pickupLift by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = reorderSpringSpec(),
        label = "toolbarRowLift",
    )
    val lift = when {
        dragging -> pickupLift
        settling -> settleProgress
        else -> 0f
    }
    val scale = 1f + (ReorderTokens.VERTICAL_LIFT_SCALE - 1f) * lift
    val accent = MaterialTheme.colorScheme.primary
    val highlightShape = RoundedCornerShape(10.dp)
    val outerInset = if (reach > 0.dp) 4.dp else 0.dp
    val innerInset = (reach - outerInset).coerceAtLeast(0.dp)
    val fill = if (lift > 0.001f) {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = lift)
    } else {
        Color.Transparent
    }
    val rim = if (lift > 0.001f) {
        BorderStroke(1.dp, accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA * lift))
    } else {
        null
    }
    val translation = when {
        dragging -> carriedOffset
        settling -> settleResidual * settleProgress
        else -> glide
    }

    Box(
        Modifier.fullBleedRow(reach).fillMaxWidth()
            .zIndex(if (dragging || settling) 1f else 0f)
            .onSizeChanged { onHeight(it.height) },
    ) {
        Surface(
            color = fill,
            shape = highlightShape,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = rim,
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = outerInset)
                .graphicsLayer {
                    translationY = translation
                    scaleY = scale
                }
                .drawBehind {
                    if (!landing) return@drawBehind
                    val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
                    val y = if (landingAfter) size.height - linePx else 0f
                    drawRect(accent, Offset(0f, y), Size(size.width, linePx))
                },
        ) {
            RailItemContent(item, shown, innerInset, reach, onShown, onDelete, dragHandle)
        }
    }
}

@Composable
private fun RailItemContent(
    item: RailItem,
    shown: Boolean,
    innerInset: androidx.compose.ui.unit.Dp,
    reach: androidx.compose.ui.unit.Dp,
    onShown: (Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    dragHandle: Modifier,
) {
    Row(
        modifier = Modifier.padding(horizontal = innerInset, vertical = settingsCellInset(reach)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(ModernTheme.compactButtonSizeDp).then(dragHandle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                ChromeGlyph.DRAG_HANDLE.imageVector(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        if (isDividerId(item.id)) {
            Box(
                modifier = Modifier.width(36.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(DesignTokens.TOOL_DIVIDER_DOT_SIZE_DP.dp)
                        .background(ModernTheme.hairlineBorder(chromeIsDark()), CircleShape),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text("Divider", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove divider", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            Text(item.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            AppSwitch(
                checked = shown,
                onCheckedChange = onShown,
                modifier = Modifier.semantics { contentDescription = "Show ${item.label}" },
            )
        }
    }
}
