package com.mobixournal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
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
import com.mobixournal.render.LayerInfo
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing

private val LayerRowHeight = 48.dp

/** The toolbar's long-press reorder gesture in the top-first layer stack. */
@Composable
internal fun LayerDragList(
    layers: List<LayerInfo>,
    onMove: (Int, Int) -> Unit,
    row: @Composable (LayerInfo, @Composable () -> Unit) -> Unit,
) {
    val rows = layers.asReversed()
    val closing = LocalFloatingSurfaceClosing.current
    val move by rememberUpdatedState(onMove)
    val viewport = rememberSettingsScrollViewport()
    val scroll = viewport.state
    val pitch = with(LocalDensity.current) { LayerRowHeight.roundToPx() }
    var drag by remember(layers, closing) { mutableStateOf<ToolbarDrag?>(null) }
    val active = drag
    val from = active?.index ?: -1
    val to = active?.nearestSlot(pitch, rows.lastIndex, scroll.value) ?: from
    val accent = MaterialTheme.colorScheme.primary
    SettingsDragAutoScroll(viewport, active != null) {
        drag?.let { it.pointerY to 0f }
    }
    Column(
        Modifier.fillMaxWidth()
            .heightIn(max = LayerRowHeight * 6)
            .settingsViewport(viewport)
            .verticalScroll(scroll, enabled = !closing && active == null)
            .drawWithContent {
                drawContent()
                if (to != from) {
                    val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
                    val y = if (to > from) (to + 1) * pitch - linePx / 2f else to * pitch + linePx / 2f
                    drawLine(accent, Offset(0f, y), Offset(size.width, y), linePx)
                }
            },
    ) {
        rows.forEachIndexed { index, info ->
            key(layers, info.index) {
                val activeDrag = active != null
                val carried = index == from
                val shift = if (from >= 0) ReorderMath.neighborShift(index, from, to, pitch.toFloat()) else 0f
                val glide = rememberReorderGlide(activeDrag, carried, shift)
                val animScale by animateFloatAsState(
                    targetValue = if (carried) ReorderTokens.VERTICAL_LIFT_SCALE else 1f,
                    animationSpec = reorderSpringSpec(),
                    label = "layerScale",
                )
                val animElevation by animateFloatAsState(
                    targetValue = if (carried) ReorderTokens.LIFT_ELEVATION_DP else 0f,
                    animationSpec = reorderSpringSpec(),
                    label = "layerElevation",
                )
                val scale = if (activeDrag) animScale else 1f
                val elevation = if (activeDrag) animElevation else 0f
                val lift = if (carried && active != null) {
                    active.offset(scroll.value).coerceIn(-index * pitch.toFloat(), (rows.lastIndex - index) * pitch.toFloat())
                } else 0f
                val rowShape = RoundedCornerShape(8.dp)
                Surface(
                    modifier = Modifier.fillMaxWidth().height(LayerRowHeight)
                        .padding(horizontal = 4.dp)
                        .zIndex(if (carried) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (carried) lift else glide
                            scaleY = scale
                        },
                    color = if (carried) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                    shape = rowShape,
                    border = if (carried) BorderStroke(1.dp, accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA)) else null,
                    tonalElevation = 0.dp,
                    shadowElevation = elevation.dp,
                ) {
                    row(info) {
                        if (rows.size > 1) {
                            LayerDragGrip(
                                label = info.label,
                                index = index,
                                lastIndex = rows.lastIndex,
                                enabled = !closing,
                                onStep = { target -> move(info.index, rows[target].index) },
                                onStart = { y -> drag = ToolbarDrag(index, y, y, scroll.value) },
                                onDrag = { y -> drag = drag?.copy(pointerY = y) },
                                onStop = { commit ->
                                    val finished = drag
                                    drag = null
                                    val target = finished?.nearestSlot(pitch, rows.lastIndex, scroll.value) ?: index
                                    if (commit && target != index) move(info.index, rows[target].index)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerDragGrip(
    label: String,
    index: Int,
    lastIndex: Int,
    enabled: Boolean,
    onStep: (Int) -> Unit,
    onStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onStop: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var bounds by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val stop by rememberUpdatedState(onStop)
    fun windowY(point: Offset): Float? = bounds?.takeIf { it.isAttached }?.localToWindow(point)?.y

    // Keep the grip's slot and glyph in the closing popup; detach only its interactions.
    val interaction = if (enabled) {
        Modifier
            .semantics {
                contentDescription = "Drag to reorder $label"
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction("Move up") { onStep(index - 1); true })
                    if (index < lastIndex) add(CustomAccessibilityAction("Move down") { onStep(index + 1); true })
                }
            }
            .onGloballyPositioned { bounds = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { point ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        windowY(point)?.let(start)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        windowY(change.position)?.let(drag)
                    },
                    onDragEnd = { stop(true) },
                    onDragCancel = { stop(false) },
                )
            }
    } else Modifier
    Box(
        Modifier.size(LayerRowHeight).then(interaction),
        contentAlignment = Alignment.Center,
    ) {
        Icon(ChromeGlyph.DRAG_HANDLE.imageVector(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
