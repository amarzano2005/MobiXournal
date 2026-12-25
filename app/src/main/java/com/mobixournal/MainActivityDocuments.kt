package com.mobixournal

import com.mobixournal.ui.openVerdictNotice

import android.content.Intent
import android.net.Uri
import android.os.Looper
import com.mobixournal.audio.documentAudioFiles
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Page
import com.mobixournal.io.LoadedFile
import com.mobixournal.panes.DocumentSessions
import com.mobixournal.panes.EditorPane
import com.mobixournal.io.StorageLimits
import com.mobixournal.io.UriStaging
import com.mobixournal.io.withPortability
import com.mobixournal.io.mobixNameFor
import com.mobixournal.io.pdfNameFor
import com.mobixournal.io.saveNameFor
import com.mobixournal.io.xoppNameFor
import com.mobixournal.portability.PortabilitySummary
import com.mobixournal.render.DrawingSurfaceView
import com.mobixournal.render.resetZoom
import com.mobixournal.render.ImageImport
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.PdfImport
import com.mobixournal.render.PdfAnalysisJobs
import com.mobixournal.render.PdfTextStatus
import com.mobixournal.render.blankDocument
import com.mobixournal.format.model.OutlineTree
import com.mobixournal.render.PdfOutline
import com.mobixournal.render.PdfOutlineCache
import com.mobixournal.render.PdfOutlineExtractor
import com.mobixournal.render.PdfOutlineSeeding
import com.mobixournal.render.PdfRepairFiles
import com.mobixournal.render.PageRangePlan
import com.mobixournal.render.PdfPageCache
import com.mobixournal.render.PdfTextExtractor
import com.mobixournal.render.PdfTextIndexCache
import com.mobixournal.render.setBackgroundResolver
import com.mobixournal.tabs.OpenTab
import com.mobixournal.tabs.TabStore
import com.mobixournal.ui.AppSettings
import com.mobixournal.ui.PdfImportPrompt
import com.mobixournal.ui.applyDefaultPageConfig
import java.io.File

// --- document I/O: settings sync, PDF import & analysis ---------------------------------------
//
// [MainActivity]'s PDF import and settings-sync half, kept out of the activity file itself; the
// document opening pipeline lives in [MainActivityOpen]. The policy lives in
// [com.mobixournal.io.DocumentIo].

/**
 * Push the Storage preferences down into [io], which enforces them (refusing an oversized text
 * import, and trimming the PDF cache on the next prune). Called on load and on every edit, since
 * [DocumentIo] outlives any one settings value.
 */
internal fun MainActivity.applyStorageLimits(settings: AppSettings) {
    io.limits = StorageLimits(
        textImportBytes = settings.textImportLimitBytes,
        pdfCacheBytes = settings.pdfCacheLimitBytes,
        // The pixmap copies share the one user-facing cache budget rather than adding a second
        // number to Settings; both stores hold background pictures for open documents.
        imageCacheBytes = settings.pdfCacheLimitBytes,
    )
}

/**
 * Push the Editor's **default page size** down into the blank-sheet factories, so every *created*
 * sheet is born at the size the user chose: a new document, the blank document a pane falls back to
 * when its last tab closes, and **Add page**. Called on load and on every edit, like
 * [applyStorageLimits] — the render layer outlives any one settings value, so the default has to be
 * kept current rather than read once.
 */
internal fun MainActivity.applyDefaultPageSize(settings: AppSettings) = applyDefaultPageConfig(settings)

/**
 * The format a **brand-new** document is born in — Settings → App & data' choice, `.mobix` until the
 * user says otherwise.
 *
 * It is process state rather than a field on the activity because the one place it is read
 * ([blankTab]) is a plain function with no settings in hand, exactly like the default page size
 * ([setDefaultPageSize]): a blank document is created from a tab-strip tap, from closing the last tab,
 * and from a restored session, and none of them knows about a Compose-held settings value.
 *
 * Only a *new* document consults it. A document that was opened carries its own format in its tab
 * ([OpenTab.format]), which is what keeps a `.xopp` a `.xopp` — so this is never a mode, and Save As
 * still converts either way.
 */
internal var newDocumentFormat: SaveFormat = SaveFormat.MOBIX

/**
 * Push the **new-document format** down into [blankTab]. Called on load and on every settings change,
 * like [applyDefaultPageSize] — the choice is made in the onboarding tour and in Settings, and both
 * have to reach the next blank document without a restart.
 */
internal fun MainActivity.applyNewDocumentFormat(settings: AppSettings) {
    newDocumentFormat = settings.newDocumentFormat.format
}

/**
 * Push every settings value the **non-Compose layers** hold: the storage budgets, the default page
 * size, and the format new documents are born in.
 *
 * They travel together because they are pushed at the same two moments — the settings that come off
 * disk at startup, and every later change made in Settings or in the onboarding tour — and because
 * missing one is invisible until the feature it drives misbehaves: a forgotten page size shows up as
 * an A4 sheet, a forgotten format as a document saved in the wrong one. One call site means adding
 * another is one line, in one place.
 */
internal fun MainActivity.applySettingsToLayers(settings: AppSettings) {
    applyStorageLimits(settings)
    applyDefaultPageSize(settings)
    applyNewDocumentFormat(settings)
    audioFolder = settings.audioFolderUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
}

/**
 * Import a PDF as annotatable pages — one page per PDF page, rendered as backgrounds.
 *
 * [ImportPdfMode.REPLACE] makes the PDF the whole document; [ImportPdfMode.APPEND] keeps the open
 * document and adds the PDF's pages after it (one undoable edit).
 *
 * A `.xopp` can reference only **one** background PDF, so appending onto a document that already
 * has one goes through [preparePdfImport], which merges the two PDFs into a single joined file that
 * becomes the document's one background source — off the UI thread, with the pages it built, so the
 * canvas only receives the result.
 */
internal fun MainActivity.importPdf(uri: Uri, mode: ImportPdfMode = ImportPdfMode.REPLACE) {
    importPdf(uri, mode, indices = null)
}

/**
 * Read [uri] far enough to **ask** which of its pages to bring: stage the bytes (the PDF may live on a
 * network share) and count its pages, then raise the card. This is the window's order of questions —
 * pick the file, then say which pages and where — and nothing is imported until it is answered.
 */
internal fun MainActivity.beginPdfImport(uri: Uri) {
    runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    val name = displayName(uri)
    inBackground("Reading $name…", { io.stageIn(uri, "import") }) { result ->
        result.mapCatching { staged ->
            val count = try {
                PdfPageCache(staged).use { it.pageCount }
            } catch (failure: Throwable) {
                staged.delete()
                throw failure
            }
            pendingPdfImport = PdfImportPrompt(
                file = staged,
                reference = uri.toString(),
                name = name,
                pageCount = count,
                embedPdf = settingsState.value.embedPdfBackgrounds,
                missingPdfBackground = pane.surface?.let { it.hasPdfBackground() && it.pdfSourceFile() == null } == true,
            )
        }.onFailure { toast("PDF import failed: ${it.message}") }
    }
}

/** Put the import card away, dropping the staged copy it was holding. */
internal fun MainActivity.cancelPdfImport() {
    pendingPdfImport?.file?.delete()
    pendingPdfImport = null
}

/**
 * Answer the import card with [mode], bringing the pages its range names.
 *
 * A range the card cannot use keeps it up rather than importing something the reader did not ask for:
 * the *Import* button is dead in that state, and this guard is the same rule behind it.
 */
internal fun MainActivity.confirmPdfImport(mode: ImportPdfMode) {
    val prompt = pendingPdfImport ?: return
    if (prompt.relinkMissingPdf) { pendingPdfImport = null; confirmPdfRelink(prompt); return }
    val chosen = prompt.chosen ?: return
    pendingPdfImport = null
    val source = prompt.file
    // Read on the UI thread only what a decision needs: which canvas will take the pages, which tab
    // asked, and whether that document already sits on a PDF. Copying, building pages and joining the
    // two files are the slow half, and none of it needs the canvas ([preparePdfImport]).
    val p = pane
    val tabId = p.tabs.active?.id
    val base = if (mode == ImportPdfMode.APPEND && p.surface?.hasPdfBackground() == true) p.surface?.pdfSourceFile() else null
    inBackground("Importing ${prompt.name}…", {
        preparePdfImport(source, mode, prompt.reference, chosen, base, title = prompt.bookmarkTitle, bookmark = prompt.bookmark)
    }) { result ->
        source.delete()
        result.onSuccess { plan ->
            val ownerPane = ownerPaneForTab(tabId) ?: return@onSuccess
            val targetTab = ownerPane.tabs.tabs.firstOrNull { it.id == tabId } ?: return@onSuccess
            val targetFormat = resolvePdfImportTargetFormat(targetTab.format, prompt.embedPdf)
            ownerPane.tabs.updateMatching({ it.id == tabId }) {
                it.copy(embedPdf = prompt.embedPdf, format = targetFormat)
            }
            applyPdfImport(plan, tabId, ownerPane)
            ownerPane.surface?.embedPdf = prompt.embedPdf
            ownerPane.saveFormat = targetFormat
        }.onFailure { failure ->
            toast("PDF import failed: ${failure.message ?: "the file could not be read"}. Nothing was changed — try again, or import it into a new document.")
        }
    }
}

/**
 * Import a PDF, optionally only the pages [indices] names — the run's own position is not the page's
 * number, so `pageno` stays the source page's own (see [PdfImport.pagesFor]).
 */
internal fun MainActivity.importPdf(uri: Uri, mode: ImportPdfMode, indices: List<Int>?) {
    // Persist read access so the same content URI still resolves when the saved .xopp is reopened
    // later (this is the reference plain Save records for domain="absolute"). Best-effort: import
    // still works if the grant isn't persistable.
    runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    // The PDF may live on a network share: fetch it on a worker, then build pages from the copy.
    val sourceTitle = PdfOutlineSeeding.defaultTitle(displayName(uri))
    inBackground("Importing ${displayName(uri)}…", { io.stageIn(uri, "import") }) { result ->
        // adoptPdf copies the bytes into the PdfStore, so the staged copy is scratch either way.
        result.mapCatching { staged -> try { adoptPdf(staged, mode, uri.toString(), indices = indices, title = sourceTitle) } finally { staged.delete() } }
            .onFailure { toast("PDF import failed: ${it.message}") }
    }
}

/**
 * What an import has **brought**, built off the UI thread: the document's new background file and the
 * pages that go on the canvas.
 *
 * It is a value rather than a set of edits so the slow half and the canvas half can happen apart: the
 * pages are built where a big PDF can take a second to read, and applied on the UI thread to the tab
 * that asked. A plan whose tab is gone is simply not applied; its copy is the store's, and the sweep
 * that runs when the work counter reaches zero collects files nothing live refers to.
 */
internal class PdfImportPlan(
    val mode: ImportPdfMode,
    /** The file the document's background reference will name: the store copy, or the joined file. */
    val file: File,
    /** REPLACE: the document those pages make. */
    val document: Document? = null,
    /** APPEND: the pages that land after the current last one. */
    val added: List<Page>? = null,
    /**
     * APPEND: the Contents rows the arriving PDF seeds, already shifted into the document's own page
     * numbering. Null when the PDF has no bookmarks; applied in the **same** undo step as [added].
     */
    val outline: OutlineTree? = null,
    /** APPEND: the file name the seeded rows are grouped under when the document already has a tree. */
    val title: String = "Imported PDF",
    /**
     * True when the pages landed in a **joined** file, so the document's one PDF reference has to move
     * there. False means the arriving pages name the picked PDF themselves (a notebook of paper).
     */
    val joined: Boolean = false,
)

/**
 * The slow half of an import: copy the bytes into the store, build the pages, and — for an append onto a
 * document that already sits on a PDF — join the two files into the one a `.xopp` can name.
 *
 * Runs on a worker. [base] is the document's current background file, or null when it has none or the
 * pages are replacing them; [inStore] says [source] is already this app's own copy (a text import's
 * generated PDF) and must not be duplicated.
 *
 * A failure deletes the copy it made before throwing: an import that did not land leaves no bytes behind.
 */
internal fun MainActivity.preparePdfImport(
    source: File,
    mode: ImportPdfMode,
    reference: String,
    indices: List<Int>?,
    base: File?,
    inStore: Boolean = false,
    /** The title of the Contents row the import adds — the file's name unless the reader renamed it. */
    title: String? = null,
    /** A file marker is explicit opt-in; original PDF chapters are always retained. */
    bookmark: Boolean = false,
): PdfImportPlan {
    // The PDF's bookmarks are read once, here, with the pages: the document's Contents is seeded from them and
    // from then on belongs to the reader (`PdfOutlineSeeding`, `docs/pdf.md`). A file with no outline answers
    // empty, and a read that breaks is an outline-less import rather than a failed one.
    val pdfOutline = runCatching { PdfOutlineExtractor().extract(source) }.getOrDefault(PdfOutline.EMPTY)
    val groupTitle = title?.takeIf { it.isNotBlank() } ?: PdfOutlineSeeding.defaultTitle(source.name)
    if (mode == ImportPdfMode.APPEND && base != null) {
        // A `.xopp` holds one reference, so the two PDFs become one file. The arriving bytes are read
        // by the merge itself, so there is no need for a store copy of them on the way.
        val offset = PdfPageCache(base).use { it.pageCount }
        // The arriving pages are read from the picked file and numbered where they land in the joined one:
        // the base's page count is the one and only shift. Shifting the run *and* passing the offset made
        // every index fall outside the picked file, so the append seeded its Contents rows and brought none
        // of the PDF's pages — a document that grew a bookmark and no page.
        val added = PdfPageCache(source).use { cache ->
            PdfImport.pagesFor(cache, reference = null, pageNoOffset = offset, indices = indices)
        }
        val joined = io.merge(base, source)
        // The merge rewrote these bytes: any text or outline read from the files it joined is stale.
        PdfTextIndexCache.forget(joined)
        PdfOutlineCache.forget(joined)
        return PdfImportPlan(
            mode,
            joined,
            added = added,
            outline = PdfOutlineSeeding.tree(pdfOutline, pageOffset = offset),
            title = groupTitle.takeIf { bookmark }.orEmpty(),
            joined = true,
        )
    }
    val copy = if (inStore) source else io.adoptPdf(source)
    try {
        if (mode == ImportPdfMode.REPLACE) {
            // Original chapter roots stay at the top unless the reader explicitly asks for a file marker.
            val document = PdfPageCache(copy).use { cache -> PdfImport.documentFor(cache, reference, indices) }
            val chapters = PdfOutlineSeeding.tree(pdfOutline)
            val firstSheet = (document.pages.firstOrNull()?.background as? com.mobixournal.format.model.Background.Pdf)?.pageNo ?: 0
            val outline = PdfOutlineSeeding.imported(com.mobixournal.format.model.OutlineTree.EMPTY, chapters, groupTitle.takeIf { bookmark }, firstSheet)
            val seeded = document.copy(outline = outline)
            PdfTextIndexCache.forget(copy)
            return PdfImportPlan(mode, copy, document = seeded)
        }
        val added = PdfPageCache(copy).use { cache ->
            PdfImport.pagesFor(cache, reference, indices = indices)
        }
        PdfTextIndexCache.forget(copy)
        return PdfImportPlan(
            mode,
            copy,
            added = added,
            outline = PdfOutlineSeeding.tree(pdfOutline),
            title = groupTitle.takeIf { bookmark }.orEmpty(),
        )
    } catch (failure: Throwable) {
        if (!inStore) copy.delete()
        throw failure
    }
}

/**
 * The canvas half of an import, on the UI thread: take the plan's file as the document's background and
 * put its pages on the canvas — as one undoable edit, because the pages are already built.
 *
 * [tabId] is the tab that asked, and the pages land **there** whatever the reader did meanwhile: the tab
 * is brought back onto the canvas first, because the pages continue *that* document (the card said "add to
 * this document"), not whichever tab happens to be showing. A tab closed while its pages were being read
 * has nowhere to put them, and the import is dropped.
 */
internal fun MainActivity.applyPdfImport(plan: PdfImportPlan, tabId: String?, p: EditorPane = pane) {
    // The canvas is only ever touched on the UI thread. The plan is built on a worker, and this half can
    // be reached from one (a PDF handed over by another app).
    if (Looper.myLooper() != Looper.getMainLooper()) {
        runOnUiThread { applyPdfImport(plan, tabId, p) }
        return
    }
    val owner = ownerPaneForTab(tabId) ?: p
    val index = owner.tabs.tabs.indexOfFirst { it.id == tabId }
    if (index < 0) return
    val tab = owner.tabs.tabs[index]
    if (owner.tabs.active?.id != tabId) selectTab(index, owner)
    val view = owner.surface ?: return
    view.setPdfSource(PdfPageCache.shared(plan.file))
    view.clearPdfAnalysis() // cleared until extraction below finishes
    when {
        // A replaced document keeps none of the old one's pixmap pictures.
        plan.mode == ImportPdfMode.REPLACE -> {
            view.setImageSources(emptyMap())
            DocumentSessions.shared.forget(tab.docKey)
            val freshHistory = DocumentSessions.shared.history(tab.docKey)
            plan.document?.let { view.load(it, freshHistory) }
            val savedAt = view.edits
            owner.tabs.updateMatching({ it.id == tab.id }) { it.copy(savedAt = savedAt) }
        }
        plan.joined -> plan.added?.let { view.appendPdfPages(it, plan.file.absolutePath, plan.outline, plan.title) }
        else -> plan.added?.let { view.appendPages(it, plan.outline, plan.title) }
    }
    analyzePdfInBackground(plan.file, view)
}

/**
 * Turn an already-local [source] PDF into annotatable pages, per [mode]. [inStore] says [source]
 * *is* already the store's own never-rewritten copy (a text import's generated PDF), so it is
 * used in place rather than duplicated — which also keeps its cache entry alive with the tab.
 */
internal fun MainActivity.adoptPdf(
    source: File,
    mode: ImportPdfMode,
    reference: String,
    inStore: Boolean = false,
    indices: List<Int>? = null,
    title: String? = null,
    p: EditorPane = pane,
    tabId: String? = p.tabs.active?.id,
) {
    val view = p.surface
    val base = if (mode == ImportPdfMode.APPEND && view != null && view.hasPdfBackground()) {
        view.pdfSourceFile()
    } else {
        null
    }
    val plan = preparePdfImport(
        source, mode, reference, indices, base, inStore,
        title = title ?: PdfOutlineSeeding.defaultTitle(displayName(Uri.parse(reference))),
    )
    applyPdfImport(plan, tabId, p)
}

/**
 * The app's one set of PDF extraction jobs, shared by both panes ([PdfAnalysisJobs]).
 *
 * One set, so a document mirrored into the second pane joins the walk the first one started instead of
 * parsing the same bytes again, and so a burst of opens queues on a bounded pool rather than starting a
 * thread per request.
 */
internal val pdfAnalysis = PdfAnalysisJobs()

/**
 * Read a PDF's derived layers — its positioned text and its Contents outline — off the UI thread
 * (both walks are slow on a big file), then attach them to the canvas.
 *
 * Both are read by one job on purpose: they load and parse the same bytes, and doing that twice for one
 * open buys nothing. Either may already be cached by the other pane showing the same file (a mirrored
 * document), so each half is skipped when it is; only what is missing is actually walked.
 *
 * The answer is discarded when the canvas has moved on: a tab switch, another import or a reopened file
 * changes what [DrawingSurfaceView.pdfSourceFile] names, and a walk over the old bytes must not land on
 * the new page.
 */
internal fun MainActivity.analyzePdfInBackground(file: File, into: DrawingSurfaceView? = surface) {
    // Bind the destination canvas up front: with two panes open, the focus may well have moved by the
    // time a big PDF finishes extracting, and both results belong to the pane that asked.
    val view = into ?: return
    val cachedText = PdfTextIndexCache.get(file)
    val cachedOutline = PdfOutlineCache.get(file)
    if (cachedText != null && cachedOutline != null) {
        PdfTextStatus.ready(file)
        view.setPdfTextIndex(cachedText)
        view.setPdfOutline(cachedOutline)
        return
    }
    PdfTextStatus.indexing(file)
    pdfAnalysis.request(
        file = file,
        text = cachedText,
        outline = cachedOutline,
        priorityPage = view.currentPageIndex().coerceAtLeast(0),
        onPartialText = { partial ->
            view.post {
                if (view.pdfSourceFile()?.absoluteFile != file.absoluteFile) return@post
                view.setPdfTextIndex(partial)
            }
        },
    ) { result ->
        if (result.failure == null) {
            PdfTextIndexCache.put(file, result.text)
            PdfOutlineCache.put(file, result.outline)
            PdfTextStatus.ready(file)
        } else {
            PdfTextStatus.failed(file, result.failure)
        }
        view.post {
            if (view.pdfSourceFile()?.absoluteFile != file.absoluteFile) return@post
            view.setPdfTextIndex(result.text)
            view.setPdfOutline(result.outline)
        }
    }
}
