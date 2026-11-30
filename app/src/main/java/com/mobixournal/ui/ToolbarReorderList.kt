package com.mobixournal.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
    fun scroll() = viewport?.state?.value ?: 0

    val offset = drag?.let {
        val above = heights.take(it.index).sum().toFloat()
        val below = heights.drop(it.index + 1).sum().toFloat()
        it.offset(scroll()).coerceIn(-above, below)
    } ?: 0f
    val from = drag?.index ?: -1
    val target = drag?.target(heights, scroll()) ?: -1
    SettingsDragAutoScroll(viewport, drag != null) {
        val active = drag ?: return@SettingsDragAutoScroll null
        // Only scroll towards rows that can still be reached in this list.
        val currentTarget = active.target(latestHeights, scroll())
        val top = viewport?.topPx ?: return@SettingsDragAutoScroll null
        val bottom = viewport.bottomPx
        val center = (top + bottom) / 2f
        when {
            currentTarget == 0 && active.pointerY < center -> null
            currentTarget == ids.lastIndex && active.pointerY > center -> null
            else -> active.pointerY to 0f
        }
    }

    items.forEachIndexed { index, item ->
        key(item.id) {
            var bounds by remember { mutableStateOf<LayoutCoordinates?>(null) }
            RailItemRow(
                item = item,
                shown = item.id !in hidden,
                dragging = index == from,
                dragOffset = when {
                    index == from -> offset
                    from == -1 -> 0f
                    index in (from + 1)..target -> -heights[from].toFloat()
                    index in target until from -> heights[from].toFloat()
                    else -> 0f
                },
                onShown = { shown -> onHidden(if (shown) hidden - item.id else hidden + item.id) },
                onDelete = if (onDelete != null && isDividerId(item.id)) ({ onDelete(item.id) }) else null,
                onHeight = { heightsById[item.id] = it },
                dragHandle = Modifier
                    .onGloballyPositioned { bounds = it }
                    .pointerInput(ids, viewport) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { point ->
                                bounds?.takeIf { it.isAttached }?.let {
                                    val y = it.localToWindow(point).y
                                    drag = ToolbarDrag(index, y, y, scroll())
                                }
                            },
                            onDrag = { change, _ ->
                                bounds?.takeIf { it.isAttached }?.let {
                                    drag = drag?.copy(pointerY = it.localToWindow(change.position).y)
                                }
                            },
                            onDragEnd = {
                                val finished = drag
                                drag = null
                                if (finished != null) {
                                    val to = finished.target(latestHeights, scroll())
                                    if (to != finished.index) latestOnOrder(moveId(ids, finished.index, to - finished.index))
                                }
                            },
                            onDragCancel = { drag = null },
                        )
                    },
            )
        }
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
    dragging: Boolean,
    dragOffset: Float,
    onShown: (Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    onHeight: (Int) -> Unit,
    dragHandle: Modifier,
) {
    val reach = LocalSettingsCardInset.current
    Box(
        // The card clips the list. A row must be able to draw beyond its original slot while moving.
        Modifier.fullBleedRow(reach, clipToRow = false).fillMaxWidth()
            .zIndex(if (dragging) 1f else 0f)
            .onSizeChanged { onHeight(it.height) },
    ) {
        Surface(
            color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
            shape = RectangleShape,
            tonalElevation = if (dragging) 6.dp else 0.dp,
            shadowElevation = if (dragging) 6.dp else 0.dp,
            modifier = Modifier.fillMaxWidth().graphicsLayer { translationY = dragOffset },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = reach, vertical = settingsCellInset(reach)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(ModernTheme.compactButtonSizeDp).then(dragHandle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.DragIndicator,
                        contentDescription = "Hold and drag to reorder ${item.label}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isDividerId(item.id)) {
                    HorizontalDivider(
                        modifier = Modifier.width(36.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Divider",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (onDelete != null) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Remove divider",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Text(item.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = shown, onCheckedChange = onShown)
                }
            }
        }
    }
}
