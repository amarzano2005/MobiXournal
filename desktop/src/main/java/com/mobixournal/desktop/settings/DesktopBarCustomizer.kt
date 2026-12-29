package com.mobixournal.desktop.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.tools.DesktopCheckboxRow
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.drawBarToolItemGlyph

/**
 * Unified **Settings → Appearance & Layout → Customize bars** studio: configure and reorder tools
 * on both the Main toolbar and the Focus deck using the same Classic GTK3 grammar.
 */
@Composable
internal fun AppearanceBarCustomizerGroup(policy: DesktopSettingsState) {
    val target = policy.customizerTarget
    val isToolbar = target == BarCustomTarget.TOOLBAR
    val modified = if (isToolbar) {
        policy.toolbar.isModified || policy.toolbarLayout != ToolbarLayout.DEFAULT
    } else {
        policy.focus.isModified
    }
    SettingsGroup(
        title = "Customize bars",
        trailing = {
            SettingsSegmentedControl(
                options = BarCustomTarget.entries,
                selected = target,
                optionLabel = { it.label },
                onSelect = policy::chooseCustomizerTarget,
            )
        },
        onReset = {
            if (isToolbar) {
                policy.toolbar.resetDefaults()
                policy.chooseToolbarLayout(ToolbarLayout.DEFAULT)
                policy.noteChange("Main toolbar restored to defaults")
            } else {
                policy.focus.resetDefaults()
                policy.noteChange("Focus deck restored to defaults")
            }
        },
        resetEnabled = modified,
    ) {
        Box(Modifier.padding(vertical = 8.dp)) {
            BarCustomizerWell(policy = policy, isToolbar = isToolbar)
        }
        if (isToolbar) {
            ToolbarRow1Options(policy)
        } else {
            FocusBehaviorOptions(policy)
        }
    }
}

@Composable
private fun BarCustomizerWell(policy: DesktopSettingsState, isToolbar: Boolean) {
    val items = if (isToolbar) policy.toolbar.items else policy.focus.items
    val toolCount = items.count { it != BarToolItem.DIVIDER }
    var selectedIdx by remember(isToolbar) { mutableStateOf(0) }
    LaunchedEffect(items.size) {
        selectedIdx = selectedIdx.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    }
    SettingsStudioWell {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isToolbar) "Toolbar items (drag to reorder)" else "Focus deck items (drag to reorder)",
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.label,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (isToolbar) "$toolCount tools" else "$toolCount / ${BarToolItem.FOCUS_MAX_TOOLS} slots",
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.numeric,
                )
            }
            ActiveBarStrip(
                items = items,
                selectedIdx = selectedIdx,
                isToolbar = isToolbar,
                onSelect = { selectedIdx = it },
                onMoveStep = { from, delta ->
                    val dest = (from + delta).coerceIn(0, items.lastIndex)
                    if (dest != from) {
                        if (isToolbar) policy.toolbar.moveItem(from, dest) else policy.focus.moveItem(from, dest)
                        selectedIdx = dest
                    }
                },
            )
            SelectedSlotBar(
                items = items,
                selectedIdx = selectedIdx,
                isToolbar = isToolbar,
                onMove = { delta ->
                    val dest = (selectedIdx + delta).coerceIn(0, items.lastIndex)
                    if (dest != selectedIdx) {
                        if (isToolbar) policy.toolbar.moveItem(selectedIdx, dest) else policy.focus.moveItem(selectedIdx, dest)
                        selectedIdx = dest
                    }
                },
                onRemove = {
                    val removed = if (isToolbar) policy.toolbar.removeAt(selectedIdx) else policy.focus.removeAt(selectedIdx)
                    if (removed) {
                        policy.noteChange("Removed item from ${if (isToolbar) "Main toolbar" else "Focus deck"}")
                    } else {
                        val min = if (isToolbar) BarToolItem.TOOLBAR_MIN_TOOLS else BarToolItem.FOCUS_MIN_TOOLS
                        policy.noteChange("Keep at least $min tool${if (min > 1) "s" else ""} on the bar")
                    }
                },
                onInsertDivider = {
                    policy.toolbar.insertDividerAfter(selectedIdx)
                    policy.noteChange("Inserted toolbar divider")
                },
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.borderSubtle))
            BarToolCatalogGrid(
                activeItems = items,
                isToolbar = isToolbar,
                onToggle = { item ->
                    val ok = if (isToolbar) policy.toolbar.toggleItem(item) else policy.focus.toggleItem(item)
                    if (ok) {
                        val nowActive = item in (if (isToolbar) policy.toolbar.items else policy.focus.items)
                        policy.noteChange("${if (nowActive) "Added" else "Removed"} ${item.label}")
                        if (nowActive) {
                            selectedIdx = (if (isToolbar) policy.toolbar.items else policy.focus.items).indexOf(item).coerceAtLeast(0)
                        }
                    } else {
                        policy.noteChange(
                            if (item in items) "Cannot remove the minimum required tools"
                            else "Focus deck holds up to ${BarToolItem.FOCUS_MAX_TOOLS} tools",
                        )
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveBarStrip(
    items: List<BarToolItem>,
    selectedIdx: Int,
    isToolbar: Boolean,
    onSelect: (Int) -> Unit,
    onMoveStep: (from: Int, delta: Int) -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { idx, item ->
            DraggableBarChip(
                item = item,
                selected = idx == selectedIdx,
                onClick = { onSelect(idx) },
                onDragStep = { delta -> onMoveStep(idx, delta) },
            )
        }
        Box(
            Modifier
                .height(28.dp)
                .clip(DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isToolbar) "Ink / Text controls" else "Ink \u00B7 Actions \u00B7 Exit",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
            )
        }
    }
}

@Composable
private fun DraggableBarChip(
    item: BarToolItem,
    selected: Boolean,
    onClick: () -> Unit,
    onDragStep: (Int) -> Unit,
) {
    var dragAccum by remember { mutableStateOf(0f) }
    val currentDragStep by rememberUpdatedState(onDragStep)
    val isSep = item == BarToolItem.DIVIDER
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val bg = when {
        selected -> DesktopTheme.activeSlot
        isSep -> Color.Transparent
        hovered -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    val borderColor = if (selected || (focused && keyboard)) DesktopTheme.accent else DesktopTheme.borderSubtle
    Box(
        Modifier
            .height(28.dp)
            .then(if (isSep) Modifier.width(14.dp) else Modifier.padding(horizontal = 0.dp))
            .clip(DesktopTheme.controlShape)
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, borderColor, DesktopTheme.controlShape)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = item.label }
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onDragCancel = { dragAccum = 0f },
                    onDragEnd = { dragAccum = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        dragAccum += amount.x
                        if (dragAccum > 32f) {
                            dragAccum = 0f
                            currentDragStep(1)
                        } else if (dragAccum < -32f) {
                            dragAccum = 0f
                            currentDragStep(-1)
                        }
                    },
                )
            }
            .padding(horizontal = if (isSep) 0.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isSep) {
            Box(Modifier.width(1.dp).height(14.dp).background(if (selected) DesktopTheme.accent else DesktopTheme.inkMuted))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Canvas(Modifier.size(14.dp)) {
                    drawBarToolItemGlyph(item, if (selected) DesktopTheme.accent else DesktopTheme.chromeInk)
                }
                if (item.hasMenu) {
                    Canvas(Modifier.size(8.dp)) {
                        drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, if (selected) DesktopTheme.accent else DesktopTheme.inkMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedSlotBar(
    items: List<BarToolItem>,
    selectedIdx: Int,
    isToolbar: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onInsertDivider: () -> Unit,
) {
    val item = items.getOrNull(selectedIdx) ?: return
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(item.label, color = DesktopTheme.ink, style = DesktopTheme.label)
        DesktopIconButton(
            description = "Move left",
            onClick = { onMove(-1) },
            enabled = selectedIdx > 0,
            size = 28.dp,
            tooltip = "Move left",
        ) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.CHEVRON_LEFT,
                    if (selectedIdx > 0) DesktopTheme.ink else DesktopTheme.inkMuted,
                )
            }
        }
        DesktopIconButton(
            description = "Move right",
            onClick = { onMove(1) },
            enabled = selectedIdx < items.lastIndex,
            size = 28.dp,
            tooltip = "Move right",
        ) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.CHEVRON_RIGHT,
                    if (selectedIdx < items.lastIndex) DesktopTheme.ink else DesktopTheme.inkMuted,
                )
            }
        }
        MiniActionBtn("Remove", enabled = true, onClick = onRemove)
        Spacer(Modifier.weight(1f))
        if (isToolbar) {
            MiniActionBtn("+ Divider", enabled = item != BarToolItem.DIVIDER && selectedIdx < items.lastIndex, onClick = onInsertDivider)
        }
    }
}

@Composable
private fun MiniActionBtn(label: String, enabled: Boolean, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    Box(
        Modifier
            .height(SettingsMetrics.CONTROL_HEIGHT)
            .clip(DesktopTheme.controlShape)
            .background(
                when {
                    !enabled -> DesktopTheme.control.copy(alpha = 0.45f)
                    hovered -> DesktopTheme.controlHover
                    else -> DesktopTheme.control
                },
                DesktopTheme.controlShape,
            )
            .border(
                1.dp,
                if (focused && keyboard && enabled) DesktopTheme.accent else DesktopTheme.borderSubtle,
                DesktopTheme.controlShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(enabled = enabled, interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted,
            style = DesktopTheme.label,
        )
    }
}

@Composable
private fun BarToolCatalogGrid(
    activeItems: List<BarToolItem>,
    isToolbar: Boolean,
    onToggle: (BarToolItem) -> Unit,
) {
    val categories = listOf(BarToolCategory.WRITING, BarToolCategory.DRAWING, BarToolCategory.SELECT_PAGE)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Add or toggle tools", color = DesktopTheme.inkSecondary, style = DesktopTheme.label, modifier = Modifier.weight(1f))
            Text(
                if (isToolbar) "Click to show or hide" else "2\u2013${BarToolItem.FOCUS_MAX_TOOLS} tools",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
            )
        }
        categories.forEach { category ->
            val group = BarToolItem.CATALOG_ITEMS.filter { it.category == category }
            Text(category.label, color = DesktopTheme.inkMuted, style = DesktopTheme.eyebrow)
            group.chunked(4).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    rowItems.forEach { item ->
                        CatalogItemButton(
                            item = item,
                            active = item in activeItems,
                            modifier = Modifier.weight(1f),
                            onClick = { onToggle(item) },
                        )
                    }
                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CatalogItemButton(
    item: BarToolItem,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    Row(
        modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(
                when {
                    active -> DesktopTheme.activeSlot
                    hovered -> DesktopTheme.hoverSlot
                    else -> DesktopTheme.panelField
                },
                DesktopTheme.controlShape,
            )
            .border(
                1.dp,
                if (active || (focused && keyboard)) DesktopTheme.accent else DesktopTheme.borderSubtle,
                DesktopTheme.controlShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(13.dp)) {
            drawBarToolItemGlyph(item, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
        }
        Text(
            text = item.label,
            color = if (active) DesktopTheme.accent else DesktopTheme.inkSecondary,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (active) {
            Canvas(Modifier.size(9.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolbarRow1Options(policy: DesktopSettingsState) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Top row actions", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToolbarActionGroup.entries.forEach { group ->
                DesktopCheckboxRow(
                    label = group.label,
                    checked = policy.toolbar.isActionVisible(group),
                    fillWidth = false,
                    onChange = {
                        policy.toolbar.toggleActionGroup(group)
                        policy.noteChange("${group.label} updated")
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusBehaviorOptions(policy: DesktopSettingsState) {
    val focus = policy.focus
    SettingsCheckRow(
        label = "Enter full screen automatically",
        note = "Switch to full screen (F11) when entering Focus mode and restore the window on exit.",
        checked = focus.autoFullScreen,
        onChange = {
            focus.chooseAutoFullScreen(it)
            policy.noteChange(
                if (it) "Focus mode will enter full screen automatically"
                else "Focus mode will keep the current window state",
            )
        },
    )
    SettingsSegmentedRow(
        label = "Floating deck position",
        note = "Edge where the Focus deck docks. You can also drag or click its grip handle.",
        options = FocusDeckDock.entries,
        selected = focus.dock,
        optionLabel = { it.label },
        onSelect = {
            focus.chooseDock(it)
            policy.noteChange("Focus deck position set to ${it.label}")
        },
    )
    SettingsSegmentedRow(
        label = "Ink controls",
        note = "Balanced keeps widths and swatches inline; Minimal uses one chip; Hidden hides ink controls.",
        options = FocusDeckStyle.entries,
        selected = focus.style,
        optionLabel = { it.label },
        onSelect = {
            focus.chooseStyle(it)
            policy.noteChange("Focus deck ink controls set to ${it.label}")
        },
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DesktopCheckboxRow("More tools menu", focus.showMoreMenu, { focus.chooseShowMoreMenu(it) }, fillWidth = false)
        DesktopCheckboxRow("Undo / Redo", focus.showUndoRedo, { focus.chooseShowUndoRedo(it) }, fillWidth = false)
        DesktopCheckboxRow("Save button", focus.showSave, { focus.chooseShowSave(it) }, fillWidth = false)
        DesktopCheckboxRow("Page and zoom overlay", focus.showHud, { focus.chooseShowHud(it) }, fillWidth = false)
    }
}
