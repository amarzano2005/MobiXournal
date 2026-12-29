package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.io.saveOrPick
import com.mobixournal.desktop.settings.BarCustomTarget
import com.mobixournal.desktop.settings.BarToolItem
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.ToolbarActionGroup
import com.mobixournal.desktop.settings.ToolbarLayout
import com.mobixournal.desktop.sheet.circuitFamilyOf
import com.mobixournal.desktop.sheet.guideSlotGlyph
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.HeaderAudioPill
import com.mobixournal.desktop.shell.PageMenuPanel
import com.mobixournal.desktop.shell.ShellCommand
import com.mobixournal.desktop.shell.drawSavingArc
import com.mobixournal.desktop.shell.inkActions
import com.mobixournal.desktop.shell.isSaving
import com.mobixournal.desktop.shell.noteEdit
import com.mobixournal.desktop.shell.rememberSavingTurn
import com.mobixournal.render.CircuitFamily

internal val TOOLBAR_ROW_HEIGHT = 32.dp
internal val TOOLBAR_TWO_ROW_HEIGHT = 64.dp
internal val TOOLBAR_BUTTON_SIZE = 26.dp
internal val TOOLBAR_GLYPH_SIZE = 15.dp

private enum class ToolbarMenu { NONE, PAGE, ERASER, TEXT, LINES, SHAPES, STEM, CIRCUITS, SELECT, GUIDES }

/**
 * Classic GTK3 / Xournal++ 2-row horizontal toolbar (with optional 1-row compact mode).
 *
 * - Row 1 (32 dp): Sidebar, File (New/Open/Save/Export PDF), Undo/Redo, Cut/Copy/Paste,
 *   Page navigation/add/menu/delete, and Audio transport (Find and Preferences live in the unified title bar).
 * - Row 2 (32 dp): All tools with submenu chevrons (restoring Shapes variants, Scalene dialog,
 *   STEM, and Circuit pickers) + seamless right half swapping between ink controls and compact
 *   text formatting with zero canvas jump.
 */
@Composable
internal fun DesktopToolbar(
    state: DesktopShellState,
    activeTab: DesktopTab,
    onOpenPicker: () -> Unit,
    onSavePicker: () -> Unit,
    onExportPdfPicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    audio: DesktopAudioSession? = DesktopAudioSession,
    compactOneRow: Boolean = state.prefs.toolbarLayout == ToolbarLayout.ONE_ROW,
    modifier: Modifier = Modifier,
) {
    var contextMenuOpen by remember { mutableStateOf(false) }
    val contextGuard = remember { DismissGuard() }
    Box(
        modifier
            .fillMaxWidth()
            .then(pointerBarrier())
            .onSecondaryClick { if (contextGuard.mayOpen(Unit)) contextMenuOpen = true },
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (compactOneRow) {
                ToolbarCompactRow(state, activeTab, onOpenPicker, onSavePicker, onInsertImagePicker, audio)
            } else {
                ToolbarActionRow(state, activeTab, onOpenPicker, onSavePicker, onExportPdfPicker, audio)
                ToolbarToolsRow(state, activeTab, onInsertImagePicker)
            }
        }
        if (contextMenuOpen) {
            ToolbarContextMenu(
                layout = state.prefs.toolbarLayout,
                onChooseLayout = { state.prefs.chooseToolbarLayout(it) },
                onCustomize = { state.prefs.openBarCustomizer(BarCustomTarget.TOOLBAR) },
                onDismiss = { contextGuard.closed(Unit); contextMenuOpen = false },
            )
        }
    }
}

@Composable
private fun ToolbarActionRow(
    state: DesktopShellState,
    activeTab: DesktopTab,
    onOpenPicker: () -> Unit,
    onSavePicker: () -> Unit,
    onExportPdfPicker: () -> Unit,
    audio: DesktopAudioSession?,
) {
    var pageMenuOpen by remember { mutableStateOf(false) }
    val pageGuard = remember { DismissGuard() }
    val canCutCopy = activeTab.selection != null || activeTab.pdfTextSelection != null || !activeTab.pickedPages.isEmpty
    val canPaste = state.clipboard.elements.isNotEmpty() || !state.pagesSection.pageClipboard.isEmpty
    val pages = state.stripState.pages
    val turn = rememberSavingTurn(state.isSaving)
    val tb = state.prefs.toolbar
    val showSidebar = tb.isActionVisible(ToolbarActionGroup.SIDEBAR)
    val showFile = tb.isActionVisible(ToolbarActionGroup.FILE)
    val showHistory = tb.isActionVisible(ToolbarActionGroup.HISTORY)
    val showClipboard = tb.isActionVisible(ToolbarActionGroup.CLIPBOARD)
    val showPages = tb.isActionVisible(ToolbarActionGroup.PAGES)
    val showAudio = audio != null && tb.isActionVisible(ToolbarActionGroup.AUDIO)
    val showFocus = tb.isActionVisible(ToolbarActionGroup.FOCUS)
    var wroteGroup = false
    val sepIfNeeded: @Composable () -> Unit = { if (wroteGroup) ToolbarSep() }

    Row(
        Modifier
            .fillMaxWidth()
            .height(TOOLBAR_ROW_HEIGHT)
            .bandSurface(DesktopTheme.glass)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (showSidebar) {
                ToolbarChromeButton(DesktopChromeGlyph.SIDEBAR, "Toggle sidebar", "F12", picked = state.sidebarVisible) {
                    state.toggleSidebar()
                }
                wroteGroup = true
            }
            if (showFile) {
                sepIfNeeded()
                ToolbarFileButtons(state, activeTab, onOpenPicker, onSavePicker, onExportPdfPicker, turn.value)
                wroteGroup = true
            }
            if (showHistory) {
                sepIfNeeded()
                ToolbarChromeButton(DesktopChromeGlyph.UNDO, "Undo", "Ctrl+Z", enabled = activeTab.canUndo) {
                    state.apply(ShellCommand.UNDO)
                }
                ToolbarChromeButton(DesktopChromeGlyph.REDO, "Redo", "Ctrl+Shift+Z", enabled = activeTab.canRedo) {
                    state.apply(ShellCommand.REDO)
                }
                wroteGroup = true
            }
            if (showClipboard) {
                sepIfNeeded()
                ToolbarEditGroup(state, canCutCopy, canPaste)
                wroteGroup = true
            }
            if (showPages) {
                sepIfNeeded()
                ToolbarPageGroup(
                    pages, pageMenuOpen,
                    onToggleMenu = { if (pageMenuOpen) pageMenuOpen = false else if (pageGuard.mayOpen(Unit)) pageMenuOpen = true },
                    onDismissMenu = { pageGuard.closed(Unit); pageMenuOpen = false },
                )
                wroteGroup = true
            }
            if (showAudio) {
                sepIfNeeded()
                HeaderAudioPill(
                    audio = audio!!,
                    tab = { activeTab },
                    onAudioTap = { state.selectTool(DesktopTool.AUDIO) },
                    onRecordingFinalized = { state.noteEdit() },
                )
                wroteGroup = true
            }
        }
        if (showFocus) {
            ToolbarChromeButton(
                glyph = DesktopChromeGlyph.FULLSCREEN,
                tooltip = if (state.prefs.focusMode) "Exit focus mode" else "Focus mode",
                shortcut = "Ctrl+Shift+F",
                picked = state.prefs.focusMode,
            ) { state.apply(ShellCommand.TOGGLE_FOCUS_MODE) }
        }
    }
}

@Composable
private fun ToolbarFileButtons(
    state: DesktopShellState,
    activeTab: DesktopTab,
    onOpenPicker: () -> Unit,
    onSavePicker: () -> Unit,
    onExportPdfPicker: () -> Unit,
    saveTurn: Float,
) {
    ToolbarChromeButton(DesktopChromeGlyph.NEW, "New notebook", "Ctrl+N") { state.newDocument() }
    ToolbarChromeButton(DesktopChromeGlyph.OPEN, "Open", "Ctrl+O", onClick = onOpenPicker)
    DesktopIconButton(
        description = "Save",
        onClick = { state.saveOrPick(onSavePicker) },
        size = TOOLBAR_BUTTON_SIZE,
        enabled = activeTab.canSave,
        shortcut = "Ctrl+S",
    ) {
        Canvas(Modifier.size(TOOLBAR_GLYPH_SIZE)) {
            val c = if (activeTab.canSave) DesktopTheme.chromeInk else DesktopTheme.inkMuted
            if (state.isSaving) drawSavingArc(DesktopTheme.accent, saveTurn)
            else drawDesktopChromeGlyph(DesktopChromeGlyph.SAVE, c)
        }
    }
    DesktopIconButton(
        description = "Export PDF",
        onClick = onExportPdfPicker,
        size = TOOLBAR_BUTTON_SIZE,
        enabled = !activeTab.document.readOnly,
        shortcut = "Ctrl+E",
    ) {
        Canvas(Modifier.size(TOOLBAR_GLYPH_SIZE)) {
            val c = if (!activeTab.document.readOnly) DesktopTheme.documentRed else DesktopTheme.inkMuted
            drawDesktopChromeGlyph(DesktopChromeGlyph.PDF, c)
        }
    }
}

@Composable
private fun ToolbarEditGroup(state: DesktopShellState, canCutCopy: Boolean, canPaste: Boolean) {
    ToolbarChromeButton(DesktopChromeGlyph.CUT, "Cut", "Ctrl+X", enabled = canCutCopy) {
        state.apply(ShellCommand.CUT_SELECTION)
    }
    ToolbarChromeButton(DesktopChromeGlyph.COPY, "Copy", "Ctrl+C", enabled = canCutCopy) {
        state.apply(ShellCommand.COPY_SELECTION)
    }
    ToolbarChromeButton(DesktopChromeGlyph.PASTE, "Paste", "Ctrl+V", enabled = canPaste) {
        state.apply(ShellCommand.PASTE_CLIPBOARD)
    }
}

@Composable
private fun ToolbarPageGroup(
    pages: com.mobixournal.desktop.shell.PageMenuActions,
    pageMenuOpen: Boolean,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
) {
    ToolbarChromeButton(
        DesktopChromeGlyph.CHEVRON_LEFT, "Previous page", "PageUp",
        enabled = pages.canStep && pages.page > 0,
        onClick = pages.previousPage,
    )
    ToolbarChromeButton(
        DesktopChromeGlyph.CHEVRON_RIGHT, "Next page", "PageDown",
        enabled = pages.canStep && pages.page < pages.pageCount - 1,
        onClick = pages.nextPage,
    )
    ToolbarChromeButton(DesktopChromeGlyph.ADD, "Add page", enabled = pages.canManage, onClick = pages.addPage)
    Box {
        DesktopIconButton(
            description = "Page options",
            onClick = onToggleMenu,
            size = 18.dp,
            enabled = pages.canManage,
            picked = pageMenuOpen,
        ) {
            Canvas(Modifier.size(10.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.CHEVRON_DOWN,
                    if (pages.canManage) DesktopTheme.inkSecondary else DesktopTheme.inkMuted,
                )
            }
        }
        if (pageMenuOpen) {
            val provider = rememberToolbarPopupProvider()
            GlassPopup(
                popupPositionProvider = provider,
                onDismissRequest = onDismissMenu,
                properties = FloatingSurface,
            ) {
                PageMenuPanel(pages, onDismissMenu)
            }
        }
    }
    ToolbarChromeButton(DesktopChromeGlyph.DELETE, "Remove page", enabled = pages.canRemove, onClick = pages.removePage)
}

@Composable
private fun ToolbarToolsRow(
    state: DesktopShellState,
    activeTab: DesktopTab,
    onInsertImagePicker: () -> Unit,
) {
    val tool = state.tools.current
    var openMenu by remember { mutableStateOf(ToolbarMenu.NONE) }
    val guard = remember { DismissGuard() }
    val toggleMenu: (ToolbarMenu) -> Unit = { target ->
        if (openMenu == target) openMenu = ToolbarMenu.NONE
        else if (guard.mayOpen(target)) openMenu = target
    }
    val dismissMenu: (ToolbarMenu) -> Unit = { target ->
        guard.closed(target)
        if (openMenu == target) openMenu = ToolbarMenu.NONE
    }
    val showTextControls = tool == DesktopTool.TEXT || state.textBox.box != null
    Row(
        Modifier
            .fillMaxWidth()
            .height(TOOLBAR_ROW_HEIGHT)
            .bandSurface(DesktopTheme.glass)
            .bandDivider(BandEdge.BOTTOM, DesktopTheme.seam)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ToolbarToolButtons(state, openMenu, toggleMenu, dismissMenu, onInsertImagePicker)
        ToolbarSep()
        if (showTextControls) {
            DesktopToolbarText(
                textBox = state.textBox,
                fallbackInk = state.ink.colour,
                fallbackSizePt = textSizeFor(state.ink.width),
                onDone = { state.textBox.commit(activeTab, state::edited) },
                penPalette = state.penPalette,
                highlighterPalette = state.highlighterPalette,
            )
        } else {
            DesktopToolbarInk(
                tool = tool,
                ink = if (tool.inkTool() != null) state.ink else state.shapeInk,
                palette = if (tool == DesktopTool.HIGHLIGHTER) state.highlighterPalette else state.penPalette,
                actions = state.inkActions(onLineStyle = state::pickLineStyle),
            )
        }
    }
}

@Composable
private fun ToolbarToolButtons(
    state: DesktopShellState,
    openMenu: ToolbarMenu,
    toggleMenu: (ToolbarMenu) -> Unit,
    dismissMenu: (ToolbarMenu) -> Unit,
    onInsertImagePicker: () -> Unit,
) {
    val tool = state.tools.current
    val guides = state.stripState.guides
    val figures = state.prefs.figures.strip
    var lastLine by remember { mutableStateOf(DesktopTool.LINE) }
    if (tool in TOOLBAR_LINE_TOOLS) lastLine = tool
    var lastShape by remember { mutableStateOf(DesktopTool.RECTANGLE) }
    if (tool in TOOLBAR_SHAPE_TOOLS) lastShape = tool
    val linesFace = lastLine
    val shapesFace = lastShape
    val stemFace = tool.takeIf { it in TOOLBAR_STEM_TOOLS } ?: DesktopTool.PLOT
    val activeCircuitFamily = circuitFamilyOf(tool) ?: CircuitFamily.PASSIVE
    val guidesFace = tool.takeIf { it in GUIDE_TOOLS } ?: DesktopTool.SETSQUARE
    val selectFace = when (tool) {
        DesktopTool.LASSO -> DesktopTool.LASSO
        DesktopTool.BG_SELECT -> DesktopTool.BG_SELECT
        else -> DesktopTool.MARQUEE
    }
    val eraserFace = if (tool == DesktopTool.ERASER_WHOLE) DesktopTool.ERASER_WHOLE else DesktopTool.ERASER
    val textFace = if (tool == DesktopTool.MATH) DesktopTool.MATH else DesktopTool.TEXT

    state.prefs.toolbar.items.forEach { item ->
        when (item) {
            BarToolItem.DIVIDER -> ToolbarSep()
            BarToolItem.PEN -> ToolbarToolButton(DesktopTool.PEN, tool == DesktopTool.PEN, hasMenu = false) { state.selectTool(DesktopTool.PEN) }
            BarToolItem.HIGHLIGHTER -> ToolbarToolButton(DesktopTool.HIGHLIGHTER, tool == DesktopTool.HIGHLIGHTER, hasMenu = false) { state.selectTool(DesktopTool.HIGHLIGHTER) }
            BarToolItem.ERASER_GROUP -> ToolbarToolGroupButton(eraserFace, tool == DesktopTool.ERASER || tool == DesktopTool.ERASER_WHOLE, listOf(DesktopTool.ERASER, DesktopTool.ERASER_WHOLE), state, openMenu == ToolbarMenu.ERASER, { toggleMenu(ToolbarMenu.ERASER) }, { dismissMenu(ToolbarMenu.ERASER) })
            BarToolItem.TEXT_GROUP -> ToolbarToolGroupButton(textFace, tool == DesktopTool.TEXT || tool == DesktopTool.MATH, listOf(DesktopTool.TEXT, DesktopTool.MATH), state, openMenu == ToolbarMenu.TEXT, { toggleMenu(ToolbarMenu.TEXT) }, { dismissMenu(ToolbarMenu.TEXT) })
            BarToolItem.TEXT_ONLY -> ToolbarToolButton(DesktopTool.TEXT, tool == DesktopTool.TEXT, hasMenu = false) { state.selectTool(DesktopTool.TEXT) }
            BarToolItem.FORMULA -> ToolbarToolButton(DesktopTool.MATH, tool == DesktopTool.MATH, hasMenu = false) { state.selectTool(DesktopTool.MATH) }
            BarToolItem.LINES_GROUP -> ToolbarGroupSlot(linesFace, tool in TOOLBAR_LINE_TOOLS, openMenu == ToolbarMenu.LINES, { state.selectTool(linesFace) }, { toggleMenu(ToolbarMenu.LINES) }) {
                LinesToolbarPicker(tool, onSelect = state::selectTool) { dismissMenu(ToolbarMenu.LINES) }
            }
            BarToolItem.SHAPES_GROUP -> ToolbarGroupSlot(shapesFace, tool in TOOLBAR_SHAPE_TOOLS, openMenu == ToolbarMenu.SHAPES, { state.selectTool(shapesFace) }, { toggleMenu(ToolbarMenu.SHAPES) }, figureSlotGlyph(shapesFace, figures.shape)) {
                ShapesToolbarPicker(tool, figures, onSelect = state::selectTool) { dismissMenu(ToolbarMenu.SHAPES) }
            }
            BarToolItem.IMAGE -> ToolbarChromeButton(DesktopChromeGlyph.PICTURE, "Insert image", onClick = onInsertImagePicker)
            BarToolItem.STEM_GROUP -> ToolbarGroupSlot(stemFace, tool in TOOLBAR_STEM_TOOLS, openMenu == ToolbarMenu.STEM, { state.selectTool(stemFace) }, { toggleMenu(ToolbarMenu.STEM) }) {
                StemToolbarPicker(tool, onSelect = state::selectTool) { dismissMenu(ToolbarMenu.STEM) }
            }
            BarToolItem.AXES -> ToolbarToolButton(DesktopTool.AXES, tool == DesktopTool.AXES, hasMenu = false) { state.selectTool(DesktopTool.AXES) }
            BarToolItem.PLOT -> ToolbarToolButton(DesktopTool.PLOT, tool == DesktopTool.PLOT, hasMenu = false) { state.selectTool(DesktopTool.PLOT) }
            BarToolItem.TABLE -> ToolbarToolButton(DesktopTool.TABLE, tool == DesktopTool.TABLE, hasMenu = false) { state.selectTool(DesktopTool.TABLE) }
            BarToolItem.CIRCUITS_GROUP -> ToolbarCircuitSlot(state, circuitFamilyOf(tool) != null, activeCircuitFamily, openMenu == ToolbarMenu.CIRCUITS, { state.selectTool(tool.takeIf { circuitFamilyOf(it) != null } ?: DesktopTool.CIRCUIT) }, { toggleMenu(ToolbarMenu.CIRCUITS) }, { dismissMenu(ToolbarMenu.CIRCUITS) })
            BarToolItem.SELECT_GROUP -> ToolbarToolGroupButton(selectFace, tool == DesktopTool.MARQUEE || tool == DesktopTool.LASSO || tool == DesktopTool.BG_SELECT, listOf(DesktopTool.MARQUEE, DesktopTool.LASSO, DesktopTool.BG_SELECT), state, openMenu == ToolbarMenu.SELECT, { toggleMenu(ToolbarMenu.SELECT) }, { dismissMenu(ToolbarMenu.SELECT) })
            BarToolItem.HAND -> ToolbarToolButton(DesktopTool.HAND, tool == DesktopTool.HAND, hasMenu = false) { state.selectTool(DesktopTool.HAND) }
            BarToolItem.VERTICAL_SPACE -> ToolbarToolButton(DesktopTool.VERTICAL_SPACE, tool == DesktopTool.VERTICAL_SPACE, hasMenu = false) { state.selectTool(DesktopTool.VERTICAL_SPACE) }
            BarToolItem.GUIDES_GROUP -> ToolbarToolGroupButton(guidesFace, tool in GUIDE_TOOLS || guides.placed != null, listOf(DesktopTool.SETSQUARE, DesktopTool.COMPASS), state, openMenu == ToolbarMenu.GUIDES, { toggleMenu(ToolbarMenu.GUIDES) }, { dismissMenu(ToolbarMenu.GUIDES) }, guideSlotGlyph(guidesFace, guides.placed) ?: guidesFace.glyph, guides.onOff)
        }
    }
}

@Composable
private fun ToolbarToolGroupButton(
    face: DesktopTool,
    active: Boolean,
    members: List<DesktopTool>,
    state: DesktopShellState,
    menuOpen: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    glyphOverride: com.mobixournal.design.ToolGlyph = face.glyph,
    onOff: (() -> Unit)? = null,
) {
    ToolbarGroupSlot(face, active, menuOpen, { state.selectTool(face) }, onToggle, glyphOverride) {
        ToolGroupPicker(
            group = ToolGroup(members),
            selection = state.tools,
            onPick = { state.selectTool(it); onDismiss() },
            onDismiss = onDismiss,
            offset = toolbarPopupOffset(),
            onOff = onOff,
        )
    }
}

@Composable
private fun ToolbarCompactRow(
    state: DesktopShellState,
    activeTab: DesktopTab,
    onOpenPicker: () -> Unit,
    onSavePicker: () -> Unit,
    onInsertImagePicker: () -> Unit,
    audio: DesktopAudioSession?,
) {
    val tool = state.tools.current
    val tb = state.prefs.toolbar
    Row(
        Modifier
            .fillMaxWidth()
            .height(TOOLBAR_ROW_HEIGHT)
            .bandSurface(DesktopTheme.glass)
            .bandDivider(BandEdge.BOTTOM, DesktopTheme.seam)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (tb.isActionVisible(ToolbarActionGroup.SIDEBAR)) {
                ToolbarChromeButton(DesktopChromeGlyph.SIDEBAR, "Toggle sidebar", "F12", picked = state.sidebarVisible) {
                    state.toggleSidebar()
                }
            }
            if (tb.isActionVisible(ToolbarActionGroup.FILE)) {
                ToolbarChromeButton(DesktopChromeGlyph.OPEN, "Open", "Ctrl+O", onClick = onOpenPicker)
                ToolbarChromeButton(DesktopChromeGlyph.SAVE, "Save", "Ctrl+S", enabled = activeTab.canSave) {
                    state.saveOrPick(onSavePicker)
                }
            }
            if (tb.isActionVisible(ToolbarActionGroup.HISTORY)) {
                ToolbarChromeButton(DesktopChromeGlyph.UNDO, "Undo", "Ctrl+Z", enabled = activeTab.canUndo) {
                    state.apply(ShellCommand.UNDO)
                }
                ToolbarChromeButton(DesktopChromeGlyph.REDO, "Redo", "Ctrl+Shift+Z", enabled = activeTab.canRedo) {
                    state.apply(ShellCommand.REDO)
                }
            }
            ToolbarSep()
            tb.items.forEach { item ->
                if (item == BarToolItem.DIVIDER) {
                    ToolbarSep()
                } else if (item == BarToolItem.IMAGE) {
                    ToolbarChromeButton(DesktopChromeGlyph.PICTURE, "Insert image", onClick = onInsertImagePicker)
                } else {
                    val mapped = compactToolFor(item)
                    if (mapped != null) {
                        ToolbarToolButton(mapped, tool == mapped, hasMenu = false) { state.selectTool(mapped) }
                    }
                }
            }
            ToolbarSep()
            DesktopToolbarInk(
                tool = tool,
                ink = if (tool.inkTool() != null) state.ink else state.shapeInk,
                palette = if (tool == DesktopTool.HIGHLIGHTER) state.highlighterPalette else state.penPalette,
                actions = state.inkActions(onLineStyle = state::pickLineStyle),
            )
            if (audio != null && tb.isActionVisible(ToolbarActionGroup.AUDIO)) {
                ToolbarSep()
                HeaderAudioPill(
                    audio = audio,
                    tab = { activeTab },
                    onAudioTap = { state.selectTool(DesktopTool.AUDIO) },
                    onRecordingFinalized = { state.noteEdit() },
                )
            }
        }
        if (tb.isActionVisible(ToolbarActionGroup.FOCUS)) {
            ToolbarChromeButton(
                glyph = DesktopChromeGlyph.FULLSCREEN,
                tooltip = if (state.prefs.focusMode) "Exit focus mode" else "Focus mode",
                shortcut = "Ctrl+Shift+F",
                picked = state.prefs.focusMode,
            ) { state.apply(ShellCommand.TOGGLE_FOCUS_MODE) }
        }
    }
}

private fun compactToolFor(item: BarToolItem): DesktopTool? = when (item) {
    BarToolItem.PEN -> DesktopTool.PEN
    BarToolItem.HIGHLIGHTER -> DesktopTool.HIGHLIGHTER
    BarToolItem.ERASER_GROUP -> DesktopTool.ERASER
    BarToolItem.TEXT_GROUP, BarToolItem.TEXT_ONLY -> DesktopTool.TEXT
    BarToolItem.FORMULA -> DesktopTool.MATH
    BarToolItem.LINES_GROUP -> DesktopTool.LINE
    BarToolItem.SHAPES_GROUP -> DesktopTool.RECTANGLE
    BarToolItem.STEM_GROUP, BarToolItem.PLOT -> DesktopTool.PLOT
    BarToolItem.AXES -> DesktopTool.AXES
    BarToolItem.TABLE -> DesktopTool.TABLE
    BarToolItem.CIRCUITS_GROUP -> DesktopTool.CIRCUIT
    BarToolItem.SELECT_GROUP -> DesktopTool.MARQUEE
    BarToolItem.HAND -> DesktopTool.HAND
    BarToolItem.VERTICAL_SPACE -> DesktopTool.VERTICAL_SPACE
    BarToolItem.GUIDES_GROUP -> DesktopTool.SETSQUARE
    BarToolItem.IMAGE, BarToolItem.DIVIDER -> null
}
