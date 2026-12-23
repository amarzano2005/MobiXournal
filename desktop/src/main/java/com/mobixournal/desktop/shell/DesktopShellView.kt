package com.mobixournal.desktop.shell
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.io.saveOrPick
import com.mobixournal.desktop.tools.selectTool
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.io.DesktopExportQueue
import com.mobixournal.desktop.io.DragHoverOverlay
import com.mobixournal.desktop.io.ExportRequest
import com.mobixournal.desktop.io.ExportWorker
import com.mobixournal.desktop.io.ImportPdfDialog
import com.mobixournal.desktop.io.ImportPdfHost
import com.mobixournal.desktop.io.OpenFailureCard
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.DesktopUpdatesHost
import com.mobixournal.desktop.settings.FirstRunFormatHost
import com.mobixournal.desktop.settings.SettingsSurface
import com.mobixournal.desktop.tools.CloseDialogHost
import com.mobixournal.desktop.tools.ColourPanelHost
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.ScaleneTrapezoidDialog
import com.mobixournal.desktop.tools.ScaleneTriangleDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.tools.ContextualPropertyBar
import com.mobixournal.desktop.tools.glassSurface
import java.io.File
import com.mobixournal.desktop.shell.search.setSearchQuery
import com.mobixournal.desktop.shell.search.stepSearch
import com.mobixournal.desktop.shell.search.closeSearch

/**
 * The shell as the drawing in `docs/ui-modernization.md` lays it out: a header carrying the tab strip,
 * a sidebar in a lane of its own beside the canvas, the page on the desk, and the status bar under it.
 *
 * The bands are **glass, and the page is not underneath them**: the header and the status bar take their
 * own rows and the canvas takes the rectangle that is left, so no band ever lies on the sheet
 * (`docs/chrome.md`). Everything that floats — the failed-open card — may sit over the page, because it
 * comes and goes with a gesture. The two jobs that wait for the edits to go quiet are [DesktopQuiet.kt]'s.
 *
 * It lives apart from [DesktopShellState] because they are two jobs — the window's state and commands, and
 * the rows that draw them — and because `SourceStructureTest` keeps both files inside the budget.
 */
@Composable
internal fun DesktopShell(
    state: DesktopShellState,
    onOpenPicker: () -> Unit,
    /** The system Save As picker, opened from the menu and from `Ctrl+Shift+S`. */
    onSavePicker: () -> Unit = {},
    /** Where a **portable copy** goes: the one command that writes a second file beside this one. */
    onPortableCopyPicker: () -> Unit = {},
    /** The PDF picker behind the menu's **Import PDF** row (`ImportPdfDialog` asks where the pages go). */
    onImportPdfPicker: () -> Unit = {},
    onInsertImagePicker: () -> Unit = {},
    /** Where the export's PDF should go, opened from the menu and from `Ctrl+E`. */
    onExportPdfPicker: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The window's devices, or null in a test that has none — the canvas then keeps the mouse path. */
    tablet: DesktopTablet? = null,
    menuBarState: DesktopMenuBarState = remember { DesktopMenuBarState() },
    onExit: () -> Unit = {},
) {
    SaveWorker(state)
    ThumbnailRefresh(state); AutoSave(state)   // the third quiet job (DesktopQuiet.kt)
    // The field's answer, walked off the UI thread once per settled query (`DesktopSearch.kt`).
    SearchRunner(state.active)
    LaunchedEffect(onInsertImagePicker) { state.onInsertImagePicker = onInsertImagePicker }
    // The Export As card is hosted below the bands, so the portable export's picker is handed down.
    LaunchedEffect(onPortableCopyPicker) { state.onPortableCopyPicker = onPortableCopyPicker }
    RecoverySnapshots(state)
    // The audio pill follows the document on screen; a clip left behind is let go (`DesktopAudioSession`).
    LaunchedEffect(state.active?.key) {
        DesktopAudioSession.leaveTab()
        DesktopAudioSession.noteAudioPresence(state.active)
    }
    // The one export in flight, written off the UI thread (`DesktopExportCommands.kt`).
    ExportWorker(state)
    androidx.compose.runtime.CompositionLocalProvider(com.mobixournal.desktop.ink.LocalDesktopEyedropper provides state.eyedropper) {
    Column(
        modifier
            .fillMaxSize()
            .background(DesktopTheme.desk)
            .pointerInput(menuBarState) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (
                            event.type == PointerEventType.Press &&
                            menuBarState.armed &&
                            menuBarState.openMenu == null
                        ) {
                            menuBarState.dismiss()
                        }
                    }
                }
            },
    ) {
        val menuActions = buildShellMenuBarActions(
            state = state,
            onOpenPicker = onOpenPicker,
            onSavePicker = onSavePicker,
            onImportPdfPicker = onImportPdfPicker,
            onExportPdfPicker = onExportPdfPicker,
            onExit = onExit,
        )
        DesktopMenuBar(menuState = menuBarState, actions = menuActions)
        Header(
            tabs = state.tabs,
            // The Save glyph is the window's answer to "is it saved?", so it is the one that turns while
            // the bytes go out (`SavingArc`); the page keeps its own `SavingBadge` beside it.
            saving = state.isSaving,
            sidebarVisible = state.sidebarVisible,
            onActivate = { index -> state.tabs.activate(index) },
            onClose = { index -> state.requestCloseTab(index) },
            onCloseOthers = { index -> state.requestCloseOtherTabs(index) },
            onSaveTab = { index ->
                state.tabs.activate(index)
                state.saveOrPick(onSavePicker)
            },
            onSaveAsTab = { index ->
                state.tabs.activate(index)
                onSavePicker()
            },
            onExportPdfTab = { index ->
                state.tabs.activate(index)
                onExportPdfPicker()
            },
            onMove = { from, to -> state.tabs.move(from, to) },
            onNew = { state.newDocument() },
            onOpen = onOpenPicker,
            onSave = { state.saveOrPick(onSavePicker) },   // the same fork as `Ctrl+S`
            onSaveAs = onSavePicker,
            onPortableCopy = onPortableCopyPicker,
            onExportAs = { state.openExportAs() },
            onExportPdf = onExportPdfPicker,
            onImportPdf = onImportPdfPicker,
            // The pages' folder is the picker's question — the one the native dialog can ask and AWT
            // could not, which is why this used to write beside the document without asking.
            onExportSvg = { exportPages("Export the pages as SVG into a folder") { folder -> ExportRequest.Svg(folder) } },
            // The raster of the same pages, one PNG each, through the same worker.
            onExportPng = { exportPages("Export the pages as PNG into a folder") { folder -> ExportRequest.Png(folder) } },
            // The page's two commands live in the tool strips now, after their divider
            // (`ToolStrips.PageSetupSlots`): the header keeps the file and the view.
            onToggleSidebar = { state.toggleSidebar() },
            // The two history steps and the two file commands are the same commands the keys and the
            // menu reach: a header button is a third door, never a third implementation.
            onUndo = { state.apply(ShellCommand.UNDO) },
            onRedo = { state.apply(ShellCommand.REDO) },
            onSettings = { state.apply(ShellCommand.OPEN_SETTINGS) },
            // The menu's Pen parameters row: opens the dedicated Pen parameters modal over the sheet.
            onPenParameters = { state.penParametersOpen = true },
            // The recording pill, left of Save: record, pause, play, the take's clock and its level — and
            // the door to the audio tap, now that the tool strip has no slot for it.
            audio = DesktopAudioSession,
            onAudioTap = { state.selectTool(DesktopTool.AUDIO) },
            onRecordingFinalized = { state.noteEdit() },
            // The search field: the shell keeps the text and the answer on the tab, so the band, the
            // results list and the page highlight cannot disagree.
            onSearch = { query -> state.setSearchQuery(query) },
            onSearchNext = { state.stepSearch(forward = true) },
            onSearchPrevious = { state.stepSearch(forward = false) },
            onSearchClose = { state.closeSearch() },
            // The pages' menu on the band: the one set of page commands, left of the search field.
            pages = state.stripState.pages,
            // The Layers door, inside that same capsule and to the right of Pages: the page's stack, and
            // every edit the tablet's own manager offers (`DesktopLayers`).
            layers = state.layersSection.menuActions(),
            // The menu's Search row still runs `Ctrl+F`'s command; the field itself floats on demand.
        )
        state.active?.let { activeTab ->
            ShellContextBar(state, activeTab, onInsertImagePicker)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            WorkspaceBody(state, tablet, onOpenPicker)
            FloatingFindHost(state)
            GlassPresence(state.prefs.open) {
        SettingsSurface(state.prefs, state.paletteEditor, state.highlighterPaletteEditor)
    }
            FigureDialogHost(state)
        }
        StatusBar(
            state.active,
            tablet,
            state.prefs.frameTime,
            state.pageRefusal,
            DesktopOpens.opening,
            // The zoom readout is the band's one door: a click on the percentage is `Ctrl+1` — back to 100 %.
            onCommand = { state.apply(it) },
        )
    }
    }
}

/**
 * The document's own half: the notice when nothing is open, the workspace when something is, and the
 * floating surfaces the window raises over the page.
 *
 * Apart from [DesktopShell] so the Settings branch is one `if` at the top rather than a condition threaded
 * through every card the page can raise (`SourceStructureTest` keeps both files inside the budget).
 */
@Composable
private fun BoxScope.WorkspaceBody(
    state: DesktopShellState,
    tablet: DesktopTablet?,
    onOpen: () -> Unit,
) {
    val tab = state.active
    // Whichever of the two owns the window **arrives** rather than replaces: opening a document springs
    // the page in, and closing the last one springs the entry screen back, because a cut between the two
    // read as the window having been reloaded.
    ScreenEntrance(key = tab == null) {
        when {
            // With nothing open the notice owns the window; with a document open the card floats over it
            // instead, so an unopenable file cannot hide the one you were reading.
            tab == null && state.failure != null -> Notice(state.failure!!.title, state.failure!!.detail)
            // Nothing open is the window's **entry screen**: a sheet to start, the Open command, and the
            // notebooks opened lately ([EntryScreen]).
            tab == null -> EntryScreen(state, onOpen)
            // The strips in their lanes, the sidebar and the page: `DesktopWorkspace.kt`.
            else -> PageWorkspace(state, tab, tablet)
        }
    }
    // The header Save button already shows a spinning arc (`drawSavingArc`) while saving.
    if (tab != null) {
        state.failure?.let { reported ->
            OpenFailureCard(
                failure = reported,
                onDismiss = { state.dismissFailure() },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
            )
        }
    }
    ColourPanelHost(state)
    PageSetupHost(state)
    PenParametersHost(state)
    ImportPdfHost(state)
    // **Export PDF**'s question: which pages, asked before the system's destination picker opens.
    ExportPdfHost()
    // The menu's **Export As** card: the same three commands its answers name, run through the worker.
    ExportAsHost(
        state = state,
        onPng = { exportPages("Export the pages as PNG into a folder") { folder -> ExportRequest.Png(folder) } },
        onSvg = { exportPages("Export the pages as SVG into a folder") { folder -> ExportRequest.Svg(folder) } },
    )
    FirstRunFormatHost(state.prefs)
    // The launch check's answer, and the door out for a newer MSI: hosted by the shell, not by the settings
    // panel, because it arrives whether or not the reader is looking at Settings (`docs/updates.md`).
    DesktopUpdatesHost()
    PageRangeHost(state)
    // The rename card: the layer menu's one question that needs the keyboard.
    LayerRenameHost(state)
    CloseDialogHost(state)
    DragHoverOverlay(state.isDragHovering)
}

/** Hosts interactive angle customization dialogs for scalene figures. */
@Composable
private fun BoxScope.FigureDialogHost(state: DesktopShellState) {
    val figures = state.prefs.figures
    val editing = figures.editingFigure
    GlassPresence(visible = editing != null) {
        when (editing) {
            DesktopTool.TRIANGLE -> {
                val shape = figures.shape
                ScaleneTriangleDialog(
                    angleA = shape.scaleneAngleA,
                    angleB = shape.scaleneAngleB,
                    angleC = shape.scaleneAngleC,
                    onConfirm = { a, b, c ->
                        figures.chooseShape(
                            shape.copy(
                                triangleKind = com.mobixournal.render.TriangleKind.SCALENE,
                                scaleneAngleA = a,
                                scaleneAngleB = b,
                                scaleneAngleC = c,
                            ),
                        )
                        figures.closeDialog()
                    },
                    onDismiss = { figures.closeDialog() },
                )
            }
            DesktopTool.TRAPEZOID -> {
                val shape = figures.shape
                ScaleneTrapezoidDialog(
                    angleA = shape.trapezoidAngleA,
                    angleB = shape.trapezoidAngleB,
                    onConfirm = { a, b ->
                        figures.chooseShape(
                            shape.copy(
                                trapezoidKind = com.mobixournal.render.TrapezoidKind.SCALENE,
                                trapezoidAngleA = a,
                                trapezoidAngleB = b,
                            ),
                        )
                        figures.closeDialog()
                    },
                    onDismiss = { figures.closeDialog() },
                )
            }
            else -> Unit
        }
    }
}

/**
 * `Export pages as SVG/PNG`: the pages go into the folder the window's picker names, and a **cancel writes
 * nothing**.
 *
 * The picker is the window's ([DesktopExportQueue.pickFolder], installed in `DesktopApp`); a headless shell
 * has none, and there the document's own folder is the answer — the behaviour every page export had before
 * the native dialog could ask the question at all.
 */
private fun exportPages(title: String, request: (File?) -> ExportRequest) {
    val picker = DesktopExportQueue.pickFolder
    if (picker == null) {
        DesktopExportQueue.request(request(null))
        return
    }
    picker(title)?.let { folder -> DesktopExportQueue.request(request(folder)) }
}

internal fun buildShellMenuBarActions(
    state: DesktopShellState,
    onOpenPicker: () -> Unit,
    onSavePicker: () -> Unit,
    onImportPdfPicker: () -> Unit,
    onExportPdfPicker: () -> Unit,
    onExit: () -> Unit,
): DesktopMenuBarActions {
    val tab = state.active
    val hasDocSelection = tab?.selection != null || tab?.pdfTextSelection != null
    val hasPageSelection = tab?.pickedPages?.isEmpty == false
    val canCutCopy = hasDocSelection || hasPageSelection
    val canPaste = state.clipboard.elements.isNotEmpty() || !state.pagesSection.pageClipboard.isEmpty
    val canWrite = tab != null && !tab.document.readOnly
    return DesktopMenuBarActions(
        hasTab = tab != null,
        canSave = tab?.canSave == true,
        canExport = canWrite,
        canUndo = tab?.canUndo == true,
        canRedo = tab?.canRedo == true,
        canCutCopy = canCutCopy,
        canPaste = canPaste,
        canDuplicate = tab?.selection != null,
        canDelete = canCutCopy,
        sidebarVisible = state.sidebarVisible,
        fullScreen = state.prefs.fullScreen,
        pages = state.stripState.pages,
        onNew = { state.newDocument() },
        onOpen = onOpenPicker,
        onSave = { state.saveOrPick(onSavePicker) },
        onSaveAs = onSavePicker,
        onImportPdf = onImportPdfPicker,
        onExportPdf = onExportPdfPicker,
        onExportAs = { state.openExportAs() },
        onCloseTab = { state.apply(ShellCommand.CLOSE_TAB) },
        onSettings = { state.apply(ShellCommand.OPEN_SETTINGS) },
        onExit = onExit,
        onUndo = { state.apply(ShellCommand.UNDO) },
        onRedo = { state.apply(ShellCommand.REDO) },
        onCut = { state.apply(ShellCommand.CUT_SELECTION) },
        onCopy = { state.apply(ShellCommand.COPY_SELECTION) },
        onPaste = { state.apply(ShellCommand.PASTE_CLIPBOARD) },
        onDuplicate = { state.apply(ShellCommand.DUPLICATE_SELECTION) },
        onDelete = { state.apply(ShellCommand.DELETE_SELECTION) },
        onSearch = { state.apply(ShellCommand.FIND) },
        onToggleSidebar = { state.toggleSidebar() },
        onZoomIn = { state.apply(ShellCommand.ZOOM_IN) },
        onZoomOut = { state.apply(ShellCommand.ZOOM_OUT) },
        onFitPage = { state.apply(ShellCommand.FIT_PAGE) },
        onFitWidth = { state.apply(ShellCommand.FIT_WIDTH) },
        onToggleFullScreen = { state.apply(ShellCommand.TOGGLE_FULLSCREEN) },
        onShortcuts = { state.prefs.openAt(com.mobixournal.desktop.settings.DesktopSettingSection.SHORTCUTS) },
        onPenParameters = { state.penParametersOpen = true },
        onCheckUpdates = { com.mobixournal.desktop.settings.DesktopUpdates.check() },
        onAbout = { state.prefs.openAt(com.mobixournal.desktop.settings.DesktopSettingSection.ABOUT) },
    )
}

@Composable
private fun ShellContextBar(
    state: DesktopShellState,
    activeTab: DesktopTab,
    onInsertImagePicker: () -> Unit,
) {
    val tool = state.tools.current
    ContextualPropertyBar(
        tool = tool,
        ink = state.ink,
        palette = if (tool == DesktopTool.HIGHLIGHTER) state.highlighterPalette else state.penPalette,
        onSelectTool = state::selectTool,
        inkActions = state.inkActions(onLineStyle = state::pickLineStyle),
        guides = state.stripState.guides,
        onInsertImage = onInsertImagePicker,
        onFitWidth = { state.apply(ShellCommand.FIT_WIDTH) },
        onFitPage = { state.apply(ShellCommand.FIT_PAGE) },
        audio = DesktopAudioSession,
        tab = activeTab,
        onAudioTap = { state.selectTool(DesktopTool.AUDIO) },
        onRecordingFinalized = { state.noteEdit() },
    )
}

@Composable
private fun BoxScope.FloatingFindHost(state: DesktopShellState) {
    val currentTab = state.active ?: return
    if (!currentTab.searchOpen) return
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(top = 12.dp, end = 16.dp)
            .glassSurface()
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        HeaderSearchField(
            tab = currentTab,
            onQuery = { query -> state.setSearchQuery(query) },
            onNext = { state.stepSearch(forward = true) },
            onPrevious = { state.stepSearch(forward = false) },
            onClose = { state.closeSearch() },
        )
    }
}
