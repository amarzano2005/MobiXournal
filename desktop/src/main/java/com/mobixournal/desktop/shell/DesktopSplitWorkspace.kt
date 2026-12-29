package com.mobixournal.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.SplitLayoutMath
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.io.saveOrPick
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DismissGuard
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.MenuSurface
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.onSecondaryClick
import java.awt.Cursor
import kotlin.math.abs
import kotlin.math.roundToInt

private val SPLIT_DIVIDER_HIT = 6.dp
private val SPLIT_GRIP_WIDTH = 4.dp
private val SPLIT_GRIP_HEIGHT = 36.dp

private val SPLIT_PRESETS = listOf(
    "33 / 67" to (1f / 3f),
    "50 / 50" to 0.5f,
    "67 / 33" to (2f / 3f),
)

/**
 * Renders either a single pane or two Left | Right split panes separated by a draggable Classic GTK3
 * divider with magnetic detents (`33%`, `50%`, `67%`), ratio HUD, double-click reset, and A1 menu.
 */
@Composable
internal fun SplitWorkspace(
    state: DesktopShellState,
    tablet: DesktopTablet?,
    inFocusMode: Boolean,
    onSavePicker: () -> Unit,
    onExportPdfPicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val splitActive = state.panes.splitActive
    val mirrorColors = state.panes.mirrorDotColors()
    if (!splitActive) {
        val tab = state.panes.primary.active ?: return
        PaneColumn(
            state = state,
            paneIndex = 0,
            tab = tab,
            tablet = tablet,
            inFocusMode = inFocusMode,
            splitActive = false,
            mirrorColors = mirrorColors,
            onSavePicker = onSavePicker,
            onExportPdfPicker = onExportPdfPicker,
            onInsertImagePicker = onInsertImagePicker,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val totalPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val handlePx = with(density) { SPLIT_DIVIDER_HIT.toPx() }
        val (leftPx, rightPx) = SplitLayoutMath.paneSpans(totalPx, state.panes.splitFraction, handlePx)
        val leftDp = with(density) { leftPx.toDp() }
        val rightDp = with(density) { rightPx.toDp() }

        Row(Modifier.fillMaxSize()) {
            val leftTab = state.panes.primary.active
            if (leftTab != null) {
                PaneColumn(
                    state = state,
                    paneIndex = 0,
                    tab = leftTab,
                    tablet = tablet,
                    inFocusMode = inFocusMode,
                    splitActive = true,
                    mirrorColors = mirrorColors,
                    onSavePicker = onSavePicker,
                    onExportPdfPicker = onExportPdfPicker,
                    onInsertImagePicker = onInsertImagePicker,
                    modifier = Modifier.width(leftDp).fillMaxHeight(),
                )
            }
            DesktopSplitDivider(
                totalPx = totalPx,
                fraction = state.panes.splitFraction,
                dragging = dragging,
                onDragging = { dragging = it },
                onFraction = { f -> state.panes.setFraction(f, snap = true) },
                onReset = { state.panes.resetFraction() },
                onSwapPanes = { state.panes.swapPanes() },
                onMirrorActive = { state.apply(ShellCommand.MIRROR_TAB_IN_SPLIT) },
                onCloseSplit = { state.panes.exitSplit() },
            )
            val rightTab = state.panes.secondary.active
            if (rightTab != null) {
                PaneColumn(
                    state = state,
                    paneIndex = 1,
                    tab = rightTab,
                    tablet = tablet,
                    inFocusMode = inFocusMode,
                    splitActive = true,
                    mirrorColors = mirrorColors,
                    onSavePicker = onSavePicker,
                    onExportPdfPicker = onExportPdfPicker,
                    onInsertImagePicker = onInsertImagePicker,
                    modifier = Modifier.width(rightDp).fillMaxHeight(),
                )
            }
        }

        if (dragging) {
            val pct = (SplitLayoutMath.clampFraction(state.panes.splitFraction) * 100f).roundToInt()
            SplitRatioHud(
                text = "$pct% \u00B7 ${100 - pct}%",
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset((leftPx - 32f).roundToInt().coerceAtLeast(8), with(density) { 40.dp.roundToPx() }) },
            )
        }
    }
}

@Composable
private fun PaneColumn(
    state: DesktopShellState,
    paneIndex: Int,
    tab: DesktopTab,
    tablet: DesktopTablet?,
    inFocusMode: Boolean,
    splitActive: Boolean,
    mirrorColors: Map<String, Int>,
    onSavePicker: () -> Unit,
    onExportPdfPicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneTabs = state.panes.tabsFor(paneIndex)
    val focused = !splitActive || state.panes.activePane == paneIndex

    Column(
        modifier.pointerInput(paneIndex, state) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press || event.type == PointerEventType.Scroll) {
                        state.panes.focusPane(paneIndex)
                    }
                }
            }
        },
    ) {
        if (!inFocusMode) {
            Header(
                tabs = paneTabs,
                saving = state.isSaving && paneTabs.active?.session === state.saveState.request?.tab?.session,
                paneFocused = focused,
                splitActive = splitActive,
                mirrorColors = mirrorColors,
                onActivate = { index ->
                    state.panes.focusPane(paneIndex)
                    paneTabs.activate(index)
                },
                onClose = { index -> state.requestCloseTabInPane(paneIndex, index) },
                onCloseOthers = { index -> state.requestCloseOtherTabsInPane(paneIndex, index) },
                onSaveTab = { index ->
                    state.panes.focusPane(paneIndex)
                    paneTabs.activate(index)
                    state.saveOrPick(onSavePicker)
                },
                onSaveAsTab = { index ->
                    state.panes.focusPane(paneIndex)
                    paneTabs.activate(index)
                    onSavePicker()
                },
                onExportPdfTab = { index ->
                    state.panes.focusPane(paneIndex)
                    paneTabs.activate(index)
                    onExportPdfPicker()
                },
                onMove = { from, to -> paneTabs.move(from, to) },
                onNew = {
                    state.panes.focusPane(paneIndex)
                    state.newDocument()
                },
                onOpenInSplit = { index -> state.panes.openInSplit(paneIndex, index, state::createBlankTab) },
                onMoveToOtherPane = { index -> state.panes.moveTabToPane(paneIndex, index, 1 - paneIndex) },
                onMirrorInSplit = { index -> state.panes.mirrorTab(paneIndex, index) },
            )
        }
        WorkspaceCanvas(
            state = state,
            paneIndex = paneIndex,
            tab = tab,
            tablet = tablet,
            onInsertImagePicker = onInsertImagePicker,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

@Composable
private fun DesktopSplitDivider(
    totalPx: Float,
    fraction: Float,
    dragging: Boolean,
    onDragging: (Boolean) -> Unit,
    onFraction: (Float) -> Unit,
    onReset: () -> Unit,
    onSwapPanes: () -> Unit,
    onMirrorActive: () -> Unit,
    onCloseSplit: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val menuGuard = remember { DismissGuard() }
    var dragStartFraction by remember { mutableFloatStateOf(fraction) }
    var dragAccumulated by remember { mutableFloatStateOf(0f) }

    val latestFraction by rememberUpdatedState(fraction)
    val latestTotal by rememberUpdatedState(totalPx)
    val latestOnFraction by rememberUpdatedState(onFraction)
    val latestOnDragging by rememberUpdatedState(onDragging)
    val latestOnReset by rememberUpdatedState(onReset)
    val highlighted = hovered || dragging || menuOpen

    Box(
        Modifier
            .width(SPLIT_DIVIDER_HIT)
            .fillMaxHeight()
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
            .hoverable(interaction)
            .onSecondaryClick { if (menuGuard.mayOpen(Unit)) menuOpen = true }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { latestOnReset() },
                    onTap = { if (menuGuard.mayOpen(Unit)) menuOpen = true },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        dragStartFraction = latestFraction
                        dragAccumulated = 0f
                        latestOnDragging(true)
                    },
                    onDragEnd = { latestOnDragging(false) },
                    onDragCancel = { latestOnDragging(false) },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulated += dragAmount.x
                        latestOnFraction(
                            SplitLayoutMath.fractionAfterDrag(dragStartFraction, dragAccumulated, latestTotal),
                        )
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(if (highlighted) 2.dp else 1.dp)
                .fillMaxHeight()
                .background(if (highlighted) DesktopTheme.accent else DesktopTheme.seam),
        )
        if (highlighted) {
            Box(
                Modifier
                    .width(SPLIT_GRIP_WIDTH)
                    .height(SPLIT_GRIP_HEIGHT)
                    .clip(DesktopTheme.surfaceShape)
                    .background(DesktopTheme.accent, DesktopTheme.surfaceShape),
            )
        }
        if (menuOpen) {
            val closeMenu = { menuGuard.closed(Unit); menuOpen = false }
            SplitDividerPopup(
                fraction = fraction,
                onPreset = { target -> onFraction(target); closeMenu() },
                onSwapPanes = { closeMenu(); onSwapPanes() },
                onMirrorActive = { closeMenu(); onMirrorActive() },
                onCloseSplit = { closeMenu(); onCloseSplit() },
                onDismiss = closeMenu,
            )
        }
    }
}

@Composable
private fun SplitDividerPopup(
    fraction: Float,
    onPreset: (Float) -> Unit,
    onSwapPanes: () -> Unit,
    onMirrorActive: () -> Unit,
    onCloseSplit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val provider = remember {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = (anchorBounds.center.x - popupContentSize.width / 2)
                    .coerceIn(8, (windowSize.width - popupContentSize.width - 8).coerceAtLeast(8))
                val y = (anchorBounds.center.y - popupContentSize.height / 2)
                    .coerceIn(8, (windowSize.height - popupContentSize.height - 8).coerceAtLeast(8))
                return IntOffset(x, y)
            }
        }
    }
    GlassPopup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = MenuSurface,
    ) {
        Column(Modifier.glassSurface().width(MenuMetrics.width).padding(MenuMetrics.inset)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SPLIT_PRESETS.forEach { (label, target) ->
                    val selected = abs(fraction - target) < 0.02f
                    Box(
                        Modifier
                            .weight(1f)
                            .height(24.dp)
                            .clip(DesktopTheme.controlShape)
                            .background(
                                if (selected) DesktopTheme.activeSlot else DesktopTheme.panelField,
                                DesktopTheme.controlShape,
                            )
                            .border(
                                1.dp,
                                if (selected) DesktopTheme.accent else DesktopTheme.borderSubtle,
                                DesktopTheme.controlShape,
                            )
                            .clickable { onPreset(target) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) DesktopTheme.accent else DesktopTheme.inkSecondary,
                            style = DesktopTheme.numeric,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            MenuDivider()
            MenuRow(label = "Swap panes", glyph = ChromeGlyph.SWAP_HORIZ, onClick = onSwapPanes)
            MenuRow(
                label = "Mirror active tab",
                glyph = ChromeGlyph.MIRROR_PANE,
                shortcut = "Ctrl+Shift+\\",
                onClick = onMirrorActive,
            )
            MenuDivider()
            MenuRow(label = "Close split view", glyph = ChromeGlyph.CLOSE, onClick = onCloseSplit)
        }
    }
}

@Composable
private fun SplitRatioHud(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(DesktopTheme.surfaceShape)
            .background(DesktopTheme.popupSurface, DesktopTheme.surfaceShape)
            .border(1.dp, DesktopTheme.border, DesktopTheme.surfaceShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = DesktopTheme.ink, style = DesktopTheme.numeric)
    }
}
