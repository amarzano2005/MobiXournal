package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.GroupHeading
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill

/**
 * Full-featured **Layers manager popover** anchored above the bottom status bar,
 * keeping the left sidebar strictly focused on document navigation (`Pages` and `Bookmarks`).
 */
@Composable
internal fun StatusLayerPopoverContent(
    layers: LayerMenuActions,
    readOnly: Boolean,
    backgroundSummary: String,
    onOpenPageSetup: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ordered = remember(layers.layers) { layers.layers.reversed() }
    var renamingIndex by remember { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()
    val maxIdx = layers.layers.lastIndex

    Column(
        modifier
            .glassSurface()
            .width(248.dp)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        GroupHeading(
            title = "Layers",
            ink = DesktopTheme.inkMuted,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            trailing = {
                DesktopTextAction(
                    label = "+ New layer",
                    enabled = !readOnly && layers.canManage,
                    tone = DesktopTheme.accent,
                    minHeight = 20.dp,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 1.dp),
                    showUnderline = false,
                    onClick = { layers.addLayer() },
                )
            },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            ordered.forEach { layer ->
                StatusLayerManagerRow(
                    layer = layer,
                    readOnly = readOnly,
                    canMoveUp = !readOnly && layers.canManage && maxIdx > 0 && layer.index < maxIdx,
                    canMoveDown = !readOnly && layers.canManage && maxIdx > 0 && layer.index > 0,
                    canMergeDown = !readOnly && layers.canManage && layers.layers.size > 1 && layer.index > 0,
                    canDelete = !readOnly && layers.canManage && layers.layers.size > 1,
                    renaming = renamingIndex == layer.index,
                    onActivate = { layers.activate(layer.index) },
                    onToggleVisible = { layers.toggleHidden(layer.index, layer.visible) },
                    onBeginRename = { if (!readOnly && layers.canManage) renamingIndex = layer.index },
                    onCommitRename = { nextName ->
                        renamingIndex = null
                        layers.renameTo(layer.index, nextName)
                    },
                    onCancelRename = { renamingIndex = null },
                    onMoveUp = { layers.moveLayer(layer.index, layer.index + 1) },
                    onMoveDown = { layers.moveLayer(layer.index, layer.index - 1) },
                    onMergeDown = {
                        layers.activate(layer.index)
                        layers.mergeDown()
                    },
                    onDelete = {
                        layers.activate(layer.index)
                        layers.delete()
                    },
                )
            }
        }
        StatusLayerPopoverFooter(
            layers = layers,
            readOnly = readOnly,
            backgroundSummary = backgroundSummary,
            onOpenPageSetup = onOpenPageSetup,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun StatusLayerPopoverFooter(
    layers: LayerMenuActions,
    readOnly: Boolean,
    backgroundSummary: String,
    onOpenPageSetup: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (layers.hasSelection && layers.canManage && !readOnly) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp).height(1.dp).background(DesktopTheme.seam))
        Row(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .clip(DesktopTheme.popupRowShape)
                .hoverFill(DesktopTheme.popupRowShape)
                .clickable(role = Role.Button) { layers.moveSelectionHere(); onDismiss() }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Move selection to active layer", color = DesktopTheme.accent, style = DesktopTheme.label, maxLines = 1)
        }
    }
    if (backgroundSummary.isNotBlank()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp).height(1.dp).background(DesktopTheme.seam))
        Row(
            Modifier
                .fillMaxWidth()
                .height(24.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Background · $backgroundSummary",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            DesktopTextAction(
                label = "Setup…",
                enabled = !readOnly,
                tone = DesktopTheme.accent,
                minHeight = 20.dp,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 1.dp),
                showUnderline = false,
                onClick = { onDismiss(); onOpenPageSetup() },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatusLayerManagerRow(
    layer: LayerRowInfo,
    readOnly: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canMergeDown: Boolean,
    canDelete: Boolean,
    renaming: Boolean,
    onActivate: () -> Unit,
    onToggleVisible: () -> Unit,
    onBeginRename: () -> Unit,
    onCommitRename: (String) -> Unit,
    onCancelRename: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMergeDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val eyeLabel = if (layer.visible) "Hide ${layer.label}" else "Show ${layer.label}"

    Row(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(DesktopTheme.popupRowShape)
            .background(if (layer.active) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.popupRowShape)
            .hoverFill(DesktopTheme.popupRowShape, active = layer.active)
            .combinedClickable(
                interactionSource = interactions,
                indication = null,
                role = Role.Button,
                onClick = onActivate,
                onDoubleClick = onBeginRename,
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DesktopIconButton(description = eyeLabel, onClick = onToggleVisible, size = 20.dp, tooltip = eyeLabel) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(
                    if (layer.visible) DesktopChromeGlyph.EYE else DesktopChromeGlyph.EYE_OFF,
                    if (layer.visible) DesktopTheme.inkSecondary else DesktopTheme.inkMuted,
                )
            }
        }
        if (renaming) {
            InlineLayerRenameField(
                initial = layer.label,
                onCommit = onCommitRename,
                onCancel = onCancelRename,
                modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                text = layer.label,
                color = if (layer.visible) DesktopTheme.ink else DesktopTheme.inkMuted,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (!renaming && hovered && !readOnly) {
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically) {
                LayerMiniIcon(DesktopChromeGlyph.ARROW_UP, "Move layer up", canMoveUp, onClick = onMoveUp)
                LayerMiniIcon(DesktopChromeGlyph.ARROW_DOWN, "Move layer down", canMoveDown, onClick = onMoveDown)
                LayerMiniIcon(DesktopChromeGlyph.MERGE_DOWN, "Merge layer down", canMergeDown, onClick = onMergeDown)
                LayerMiniIcon(DesktopChromeGlyph.DELETE, "Delete layer", canDelete, destructive = true, onClick = onDelete)
            }
        } else if (!renaming) {
            Text(
                text = "${layer.elementCount}",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.numeric,
                maxLines = 1,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }
}

@Composable
private fun LayerMiniIcon(
    glyph: DesktopChromeGlyph,
    label: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    DesktopIconButton(
        description = label,
        onClick = onClick,
        size = 18.dp,
        enabled = enabled,
        tooltip = label,
    ) {
        Canvas(Modifier.size(10.dp)) {
            drawDesktopChromeGlyph(
                glyph,
                when {
                    !enabled -> DesktopTheme.inkMuted
                    destructive -> DesktopTheme.danger
                    else -> DesktopTheme.inkSecondary
                },
            )
        }
    }
}

@Composable
private fun InlineLayerRenameField(
    initial: String,
    onCommit: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Box(
        modifier
            .height(20.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = DesktopTheme.label.copy(color = DesktopTheme.ink),
            cursorBrush = SolidColor(DesktopTheme.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onCommit(text.trim()) }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false
                    else when (event.key) {
                        Key.Escape -> { onCancel(); true }
                        else -> false
                    }
                }
                .semantics { contentDescription = "Rename layer field" },
        )
    }
    LaunchedEffect(Unit) { WindowKeys.focusField(owner, true) }
}
