package com.mobixournal

import com.mobixournal.ui.OpenVerdictNotice
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.mobixournal.audio.AudioRef
import com.mobixournal.audio.AudioSession
import com.mobixournal.format.SaveFormat
import com.mobixournal.io.DocumentIo
import com.mobixournal.io.IncomingDocument
import com.mobixournal.io.MOBIX_MIME
import com.mobixournal.io.OpenDocumentForEditing
import com.mobixournal.io.UriStaging
import com.mobixournal.io.XOPP_MIME
import com.mobixournal.panes.EditorPane
import com.mobixournal.panes.MirrorSync
import com.mobixournal.tabs.MobixTabSnapshots
import com.mobixournal.tabs.SnapshotSources
import com.mobixournal.render.BitmapBudget
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.Uncompilable
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.KaraokeFrameDriver
import com.mobixournal.render.PdfFonts
import com.mobixournal.render.useExportFonts
import com.mobixournal.render.TextPdfGenerator
import com.mobixournal.render.onStylusButtonKey
import com.mobixournal.tabs.TabSessions
import com.mobixournal.tabs.TabStore
import com.mobixournal.ui.AppSettings
import com.mobixournal.ui.EditorScreen
import com.mobixournal.ui.PdfImportPrompt
import com.mobixournal.ui.SettingsStore
import com.mobixournal.ui.ThemeMode
import com.mobixournal.ui.theme.XoppTheme
import com.mobixournal.ui.theme.isDark
import java.io.File

/**
 * Hosts the editor and bridges the Storage Access Framework to the `.xopp` I/O layer: open a
 * document in place, edit on the [DrawingSurfaceView], save back to the same format. The file on
 * disk is the only source of truth (see `AGENTS.md` non-goals).
 */
class MainActivity : ComponentActivity() {

    /**
     * The two editing panes. Only the first is shown until the user turns on split view, at which
     * point the second gets its own canvas and its own restored tab session (see [EditorPane]).
     */
    internal val panes: List<EditorPane> by lazy {
        TABS_DIRS.map {
            // Each pane's session cache is written in the shape of the document it holds: a `.mobix`
            // tab snapshots into its own container, which is the only shape that can carry the bundled
            // picture or recording its pages name ([MobixTabSnapshots]).
            EditorPane(
                store = TabStore(File(filesDir, it), MobixTabSnapshots(io, audio::bundleableRecording, { audio.isRecording }, {
            File(filesDir, "audio").listFiles()?.associate { it.name to (it.length() to it.lastModified()) }
        }, { tab -> io.openedArchiveFor(tab) })),
                // The canvas holds the imported picture; the document I/O layer knows what to do
                // with it. Both are asked at snapshot time, for the document that is actually on the
                // canvas.
                sourcesOf = { view ->
                    SnapshotSources(pdf = view.pdfSourceFile(), images = view.imageSources())
                },
                onWriteStart = { pruneGate.acquire() },
            )
        }
    }

    /** Keeps two views of one mirrored document in step across the panes. */
    internal val mirrors: MirrorSync by lazy { MirrorSync(panes) }

    /** Which pane every menu/toolbar action applies to — the one last touched. */
    internal var activePane = mutableStateOf(0)

    /** Whether the editor is showing both panes side by side. */
    internal var splitView = mutableStateOf(false)

    /** The pane in focus. Everything below is written against this one document. */
    internal val pane: EditorPane get() = panes[activePane.value.coerceIn(panes.indices)]

    internal val surface: DrawingSurfaceView? get() = pane.surface

    /** Gallery/camera insertion for a page-placement tap, with one pending placement at a time. */
    internal val imageInsert = ImageInsertController(this)

    /**
     * The PDF the picker handed back, read and waiting for the reader to say which pages and where
     * (see [PdfImportPrompt]). Null between imports, so the card is up exactly while a decision is owed.
     */
    internal var pendingPdfImport by mutableStateOf<PdfImportPrompt?>(null)
    internal val pendingSafRestore = mutableStateOf<SafRestorePrompt?>(null)

    /** The file name last chosen in the Save As dialog; reused by plain Save. Per pane. */
    internal var pendingSaveName: String
        get() = pane.pendingSaveName
        set(value) { pane.pendingSaveName = value }

    internal var savePickerState = com.mobixournal.tabs.SavePickerState()
    internal val workTracker = com.mobixournal.concurrent.BackgroundWorkTracker()
    internal val pruneGate = com.mobixournal.concurrent.PruneGate { runOnUiThread { prunePdfCache() } }
    internal val backgroundWorkCount: Int get() = workTracker.inFlightCount
    internal var pendingSaveUri: Uri?
        get() = savePickerState.uri?.let(Uri::parse)
        set(value) { savePickerState = savePickerState.copy(uri = value?.toString()) }
    internal var pendingSaveRequest: com.mobixournal.tabs.PendingSave?
        get() = savePickerState.request
        set(value) { savePickerState = savePickerState.copy(request = value) }

    /**
     * The sticky save format. "Save As" sets it; every later plain Save reuses it, so once you save
     * ZIPPED once, Save keeps writing ZIPPED. Opening a document adopts the format it was stored in.
     */
    internal var saveFormat: SaveFormat
        get() = pane.saveFormat
        set(value) { pane.saveFormat = value }

    /** Recording, playback and sidecar transfer for audio-annotated strokes (`fn`/`ts`). */
    internal val audio: AudioSession by lazy { AudioSession(this) }

    /** Persists [AppSettings]; also the home of the nominated audio folder grant. */
    internal val settingsStore: SettingsStore by lazy { SettingsStore(this) }

    /**
     * **The live settings object** — what the window is drawn from, and the only value [commitSettings]
     * ever writes.
     *
     * Reading the store back on every write was how a choice could be lost: a control that saved
     * `store.load().copy(…)` never told this object, so the next unrelated change wrote the old value
     * over it. Every writer now goes through one place, so what is on screen and what is on disk cannot
     * disagree.
     */
    internal val settingsState = mutableStateOf(AppSettings())

    /**
     * Make [next] the live settings and persist it — theme and window background included, because they
     * are consequences of the value rather than of the control that changed it.
     */
    internal fun commitSettings(next: AppSettings) {
        if (settingsState.value.themeMode != next.themeMode) {
            MobiXournalApp.applyNightMode(this, next.themeMode)
            window.setBackgroundDrawableResource(
                if (isDarkTheme(next)) R.drawable.splash_screen_dark else R.drawable.splash_screen_light,
            )
        }
        applySettingsUpdate(next)
        settingsStore.save(next)
    }

    /**
     * Change the live settings with [change] — the one writer for a control that only touches one
     * preference, read out of the object the window holds rather than out of the store.
     */
    internal fun updateSettings(change: (AppSettings) -> AppSettings) = commitSettings(change(settingsState.value))

    /**
     * The folder sidecar `.wav` files are kept in — a persisted `OpenDocumentTree` grant, normally
     * the folder the user's `.xopp` files live in. Null until they nominate one, in which case audio
     * still records and plays but never leaves the app (see [AudioSession]).
     */
    internal var audioFolder: Uri? = null

    /** Bumped whenever recording/playback state changes, so the Compose chrome re-reads it. */
    internal var audioTick = mutableStateOf(0)
    internal var finalizedAudioVersion: Int = 0
    internal val audioWork = com.mobixournal.audio.AudioWorkState()

    /** Whether the floating frosted-glass audio mini player is visible. */
    internal var miniPlayerVisible = mutableStateOf(false)

    /**
     * The frame loop following the clip that is playing ([KaraokeFrameDriver]), or null when none is: it
     * publishes the playhead onto the surface the recording was started from, and stops when the clip
     * ends or the editor goes away (`MainActivityAudio.detachAudio`).
     */
    internal var karaokeDriver: KaraokeFrameDriver? = null

    /** The encoder producing the standalone `.m4a` while this recording runs ([beginStandaloneExport]). */
    internal var standaloneTap: com.mobixournal.audio.StandaloneAudioTap? = null

    /** The most recent audio recording made or referenced, used for autonomous playback fallback. */
    internal var lastAudioRef: AudioRef? = null

    /** Audio recordings created per-tab during this session, mapped by tab id. */
    internal val tabAudioRefs = mutableMapOf<String, AudioRef>()

    /**
     * The tab ([OpenTab.id]) whose strokes the running take stamps, or null when nothing is recording.
     *
     * **A recording is the tab's**: the take started in one document stamps that document's ink and no
     * other, and switching tabs shows a capsule that says where the recording is running rather than
     * offering to stop it from here (`MainActivityAudio.toggleRecording`).
     */
    internal var recordingTabId: String? = null

    /** The duration in ms of the most recent audio recording played or referenced. */
    internal var lastDurationMs: Int? = null

    /** The active pane's open documents and which one is showing (see `com.mobixournal.tabs`). */
    internal val tabs: TabSessions get() = pane.tabs

    /** Bumped whenever a tab list or selection changes, so the tab strips re-read them. */
    internal var tabsTick = mutableStateOf(0)

    /**
     * What the last `.xopp` write could not draw ([XoppSynthesis]): an element kind this build has no
     * drawing for, a formula that would not evaluate, markup from a newer build with no `.xopp` spelling.
     * The editor shows it once and clears it, and empty is the normal case — a save that lost nothing.
     */
    internal val exportGaps = mutableStateOf<List<Uncompilable>>(emptyList())

    /** Pending consent to open a .mobix document that requires a newer app version than this build. */
    internal val pendingNewerAppConsent = mutableStateOf<PendingConsent?>(null)

    private lateinit var pdfFonts: PdfFonts

    /**
     * All document I/O policy — staging, the background-PDF stores, and the read/encode/merge steps
     * (see [DocumentIo]). The activity keeps only the intent plumbing and the canvas wiring.
     */
    internal val io: DocumentIo by lazy {
        DocumentIo(
            resolver = contentResolver,
            cacheDir = cacheDir,
            filesDir = filesDir,
            // The build's own version is what a `.mobix` records as `minAppVersion`.
            appVersion = BuildConfig.VERSION_NAME,
            textPdf = TextPdfGenerator(pdfFonts::load),
            // A `.mobix` open adopts its bundled recordings into the same store the recorder writes
            // to, under the name the stroke carries ([BundledAudio]).
            audio = audio,
        )
    }

    /** Shared staging helper for URI byte transfers (export, image insert). */
    internal val staging: UriStaging by lazy { UriStaging(contentResolver, File(cacheDir, "staging")) }

    /** What long-running transfer is in flight, or null. Drives the editor's blocking progress note. */
    internal var busy = mutableStateOf<String?>(null)

    /** In-app frosted glass toast notification message, or null. */
    internal val glassToast = mutableStateOf<String?>(null)

    /** Pending callback to start recording after user consents to overwrite existing audio. */
    internal val pendingAudioOverwriteConsent = mutableStateOf<(() -> Unit)?>(null)

    /** Existing audio clip name on the active page/tab prompting for overwrite consent. */
    internal val pendingAudioOverwriteClip = mutableStateOf<String?>(null)

    private val openLauncher =
        registerForActivityResult(OpenDocumentForEditing()) { uri ->
            uri?.let { openDocument(it) }
        }

    internal val saveLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(XOPP_MIME)) { uri ->
            handleSaveResult(uri)
        }

    /**
     * The picker for a save in this app's **own** format. A separate launcher because the type a
     * picker declares is fixed when it is registered, and it is the type that decides both the
     * suggested name the system keeps and how the saved file is typed for other apps — a `.mobix`
     * written as `application/x-xopp` would be offered to desktop Xournal++, which cannot open it.
     */
    internal val saveMobixLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(MOBIX_MIME)) { uri ->
            handleSaveResult(uri)
        }

    /**
     * The picker for the portable **export**: a `.mobix` container under the `.pmobix` extension, whatever
     * this tab's own container is — the copy carries its own assets and leaves the tab's file alone.
     */
    internal val portableCopyLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(MOBIX_MIME)) { uri ->
            uri?.let { savePortableCopy(it) }
        }

    private val importPdfLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(::beginPdfImport)
        }

    internal val audioFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let(::adoptAudioFolder)
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && com.mobixournal.audio.AudioRecordingService.isRunning) {
                com.mobixournal.audio.AudioRecordingService.start(this)
            }
        }

    internal val recordPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) beginRecording() else toast("Recording needs microphone permission")
        }

    internal fun requestNotificationPermissionIfNecessary() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    internal var pendingPdfPages: List<Int>? = null   // the Export PDF card's answer, until the picker returns

    private val exportPdfLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(PDF_MIME)) { uri ->
            uri?.let { exportPdf(it) }
        }

    private val exportPagePngLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(PNG_MIME)) { uri ->
            uri?.let { exportPagePng(it) }
        }

    private val exportPageSvgLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(SVG_MIME)) { uri ->
            uri?.let { exportPageSvg(it) }
        }

    /**
     * Hardware-keyboard shortcut routing: the barrel key first (see [onStylusButtonKey]), then the
     * tool and colour keys the active surface handles. Handled here rather than in the surface so the
     * canvas never has to take keyboard focus away from the app's text fields.
     */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val view = surface
        // A stylus barrel button can arrive as a key event rather than a motion button — Android 14+
        // reports Bluetooth stylus buttons that way — and the canvas only takes focus on touch, so the
        // activity routes it to the surface, which treats it as the held barrel modifier.
        if (view != null && view.onStylusButtonKey(event)) return true
        // Let focused Compose components (e.g. text inputs in dialogs/settings) consume keys first.
        if (super.dispatchKeyEvent(event)) return true
        // If unconsumed by Compose, route to the active drawing surface for tool and color shortcuts.
        if (view != null && view.dispatchKeyEvent(event)) return true
        return false
    }

    private fun setupThemeAndWindow(initialSettings: AppSettings) {
        // Resolved, not "is it literally LIGHT": SYSTEM has a real answer, and picking Dark for it
        // painted the window's own background charcoal under a light app.
        val dark = isDarkTheme(initialSettings)
        setTheme(if (dark) R.style.Theme_MobiXournal_Dark else R.style.Theme_MobiXournal_Light)
        MobiXournalApp.applyNightMode(this, initialSettings.themeMode)
        window.setBackgroundDrawableResource(
            if (dark) R.drawable.splash_screen_dark else R.drawable.splash_screen_light,
        )
    }

    /** Whether [settings]' theme choice paints dark right now — `SYSTEM` defers to the OS setting. */
    private fun isDarkTheme(settings: AppSettings): Boolean = when (settings.themeMode) {
        ThemeMode.SYSTEM ->
            (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    /**
     * Ask the picker for a PDF. The mode and the page range are not asked here: they are the card the
     * activity raises once the file has been read ([PdfImportPrompt]), in the order the window asks them.
     */
    private fun startPdfImport() {
        importPdfLauncher.launch(arrayOf(PDF_MIME))
    }

    /**
     * Draw the whole screen, under both system bars: the canvas is the document, so a bar-shaped band
     * of window background along any edge would read as part of the page. Both bars are transparent
     * and their contrast scrims are off, so only their contents (clock, gesture handle) remain.
     */
    private fun applyEdgeToEdge(isDark: Boolean) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ) { isDark },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
    }

    private fun initSubsystems(initialSettings: AppSettings, acceptIncomingIntent: Boolean) {
        PDFBoxResourceLoader.init(applicationContext)
        com.mobixournal.render.PdfRepairFiles.configure(assets, File(cacheDir, "pdf-repair"))
        BitmapBudget.configure(applicationContext)
        com.mobixournal.render.MlKitInkEngine.ensureModelDownloaded()
        com.mobixournal.render.InkEngines.platform = com.mobixournal.render.AndroidInkEngine
        audioFolder = initialSettings.audioFolderUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
        audio.onStateChanged = { runOnUiThread { audioTick.value++ } }
        if (acceptIncomingIntent) takeIncoming(intent)
        requestNotificationPermissionIfNecessary()
    }

    private fun confirmAudioOverwriteConsent() {
        val consent = pendingAudioOverwriteConsent.value
        pendingAudioOverwriteClip.value = null
        pendingAudioOverwriteConsent.value = null
        consent?.invoke()
    }

    private fun dismissAudioOverwriteConsent() {
        pendingAudioOverwriteClip.value = null
        pendingAudioOverwriteConsent.value = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialSettings = settingsStore.load()
        setupThemeAndWindow(initialSettings)

        super.onCreate(savedInstanceState)
        com.mobixournal.render.BundledTextFonts.init(assets, this)
        pdfFonts = PdfFonts(assets, resources).also(::useExportFonts)
        restoreSplitWorkspace(savedInstanceState)
        applyEdgeToEdge(isDarkTheme(initialSettings))
        applySettingsToLayers(initialSettings)
        initSubsystems(initialSettings, acceptIncomingIntent = savedInstanceState == null)
        // Config changes/process death restore tabs straight back; a fresh launch only offers them.
        if (savedInstanceState == null) readPreviousSession() else reopenPreviousSession()
        resumePendingAudioWork()
        showEditor(initialSettings)
    }

    /** The entry screen's memory: the notebooks opened lately, and the session the last run left open. */
    internal val entryRecents by lazy { EntryRecents(this) }

    /** The one window: the editor over the settings store, wired to every launcher this activity owns. */
    private fun showEditor(initialSettings: AppSettings) {
        entryRecents.reload()
        settingsState.value = initialSettings.also(::applySettingsToLayers)
        setContent {
            val settings by settingsState
            XoppTheme(darkTheme = settings.themeMode.isDark(), dynamicColor = settings.dynamicColor) {
                CompositionLocalProvider(com.mobixournal.ui.LocalShowToast provides ::toast, com.mobixournal.ui.LocalCompactAssetsAction provides ::requestCompactActiveAssets, com.mobixournal.ui.LocalCompactAssetsOffer provides currentCompactionOffer()) {
                    EditorScreen(
                    onOpen = { openLauncher.launch(arrayOf("*/*")) },
                    // The entry screen's own three doors: a blank sheet, the picker, and a card's notebook.
                    onNewDocument = { startFreshSession() },
                    recents = entryCards(),
                    onOpenRecent = { notebook -> openEntryCard(notebook) },
                    onRemoveRecent = { notebook -> removeEntryCard(notebook) },
                    onRestoreSession = restoreDoor(),
                    onSave = { saveActiveTab() },
                    busy = busy.value,
                    onExit = { finish() },
                    onSaveAs = { name, format -> beginSaveAs(name, format) },
                    currentSaveFormat = { saveFormat },
                    currentSaveName = { suggestedSaveName() },
                    onImportPdf = ::startPdfImport,
                    // The card answers which pages first; the picker only names where they go.
                    onExportPdf = { pages -> pendingPdfPages = pages; exportPdfLauncher.launch(suggestedPdfName()) },
                    exportGaps = exportGaps.value,
                    onDismissExportGaps = { exportGaps.value = emptyList() },
                    pendingOpenNotice = pendingNewerAppConsent.value?.notice,
                    onConfirmNewerAppConsent = {
                        val pending = pendingNewerAppConsent.value
                        pendingNewerAppConsent.value = null
                        pending?.onConfirm?.invoke()
                    },
                    onDismissNewerAppConsent = {
                        val pending = pendingNewerAppConsent.value
                        pendingNewerAppConsent.value = null
                        pending?.onDismiss?.invoke()
                    },
                    pendingAudioOverwriteClip = pendingAudioOverwriteClip.value,
                    onConfirmAudioOverwrite = ::confirmAudioOverwriteConsent,
                    onDismissAudioOverwrite = ::dismissAudioOverwriteConsent,
                    glassToast = glassToast.value,
                    onDismissToast = { glassToast.value = null },
                    onExportPagePng = { exportPagePngLauncher.launch(suggestedPageImageName("png")) },
                    onSavePortableCopy = { portableCopyLauncher.launch(suggestedPortableCopyName()) },
                    onShare = ::shareDocument,
                    onExportPageSvg = { exportPageSvgLauncher.launch(suggestedPageImageName("svg")) },
                    onPickImage = { placement -> imageInsert.pickAt(placement) },
                    onStartImageSource = { source -> imageInsert.start(source) },
                    onSurfaceCreated = { index, view ->
                        val p = panes[index]
                        p.surface = view
                        view.onReadOnlyBlocked = { toast(getString(R.string.document_read_only)) }
                        // The first stroke marks the tab, so the strip's dot is immediate.
                        view.onDocumentEdited = { doc -> markShowingTabEdited(p); mirrors.propagate(p, doc) }
                        // A PDF dropped on the page joins the open document (the drop's own gesture is
                        // "put this here", not "replace everything I have").
                        view.onExternalPdf = { uri -> importPdf(uri, ImportPdfMode.APPEND) }
                        view.onExternalImage = { uri, placement -> insertDroppedImage(p, placement, uri) }
                        attachPdfCallbacks(view)
                        attachAudio(view, p)
                        restoreTabs(p) {
                            openIncoming()
                            flushPendingSave()
                            imageInsert.flushPending()
                        }
                    },
                    onSurfaceDisposed = { index, view ->
                        val p = panes[index]
                        if (p.surface === view) { p.surface = null; view.setPdfSource(null) }
                    },
                    settings = settings,
                    onSettingsChange = ::commitSettings,
                    audioProvider = { audioUiState() },
                    // Page bookmarks are kept per document, keyed by the tab's identity (see
                    // PageBookmarks) — never in the file, which has no page label to hold them.
                    bookmarkKey = panes.getOrNull(activePane.value)?.tabs?.active?.docKey.orEmpty(),
                    tabs = panes.map(::tabsUiState),
                    splitView = splitView.value,
                    onToggleSplitView = ::toggleSplitView,
                    onSwapPanes = ::swapSplitPanes,
                    activePane = activePane.value,
                    onActivePane = { audioWork.cancelPlayback(); activePane.value = it },
                )
                }
                PendingPdfImportCard()
                PendingSafRestoreCard(); PendingCompactionCard()
            }
        }
    }

    // --- handovers from other apps --------------------------------------------------------------

    /**
     * A document another app handed us that hasn't been opened yet. The intent lands before the
     * canvas exists, so the URI waits here until the surface is up and the restored tabs are back.
     */
    private var pendingIntentUri: Uri? = null

    /**
     * A second handover while we're already running (the app was picked from a share/open sheet
     * without having been killed). Same routing as the cold start; the tab strip grows by one.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeIncoming(intent)
        // Already running, so the surface exists — no need to wait for onSurfaceCreated.
        openIncoming()
    }

    /** Stash the document URI [intent] is handing over, if it is handing one over at all. */
    private fun takeIncoming(intent: Intent?) {
        val stream = @Suppress("DEPRECATION") intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        val chosen = IncomingDocument.uriString(
            action = intent?.action,
            data = intent?.data?.toString(),
            stream = stream?.toString(),
        ) ?: return
        pendingIntentUri = Uri.parse(chosen)
    }

    /**
     * Open the handed-over document, once. Called after the surface is live (cold start) or straight
     * away (already running); clearing the field first keeps a re-entrant call from double-opening.
     */
    private fun openIncoming() {
        val uri = pendingIntentUri ?: return
        pendingIntentUri = null
        openDocument(uri)
    }

    /**
     * Run [work] off the UI thread behind a progress note — a **null** label is a transfer whose caller draws
     * its own mark (a save marks itself, `SAVING_MARKER`) — then hand its result to [done] back on the UI thread.
     * Every document transfer goes through here: a remote share can stall for seconds, and doing that inline
     * would freeze (and eventually kill) the app.
     */
    internal fun <T> inBackground(label: String?, work: () -> T, done: (Result<T>) -> Unit) {
        val token = workTracker.begin(label)
        busy.value = workTracker.effectiveLabel()
        Thread {
            val result = runCatching(work)
            runOnUiThread {
                try {
                    workTracker.finishLabel(token)
                    busy.value = workTracker.effectiveLabel()
                    done(result)
                } finally {
                    if (workTracker.complete(token)) { busy.value = null; prunePdfCache() }
                    else { busy.value = workTracker.effectiveLabel() }
                }
            }
        }.start()
    }

    /**
     * Bring back the split workspace saved by [onSaveInstanceState]: a workspace that was split when
     * the process was killed comes back split, on the same half. The divider's fraction is still
     * view-only and restarts at 50/50.
     */
    private fun restoreSplitWorkspace(savedInstanceState: Bundle?) {
        splitView.value = savedInstanceState?.getBoolean(STATE_SPLIT_VIEW) == true
        activePane.value = savedInstanceState
            ?.getInt(STATE_ACTIVE_PANE, 0)
            ?.takeIf { splitView.value && it in panes.indices }
            ?: 0
        restorePendingSaveState(savedInstanceState)
        imageInsert.restoreState(savedInstanceState)
    }

    /** Keep the split workspace (and the half in focus) across process death. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SPLIT_VIEW, splitView.value)
        outState.putInt(STATE_ACTIVE_PANE, activePane.value)
        writePendingSaveState(outState)
        imageInsert.saveState(outState)
    }

    /** Cache both panes' open tabs on the way to the background — the app may not come back. */
    override fun onPause() {
        super.onPause()
        // The write itself runs on the pane's writer thread; we wait briefly for it here because the
        // process can be killed once we are in the background, and a lost snapshot is lost edits.
        panes.forEach { snapshotActiveTab(it); it.persist() }
        panes.forEach { it.awaitPersist(PERSIST_WAIT_MS) }
        rememberLeavingSplit()
    }

    override fun onDestroy() {
        detachAudio()
        audio.release()
        super.onDestroy()
    }

    internal fun toast(msg: String) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            glassToast.value = msg
        } else {
            runOnUiThread { glassToast.value = msg }
        }
    }

    internal companion object {
        // The document MIME lives in io/SaveTarget.kt beside the `.xopp` suffix, since the manifest's
        // intent filters have to agree with it: it is the app's declaration that these files are
        // Xournal++ documents, not untyped blobs. See that constant for why it maps to no extension.
        const val PDF_MIME = "application/pdf"
        const val PNG_MIME = "image/png"
        const val SVG_MIME = "image/svg+xml"

        /**
         * Folders under `filesDir` holding each pane's cached tab session (see [TabStore]), in pane
         * order. The first keeps its historical name so an existing session still restores.
         */
        val TABS_DIRS = listOf("tabs", "tabs-right")

        /** How long `onPause` waits for the queued session write before letting the app go. */
        const val PERSIST_WAIT_MS = 2_000L

        /** Tab label for a document that has never been opened from, or saved to, a file. */
        internal const val UNTITLED = "Untitled"

        /** Saved-instance-state keys for the split workspace (see [onSaveInstanceState]). */
        private const val STATE_SPLIT_VIEW = "editor.splitView"
        private const val STATE_ACTIVE_PANE = "editor.activePane"
    }
}

/** A pending user consent dialog before proceeding with a document action. */
internal data class PendingConsent(
    /** The gate's notice: its copy, and the writing it disables (`openVerdictNotice`). */
    val notice: OpenVerdictNotice,
    val onConfirm: () -> Unit,
    val onDismiss: () -> Unit,
)
