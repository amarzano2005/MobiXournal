package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.GroupHeading
import com.mobixournal.desktop.tools.hoverFill

private val ACTION_BAR_HEIGHT = 32.dp
private val ACTION_ICON_SIZE = 26.dp

/** Compact Classic GTK3 bottom toolbar for page operations on the sidebar's Pages tab. */
@Composable
internal fun SidebarPagesActionBar(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canDuplicate: Boolean,
    canAdd: Boolean,
    canDelete: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDuplicate: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
        Row(
            Modifier
                .fillMaxWidth()
                .height(ACTION_BAR_HEIGHT)
                .background(DesktopTheme.sidebarBand)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SidebarActionGlyph(DesktopChromeGlyph.ARROW_UP, "Move page up", canMoveUp, onClick = onMoveUp)
            SidebarActionGlyph(DesktopChromeGlyph.ARROW_DOWN, "Move page down", canMoveDown, onClick = onMoveDown)
            SidebarActionGlyph(DesktopChromeGlyph.DUPLICATE, "Duplicate page", canDuplicate, onClick = onDuplicate)
            SidebarActionGlyph(DesktopChromeGlyph.ADD, "Add page after current", canAdd, onClick = onAdd)
            Spacer(Modifier.weight(1f))
            SidebarActionGlyph(
                glyph = DesktopChromeGlyph.DELETE,
                label = "Delete page",
                enabled = canDelete,
                destructive = true,
                onClick = onDelete,
            )
        }
    }
}

/**
 * Full interactive Classic GTK3 Layers pane for the left sidebar, wired to [LayerMenuActions]
 * (activate, toggle visibility, reorder via drag or arrows, inline rename, merge down, add, delete,
 * and move selection to active layer).
 */
@Composable
internal fun SidebarLayersPane(
    tab: DesktopTab,
    actions: LayerMenuActions,
    modifier: Modifier = Modifier,
) {
    val resolved = if (actions.canManage || actions.layers.isNotEmpty()) {
        actions
    } else {
        fallbackLayerActions(tab)
    }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            GroupHeading("Layers")
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
            if (resolved.layers.isEmpty()) {
                Text(
                    text = "No layers",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            } else {
                LayerDragStack(
                    layers = resolved.layers,
                    onMove = resolved.moveLayer,
                    maxHeight = null,
                    showScrollbar = true,
                ) { info, grip ->
                    SidebarLayerRow(
                        info = info,
                        grip = grip,
                        onActivate = { resolved.activate(info.index) },
                        onRename = { if (resolved.canManage) resolved.rename(info.index) },
                        onToggle = { resolved.toggleHidden(info.index, info.visible) },
                    )
                }
            }
        }
        if (resolved.hasSelection && resolved.canManage) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                DesktopButton(
                    label = "Move selection to active layer",
                    variant = DesktopButtonVariant.Secondary,
                    onClick = resolved.moveSelectionHere,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        SidebarLayersActionBar(resolved)
    }
}

@Composable
private fun SidebarLayersActionBar(actions: LayerMenuActions) {
    val lastIdx = actions.layers.lastIndex
    val canUp = actions.canManage && lastIdx > 0 && actions.activeIndex < lastIdx
    val canDown = actions.canManage && lastIdx > 0 && actions.activeIndex > 0
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
        Row(
            Modifier
                .fillMaxWidth()
                .height(ACTION_BAR_HEIGHT)
                .background(DesktopTheme.sidebarBand)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SidebarActionGlyph(DesktopChromeGlyph.ADD, "Add layer", actions.canManage, onClick = actions.addLayer)
            SidebarActionGlyph(
                DesktopChromeGlyph.EDIT,
                "Rename layer",
                actions.canManage,
            ) { actions.rename(actions.activeIndex) }
            SidebarActionGlyph(
                DesktopChromeGlyph.ARROW_UP,
                "Move layer up",
                canUp,
            ) { actions.moveLayer(actions.activeIndex, actions.activeIndex + 1) }
            SidebarActionGlyph(
                DesktopChromeGlyph.ARROW_DOWN,
                "Move layer down",
                canDown,
            ) { actions.moveLayer(actions.activeIndex, actions.activeIndex - 1) }
            SidebarActionGlyph(
                DesktopChromeGlyph.MINUS,
                "Merge layer down",
                actions.canMergeDown,
                onClick = actions.mergeDown,
            )
            Spacer(Modifier.weight(1f))
            SidebarActionGlyph(
                glyph = DesktopChromeGlyph.DELETE,
                label = "Delete layer",
                enabled = actions.canDelete,
                destructive = true,
                onClick = actions.delete,
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SidebarLayerRow(
    info: LayerRowInfo,
    grip: @Composable () -> Unit,
    onActivate: () -> Unit,
    onRename: () -> Unit,
    onToggle: () -> Unit,
) {
    val fill = if (info.active) DesktopTheme.activeSlot else Color.Transparent
    val eyeInteractions = remember { MutableInteractionSource() }
    val eyeHovered by eyeInteractions.collectIsHoveredAsState()
    val eyeLabel = if (info.visible) "Hide layer" else "Show layer"
    Row(
        Modifier
            .fillMaxWidth()
            .height(LayerMenuMetrics.rowHeight)
            .clip(DesktopTheme.controlShape)
            .background(fill, DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape, active = info.active)
            .combinedClickable(
                onClick = onActivate,
                onDoubleClick = onRename,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(if (info.active) DesktopTheme.accent else Color.Transparent),
        )
        Spacer(Modifier.width(6.dp))
        Box {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(DesktopTheme.controlShape)
                    .hoverFill(DesktopTheme.controlShape)
                    .clickable(
                        interactionSource = eyeInteractions,
                        indication = null,
                        role = Role.Button,
                        onClick = onToggle,
                    )
                    .semantics { contentDescription = eyeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(14.dp)) {
                    drawDesktopChromeGlyph(
                        if (info.visible) DesktopChromeGlyph.EYE else DesktopChromeGlyph.EYE_OFF,
                        if (info.visible) DesktopTheme.inkSecondary else DesktopTheme.inkMuted,
                    )
                }
            }
            DesktopTooltip(label = eyeLabel, visible = eyeHovered)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = info.label,
            color = if (info.visible) DesktopTheme.ink else DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        grip()
    }
}

@Composable
private fun SidebarActionGlyph(
    glyph: DesktopChromeGlyph,
    label: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val tint = when {
        !enabled -> DesktopTheme.inkMuted
        destructive && hovered -> DesktopTheme.danger
        hovered -> DesktopTheme.ink
        else -> DesktopTheme.inkSecondary
    }
    DesktopIconButton(
        description = label,
        onClick = onClick,
        size = ACTION_ICON_SIZE,
        enabled = enabled,
        tooltip = label,
    ) {
        Canvas(Modifier.size(14.dp)) { drawDesktopChromeGlyph(glyph, tint) }
    }
}

@Composable
private fun fallbackLayerActions(tab: DesktopTab): LayerMenuActions {
    val page = remember(tab, tab.page, tab.document.edits) {
        runCatching { tab.document.page(tab.page) }.getOrNull()
    }
    val layers = page?.layers.orEmpty()
    val active = if (page != null) tab.inkLayer(page) else 0
    return LayerMenuActions(
        layers = layers.indices.map { index ->
            LayerRowInfo(
                index = index,
                label = layers[index].label(index),
                visible = !tab.isLayerHidden(tab.page, index),
                active = index == active,
            )
        },
        activeIndex = active,
        activate = { index -> tab.pickActiveLayer(index) },
        toggleHidden = { index, _ -> tab.toggleLayer(tab.page, index) },
    )
}
