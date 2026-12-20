package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.ui.theme.LocalChromeLayoutPolicy
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberChromeInk

/** Height of Row 1 (document tabs & naked header controls), below the status-bar inset. */
internal val HEADER_DOC_ROW_HEIGHT = 44.dp

/** Height of Row 2 (corner active-tool ring + dedicated STEM dock + horizontal Audio capsule). */
internal val HEADER_TOOLS_ROW_HEIGHT = 46.dp

/** Height of the borderless workspace-aligned tab strip shown directly over both split canvases. */
internal val SPLIT_TAB_BAR_HEIGHT = 34.dp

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
    endReservedDp: Dp = 0.dp,
    dividerAlpha: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val styleCallbacks = rememberToolbarStyleCallbacks(ui, pane.surface, settings, onSettingsChange)
    val indicator = @Composable {
        StandaloneToolIndicator(
            ui = ui,
            displayedTool = pane.heldBarrelTool ?: ui.tool,
            styleCallbacks = styleCallbacks,
            triangleKind = settings.triangleKind,
            trapezoidKind = settings.trapezoidKind,
        )
    }
    val audioPill = @Composable {
        AudioMiniCapsule(
            audio = audio,
            tool = ui.tool,
            vertical = false,
            frameless = true,
            onTool = { newTool -> pane.surface?.activateTool(newTool, ui, settings, onSettingsChange) },
        )
    }
    val showAudioCapsule = !LocalChromeLayoutPolicy.current.isCompact || audio.recording || audio.playing || audio.clipOn
    val fadingDivider = @Composable {
        if (dividerAlpha > 0.01f) {
            Box(Modifier.graphicsLayer { alpha = dividerAlpha }) { TopBarToolDivider(air = 4.dp) }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(HEADER_TOOLS_ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (railOnLeft) {
            indicator()
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                TopBarToolsRow(ui = ui, pane = pane, settings = settings, onSettingsChange = onSettingsChange)
            }
            if (showAudioCapsule) {
                Box(modifier = Modifier.padding(end = if (endReservedDp > 0.dp) 2.dp else 8.dp)) { audioPill() }
            }
            fadingDivider()
            if (endReservedDp > 0.dp) Spacer(Modifier.width(endReservedDp))
        } else {
            if (showAudioCapsule) {
                Box(modifier = Modifier.padding(start = 8.dp)) { audioPill() }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                TopBarToolsRow(ui = ui, pane = pane, settings = settings, onSettingsChange = onSettingsChange)
            }
            fadingDivider()
            if (endReservedDp > 0.dp) Spacer(Modifier.width(endReservedDp))
            indicator()
        }
    }
}

/**
 * Choreographs the header between single-pane (2 rows, 90 dp) and split view (1 unified 46 dp row):
 * the single-pane tab strip fades down while the tools row and rail glide upward by 44 dp in exact
 * lockstep with [splitProgress], keeping [actionsContent] and [searchOverlay] anchored cleanly.
 */
@Composable
internal fun EditorAnimatedHeaderContent(
    ui: EditorUiState,
    pane: PaneState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    audio: AudioUiState,
    railOnLeft: Boolean,
    splitProgress: Float,
    onRowRightWindowX: (Float) -> Unit,
    singleTabRow: @Composable (reservedEndDp: Dp) -> Unit,
    actionsContent: @Composable () -> Unit,
    searchOverlay: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val p = splitProgress.coerceIn(0f, 1f)
    val row1Px = with(density) { HEADER_DOC_ROW_HEIGHT.toPx() }
    val railWidthPx = with(density) { SideToolbarModernTotalWidth.toPx() }
    val tabSlidePx = with(density) { 10.dp.toPx() }
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    val bodyHeightDp = HEADER_TOOLS_ROW_HEIGHT + HEADER_DOC_ROW_HEIGHT * (1f - p)
    val reservedEndDp = with(density) { (actionsWidthPx * p).toDp() }
    val singleActionsEndDp = with(density) { actionsWidthPx.toDp() }
    val dividerAlpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
    val actionsShiftX = if (!railOnLeft) -railWidthPx * p else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .stableStatusBarsPadding()
            .height(bodyHeightDp)
            .clipToBounds()
            .onGloballyPositioned { coords ->
                onRowRightWindowX(coords.positionInWindow().x + coords.size.width)
            },
    ) {
        if (p < 0.99f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HEADER_DOC_ROW_HEIGHT)
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        alpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                        translationY = p * tabSlidePx
                    },
            ) {
                singleTabRow(singleActionsEndDp)
            }
        }
        EditorToolsStripRow(
            ui = ui,
            pane = pane,
            settings = settings,
            onSettingsChange = onSettingsChange,
            audio = audio,
            railOnLeft = railOnLeft,
            endReservedDp = reservedEndDp,
            dividerAlpha = dividerAlpha,
            modifier = Modifier
                .align(Alignment.TopStart)
                .graphicsLayer { translationY = (1f - p) * row1Px },
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .height(HEADER_DOC_ROW_HEIGHT + (HEADER_TOOLS_ROW_HEIGHT - HEADER_DOC_ROW_HEIGHT) * p)
                .padding(end = 4.dp)
                .graphicsLayer { translationX = actionsShiftX }
                .onSizeChanged { if (it.width > 0) actionsWidthPx = it.width },
            contentAlignment = Alignment.CenterEnd,
        ) {
            actionsContent()
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .height(HEADER_DOC_ROW_HEIGHT + (HEADER_TOOLS_ROW_HEIGHT - HEADER_DOC_ROW_HEIGHT) * p),
            contentAlignment = Alignment.CenterEnd,
        ) {
            searchOverlay()
        }
    }
}
