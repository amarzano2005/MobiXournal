package com.mobixournal

import android.net.Uri
import com.mobixournal.format.SaveFormat
import com.mobixournal.io.LoadedFile
import com.mobixournal.io.saveNameFor
import com.mobixournal.io.withPortability
import com.mobixournal.io.xoppNameFor
import com.mobixournal.panes.DocumentSessions
import com.mobixournal.panes.EditorPane
import com.mobixournal.portability.PortabilitySummary
import com.mobixournal.render.ImageImport
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.PdfOutlineSeeding
import com.mobixournal.render.PdfPageCache
import com.mobixournal.render.PdfRepairFiles
import com.mobixournal.render.blankDocument
import com.mobixournal.render.clearSelection
import com.mobixournal.render.resetZoom
import com.mobixournal.render.setBackgroundResolver
import com.mobixournal.tabs.OpenTab
import com.mobixournal.tabs.TabStore
import com.mobixournal.ui.openVerdictNotice
import java.io.File

// --- document opening pipeline ---------------------------------------------------------------
//
// Split out of [MainActivityDocuments] to keep both files well under the 700-line ceiling.

/** Locate the pane currently owning [tabId], accounting for moves or Split View exits. */
internal fun MainActivity.ownerPaneForTab(tabId: String?): EditorPane? =
    tabId?.let { id -> panes.firstOrNull { p -> p.tabs.tabs.any { it.id == id } } }

/** Pure helper resolving the target save format when confirming a PDF import or re-link. */
internal fun resolvePdfImportTargetFormat(tabFormat: SaveFormat, embedPdf: Boolean): SaveFormat =
    if (tabFormat == SaveFormat.ORIGINAL || tabFormat == SaveFormat.ZIPPED) {
        if (embedPdf) SaveFormat.ZIPPED else SaveFormat.ORIGINAL
    } else {
        tabFormat
    }

/**
 * Open [uri] **in a new tab**: push the tab first so the load lands in it, then snapshot the
 * loaded document back into it. A failed open takes its half-built tab down with it rather than
 * leaving an empty stub in the strip, without disturbing live edits if another tab is showing.
 */
internal fun MainActivity.openDocument(uri: Uri) {
    val openingPane = pane
    val sourceName = displayName(uri)
    snapshotActiveTab(openingPane)
    // `opening = true` until the bytes land: the tab's blank stand-in must never be snapshotted while
    // the canvas still shows the previous document — on a slow remote/cloud fetch that is exactly how
    // an empty page ends up persisted over the tab's cached content.
    val placeholder = OpenTab(
        TabStore.newId(), sourceName, blankDocument(), uri.toString(), opening = true,
    )
    openingPane.tabs.open(placeholder)
    openingPane.pendingSaveName = sourceName
    tabsTick.value++
    // Keep the grant so plain Save can write back here later, even after a restart.
    io.persist(uri)
    // The entry screen's card for this notebook; its face follows once the bytes have landed (below).
    rememberRecentNotebook(uri, sourceName)
    inBackground("Opening $sourceName…", {
        val staged = io.stageIn(uri, "open")
        // The portability report walks every page, so it is answered **here**, on the worker that fetched the
        // file, and not inside the open: a paged `.mobix` must reach its first frame having read no page.
        val read = try { io.read(staged, sourceName, uri).withPortability() } catch (failure: Throwable) {
            staged.delete()
            throw failure
        }
        val plan = (read as? LoadedFile.Pdf)?.let { pdf ->
            preparePdfImport(
                pdf.file, ImportPdfMode.REPLACE, uri.toString(), indices = null, base = null,
                inStore = pdf.generated, title = PdfOutlineSeeding.defaultTitle(sourceName),
            )
        }
        (plan?.file ?: (read as? LoadedFile.Doc)?.pdf)?.let(PdfRepairFiles::renderable)
        Triple(staged, read, plan)
    }) { result ->
        val targetPane = ownerPaneForTab(placeholder.id)
        if (targetPane == null) {
            result.getOrNull()?.let { (staged, _, _) -> if (!io.retainsStaged(staged)) staged.delete() }
            return@inBackground
        }
        var awaitedConsent = false
        // Staging names are unique per open, so the copy has to be swept once it has been read
        // or the cache would grow a file per document opened.
        result.mapCatching { (staged, loaded, plan) ->
            try {
                check(targetPane.tabs.active?.id == placeholder.id) { "The opening tab is no longer selected" }
                awaitedConsent = loadDocument(loaded, uri, targetPane, placeholder, plan)
            } finally { if (!io.retainsStaged(staged)) staged.delete() }
        }
            .onSuccess {
                if (!awaitedConsent) {
                    val savedAt = targetPane.surface?.edits ?: 0
                    val merged = result.getOrNull()?.second?.let { it is LoadedFile.Doc && it.conflictNotification != null } == true
                    targetPane.tabs.updateMatching({ it.id == placeholder.id }) {
                        it.copy(opening = false, savedAt = savedAt, unsavedEdits = it.unsavedEdits || merged)
                    }
                    // The document that just landed *is* the archive it came from, so its snapshot is
                    // that copy rather than an encode of the whole container (see `MobixTabSnapshots`).
                    snapshotActiveTab(targetPane)
                    // The card's face, from the pages already in hand: the entry screen reads a PNG
                    // instead of parsing this document again.
                    targetPane.tabs.active?.takeIf { it.id == placeholder.id }?.let { tab ->
                        runCatching { rememberFaceOf(uri, tab.document.pages.first()) }
                    }
                }
            }
            .onFailure {
                val message = "Open failed: ${it.message}"
                if (io.hasSafBackup(uri)) {
                    promptSafRestore(uri, "$message. You can restore the recovery backup for this document.")
                } else {
                    toast(message)
                }
                val idx = targetPane.tabs.tabs.indexOfFirst { t -> t.id == placeholder.id }
                val wasActive = targetPane.tabs.active?.id == placeholder.id
                if (idx >= 0) targetPane.tabs.close(idx)
                if (targetPane.tabs.isEmpty) {
                    targetPane.surface?.clearSelection()
                } else if (wasActive) {
                    targetPane.tabs.active?.let { tab -> show(tab, targetPane) }
                }
            }
        tabsTick.value++
        targetPane.persist()
        prunePdfCache()
    }
}

/** Apply a loaded document onto [targetPane]'s canvas and sync state with [isReadOnly]. */
private fun MainActivity.applyLoadedDoc(
    loaded: LoadedFile.Doc,
    isReadOnly: Boolean,
    targetPane: EditorPane,
    tabId: String?,
) {
    targetPane.saveFormat = loaded.format
    val view = targetPane.surface
    val tab = tabId?.let { id -> targetPane.tabs.tabs.firstOrNull { it.id == id } } ?: targetPane.tabs.active
    view?.isReadOnly = isReadOnly
    view?.embedPdf = tab?.embedPdf ?: settingsState.value.embedPdfBackgrounds
    view?.setPdfSource(loaded.pdf?.let(PdfPageCache::shared))
    view?.clearPdfAnalysis() // cleared until extraction below finishes
    // The pictures behind pixmap backgrounds were copied out to local files on load;
    // hand them over before the document, so the first frame already has them.
    view?.setImageSources(loaded.images)
    view?.setBackgroundResolver(loaded.backgrounds)
    view?.onMissingBackground = { references ->
        if (loaded.portability == null) {
            toast(
                if (references.size == 1) {
                    "Background not found: ${references.first()}; that page will be blank"
                } else {
                    "Backgrounds not found: ${references.joinToString(", ")}; those pages will be blank"
                },
            )
        }
    }
    val history = tab?.let { DocumentSessions.shared.history(it.docKey) }
    view?.load(loaded.document, history)
    view?.resetZoom()
    val savedAt = view?.edits ?: 0
    if (tab != null) {
        targetPane.tabs.updateMatching({ it.id == tab.id }) { it.copy(savedAt = savedAt) }
    }
    if (loaded.pdf != null) analyzePdfInBackground(loaded.pdf, view) else resolveInitialMobixPdf(view)
    val portability = loaded.portability?.let(PortabilitySummary::of)
    when {
        // One sentence for the whole file, once per open: the references are in it, so there is no
        // toast per page and no second sentence for the same fact.
        portability != null && !portability.isPortable -> toast(portability.sentence())
        // A `.xopp` has no archive directory to check, so its own two facts keep their own sentences.
        loaded.portability == null && loaded.pdf == null && loaded.missingPdf ->
            toast("Background PDF not found; those pages will be blank")
        loaded.portability == null && loaded.pdf == null && loaded.missingImage ->
            toast("Background image not found; those pages will be blank")
    }
}

/**
 * Put a staged local copy of the document onto [targetPane]'s canvas ([DocumentIo] decided what it is).
 * Returns `true` when the open is paused behind a newer-app consent dialog.
 */
internal fun MainActivity.loadDocument(
    loaded: LoadedFile,
    source: Uri,
    targetPane: EditorPane = pane,
    placeholder: OpenTab? = null,
    plan: PdfImportPlan? = null,
): Boolean {
    val targetTabId = placeholder?.id ?: targetPane.tabs.active?.id
    when (loaded) {
        is LoadedFile.Pdf -> {
            // A PDF opened from outside becomes a **new document** in the user's default format;
            // a generated PDF lives only in the prunable cache and goes out as a zipped package.
            val format = if (loaded.generated) SaveFormat.ZIPPED else newDocumentFormat
            targetPane.saveFormat = format
            targetPane.surface?.isReadOnly = false
            if (plan != null) {
                applyPdfImport(plan, targetTabId, targetPane)
            } else {
                adoptPdf(
                    loaded.file, ImportPdfMode.REPLACE, source.toString(),
                    inStore = loaded.generated, title = PdfOutlineSeeding.defaultTitle(displayName(source)),
                    p = targetPane, tabId = targetTabId,
                )
            }
            val saveName = saveNameFor(displayName(source), format)
            targetPane.pendingSaveName = saveName
            if (targetTabId != null) {
                targetPane.tabs.updateMatching({ it.id == targetTabId }) {
                    it.copy(title = saveName, uri = null, isReadOnly = false, format = format)
                }
            }
            tabsTick.value++
            return false
        }
        is LoadedFile.Image -> {
            if (!adoptImage(loaded.file, source.toString(), targetPane, targetTabId)) {
                throw IllegalArgumentException("Couldn't read that image")
            }
            targetPane.saveFormat = SaveFormat.ORIGINAL
            targetPane.surface?.isReadOnly = false
            val saveName = xoppNameFor(loaded.name)
            targetPane.pendingSaveName = saveName
            if (targetTabId != null) {
                targetPane.tabs.updateMatching({ it.id == targetTabId }) {
                    it.copy(title = saveName, uri = null, isReadOnly = false, format = SaveFormat.ORIGINAL)
                }
            }
            tabsTick.value++
            return false
        }
        is LoadedFile.Doc -> {
            val notice = openVerdictNotice(displayName(source), loaded.verdict)
            if (notice != null && notice.asksForAnswer) {
                pendingNewerAppConsent.value?.onDismiss?.invoke()
                pendingNewerAppConsent.value = PendingConsent(
                    notice = notice,
                    onConfirm = {
                        val owner = ownerPaneForTab(targetTabId) ?: targetPane
                        val idx = if (targetTabId != null) owner.tabs.tabs.indexOfFirst { it.id == targetTabId } else -1
                        if (targetTabId != null && idx < 0) return@PendingConsent
                        if (idx >= 0 && owner.tabs.active?.id != targetTabId) {
                            snapshotActiveTab(owner)
                            owner.tabs.select(idx)
                        }
                        applyLoadedDoc(loaded, isReadOnly = notice.readOnly, targetPane = owner, tabId = targetTabId)
                        if (targetTabId != null) {
                            owner.tabs.updateMatching({ it.id == targetTabId }) {
                                it.copy(opening = false, isReadOnly = notice.readOnly)
                            }
                        }
                        loaded.conflictNotification?.let(::toast)
                        snapshotActiveTab(owner)
                        pullAudioSidecars()
                        tabsTick.value++
                        owner.persist()
                    },
                    onDismiss = {
                        val owner = ownerPaneForTab(targetTabId) ?: return@PendingConsent
                        val idx = owner.tabs.tabs.indexOfFirst { it.id == targetTabId }
                        if (idx >= 0) closeTab(idx, owner)
                        tabsTick.value++
                        owner.persist()
                    },
                )
                return true
            }
            val openMessage = listOfNotNull(notice?.body, loaded.conflictNotification).joinToString(" ").takeIf { it.isNotEmpty() }
            openMessage?.let(::toast)
            applyLoadedDoc(loaded, isReadOnly = notice?.readOnly == true, targetPane = targetPane, tabId = targetTabId)
        }
    }
    pullAudioSidecars()
    return false
}

/**
 * Turn an already-local [source] image into a one-page document whose background is the picture
 * ([ImageImport]). Returns false when the file doesn't decode, leaving the canvas untouched.
 */
internal fun MainActivity.adoptImage(
    source: File,
    reference: String,
    targetPane: EditorPane = pane,
    tabId: String? = targetPane.tabs.active?.id,
): Boolean {
    val (widthPx, heightPx) = ImageImport.pixelSize(source) ?: return false
    val view = targetPane.surface
    view?.setPdfSource(null)
    view?.clearPdfAnalysis()
    view?.setImageSources(mapOf(reference to io.adoptImage(source)))
    val tab = tabId?.let { id -> targetPane.tabs.tabs.firstOrNull { it.id == id } } ?: targetPane.tabs.active
    val history = tab?.let { DocumentSessions.shared.history(it.docKey) }
    view?.load(ImageImport.documentFor(widthPx, heightPx, reference), history)
    return true
}
