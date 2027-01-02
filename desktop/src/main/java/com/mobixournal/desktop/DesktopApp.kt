package com.mobixournal.desktop
import com.mobixournal.desktop.shell.DesktopMenuBarState
import com.mobixournal.desktop.shell.buildMenuItems
import com.mobixournal.desktop.shell.buildShellMenuBarActions
import com.mobixournal.desktop.shell.requestExit
import com.mobixournal.desktop.shell.requestSave
import com.mobixournal.desktop.shell.WindowKeys

import androidx.compose.runtime.rememberCoroutineScope
import com.mobixournal.desktop.shell.openInBackground
import com.mobixournal.desktop.ink.currentCanvasAnchorDp
import com.mobixournal.desktop.ink.dialHost
import com.mobixournal.desktop.io.askExportPdfPages
import com.mobixournal.desktop.io.askImportPdf
import com.mobixournal.desktop.ink.DesktopTablet
import com.mobixournal.desktop.ink.TabletEventLog
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.audio.DesktopAudioSettings
import com.mobixournal.desktop.io.DesktopDropTarget
import com.mobixournal.desktop.io.DesktopExportQueue
import com.mobixournal.desktop.io.DesktopFilePicker
import com.mobixournal.desktop.io.DesktopImagePlacement
import com.mobixournal.desktop.io.DesktopRecovery
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.ExportRequest
import com.mobixournal.desktop.io.ImportPdfDialog
import com.mobixournal.desktop.io.SaveAsPicker
import com.mobixournal.desktop.io.SingleInstanceResult
import com.mobixournal.desktop.io.exportPdf
import com.mobixournal.desktop.io.importPdf
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.io.saveAs
import com.mobixournal.design.ThemeMode
import com.mobixournal.desktop.settings.DesktopSettingsBackup
import com.mobixournal.desktop.settings.DesktopSystemTheme
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.DesktopUpdates
import com.mobixournal.desktop.settings.light
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import com.mobixournal.desktop.shell.BACKUP_TYPES
import com.mobixournal.desktop.shell.CustomTitleBarHandle
import com.mobixournal.desktop.shell.DOCUMENT_OPEN_TYPES
import com.mobixournal.desktop.shell.DesktopShell
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.FullScreenMode
import com.mobixournal.desktop.shell.IMAGE_TYPES
import com.mobixournal.desktop.shell.PDF_TYPES
import com.mobixournal.desktop.shell.applyDarkTitleBar
import com.mobixournal.desktop.shell.rememberCustomTitleBar

import androidx.compose.runtime.CompositionLocalProvider
import com.mobixournal.desktop.sheet.LocalSkiaGpuHost
import com.mobixournal.desktop.sheet.SkiaGpuHost
import com.mobixournal.desktop.sheet.findSkiaLayer
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.FrameWindowScope
import java.awt.EventQueue
import java.awt.Frame
import java.io.File

/**
 * The desktop window's **window side**: the system file dialog, the focus the keys arrive on, and the
 * shell itself.
 *
 * Everything that can be tested without a window lives in [DesktopShellState] and [DesktopShell]; what
 * is left here is the part that genuinely needs one — `FrameWindowScope` for a native [FileDialog],
 * and a focus requester so `Ctrl+T` reaches the app at all.
 *
 * Every word the window shows is **English**, like the tablet app's UI (`docs/ui-modernization.md`
 * owns the rule): the desktop is the same product, not a translated companion.
 *
 * The keys are in [DesktopShellState.onKey] and the shortcuts table of `docs/ui-modernization.md`; the
 * colours are [DesktopTheme], which reads the shared [com.mobixournal.design.DesignTokens] — the window
 * carries no palette of its own.
 */
@Composable
fun FrameWindowScope.DesktopApp(
    initial: File? = null,
    state: DesktopShellState = remember { DesktopShellState(recovery = DesktopRecovery()) },
    singleInstance: SingleInstanceResult.Primary? = null,
    /** What the window does once every dirty tab has been answered — `exitApplication`, in `Main.kt`. */
    onExit: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    // The scope an open reads on: the picker hands back a file, and the read must not run inside the frame.
    val scope = rememberCoroutineScope()
    val dialogs = remember { DocumentDialogs(window, state, scope) }
    val menuBarState = remember { DesktopMenuBarState() }
    val customTitleBar = rememberCustomTitleBar(window)
    val exitWindow: () -> Unit = { if (state.requestExit()) onExit() }
    // Whether anything in the window holds the keyboard. A panel that closes takes its text field with
    // it, and Compose is then left with **no** focused element — the shortcuts would be dead until the
    // page was clicked. The window hands the keyboard back to its root instead, so `Ctrl+Z` or `G` works
    // the moment the panel is gone — and when the Text tool's box, the one holder that is not a panel,
    // gives it back ([windowKeyboard]).
    var keyboardHeld by remember { mutableStateOf(false) }

    // Recovery first: a snapshot is newer than the file it stands for, so a file named on the command
    // line then lands on its recovered tab instead of opening a second view of the older bytes.
    LaunchedEffect(initial) {
        // Recovered edits first, then the document named on the command line; with neither, a **new
        // page**, because the window's default screen is a sheet to write on, not an empty notice.
        state.start(initial)
    }
    attachSingleInstanceHandler(singleInstance, window, state, scope)
    LaunchedEffect(Unit) { focus.requestFocus() }
    // The launch check, guarded: an offline machine must never cost the window (`docs/updates.md`).
    LaunchedEffect(Unit) { runCatching { DesktopUpdates.checkOnLaunch(state.settings) } }
    windowKeyboard(focus, keyboardHeld, typing = state.textBox.box != null)
    // The system's title bar cannot be translucent, so it is painted the band's composited colour:
    // one surface from the top of the window down (`DesktopTitleBar`).
    syncWindowTheme(window, scope, state.prefs.appearance.theme, customTitleBar)
    // `F11` and the Display row only set a flag: taking the whole screen, and asking the panel for the
    // target rate, is the window's own business (`DesktopDisplay`). Keyed on the rate as well, so picking
    // another target while full screen asks the display again without leaving and re-entering the mode.
    val fullScreen = state.prefs.fullScreen
    val targetHz = state.prefs.targetHz
    LaunchedEffect(fullScreen, targetHz) {
        if (fullScreen) FullScreenMode.enter(window, targetHz) else FullScreenMode.leave(window)
        customTitleBar?.refreshInsets()
    }
    // A window closed while on the whole screen puts the display back: leaving a panel at 144 Hz for the
    // rest of the session is a change the reader never asked the desktop for.
    DisposableEffect(Unit) { onDispose { FullScreenMode.leave(window) } }
    // The window's X asked the shell first (`Main`), and the shell says when every answer is in.
    LaunchedEffect(state.exitAllowed) { if (state.exitAllowed) onExit() }
    // The pen and the dial, opened after the window exists and closed with it ([rememberTablet]).
    val tablet = rememberTablet(window, state)
    installWindowKeys(state, dialogs, menuBarState, tablet, exitWindow)
    // Dismiss any open non-modal menu bar dropdown when switching to another OS window.
    DisposableEffect(window, menuBarState) {
        val listener = object : WindowFocusListener {
            override fun windowGainedFocus(e: WindowEvent) = Unit
            override fun windowLostFocus(e: WindowEvent) = menuBarState.dismiss()
        }
        window.addWindowFocusListener(listener)
        onDispose { window.removeWindowFocusListener(listener) }
    }
    // A tab holds a reader's file handle (a `.mobix` archive); closing the window closes them all.
    DisposableEffect(Unit) { onDispose { state.panes.closeAll() } }

    loanWindowDialogs(state, dialogs)
    DisposableEffect(window) {
        val dropTarget = DesktopDropTarget.install(window, state)
        onDispose { dropTarget.component = null }
    }
    val gpuHost = remember(window) { SkiaGpuHost { findSkiaLayer(window) } }
    CompositionLocalProvider(LocalSkiaGpuHost provides gpuHost) {
        DesktopTheme.Apply {
            DesktopShell(
                state = state,
                onOpenPicker = dialogs::openDocument,
                // Save As is **one** dialog that answers both of its questions (`SaveAsPicker`): the name of
                // the file, and the container in its type box.
                onSavePicker = dialogs::saveAs,
                onPortableCopyPicker = dialogs::savePortableCopy,
                onImportPdfPicker = dialogs::importPdf,
                onInsertImagePicker = dialogs::insertImage,
                onExportPdfPicker = state::askExportPdfPages,
                tablet = tablet,
                menuBarState = menuBarState,
                customTitleBar = customTitleBar,
                onExit = exitWindow,
                modifier = Modifier
                    .focusRequester(focus)
                    .focusable()
                    .onFocusChanged { keyboardHeld = it.hasFocus },
            )
        }
    }
}

/**
 * Hand the window's key hook the shell's answer ([WindowKeys]): the shortcuts are the **window's**, not the
 * composition's, so a page drag or a field that closed cannot silence the table — the pickers are the
 * window's own dialogs, which is why this is installed here rather than in the shell.
 */
@Composable
private fun loanWindowDialogs(state: DesktopShellState, dialogs: DocumentDialogs) {
    DisposableEffect(state, dialogs) {
        DesktopExportQueue.pickPdfDestination = dialogs::exportPdf
        DesktopExportQueue.pickFolder = dialogs::exportFolder
        state.prefs.pickBackupFile = dialogs::backup
        state.prefs.audio.pickAudioFolder = dialogs::chooseAudioFolder
        onDispose {
            DesktopExportQueue.pickPdfDestination = null
            DesktopExportQueue.pickFolder = null
            state.prefs.pickBackupFile = null
            state.prefs.audio.pickAudioFolder = null
        }
    }
}

@Composable
private fun installWindowKeys(
    state: DesktopShellState,
    dialogs: DocumentDialogs,
    menuBarState: DesktopMenuBarState,
    tablet: DesktopTablet,
    onExit: () -> Unit,
) {
    DisposableEffect(state, dialogs, menuBarState, tablet, onExit) {
        fun menuItemsFor(id: com.mobixournal.desktop.shell.DesktopMenuId) = buildMenuItems(
            id = id,
            actions = buildShellMenuBarActions(
                state = state,
                onOpenPicker = dialogs::openDocument,
                onSavePicker = dialogs::saveAs,
                onImportPdfPicker = dialogs::importPdf,
                onExportPdfPicker = state::askExportPdfPages,
                onExit = onExit,
                onReconnectTablet = { tablet.reconnect() },
            ),
            documentRed = DesktopTheme.documentRed,
        )
        fun menuBarBlocked(): Boolean =
            state.textBox.box != null ||
                state.prefs.armedShortcut != null ||
                state.prefs.open ||
                state.closeRequest != null ||
                state.importRequest != null ||
                state.pageSetup != null ||
                state.penParametersOpen
        WindowKeys.onMenuBarKey = { event ->
            if (menuBarBlocked()) {
                if (menuBarState.isActive) menuBarState.dismiss()
                false
            } else {
                menuBarState.handleKey(event, ::menuItemsFor)
            }
        }
        WindowKeys.onMenuBarDirectAlt = { event ->
            if (menuBarBlocked()) false
            else menuBarState.handleDirectAlt(
                key = event.key,
                type = event.type,
                ctrl = event.isCtrlPressed,
                shift = event.isShiftPressed,
                alt = event.isAltPressed,
                itemsFor = ::menuItemsFor,
            )
        }
        WindowKeys.onKey = { event ->
            // Export PDF asks *which pages* in the window's own card before the system asks where — the
            // command is the same one the menu and Ctrl+E run, so the question is asked on every door.
            state.onKey(event, dialogs::openDocument, dialogs::saveAs, state::askExportPdfPages)
        }
        onDispose {
            WindowKeys.onMenuBarKey = null
            WindowKeys.onMenuBarDirectAlt = null
            WindowKeys.onKey = null
        }
    }
}

/**
 * The **keyboard comes back to the window** whenever nothing else holds it: a panel that closes takes its own
 * field with it, and the Text tool's box — the one holder that is not a panel, because the field is on the
 * page — gives it back as it closes (`Esc`, a click elsewhere, a tool change).
 *
 * Both halves are the rule. Asking for the root while a box is open lifts the keystrokes out of the field;
 * never asking again is what used to leave every shortcut dead after the Text tool had been used, with the
 * page needing a click to get them back.
 */
@Composable
private fun windowKeyboard(focus: FocusRequester, held: Boolean, typing: Boolean) {
    LaunchedEffect(held, typing) { if (!held && !typing) runCatching { focus.requestFocus() } }
}

@Composable
private fun syncWindowTheme(
    window: java.awt.Window,
    scope: kotlinx.coroutines.CoroutineScope,
    themeMode: ThemeMode,
    customTitleBar: CustomTitleBarHandle?,
) {
    LaunchedEffect(themeMode, customTitleBar) {
        val isLight = if (themeMode == ThemeMode.SYSTEM) {
            withContext(Dispatchers.IO) { DesktopSystemTheme.refresh() }
        } else {
            themeMode.light
        }
        DesktopTheme.use(isLight)
        applyDarkTitleBar(window)
        customTitleBar?.setDarkControls(!isLight)
    }
    DisposableEffect(window, themeMode, customTitleBar) {
        if (themeMode != ThemeMode.SYSTEM) return@DisposableEffect onDispose { }
        val listener = object : WindowFocusListener {
            override fun windowGainedFocus(e: WindowEvent?) {
                scope.launch {
                    val isLight = withContext(Dispatchers.IO) { DesktopSystemTheme.refresh() }
                    if (isLight != DesktopTheme.isLight) {
                        DesktopTheme.use(isLight)
                        applyDarkTitleBar(window)
                        customTitleBar?.setDarkControls(!isLight)
                    }
                }
            }
            override fun windowLostFocus(e: WindowEvent?) = Unit
        }
        window.addWindowFocusListener(listener)
        onDispose { window.removeWindowFocusListener(listener) }
    }
}

/**
 * The window's **system file dialogs**, as one object: open, Save As, Import PDF, Export PDF and the
 * settings backup's file. Each needs a `Frame` to hang a native `FileDialog` on — the one thing a composable cannot be tested
 * with — so they live beside [DesktopApp] rather than inside it, where every line counts against the
 * module's function ratchet (`SourceStructureTest`).
 *
 * [saveAs] asks both of a save's questions at once: the picker's type box chooses the container and its name
 * field the file (`SaveAsPicker`).
 */
internal class DocumentDialogs(
    private val window: Frame,
    private val state: DesktopShellState,
    /** Where a document's read runs: off the window's thread, so the frame loop keeps painting. */
    private val scope: kotlinx.coroutines.CoroutineScope,
) {

    /** The system picker for a document to open. */
    fun openDocument() {
        DesktopFilePicker.openFile(window, "Open a document", DOCUMENT_OPEN_TYPES)
            ?.let { state.openInBackground(it, scope) }
    }

    /**
     * Export PDF: the dialog proposes the document's own name with a `.pdf` suffix, so the export lands
     * beside the notebook unless the user says otherwise. The write itself is queued ([DesktopExportQueue])
     * and runs off the UI thread.
     */
    fun exportPdf() {
        val tab = state.active ?: return
        val proposed = "${tab.file.nameWithoutExtension}.pdf"
        DesktopFilePicker.saveFile(
            window = window,
            title = "Export the document as a PDF",
            types = PDF_TYPES,
            proposedName = proposed,
            startIn = tab.file.absoluteFile.parentFile,
        )?.let { DesktopExportQueue.request(ExportRequest.Pdf(it.file)) }
    }

    /** The folder the page exports (SVG, PNG) write into, asked by the picks and answered off the queue. */
    fun exportFolder(title: String): File? = DesktopFilePicker.chooseFolder(window, title)

    /**
     * Save As: one dialog names the file **and** carries the container in its type box, and the write uses
     * the container that box answers **whatever the name field ends up saying** — typing over the suffix is
     * ordinary, and reading the name instead of the type is what used to undo the choice in silence.
     */
    fun saveAs() {
        val tab = state.active ?: return
        val (file, format) = SaveAsPicker.choose(window, tab) ?: return
        state.requestSave(file, DesktopSaves.formatOf(format.container))
    }

    /**
     * **Save portable copy**: a second `.mobix` with the PDFs, pictures and recordings this notebook only
     * references embedded in it ([com.mobixournal.desktop.io.savePortableCopy]). It is not a Save — the tab
     * keeps its own file — which is why it asks for a name rather than writing beside itself.
     */
    fun savePortableCopy() {
        if (state.active == null) return
        com.mobixournal.desktop.io.savePortableCopy(state, window)
    }

    /**
     * Import PDF: the picker names a `.pdf` and the question that follows asks where its pages go
     * (`ImportPdfDialog`). The filter is a convenience on Windows, where AWT ignores it — the PDF's own
     * bytes are what decide whether it can be read.
     */
    fun insertImage() {
        val tab = state.active ?: return
        val chosen = DesktopFilePicker.openFile(window, "Insert an Image", IMAGE_TYPES) ?: return
        DesktopImagePlacement.insertFromFile(state, tab, chosen)
    }

    fun importPdf() {
        val chosen = DesktopFilePicker.openFile(window, "Import a PDF", PDF_TYPES) ?: return
        state.askImportPdf(chosen)
    }

    /** The settings backup's own file: **save** asks where to write one, **load** which to read. */
    fun backup(save: Boolean, onPicked: (File?) -> Unit) {
        val proposed = "MobiXournal-settings" + DesktopSettingsBackup.EXTENSION
        val chosen = if (save) {
            DesktopFilePicker.saveFile(window, "Export settings", BACKUP_TYPES, proposed)?.file
        } else {
            DesktopFilePicker.openFile(window, "Import settings", BACKUP_TYPES)
        }
        // A name typed without a suffix is given it: a file whose name does not say what it is would be
        // the one thing the import's own stamp test then has to explain.
        onPicked(
            if (!save || chosen == null || chosen.name.contains('.')) chosen
            else File(chosen.parentFile, chosen.name + DesktopSettingsBackup.EXTENSION),
        )
    }

    /**
     * Where standalone recordings are copied — the Audio page's *Folder* row. The answer is recorded by
     * the page itself ([DesktopAudioSettings.chooseExportFolder]), so a cancelled dialog changes nothing.
     */
    fun chooseAudioFolder() {
        val audio = state.prefs.audio
        val start = audio.exportFolder.takeIf { it.isNotBlank() }?.let(::File)
        DesktopFilePicker.chooseFolder(window, "Save the recordings in", start)
            ?.let(audio::chooseExportFolder)
    }
}

/**
 * The pen and the dial, opened once per window, rebuilt when Windows says the device tree changed (a
 * tablet plugged in after the window opened), and reopened when a setting changes the device.
 *
 * Both readers answer `null` on a host without them, which the status bar then says in words, and the dial's
 * events arrive on Windows' own thread, so they are posted to the window's event queue before they touch any
 * state. The effect is **keyed on the pen-stream preference and on the active area**: either choice reopens
 * the readers with the next frame, which is the one hook that cannot be a value the canvas reads — a stream,
 * and the rectangle it maps, are a device opened once.
 */
@Composable
private fun rememberTablet(window: Frame, state: DesktopShellState): DesktopTablet {
    val tablet = remember { DesktopTablet() }
    val penStream = state.prefs.penStream
    val windowArea = state.prefs.windowArea
    var appliedDefaultMode by remember { mutableStateOf(state.prefs.dial.defaultMode) }
    LaunchedEffect(state.prefs.dial.defaultMode) {
        val mode = state.prefs.dial.defaultMode
        if (mode != appliedDefaultMode) {
            appliedDefaultMode = mode
            tablet.onDefaultModeChanged(mode)
        }
    }
    var appliedHaptics by remember { mutableStateOf(state.prefs.dial.hapticDetents) }
    LaunchedEffect(state.prefs.dial.hapticDetents) {
        val haptics = state.prefs.dial.hapticDetents
        if (haptics != appliedHaptics) {
            appliedHaptics = haptics
            tablet.applyHapticDetents(haptics)
        }
    }
    DisposableEffect(penStream, windowArea) {
        val pendingLock = Any()
        var pendingDegrees = 0.0
        val candidateDialAcc = com.mobixournal.desktop.ink.DialNotchAccumulator(15.0)
        val flushScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
        tablet.open(
            window = window,
            onRotation = { degrees ->
                synchronized(pendingLock) { pendingDegrees += degrees }
                if (flushScheduled.compareAndSet(false, true)) {
                    EventQueue.invokeLater {
                        val delta = synchronized(pendingLock) {
                            flushScheduled.set(false)
                            val d = pendingDegrees
                            pendingDegrees = 0.0
                            d
                        }
                        tablet.noteRadialHardware()
                        if (stepCandidatesFromDial(state, tablet, candidateDialAcc, delta)) return@invokeLater
                        val reading = tablet.dialEngine.onRadialDegrees(
                            rawDegrees = delta,
                            config = state.prefs.dial.asConfig(),
                            anchorDp = state.currentCanvasAnchorDp(),
                            zoomStepWheel = state.prefs.navigation.zoomStepWheel,
                            scrollStepDp = state.prefs.navigation.scrollStepDp,
                            host = state.dialHost(),
                        )
                        tablet.dialHud.show(reading)
                    }
                }
            },
            onClick = {
                EventQueue.invokeLater {
                    val prev = tablet.dialEngine.activeMode
                    tablet.noteRadialHardware()
                    val reading = tablet.dialEngine.onClick(state.prefs.dial.asConfig(), state.dialHost())
                    val next = tablet.dialEngine.activeMode
                    tablet.noteDialMode(next, fromRadialHardware = true)
                    if (next != prev) tablet.selectRadialMode(next, state.prefs.dial.hapticDetents)
                    tablet.dialHud.show(reading)
                }
            },
            onModeSelected = { mode ->
                EventQueue.invokeLater {
                    tablet.noteDialMode(mode, fromRadialHardware = true)
                    tablet.dialHud.show(tablet.dialEngine.selectMode(mode))
                }
            },
            initialDialMode = state.prefs.dial.defaultMode,
            hapticDetents = state.prefs.dial.hapticDetents,
            log = { message ->
                println("MobiXournal tablet: $message")
                TabletEventLog.log(message)
            },
            prefer = penStream,
            area = windowArea,
            onReconnect = {
                EventQueue.invokeLater {
                    val hadPan = state.panMode
                    val hadRingOpen = state.ring.open != null
                    val hadRingHeld = state.ring.pressHeld
                    state.panMode = false
                    state.ring.release()
                    state.ring.dismiss()
                    tablet.dialEngine.reset()
                    if (hadPan || hadRingOpen || hadRingHeld) {
                        TabletEventLog.log(
                            "tablet: reset stale state panMode=$hadPan ringOpen=$hadRingOpen " +
                                "ringHeld=$hadRingHeld tool=${state.tools.current}",
                        )
                    }
                }
            },
        )
        onDispose { tablet.dialEngine.reset(); tablet.dialHud.clear(); tablet.close() }
    }
    return tablet
}

private fun stepCandidatesFromDial(
    state: DesktopShellState,
    tablet: DesktopTablet,
    accumulator: com.mobixournal.desktop.ink.DialNotchAccumulator,
    deltaDegrees: Double,
): Boolean {
    val activeCandidates = state.tabs.active?.shapeCandidates
    if (activeCandidates?.hasCandidates != true) {
        accumulator.reset()
        return false
    }
    val steps = accumulator.add(deltaDegrees)
    if (steps != 0) {
        val label = activeCandidates.step(if (steps > 0) 1 else -1)
        if (label != null) {
            tablet.dialHud.show(com.mobixournal.desktop.ink.DialHudReading("Shape", label))
        }
    }
    return true
}

@Composable
private fun attachSingleInstanceHandler(
    singleInstance: SingleInstanceResult.Primary?,
    window: java.awt.Window,
    state: DesktopShellState,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    DisposableEffect(singleInstance, window, state) {
        singleInstance?.attachHandler { incoming ->
            EventQueue.invokeLater {
                bringWindowToFront(window)
                if (incoming != null) {
                    state.openInBackground(incoming, scope)
                }
            }
        }
        onDispose { singleInstance?.attachHandler(null) }
    }
}

private fun bringWindowToFront(window: java.awt.Window) {
    runCatching {
        if (window is Frame && (window.extendedState and Frame.ICONIFIED) != 0) {
            window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
        }
        window.isVisible = true
        val prev = window.isAlwaysOnTop
        window.isAlwaysOnTop = true
        window.toFront()
        window.requestFocus()
        window.isAlwaysOnTop = prev
    }
}

