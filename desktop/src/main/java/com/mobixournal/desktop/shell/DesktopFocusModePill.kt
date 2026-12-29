package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.settings.BarCustomTarget
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.FocusDeckDock
import com.mobixournal.desktop.settings.FocusDeckStyle
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.FocusDeckContextMenu
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.desktopSurfaceFade
import com.mobixournal.desktop.tools.onSecondaryClick
import com.mobixournal.desktop.tools.pointerBarrier
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure edge resolver for dragging the floating Focus deck: picks the nearest canvas edge using
 * normalized distances so wide and tall windows behave symmetrically.
 */
internal fun resolveFocusDockEdge(x: Float, y: Float, width: Float, height: Float): FocusDeckDock {
    val w = width.coerceAtLeast(1f)
    val h = height.coerceAtLeast(1f)
    val left = (x / w).coerceIn(0f, 1f)
    val right = ((w - x) / w).coerceIn(0f, 1f)
    val top = (y / h).coerceIn(0f, 1f)
    val bottom = ((h - y) / h).coerceIn(0f, 1f)
    val best = min(min(top, bottom), min(left, right))
    return when (best) {
        bottom -> FocusDeckDock.BOTTOM
        top -> FocusDeckDock.TOP
        left -> FocusDeckDock.LEFT
        else -> FocusDeckDock.RIGHT
    }
}

private fun FocusDeckDock.toAlignment(): Alignment = when (this) {
    FocusDeckDock.BOTTOM -> Alignment.BottomCenter
    FocusDeckDock.TOP -> Alignment.TopCenter
    FocusDeckDock.LEFT -> Alignment.CenterStart
    FocusDeckDock.RIGHT -> Alignment.CenterEnd
}

/**
 * Hosts the redesigned Classic GTK3 floating Focus deck and bottom-right page/zoom micro-HUD inside
 * the canvas box, so both stay centered/aligned relative to the sheet when the on-demand Inspector opens.
 */
@Composable
internal fun DesktopFocusOverlay(
    state: DesktopShellState,
    tab: DesktopTab,
    onSavePicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dock = state.prefs.focus.dock
    var dockPreview by remember { mutableStateOf<FocusDeckDock?>(null) }
    GlassPresence(visible = state.prefs.focusMode) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val containerWidthPx = constraints.maxWidth.toFloat()
            val containerHeightPx = constraints.maxHeight.toFloat()
            val hudClearBottom = if (dock == FocusDeckDock.BOTTOM && maxWidth < 860.dp) 54.dp else 12.dp
            dockPreview?.let { preview ->
                FocusDockPreviewBar(
                    edge = preview,
                    modifier = Modifier.align(preview.toAlignment()).padding(6.dp),
                )
            }
            DesktopFocusDeck(
                state = state,
                tab = tab,
                containerSize = containerWidthPx to containerHeightPx,
                onDockPreview = { dockPreview = it },
                onSavePicker = onSavePicker,
                onInsertImagePicker = onInsertImagePicker,
                modifier = Modifier
                    .align(dock.toAlignment())
                    .desktopSurfaceFade(),
            )
            if (state.prefs.focus.showHud) {
                DesktopFocusHud(
                    state = state,
                    tab = tab,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = hudClearBottom)
                        .desktopSurfaceFade(),
                )
            }
        }
    }
}

@Composable
private fun FocusDockPreviewBar(edge: FocusDeckDock, modifier: Modifier = Modifier) {
    val sizeMod = if (edge.isVertical) {
        Modifier.width(3.dp).fillMaxHeight(0.32f)
    } else {
        Modifier.fillMaxWidth(0.32f).height(3.dp)
    }
    Box(
        modifier
            .then(sizeMod)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.accent, DesktopTheme.controlShape),
    )
}

@Composable
private fun DesktopFocusDeck(
    state: DesktopShellState,
    tab: DesktopTab,
    containerSize: Pair<Float, Float>,
    onDockPreview: (FocusDeckDock?) -> Unit,
    onSavePicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = state.prefs.focus
    val dock = focus.dock
    val vertical = dock.isVertical
    var deckOrigin by remember { mutableStateOf(Offset.Zero) }
    var deckSize by remember { mutableStateOf(IntSize.Zero) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var contextOpen by remember { mutableStateOf(false) }
    val contextGuard = remember { DismissGuard() }
    val chromeMod = Modifier
        .then(pointerBarrier())
        .onSecondaryClick { if (contextGuard.mayOpen(Unit)) contextOpen = true }
        .clip(DesktopTheme.surfaceShape)
        .background(DesktopTheme.popupSurface, DesktopTheme.surfaceShape)
        .border(1.dp, if (dragging) DesktopTheme.accent else DesktopTheme.border, DesktopTheme.surfaceShape)
        .padding(
            horizontal = if (vertical) 3.dp else 4.dp,
            vertical = if (vertical) 4.dp else 3.dp,
        )
    val resolveEdge: (Offset) -> FocusDeckDock = { delta ->
        val cx = deckOrigin.x + deckSize.width / 2f + delta.x
        val cy = deckOrigin.y + deckSize.height / 2f + delta.y
        resolveFocusDockEdge(cx, cy, containerSize.first, containerSize.second)
    }
    val grip: @Composable () -> Unit = {
        FocusDeckGripHandle(
            vertical = vertical,
            dragging = dragging,
            onCycle = { focus.chooseDock(dock.next()) },
            onDragStart = { dragging = true; dragOffset = Offset.Zero; onDockPreview(dock) },
            onDragDelta = { delta ->
                dragOffset += delta
                onDockPreview(resolveEdge(dragOffset))
            },
            onDragEnd = {
                val target = if (dragOffset.getDistance() > 20f) resolveEdge(dragOffset) else null
                dragOffset = Offset.Zero
                dragging = false
                onDockPreview(null)
                if (target != null) focus.chooseDock(target)
            },
            onDragCancel = { dragOffset = Offset.Zero; dragging = false; onDockPreview(null) },
        )
    }

    Box(
        modifier = modifier
            .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .padding(12.dp)
            .onGloballyPositioned { coords ->
                if (!dragging) {
                    deckOrigin = coords.positionInParent()
                    deckSize = coords.size
                }
            },
    ) {
        if (vertical) {
            Column(chromeMod, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                grip()
                FocusDeckBody(state, tab, dock, onSavePicker, onInsertImagePicker)
            }
        } else {
            Row(chromeMod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                grip()
                FocusDeckBody(state, tab, dock, onSavePicker, onInsertImagePicker)
            }
        }
        if (contextOpen) {
            FocusDeckContextMenu(
                focus = focus,
                dock = dock,
                onCollapse = { focus.chooseCollapsed(true) },
                onCustomize = { state.prefs.openBarCustomizer(BarCustomTarget.FOCUS) },
                onExit = { state.prefs.chooseFocusMode(false) },
                onDismiss = { contextGuard.closed(Unit); contextOpen = false },
            )
        }
    }
}

@Composable
private fun FocusDeckBody(
    state: DesktopShellState,
    tab: DesktopTab,
    dock: FocusDeckDock,
    onSavePicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
) {
    val focus = state.prefs.focus
    val vertical = dock.isVertical
    val showInk = focus.style != FocusDeckStyle.HIDDEN
    if (focus.collapsed) {
        FocusCollapsedControls(state, dock)
        return
    }
    FocusDeckTools(state, dock, onInsertImagePicker)
    if (showInk) {
        FocusDeckSep(vertical)
        FocusDeckInkSection(state, tab, dock, focus.style)
    }
    FocusDeckSep(vertical)
    FocusDeckActionsAndExit(
        state = state,
        tab = tab,
        dock = dock,
        onSavePicker = onSavePicker,
        onCollapse = { focus.chooseCollapsed(true) },
        onExit = { state.prefs.chooseFocusMode(false) },
    )
}

@Composable
private fun FocusCollapsedControls(state: DesktopShellState, dock: FocusDeckDock) {
    val tool = state.tools.current
    val activeColour = if (tool.inkTool() != null) state.ink.colour else state.shapeInk.colour
    val expandGlyph = when (dock) {
        FocusDeckDock.BOTTOM -> DesktopChromeGlyph.CHEVRON_UP
        FocusDeckDock.TOP -> DesktopChromeGlyph.CHEVRON_DOWN
        FocusDeckDock.LEFT -> DesktopChromeGlyph.CHEVRON_RIGHT
        FocusDeckDock.RIGHT -> DesktopChromeGlyph.CHEVRON_LEFT
    }
    Box {
        DesktopIconButton("Expand focus deck", { state.prefs.focus.chooseCollapsed(false) }, size = 26.dp) {
            Canvas(Modifier.size(15.dp)) { drawToolGlyph(tool.glyph, DesktopTheme.accent) }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(3.dp)
                .size(6.dp)
                .clip(DesktopTheme.controlShape)
                .background(Color(activeColour), DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.popupSurface, DesktopTheme.controlShape),
        )
    }
    DesktopIconButton("Expand focus deck", { state.prefs.focus.chooseCollapsed(false) }, size = 20.dp) {
        Canvas(Modifier.size(10.dp)) { drawDesktopChromeGlyph(expandGlyph, DesktopTheme.inkSecondary) }
    }
    DesktopIconButton("Exit focus mode", { state.prefs.chooseFocusMode(false) }, size = 22.dp, shortcut = "Esc") {
        Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.chromeInk) }
    }
}

@Composable
private fun FocusDeckGripHandle(
    vertical: Boolean,
    dragging: Boolean,
    onCycle: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val startState by rememberUpdatedState(onDragStart)
    val deltaState by rememberUpdatedState(onDragDelta)
    val endState by rememberUpdatedState(onDragEnd)
    val cancelState by rememberUpdatedState(onDragCancel)
    Box {
        Box(
            Modifier
                .size(width = if (vertical) 24.dp else 16.dp, height = if (vertical) 16.dp else 24.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (hovered || dragging) DesktopTheme.hoverSlot else Color.Transparent, DesktopTheme.controlShape)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(interactionSource = interactions, indication = null, role = Role.Button, onClick = onCycle)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { startState() },
                        onDragCancel = { cancelState() },
                        onDragEnd = { endState() },
                        onDrag = { change, amount ->
                            change.consume()
                            deltaState(amount)
                        },
                    )
                }
                .semantics { contentDescription = "Move focus deck" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.DRAG_HANDLE,
                    if (hovered || dragging) DesktopTheme.ink else DesktopTheme.inkMuted,
                )
            }
        }
        DesktopTooltip(label = "Drag to move \u00B7 Click to cycle edge", visible = hovered && !dragging)
    }
}

@Composable
internal fun FocusDeckSep(vertical: Boolean) {
    Box(
        if (vertical) {
            Modifier.padding(vertical = 3.dp).width(18.dp).height(1.dp).background(DesktopTheme.toolbarSep)
        } else {
            Modifier.padding(horizontal = 3.dp).width(1.dp).height(18.dp).background(DesktopTheme.toolbarSep)
        },
    )
}
