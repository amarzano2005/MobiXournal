package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.ui.theme.LocalChromeLayoutPolicy
import com.mobixournal.ui.theme.rememberChromeInk
import kotlin.math.roundToInt

/** Height of Row 1 (document tabs & naked header controls), below the status-bar inset. */
internal val HEADER_DOC_ROW_HEIGHT = 44.dp

/** Height of Row 2 (corner active-tool ring + dedicated STEM dock + horizontal Audio capsule). */
internal val HEADER_TOOLS_ROW_HEIGHT = 46.dp

/** Height of the workspace-aligned tab strip shown directly over both split canvases (matches full view). */
internal val SPLIT_TAB_BAR_HEIGHT = TAB_STRIP_HEIGHT

/**
 * Row 1 right-hand document and navigation actions: naked glyphs at rest directly on the header band,
 * grouped with [TopBarToolDivider] hairlines instead of individual floating glass capsules.
 */
@Composable
internal fun EditorDocumentActions(
    ui: EditorUiState,
    pane: PaneState,
    stripTabs: TabsUiState,
    settings: AppSettings?,
    onSettingsChange: ((AppSettings) -> Unit)?,
    onOpen: () -> Unit,
    onNewTab: () -> Unit,
    onSave: () -> Unit,
    onImportPdf: () -> Unit,
    onExportPagePng: () -> Unit,
    onExportPageSvg: () -> Unit,
    onSavePortableCopy: () -> Unit,
    onShare: (ShareFormat) -> Unit,
    onSaveAsFormat: (com.mobixournal.format.SaveFormat) -> Unit,
    splitView: Boolean,
    onToggleSplitView: () -> Unit,
    searchProgressProvider: () -> Float = { 0f },
    onSearchAnchorRightWindowX: (Float) -> Unit = {},
) {
    val chromePolicy = LocalChromeLayoutPolicy.current
    val chromeInk = rememberChromeInk()

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (chromePolicy.showInlineNavigation) {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = (1f - searchProgressProvider() * 2.5f).coerceIn(0f, 1f)
                },
            ) {
                NavigationCapsule(ui)
            }
        }
        if (chromePolicy.showInlineSearchWhenClosed) {
            SearchTriggerButton(
                open = pane.searchOpen,
                progressProvider = searchProgressProvider,
                onOpen = { pane.searchOpen = true },
                modifier = Modifier.onGloballyPositioned { coords ->
                    onSearchAnchorRightWindowX(coords.positionInWindow().x + coords.size.width)
                },
            )
        }
        if (chromePolicy.showInlineNavigation || chromePolicy.showInlineSearchWhenClosed) {
            TopBarToolDivider(air = 4.dp)
        }
        UndoRedoButtons(pane = pane, chromeInk = chromeInk)
        TopBarToolDivider(air = 4.dp)
        QuickPdfExport(ui, pane)
        SaveControl(enabled = !pane.isReadOnly && stripTabs.canSave, onSave = onSave)
        EditorOverflowMenu(
            ui = ui,
            pane = pane,
            stripTabs = stripTabs,
            settings = settings,
            onSettingsChange = onSettingsChange,
            onOpen = onOpen,
            onNewTab = onNewTab,
            onSave = onSave,
            onImportPdf = onImportPdf,
            onExportPagePng = onExportPagePng,
            onExportPageSvg = onExportPageSvg,
            onSavePortableCopy = onSavePortableCopy,
            onShare = onShare,
            onSaveAsFormat = onSaveAsFormat,
            splitView = splitView,
            onToggleSplitView = onToggleSplitView,
        )
    }
}

@Composable
internal fun HeaderActionButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    container: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(container)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun UndoRedoButtons(pane: PaneState, chromeInk: Color) {
    val undoEnabled = !pane.isReadOnly && pane.canUndo
    val redoEnabled = !pane.isReadOnly && pane.canRedo
    HeaderActionButton(onClick = { pane.surface?.undo() }, enabled = undoEnabled) {
        Icon(
            ChromeGlyph.UNDO.imageVector(),
            contentDescription = "Undo",
            tint = if (undoEnabled) chromeInk else chromeInk.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
    HeaderActionButton(onClick = { pane.surface?.redo() }, enabled = redoEnabled) {
        Icon(
            ChromeGlyph.REDO.imageVector(),
            contentDescription = "Redo",
            tint = if (redoEnabled) chromeInk else chromeInk.copy(alpha = 0.38f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Row 2 of the header: places the frameless [StandaloneToolIndicator] directly above the rail's column
 * (forming the pivot of the L-frame), gives the full remaining width to [TopBarToolsRow], and keeps a
 * compact horizontal [AudioMiniCapsule] on the opposite side.
 */
@Composable
internal fun EditorToolsStripRow(
    ui: EditorUiState,
    pane: PaneState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    audio: AudioUiState,
    railOnLeft: Boolean,
    splitView: Boolean = false,
    actionsWidthPx: Int = 0,
    dividerWidthPx: Int = 0,
    splitProgressProvider: () -> Float = { if (splitView) 1f else 0f },
    searchProgressProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var audioWidthPx by remember { mutableIntStateOf(0) }
    val styleCallbacks = rememberToolbarStyleCallbacks(ui, pane.surface, settings, onSettingsChange)
    val indicator = @Composable {
        StandaloneToolIndicator(
            ui = ui, displayedTool = pane.heldBarrelTool ?: ui.tool, styleCallbacks = styleCallbacks,
            triangleKind = settings.triangleKind, trapezoidKind = settings.trapezoidKind,
        )
    }
    val audioPill = @Composable {
        AudioMiniCapsule(
            audio = audio, tool = ui.tool, vertical = false, frameless = true,
            onTool = { newTool -> pane.surface?.activateTool(newTool, ui, settings, onSettingsChange) },
        )
    }
    val showAudioCapsule = !LocalChromeLayoutPolicy.current.isCompact || audio.recording || audio.playing || audio.clipOn
    val audioEndReserveDp = if (showAudioCapsule) with(density) { audioWidthPx.toDp() } + 8.dp else 0.dp
    val splitReservePx = actionsWidthPx + dividerWidthPx
    val splitEndReserveDp = if (splitView) {
        (with(density) { splitReservePx.toDp() } - 4.dp).coerceAtLeast(0.dp)
    } else 0.dp
    val toolsEndReserveDp = if (railOnLeft) audioEndReserveDp + splitEndReserveDp else splitEndReserveDp

    Box(modifier = modifier.fillMaxWidth().height(HEADER_TOOLS_ROW_HEIGHT)) {
        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (railOnLeft) {
                indicator()
                Box(
                    modifier = Modifier.weight(1f).padding(end = toolsEndReserveDp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    TopBarToolsRow(ui = ui, pane = pane, settings = settings, onSettingsChange = onSettingsChange)
                }
            } else {
                if (showAudioCapsule) {
                    Box(modifier = Modifier.padding(start = 8.dp)) { audioPill() }
                }
                Box(
                    modifier = Modifier.weight(1f).padding(end = toolsEndReserveDp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    TopBarToolsRow(ui = ui, pane = pane, settings = settings, onSettingsChange = onSettingsChange)
                }
                indicator()
            }
        }
        if (railOnLeft && showAudioCapsule) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
                    .onSizeChanged { if (it.width > 0) audioWidthPx = it.width }
                    .graphicsLayer {
                        val p = splitProgressProvider().coerceIn(0f, 1f)
                        val s = searchProgressProvider().coerceIn(0f, 1f)
                        translationX = -(splitReservePx - with(density) { 4.dp.toPx() }) * p
                        alpha = 1f - p * (s * 2.5f).coerceIn(0f, 1f)
                    },
            ) {
                audioPill()
            }
        }
    }
}

/**
 * Choreographs the header between single-pane (2 rows, 90 dp) and split view (1 unified 46 dp row)
 * strictly in layout/draw phases (zero per-frame recomposition or `onSizeChanged` feedback loops).
 */
@Composable
internal fun EditorAnimatedHeaderContent(
    ui: EditorUiState,
    pane: PaneState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    audio: AudioUiState,
    railOnLeft: Boolean,
    splitView: Boolean,
    splitProgressProvider: () -> Float,
    searchProgressProvider: () -> Float = { 0f },
    onRowRightWindowX: (Float) -> Unit,
    singleTabRow: @Composable (reservedEndDp: Dp) -> Unit,
    actionsContent: @Composable () -> Unit,
    searchOverlay: @Composable () -> Unit,
) {
    val controller = LocalChromeInsetController.current
    DisposableEffect(controller) {
        controller.animatedHeaderActive = true
        onDispose { controller.animatedHeaderActive = false }
    }
    val density = LocalDensity.current
    val docRowPx = with(density) { HEADER_DOC_ROW_HEIGHT.toPx() }
    val toolsRowPx = with(density) { HEADER_TOOLS_ROW_HEIGHT.toPx() }
    val fullHeightPx = (docRowPx + toolsRowPx).roundToInt()
    val railWidthPx = with(density) { SideToolbarModernTotalWidth.toPx() }
    val tabSlidePx = with(density) { 10.dp.toPx() }
    val centerShiftYPx = with(density) { 1.dp.toPx() }
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    var dividerWidthPx by remember { mutableIntStateOf(0) }
    val singleActionsEndDp = with(density) { actionsWidthPx.toDp() }
    val latestSplitProgress by rememberUpdatedState(splitProgressProvider)
    val latestSearchProgress by rememberUpdatedState(searchProgressProvider)
    val showSingleTabRow by remember { derivedStateOf { latestSplitProgress() < 0.5f } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .stableStatusBarsPadding()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = fullHeightPx, maxHeight = fullHeightPx))
                val p = latestSplitProgress().coerceIn(0f, 1f)
                val clipH = (toolsRowPx + docRowPx * (1f - p)).roundToInt().coerceIn(1, fullHeightPx)
                layout(placeable.width, clipH) { placeable.placeRelative(0, 0) }
            }
            .onGloballyPositioned { coords ->
                onRowRightWindowX(coords.positionInWindow().x + coords.size.width)
            },
    ) {
        if (showSingleTabRow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HEADER_DOC_ROW_HEIGHT)
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        val p = latestSplitProgress().coerceIn(0f, 1f)
                        alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                        translationY = p * tabSlidePx
                    },
            ) {
                singleTabRow(singleActionsEndDp)
            }
        }
        EditorToolsStripRow(
            ui = ui, pane = pane, settings = settings, onSettingsChange = onSettingsChange,
            audio = audio, railOnLeft = railOnLeft, splitView = splitView,
            actionsWidthPx = actionsWidthPx, dividerWidthPx = dividerWidthPx,
            splitProgressProvider = splitProgressProvider,
            searchProgressProvider = searchProgressProvider,
            modifier = Modifier
                .align(Alignment.TopStart)
                .graphicsLayer {
                    val p = latestSplitProgress().coerceIn(0f, 1f)
                    translationY = (1f - p) * docRowPx
                },
        )
        EditorHeaderActionsSlot(
            railOnLeft = railOnLeft,
            railWidthPx = railWidthPx,
            centerShiftYPx = centerShiftYPx,
            splitProgressProvider = { latestSplitProgress() },
            searchProgressProvider = { latestSearchProgress() },
            onDividerWidth = { dividerWidthPx = it },
            onActionsWidth = { actionsWidthPx = it },
            actionsContent = actionsContent,
            modifier = Modifier.align(Alignment.TopEnd),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .height(HEADER_DOC_ROW_HEIGHT)
                .graphicsLayer { translationY = latestSplitProgress().coerceIn(0f, 1f) * centerShiftYPx },
            contentAlignment = Alignment.CenterEnd,
        ) {
            searchOverlay()
        }
    }
}

@Composable
private fun EditorHeaderActionsSlot(
    railOnLeft: Boolean,
    railWidthPx: Float,
    centerShiftYPx: Float,
    splitProgressProvider: () -> Float,
    searchProgressProvider: () -> Float,
    onDividerWidth: (Int) -> Unit,
    onActionsWidth: (Int) -> Unit,
    actionsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(HEADER_DOC_ROW_HEIGHT)
            .padding(end = 4.dp)
            .graphicsLayer {
                val p = splitProgressProvider().coerceIn(0f, 1f)
                translationX = if (!railOnLeft) -railWidthPx * p else 0f
                translationY = p * centerShiftYPx
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .onSizeChanged { if (it.width > 0) onDividerWidth(it.width) }
                .graphicsLayer {
                    val p = splitProgressProvider().coerceIn(0f, 1f)
                    val s = searchProgressProvider().coerceIn(0f, 1f)
                    alpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f) * (1f - s * 2.5f).coerceIn(0f, 1f)
                },
        ) {
            TopBarToolDivider(air = 4.dp)
        }
        Box(
            modifier = Modifier.onSizeChanged { if (it.width > 0) onActionsWidth(it.width) },
            contentAlignment = Alignment.CenterEnd,
        ) {
            actionsContent()
        }
    }
}
