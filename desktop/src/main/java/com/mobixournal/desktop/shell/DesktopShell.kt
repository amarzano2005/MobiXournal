package com.mobixournal.desktop.shell
import com.mobixournal.desktop.ink.ColourEditorTarget
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.DesktopInkState
import com.mobixournal.desktop.ink.inkTool
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.io.DesktopRecovery
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.io.ImportPdfRequest
import com.mobixournal.desktop.io.OpenFailure
import com.mobixournal.desktop.io.importPdf
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.desktop.io.clipboardCommand
import com.mobixournal.desktop.io.describeOpenFailure
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.io.saveOrPick
import com.mobixournal.desktop.settings.PaletteActions
import com.mobixournal.desktop.settings.DesktopSettingSection
import com.mobixournal.desktop.settings.DesktopSettings
import com.mobixournal.desktop.settings.DesktopSettingsState
import com.mobixournal.desktop.settings.ShortcutTable
import com.mobixournal.desktop.shell.search.find
import com.mobixournal.desktop.sheet.DefaultSheet
import com.mobixournal.desktop.sheet.DesktopClipboard
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.GuideStrip
import com.mobixournal.desktop.sheet.LivingTargetRef
import com.mobixournal.desktop.sheet.SelectionAction
import com.mobixournal.desktop.sheet.circuitFamilyOf
import com.mobixournal.desktop.sheet.deleteSelection
import com.mobixournal.desktop.sheet.dismissSelection
import com.mobixournal.desktop.sheet.livingTargetOf
import com.mobixournal.desktop.sheet.performSelection
import com.mobixournal.desktop.sheet.replaceLiving
import com.mobixournal.desktop.tools.CircuitKindPicker
import com.mobixournal.desktop.tools.DESKTOP_TOOL_GROUPS
import com.mobixournal.desktop.tools.DesktopTextBox
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.DesktopToolPicks
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.desktop.tools.ToolSelection
import com.mobixournal.desktop.tools.ToolStripState
import com.mobixournal.desktop.tools.clearGuide
import com.mobixournal.desktop.tools.placeGuide
import com.mobixournal.desktop.tools.placedGuide
import com.mobixournal.desktop.tools.selectTool
import com.mobixournal.desktop.tools.toggleTool
import com.mobixournal.desktop.tools.toggleToolPicker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.LineStyle
import com.mobixournal.format.model.Page
import com.mobixournal.render.Bounds
import com.mobixournal.render.CircuitFamily
import com.mobixournal.render.GuideKind
import com.mobixournal.render.LivingSlot
import com.mobixournal.render.ShapeKind
import java.io.File

/** The window's state class, decoupled from FrameWindowScope for headless rendering and JVM tests. */
class DesktopShellState(
    internal val settings: DesktopSettings = DesktopSettings(),
    val recovery: DesktopRecovery? = null,
) {
    val panes = DesktopPaneManager()
    val tabs: DesktopTabs get() = panes.activeTabs
    /** Pending close confirmation ([CloseRequest]), or null when idle. */
    var closeRequest: CloseRequest? by mutableStateOf(null)
        internal set
    var exitAllowed: Boolean by mutableStateOf(false)
        internal set
    /** Bumped on every committed edit to schedule crash-snapshot writes ([flushRecovery]). */
    var editRevision: Int by mutableStateOf(0)
        internal set
    /** Bumped after edits settle ([ThumbnailRefresh]); drives sidebar thumbnail refreshes. */
    var thumbnailRevision: Int by mutableStateOf(0)
        internal set
    var failure by mutableStateOf<OpenFailure?>(null)
    var onInsertImagePicker: (() -> Unit)? = null
    /** Whether the Export As modal card is open. */
    var exportAsOpen by mutableStateOf(false)
        internal set
    var onPortableCopyPicker: (() -> Unit)? = null
    fun openExportAs() { exportAsOpen = true }
    fun closeExportAs() { exportAsOpen = false }
    var isDragHovering: Boolean by mutableStateOf(false)

    /** The PDF import being asked about, or null — the file, its pages and the answer in play. */
    var importRequest by mutableStateOf<ImportPdfRequest?>(null)
        internal set

    /**
     * The drag in flight that `Esc` would cancel — a geometry tool's figure, while its pointer is still
     * down. The canvas sets it when the drag starts and clears it when the gesture ends; deliberately not
     * snapshot state, because nothing on screen reads it.
     */
    var liveDrag: (() -> Unit)? = null
    internal val saveState = SaveState()
    /** The page list's lane and its one rule: a document of more than one page shows it (`DesktopSidebar`). */
    internal val sidebar = DesktopSidebar()

    /** Whether the page list is showing (`Ctrl+B`) — computed, so opening a file needs no second step. */
    val sidebarVisible: Boolean get() = sidebar.shows(active, prefs.sidebarPolicy)

    /** True while `Space` is held: a primary-button drag pans instead of drawing. */
    var panMode by mutableStateOf(false)

    /**
     * Page thumbnails, one map per document, kept so a scroll back is not a repaint. Concurrent because
     * the maps are read where the picture is painted (the sidebar's own thread, `ThumbnailPaint`) while
     * an edit drops the page it just changed on the UI thread.
     */
    val thumbnails = java.util.concurrent.ConcurrentHashMap<String, MutableMap<Int, ImageBitmap>>()

    /**
     * The window's clipboard — the tablet's Copy, fulfilled in memory rather than through the system's
     * (which would hand another application a document the user did not export).
     */
    val clipboard = DesktopClipboard()

    /** The living element whose editor is open, or null — set by Edit or double-click. */
    var editingLiving by mutableStateOf<LivingTargetRef?>(null)
        private set
    private var livingSession: com.mobixournal.render.LivingEditSession<Element>? = null
    /** True while the active living editor has diverged from its opening baseline. */
    var editingLivingDirty by mutableStateOf(false)
        private set
    /** Monotonic counter bumped on session open and Revert so editors reset local drafts. */
    var editingLivingRevision by mutableStateOf(0)
        private set

    /** The Text tool's box: the draft in `DesktopTextBox.kt`, drawn in place by the canvas. */
    val textBox = DesktopTextBox()

    /**
     * Let the sidebar paint the pages it shows again — the debounced half of [thumbnailRevision].
     *
     * Called from [ThumbnailRefresh] and by undo/redo: a stale cached bitmap is dropped where the edit
     * happens (`DesktopWorkspace`), so the re-render finds the page it must draw.
     */
    fun refreshThumbnails() {
        thumbnailRevision++
    }

    /** The pick, and the file that remembers it ([DesktopToolPicks]). */
    internal val picks = DesktopToolPicks(settings)

    /** The picked tool — what a primary drag does. Restored from the file, with that slot's ink. */
    val tools: ToolSelection get() = picks.selection

    /**
     * Do what one bar button says on the active tab. `EDIT` is the shell's own (it opens a panel), so it
     * is answered here and never reaches [performSelection].
     */
    fun runSelection(action: SelectionAction) {
        val tab = tabs.active ?: return
        if (action == SelectionAction.EDIT) {
            val ref = livingTargetOf(tab) ?: return
            val page = runCatching { tab.document.page(tab.page) }.getOrNull() ?: return
            val element = page.layers.getOrNull(ref.layerIndex)?.elements?.getOrNull(ref.elementIndex)
            if (element is com.mobixournal.format.model.TextElement) {
                textBox.openExisting(tab, element, page.width, page.height, paneIndex = panes.activePane)
            } else if (element != null) {
                livingSession = com.mobixournal.render.LivingEditSession(element)
                editingLivingDirty = false
                editingLivingRevision++
                editingLiving = LivingTargetRef(tab.key, tab.page, ref)
            }
            return
        }
        performSelection(
            tab,
            action,
            ink,
            clipboard,
            scaleHighlighter = tools.current != DesktopTool.HIGHLIGHTER,
        ) { index -> edited(tab, index) }
    }

    /** Close the living element's editor and release its undo session. */
    fun closeLivingEditor() {
        editingLiving = null; livingSession = null; editingLivingDirty = false
    }
    /** Write a field's answer into the edited element, coalescing into one undo step per session. */
    fun commitLiving(element: Element) {
        val target = editingLiving ?: return; val tab = tabs.active ?: return
        val session = livingSession
        val record = session?.let { !it.hasRecordedUndo } ?: true
        if (replaceLiving(tab, target, element, recordUndo = record) { edited(tab, it) }) {
            session?.apply(element)
            editingLivingDirty = session?.dirty == true
        }
    }
    /** Restore the edited living element back to the baseline captured when the session opened. */
    fun revertLivingEditor() {
        val target = editingLiving ?: return; val tab = tabs.active ?: return
        val step = livingSession?.revert() ?: return
        if (step.changed) replaceLiving(tab, target, step.element, recordUndo = false) { edited(tab, it) }
        editingLivingDirty = false
        editingLivingRevision++
    }

    /** The same quiet period every edit starts: the page's picture is stale and the snapshot waits. */
    internal fun edited(tab: DesktopTab, index: Int) {
        thumbnails[tab.key]?.remove(index)
        noteEdit()
    }

    /**
     * Which tool group's picker is up, as an index into [DESKTOP_TOOL_GROUPS]; null when none is.
     *
     * View state, like the sidebar's visibility: nothing about the document changes when a picker opens,
     * and the *selection* it acts on is [tools]. It lives here rather than inside a strip so the keyboard
     * and the chevron open the same one and `Esc` can close it.
     */
    var openGroup by mutableStateOf<Int?>(null)
        internal set

    /**
     * The part each **circuit slot** is armed with, one per family.
     *
     * The window's half of the tablet's three circuit palettes: a press on the page places the armed part
     * of that slot's family. View state, not document state — the element carries its own `symbol`, so this
     * only decides what the *next* placement is. Each family starts on its own face ([CircuitFamily.face]).
     */
    var circuitKinds by mutableStateOf(CircuitFamily.entries.associateWith { it.face })
        private set

    /** The family whose palette is open (`CircuitKindPicker`), or null when none is. */
    var circuitPickerOpen by mutableStateOf<CircuitFamily?>(null)
        // Written by the shell's own commands and cleared by `WindowEscape`, which is a separate file
        // only because this one is at its structural limit.
        internal set

    /** Arm [family]'s slot with [kind]; the palette closes, because the question is answered. */
    fun pickCircuitKind(family: CircuitFamily, kind: ShapeKind) {
        circuitKinds = circuitKinds + (family to kind)
        circuitPickerOpen = null
    }

    /** Open [family]'s palette, or close the open one with null. */
    fun showCircuitKinds(family: CircuitFamily?) {
        circuitPickerOpen = family
    }

    /** The part the picked slot would place: its family's arm, or the passive palette's face. */
    val activeCircuitKind: ShapeKind
        get() = circuitFamilyOf(tools.current)
            ?.let { family -> circuitKinds[family] ?: family.face }
            ?: CircuitFamily.PASSIVE.face

    /**
     * A placement that is **asking its values** before it exists, or null while no question is up.
     *
     * The tablet asks first — a graph dialog, a table grid, a component palette — so this lane does too,
     * and nothing is written until the answer arrives: a cancelled question leaves no element and no undo
     * step behind. Only the families with values to ask use it; a component's part was the palette's
     * answer, so a circuit places at once.
     */
    var pendingPlacement by mutableStateOf<PendingPlacement?>(null)
        internal set

    // What a lifted drag *does* with it — ask, answer, drop — is `DesktopShellPlacement.kt`, beside the
    // command surface rather than in the middle of it.

    /**
     * The window's **Settings**: the surface's own state and every choice that outlives a restart
     * (`DesktopSettingsState`). The chrome reads the values through this one object, so a row on the
     * surface is the same value the strips, the sidebar and the status bar draw.
     */
    val prefs = DesktopSettingsState(settings)

    init {
        // A settings backup replaces the file; the inks and the palette this shell holds are refreshed
        // with it, so an import is visible on the page rather than only on the settings rows.
        prefs.onRestored = { inkState.reload() }
    }

    /** Whether the floating **Pen parameters** modal is open (`PenParametersModal`). */
    var penParametersOpen by mutableStateOf(false)

    /**
     * The window's ink and palette, its own piece of the state, owned here and forwarded below so every
     * caller keeps reading `state.ink` and `state.pickColour(…)` (`DesktopInkState`).
     */
    internal val inkState = DesktopInkState(settings) { tools.current }

    /** The pen-tip ring: where it is open, and the strips' own entries as its commits (`DesktopRing`). */
    internal val ring = DesktopRing(
        palette = { palette }, custom = { paletteCustom }, contents = { prefs.ring.contents },
        onColour = ::pickColour, onWidth = ::pickWidth, onTool = { selectTool(it) },
    )
    /** The ink of the picked tool — the pen's, or the highlighter's colour and width **slot**. */
    val ink: DesktopInk get() = inkState.ink

    /** [ink] as the page is written with it: a highlighter's slot read as a marker's tip (`DesktopInkState.pageInk`). */
    val pageInk: DesktopInk get() = inkState.pageInk
    val highlightInk: DesktopInk get() = inkState.highlightInk
    val eraserWidth: Float get() = inkState.eraserWidth
    val eraserWidths: List<Float> get() = inkState.eraserWidths

    /**
     * The pen's ink, whatever tool is in hand: a figure, a circuit or a placement writes with this one.
     *
     * The width is the Figures section's own answer, not the pen's slot: a figure has no pressure, so its
     * width is chosen once and drawn at full size — which is how a rectangle is made to match a light pen
     * stroke instead of the pen's widest slot.
     */
    val shapeInk: DesktopInk get() = inkState.shapeInk.withWidth(prefs.figures.width)

    /** The palette's editable custom slot, shared by both tools. Null while it is empty. */
    val paletteCustom: Int? get() = inkState.paletteCustom

    /** What the colour panel is editing, or null while it is closed. */
    val editing: ColourEditorTarget? get() = inkState.editing

    val palette: List<Int> get() = inkState.activePalette
    val penPalette: List<Int> get() = inkState.palette
    val highlighterPalette: List<Int> get() = inkState.highlighterPalette
    internal val paletteEditor: PaletteActions get() = PaletteActions.of(inkState)
    internal val highlighterPaletteEditor: PaletteActions get() = PaletteActions.ofHighlighter(inkState)

    /** The terna the picked tool picks from — keys `1`–`3` and `Alt`+digit read this one. */
    val favourites: List<Int> get() = inkState.favourites

    /** What both strips draw — one value, so the rail and the ribbon cannot show different inks. */
    val stripState: ToolStripState
        get() = ToolStripState(
            selection = tools, ink = if (tools.current.inkTool() != null) ink else shapeInk, palette = palette,
            custom = paletteCustom, favourites = favourites, openGroup = openGroup,
            // The Toolbar section's arrangement, so a button moved on the settings page moves in both
            // strips — and the picker's index means the same slot in each of them.
            groups = prefs.toolGroups, toolOrder = prefs.toolOrder, imageAfter = prefs.imageAfter,
            onOpenGroup = { group -> openGroup = group },
            circuitKinds = circuitKinds,
            circuitPickerOpen = circuitPickerOpen,
            onCircuitKind = ::pickCircuitKind,
            onCircuitPicker = ::showCircuitKinds,
            figures = prefs.figures.strip,
            // The guides slot: what is standing on the active tab, and the two commands it answers.
            guides = GuideStrip(
                placed = placedGuide?.kind,
                onPlace = { kind -> placeGuide(kind) },
                onOff = { clearGuide() },
            ),
            // The page's own menu: a command of the page, not of the ink beside it.
            pages = pagesSection.actions(
                { openPageSetup(PageSetupSection.PAPER) },
                { openPageSetup(PageSetupSection.FORMAT) },
                ::setPageSize,
                ::nudgePageSize,
            ),
            onInsertImage = { onInsertImagePicker?.invoke() },
        )

    /** Pick the picked tool's ink colour, and remember it — what [DesktopInkState] keeps per tool. */
    fun pickColour(colour: Int) = inkState.pickColour(colour)
    /** Pick the picked tool's stroke width, and sync figure/living width when a non-ink, non-eraser tool is active. */
    fun pickWidth(width: Float) { inkState.pickWidth(width); if (tools.current.inkTool() == null && !isEraserSlot(tools.current)) prefs.figures.chooseWidth(width) }
    fun redefineEraserSlot(index: Int, widthPt: Float) = inkState.redefineEraserWidthSlot(index, widthPt)
    /** Pick the picked tool's stroke pattern (solid, dashed, dash-dot or dotted), and remember it. */
    fun pickLineStyle(style: LineStyle) = inkState.pickLineStyle(style)

    /** Pick favourite [index] — what keys `1`–`3` do. */
    fun pickFavourite(index: Int) = inkState.pickFavourite(index)

    /** Make the colour in use favourite [index] of the picked tool — what `Alt`+digit does. */
    fun setFavourite(index: Int) = inkState.setFavourite(index)

    /** Step the width one slot up (`+1`, `]`) or down (`-1`, `[`), stopping at the ends. */
    fun stepWidth(direction: Int) = inkState.stepWidth(direction)

    /** Open the colour panel on the custom slot, or on a colour to append to the palette. */
    fun editColour(target: ColourEditorTarget) = inkState.editColour(target)

    /** Close the panel without committing anything. */
    fun cancelColourEdit() = inkState.cancelColourEdit()

    /** Commit the colour the panel handed back: the custom slot, or a new palette entry, as the ink. */
    fun commitColour(colour: Int) = inkState.commitColour(colour)

    /** The active document, if any. */
    val active: DesktopTab? get() = tabs.active

    /** The page setup's own piece of the state: which section is up, and the edits it makes. */
    internal val eyedropper = com.mobixournal.desktop.ink.DesktopEyedropperState()
    internal val pageSetupState = DesktopPageSetupState({ tabs }, { prefs.pageDefaults.stepMm }) { tab, index -> edited(tab, index) }
    /** The page **list**'s commands — add, remove, step (`DesktopPages.kt`). */
    internal val pagesSection = DesktopPages(
        { tabs }, ::edited, { defaultPageSize }, sizeUnit = { prefs.pageSizeUnit }, sizeStepMm = { prefs.pageDefaults.stepMm },
        onStructure = ::pagesChanged, onReorder = ::pagesReordered,
    )

    /** The **layers** of the page in view — add, rename, reorder, merge, pick (`DesktopLayers.kt`). */
    internal val layersSection = DesktopLayers({ tabs }, ::edited)

    /** The section of the page-setup surface that is up, or null while it is closed. */
    val pageSetup: PageSetupSection? get() = pageSetupState.section

    /** Open the page-setup surface on its paper or its format section. */
    fun openPageSetup(section: PageSetupSection) = pageSetupState.open(section)

    /** Close the page-setup surface without touching the page again. */
    fun closePageSetup() = pageSetupState.close()

    /** The active page as it is now, or null when nothing is open. */
    fun activePage(): Page? = pageSetupState.activePage()

    /** Change the active page's paper style — one edit, one undo step. */
    fun setPageStyle(style: String) = pageSetupState.setStyle(style)

    /** Change the active page's ruling spacing, in millimetres, as desktop's own `r1` parameter. */
    fun setPageSpacingMm(mm: Double) = pageSetupState.setSpacingMm(mm)

    /** Resize the active page, keeping its ink and its paper. */
    fun setPageSize(widthPt: Double, heightPt: Double) = pageSetupState.setSize(widthPt, heightPt)

    /** Step the active page by quick-size steps — the Pages menu's four arrows, summed onto the live page. */
    fun nudgePageSize(widthSteps: Int, heightSteps: Int) = pageSetupState.nudge(widthSteps, heightSteps)

    /** The default sheet: the format section's **Default** entry, and what a new page is born on. */
    private val defaultSheet = DefaultSheet(settings)

    val defaultPageSize: Pair<Double, Double> get() = defaultSheet.size

    /** Store the active page's size as the default for every new sheet (a setting, not a page edit). */
    fun setDefaultPageSize(widthPt: Double, heightPt: Double) = defaultSheet.store(widthPt, heightPt)

    /**
     * A new page: a blank document tab, its file still to be written, on the **default sheet** the format
     * section stored — so *Set as default* is a promise the next new page keeps.
     */
    internal fun createBlankTab(): DesktopTab {
        val taken = panes.allTabs().map { it.key }.toSet()
        val format = prefs.newDocumentFormat
        val path = com.mobixournal.desktop.io.DesktopDocuments.newPath(taken, format.extension)
        return DesktopTab(
            document = com.mobixournal.desktop.io.DesktopDocuments.blank(
                path, settings.pageWidthPt, settings.pageHeightPt, format.container,
            ),
            title = path.nameWithoutExtension,
            unsaved = true,
        )
    }

    fun newDocument() {
        tabs.newBlankDocument(
            settings.pageWidthPt,
            settings.pageHeightPt,
            prefs.newDocumentFormat,
            takenKeys = panes.allTabs().map { it.key }.toSet(),
        )
        failure = null
    }

    /**
     * What the window shows at startup: the file named on the command line, on its recovered edits when the
     * last run left any, and otherwise **the entry screen** ([EntryScreen]) — a new sheet with its preview,
     * the Open command, the notebooks opened lately and the last run's unsaved documents offered as cards.
     */
    fun start(initial: File?) {
        if (initial != null) open(initial)
    }

    /**
     * Open [file] as a tab (or activate its tab when it is already open). A failure is **reported as
     * itself** and leaves whatever was on screen alone: an unopenable file must not take a readable one
     * with it.
     */
    fun open(file: File) {
        if (DocumentLoader.isPdf(file)) { importPdf(file, ImportPdfMode.REPLACE); return }
        recovery?.entryFor(file)?.let { pending -> if (adoptRecovered(pending)) return }
        runCatching { DocumentLoader.load(file) }
            .onSuccess { document -> opened(document, file) }
            .onFailure { failure = openFailureFor(file, it) }
    }
    /** Close the active tab, activating its neighbour. */
    fun closeActive() = closeActiveTab()
    fun dismissFailure() { failure = null }
    fun toggleSidebar() { sidebar.toggle(active, prefs.sidebarPolicy) }
    /** Translate key event into shell command, ink action, or tool pick. */
    fun onKey(event: KeyEvent, onOpenPicker: () -> Unit, onSavePicker: () -> Unit = {}, onExportPicker: () -> Unit = {}): Boolean {
        // A held Space is a modifier, not a command: it starts on the press and ends on the release.
        if (event.key == Key.Spacebar && event.type == KeyEventType.KeyUp) {
            panMode = false
            return true
        }
        if (event.type != KeyEventType.KeyDown) return false
        // A Shortcuts row waiting for a key takes the next press: the window sees a press before any row can.
        if (prefs.armedShortcut != null) {
            if (event.key == Key.Escape) prefs.cancelArmed()
            else ShortcutTable.name(event.key, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed)
                ?.let(prefs::bindArmed)
            return true
        }
        // A text box owns the keyboard: `Esc` commits it, every other key is a character it types.
        textBox.command(event.key)?.let {
            textBox.commit(tabs.active, ::edited)
            return true
        }
        if (textBox.box != null) return false
        if (event.key == Key.Escape && prefs.figures.editingFigure != null) return WindowEscape.keys(this)
        if (prefs.open) return if (com.mobixournal.desktop.settings.DesktopUpdates.dialog) false else prefs.onKey(event)
        if (event.key == Key.Escape && WindowEscape.keys(this)) return true
        if (com.mobixournal.desktop.settings.DesktopModalGuard.isActive) return false
        if (toolPickerKey(event.key, alt = event.isAltPressed)) {
            toggleToolPicker()
            return true
        }
        val activeTab = tabs.active
        if (activeTab != null && com.mobixournal.desktop.io.handlePdfTextKey(activeTab, tools.current, event.key, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed)) return true
        // The order is the table's: a `Ctrl` command first (`Ctrl+1` stays fit width), then the ink keys
        // (digits and brackets, none of which is a tool's letter), then the tools.
        // The window's own table (`interface.shortcuts` laid over the factory rows).
        val keys = prefs.shortcutTable
        val command = shellCommand(keys, event.key, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed)
        if (command != null) return apply(command, onOpenPicker, onSavePicker, onExportPicker)
        inkCommand(event.key, alt = event.isAltPressed, ctrl = event.isCtrlPressed)?.let { pressed ->
            when (pressed) {
                is InkCommand.PickFavourite -> pickFavourite(pressed.index)
                is InkCommand.SetFavourite -> setFavourite(pressed.index)
                is InkCommand.StepWidth -> stepWidth(pressed.direction)
            }
            return true
        }
        toolForKey(
            keys,
            event.key,
            shift = event.isShiftPressed,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
        )?.let { tool ->
            selectTool(tool)
            armPressedPart(keys, event)
            return true
        }
        return false
    }
    /**
     * Do what [command] says, on the active document where it needs one.
     *
     * Opening, the sidebar toggle and dismissing a message work with **nothing open** — `Ctrl+T` used to
     * be reachable only from an already-open document, which is exactly backwards for the one shortcut
     * that gets a first document onto the screen.
     */
    fun apply(
        command: ShellCommand,
        onOpenPicker: () -> Unit = {},
        onSavePicker: () -> Unit = {},
        onExportPicker: () -> Unit = {},
    ): Boolean {
        if (saveBlocks(command)) return false
        when (command) {
            ShellCommand.DISMISS_FAILURE -> return WindowEscape.dismiss(this)
            ShellCommand.OPEN_SETTINGS -> {
                prefs.openAt()
                return true
            }
            ShellCommand.NEW -> { if (tabs.active == null) startFreshSession() else newDocument(); return true }
            ShellCommand.OPEN -> {
                onOpenPicker()
                return true
            }
            ShellCommand.TOGGLE_SIDEBAR -> {
                toggleSidebar()
                return true
            }
            // No document needed: the window takes the desk, and the page below it stays as it is.
            // The placement and the display's mode are the window's to change (`DesktopApp`), which is
            // why this is a flag here and an effect there.
            ShellCommand.TOGGLE_FULLSCREEN -> {
                prefs.toggleFullScreen()
                return true
            }
            ShellCommand.TOGGLE_FOCUS_MODE -> {
                if (prefs.focusMode || active != null) prefs.toggleFocusMode()
                return true
            }
            ShellCommand.TOGGLE_SPLIT_VIEW -> {
                if (panes.splitActive || active != null) {
                    panes.toggleSplit(::createBlankTab)
                    return true
                }
                return false
            }
            ShellCommand.MIRROR_TAB_IN_SPLIT -> {
                if (active == null) return false
                panes.mirrorTab(panes.activePane, panes.activeTabs.activeIndex)
                return true
            }
            ShellCommand.SWITCH_SPLIT_PANE -> {
                if (!panes.splitActive) return false
                panes.switchActivePane()
                return true
            }
            // The three switches need no document: they only change what a drag would do.
            // The ring at the pen: `Alt+B` opens it where the nib is, a second press puts it away.
            ShellCommand.RADIAL_HUD -> return ring.summon()
            ShellCommand.TOGGLE_ERASER, ShellCommand.TOGGLE_HAND, ShellCommand.TOGGLE_SELECTION -> {
                toggleTool(
                    when (command) {
                        ShellCommand.TOGGLE_ERASER -> prefs.toggleEraserTool
                        ShellCommand.TOGGLE_HAND -> DesktopTool.HAND
                        else -> prefs.toggleSelectionTool
                    },
                )
                return true
            }
            // Both ask the window where the file goes: this class has no dialog to open.
            ShellCommand.SAVE_AS, ShellCommand.EXPORT_PDF -> {
                // A read-only tab is there to look at: writing it is what the gate's answer forbids.
                val open = tabs.active?.takeUnless { it.document.readOnly } ?: return false
                if (command == ShellCommand.SAVE_AS) onSavePicker() else onExportPicker()
                return true
            }
            // Ctrl+S is **unavailable** on a tab whose file already holds it: there is nothing to
            // write, and a command that does nothing must say so by not being handled (the state a
            // header control greys out on). Save As stays available — a clean document can still be
            // written somewhere else.
            ShellCommand.SAVE -> {
                val tab = tabs.active?.takeUnless { it.document.readOnly } ?: return false
                if (!tab.isDirty) return false
                saveOrPick(onSavePicker)
                return true
            }
            else -> Unit
        }
        val tab = tabs.active ?: return false
        return applyOnTab(tab, command)
    }

    /** The commands that act on a document: one `when` over the active [tab]'s own state. */
    private fun applyOnTab(tab: DesktopTab, command: ShellCommand): Boolean {
        return when (command) {
            // Answered above, before a tab is needed: Settings opens with nothing on screen.
            ShellCommand.OPEN_SETTINGS -> true
            ShellCommand.CLOSE_TAB -> true.also { requestCloseActive() }
            ShellCommand.NEXT_TAB -> true.also { tabs.next() }
            ShellCommand.PREVIOUS_TAB -> true.also { tabs.previous() }
            ShellCommand.ZOOM_IN -> true.also { zoomBy(tab, prefs.navigation.zoomStepKeyboard) }
            ShellCommand.ZOOM_OUT -> true.also { zoomBy(tab, 1f / prefs.navigation.zoomStepKeyboard) }
            ShellCommand.FIT_PAGE -> {
                tab.fit = FitMode.PAGE
                tab.viewport = tab.viewport.copy(offsetX = 0f, offsetY = com.mobixournal.desktop.sheet.PAGE_MARGIN_DP)
                true
            }
            ShellCommand.FIT_WIDTH -> {
                tab.fit = FitMode.WIDTH
                tab.viewport = tab.viewport.copy(offsetX = 0f, offsetY = com.mobixournal.desktop.sheet.PAGE_MARGIN_DP)
                true
            }
            ShellCommand.NEXT_PAGE -> true.also { selectPage(tab, (tab.page + 1).coerceAtMost(tab.pageCount - 1)) }
            ShellCommand.PREVIOUS_PAGE -> true.also { selectPage(tab, (tab.page - 1).coerceAtLeast(0)) }
            ShellCommand.START_PAN -> true.also { panMode = true }
            // Undo and redo are the tab's own history, so they are **unavailable** — not merely no-ops —
            // while it is empty, which is the state a header control greys the command out on.
            ShellCommand.UNDO -> stepHistory(tab, redo = false)
            ShellCommand.REDO -> stepHistory(tab, redo = true)
            // `Delete` removes what the marquee caught, as one edit and one undo step; with nothing
            // selected the key is not handled, so a keyboard shortcut never deletes by accident.
            ShellCommand.DELETE_SELECTION -> deleteSelection(tab) { index -> edited(tab, index) } || removePickedPages()
            // The clipboard commands are the bar's own, reached from the keyboard. A copy of nothing is
            // not handled at all — the state the bar draws its button greyed out on.
            // The four clipboard keys are one decision, and it is about which clipboard a key means: the
            // page list's pick, a PDF text selection or the caught elements (`DesktopClipboardRouting.kt`).
            ShellCommand.CUT_SELECTION, ShellCommand.COPY_SELECTION,
            ShellCommand.PASTE_CLIPBOARD, ShellCommand.DUPLICATE_SELECTION ->
                clipboardCommand(tab, command) { index -> edited(tab, index) }
            // The header's field is the one search surface; `Ctrl+F` opens it on the tab in view.
            ShellCommand.FIND -> find()
            ShellCommand.EYEDROPPER -> true.also { eyedropper.start(onPicked = { pickColour(it) }) }
            // Handled above, with no document needed.
            ShellCommand.DISMISS_FAILURE, ShellCommand.NEW, ShellCommand.OPEN, ShellCommand.TOGGLE_SIDEBAR,
            ShellCommand.TOGGLE_FULLSCREEN, ShellCommand.TOGGLE_FOCUS_MODE,
            ShellCommand.TOGGLE_SPLIT_VIEW, ShellCommand.MIRROR_TAB_IN_SPLIT, ShellCommand.SWITCH_SPLIT_PANE,
            ShellCommand.SAVE, ShellCommand.SAVE_AS, ShellCommand.EXPORT_PDF,
            ShellCommand.TOGGLE_ERASER, ShellCommand.TOGGLE_HAND, ShellCommand.TOGGLE_SELECTION,
            ShellCommand.RADIAL_HUD -> false
        }
    }

    /**
     * One step through [tab]'s history, as a command: the cached thumbnails go with it, because a step may
     * restore a page's picture, and the step starts the same quiet period an edit does — the restored pages
     * reach the sidebar there, and the document is dirty again either way.
     */
    private fun stepHistory(tab: DesktopTab, redo: Boolean): Boolean {
        if (!(if (redo) tab.redo() else tab.undo())) return false
        thumbnails[tab.key]?.clear()
        noteEdit()
        return true
    }
}
