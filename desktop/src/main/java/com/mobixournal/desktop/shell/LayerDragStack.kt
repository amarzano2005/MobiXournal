package com.mobixournal.desktop.shell

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.navigation.PageDragMetrics
import com.mobixournal.desktop.navigation.PageReorder
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.DragGrip
import com.mobixournal.desktop.settings.ReorderRow
import com.mobixournal.desktop.settings.ReorderState
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar
import com.mobixournal.desktop.tools.LocalGlassClosing

/** Use the settings lift and glide, with a landing rule fixed to the destination slot. */
@Composable
internal fun LayerDragStack(
    layers: List<LayerRowInfo>,
    onMove: (Int, Int) -> Unit,
    maxHeight: Dp? = (LayerMenuMetrics.rowHeight + LayerMenuMetrics.gap) * 6,
    showScrollbar: Boolean = false,
    row: @Composable (LayerRowInfo, @Composable () -> Unit) -> Unit,
) {
    val rows = layers.asReversed()
    val closing = LocalGlassClosing.current
    val move by rememberUpdatedState(onMove)
    val drag = remember(layers, closing) { ReorderState() }
    val scroll = rememberScrollState()
    var viewportHeight by remember { mutableIntStateOf(0) }
    val metrics = LayerMenuMetrics
    val pitch = with(LocalDensity.current) { metrics.rowHeight.roundToPx() + metrics.gap.roundToPx() }
    val edge = with(LocalDensity.current) { PageDragMetrics.EDGE.toPx() }
    val maxStep = with(LocalDensity.current) { PageDragMetrics.MAX_STEP.toPx() }
    val from = drag.from
    val landing = drag.landing(rows.size)
    LaunchedEffect(drag, from, viewportHeight, pitch, edge, maxStep) {
        if (from < 0 || scroll.maxValue == 0) return@LaunchedEffect
        while (drag.from == from) {
            withFrameNanos { }
            val before = scroll.value
            val y = (from + .5f) * pitch + drag.offset - before
            val step = PageReorder.scrollStep(y, viewportHeight.toFloat(), edge, maxStep)
            if (step != 0f) {
                scroll.scrollBy(step)
                drag.by((scroll.value - before).toFloat())
            }
        }
    }
    val columnModifier = Modifier
        .fillMaxWidth()
        .then(if (maxHeight != null) Modifier.heightIn(max = maxHeight) else Modifier)
        .then(if (showScrollbar) Modifier.padding(end = 10.dp) else Modifier)
        .onSizeChanged { viewportHeight = it.height }
        .verticalScroll(scroll, enabled = from < 0)
        .drawWithContent {
            drawContent()
            if (from >= 0 && landing != from) {
                val y = landing * pitch + 1.dp.toPx()
                drawLine(DesktopTheme.accent, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
            }
        }
    val listContent: @Composable () -> Unit = {
        Column(columnModifier) {
            rows.forEachIndexed { index, info ->
                key(drag, info.index) {
                    ReorderRow(drag, index, rows.size, markLanding = false) {
                        Box(Modifier.padding(bottom = metrics.gap)) {
                            row(info) {
                                if (rows.size > 1 && !closing) {
                                    DragGrip(
                                        label = info.label,
                                        onDragStart = { drag.start(index) },
                                        onDrag = drag::by,
                                        onDragEnd = { drag.drop(rows.size)?.let { move(info.index, rows[it].index) } },
                                        onDragCancel = drag::clear,
                                        onStep = { direction ->
                                            if (drag.from < 0) rows.getOrNull(index + direction)?.let { move(info.index, it.index) }
                                        },
                                        size = metrics.rowHeight,
                                        modifier = Modifier.semantics {
                                            customActions = buildList {
                                                if (index > 0) add(CustomAccessibilityAction("Move up") {
                                                    move(info.index, rows[index - 1].index); true
                                                })
                                                if (index < rows.lastIndex) add(CustomAccessibilityAction("Move down") {
                                                    move(info.index, rows[index + 1].index); true
                                                })
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showScrollbar) {
        Box(Modifier.fillMaxSize()) {
            listContent()
            DesktopVerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    } else {
        listContent()
    }
}
