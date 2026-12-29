package com.mobixournal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.format.model.SplineElement
import com.mobixournal.render.addSplineMidpointNode
import com.mobixournal.render.removeSplineNode
import com.mobixournal.render.replaceSplineElement
import com.mobixournal.render.singleSelectedSpline
import com.mobixournal.render.toggleSplineNodeSmooth
import com.mobixournal.ui.theme.GlassFilterChip
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlin.math.abs

/**
 * Anchored header-only inspector for a living [SplineElement] with single-session undo coalescing,
 * unified stroke colour/line-style popover, width chips, closed-loop toggle, and knot actions.
 */
@Composable
fun SplineInspectorAnchor(
    pane: PaneState,
    ui: EditorUiState,
    canvasSizePx: IntSize,
    modifier: Modifier = Modifier,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    onDismiss: () -> Unit = { ui.editingSpline = null },
) {
    val spline = rememberClosingArgument(ui.editingSpline) ?: return
    val surface = pane.surface
    val session = ui.splineInspectorSession
    val editSession = rememberLivingEditSession(session, spline)

    LaunchedEffect(pane.selectionLiveTick) {
        val live = surface?.singleSelectedSpline() ?: return@LaunchedEffect
        val cur = ui.editingSpline ?: return@LaunchedEffect
        if (live != cur && (live.id == null || live.id == cur.id)) {
            ui.editingSpline = live
            editSession.syncExternal(live)
        }
    }

    fun apply(updated: SplineElement) = editSession.apply(updated) { next, recordUndo ->
        surface?.replaceSplineElement(spline, next, recordUndo = recordUndo)
        ui.editingSpline = next
    }

    fun revert() = editSession.revert { base ->
        surface?.replaceSplineElement(spline, base, recordUndo = false)
        ui.editingSpline = base
    }

    Box(modifier = modifier.fillMaxSize()) {
        LivingInspectorAnchor(
            sessionKey = session,
            anchorRect = pane.selectionRect,
            canvasSizePx = canvasSizePx,
            safeInsets = safeInsets,
            minWidth = 256.dp,
            maxWidth = 300.dp,
        ) { dragModifier ->
            SplineInspectorContent(
                spline = spline,
                canRevert = editSession.dirty,
                dragModifier = dragModifier,
                onApply = ::apply,
                onAddKnot = {
                    surface?.addSplineMidpointNode(spline)?.let { next ->
                        editSession.syncExternal(next)
                        ui.editingSpline = next
                    }
                },
                onToggleSmooth = {
                    surface?.toggleSplineNodeSmooth(spline)?.let { next ->
                        editSession.syncExternal(next)
                        ui.editingSpline = next
                    }
                },
                onRemoveKnot = {
                    surface?.removeSplineNode(spline)?.let { next ->
                        editSession.syncExternal(next)
                        ui.editingSpline = next
                    }
                },
                onRevert = ::revert,
                onDone = onDismiss,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplineInspectorContent(
    spline: SplineElement,
    canRevert: Boolean,
    dragModifier: Modifier,
    onApply: (SplineElement) -> Unit,
    onAddKnot: () -> Unit,
    onToggleSmooth: () -> Unit,
    onRemoveKnot: () -> Unit,
    onRevert: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LivingInspectorHeader(
            title = "Spline",
            meta = "${spline.nodes.size} knots",
            icon = Icons.Outlined.Timeline,
            dragModifier = dragModifier,
            canRevert = canRevert,
            onRevert = onRevert,
            onDone = onDone,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        InspectorColorSlot(
            label = "Stroke",
            current = spline.color,
            spec = ColorSlotSpec.STROKE_WITH_STYLE,
            lineStyle = spline.lineStyle,
            onPick = { c -> onApply(spline.copy(color = c)) },
            onPickLineStyle = { style -> if (style != spline.lineStyle) onApply(spline.copy(lineStyle = style)) },
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (pt in listOf(0.5, 1.0, 1.5, 2.0, 3.0)) {
                GlassFilterChip(
                    selected = abs(spline.width - pt) < 0.05,
                    onClick = { onApply(spline.copy(width = pt)) },
                    label = { Text("${if (pt % 1.0 == 0.0) pt.toInt() else pt} pt", style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
        val canToggleClosed = spline.nodes.size >= 3 || spline.closed
        GlassFilterChip(
            selected = spline.closed,
            enabled = canToggleClosed,
            onClick = { onApply(spline.copy(closed = !spline.closed)) },
            label = { Text(if (spline.closed) "Closed loop" else "Open curve", style = MaterialTheme.typography.labelSmall) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            InspectorChip(label = "Add knot", selected = false, onClick = onAddKnot, modifier = Modifier.weight(1f))
            InspectorChip(label = "Smooth", selected = false, onClick = onToggleSmooth, modifier = Modifier.weight(1f))
            if (spline.nodes.size > 2) {
                InspectorChip(label = "Remove", selected = false, onClick = onRemoveKnot, modifier = Modifier.weight(1f))
            }
        }
    }
}
