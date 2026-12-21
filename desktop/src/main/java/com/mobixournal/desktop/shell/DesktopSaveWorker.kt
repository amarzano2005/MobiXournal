package com.mobixournal.desktop.shell

import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.io.*
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.CancelSelectionDrag
import com.mobixournal.format.SaveFormat
import com.mobixournal.io.DocumentEncoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * A save that has been **asked for** and not yet written.
 *
 * Everything the write needs is read here, on the command's own thread, and kept: the pages as they are
 * (`snapshot`), the shape the container is written with, the PDF a page sits on, the audio store. The write
 * then touches **none** of it again, which is what lets the canvas keep taking strokes while the bytes go
 * out — the document on screen and the document being written are two different, immutable values.
 *
 * [revision] and [pageCount] are the commit's two questions: did the reader edit at all, and did they change
 * the *list* of pages. Content edits can be left unpublished; a structural one cannot be reconciled.
 */
/**
 * The lane a save's two halves run on: **one** thread, at the lowest priority the JVM can give it.
 *
 * Encoding a notebook is a whole-file job — gzip, the `.mobix` repack, the audio sidecars — and on
 * `Dispatchers.IO` it competed with the painter for cores: the window stopped repainting for as long as the
 * write took, which is the freeze a reader meets as "it hangs while it saves". At [Thread.MIN_PRIORITY] the
 * system hands it only what the window is not using, so a save is a little slower and the window stays live.
 * One thread, because two saves encoding at once would only divide the same budget — and because **the crash
 * snapshot runs here too** (`RecoverySnapshots`): both stream the notebook and both take the document's lease,
 * so on two lanes they queued each other instead of finishing (a commit waited a whole recovery encode for the
 * write lock, and the file was never written while the quiet timer kept re-arming the snapshot). On one lane
 * they simply follow one another.
 */
internal val SAVE_IO: CoroutineDispatcher = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "mobix-save").apply {
        isDaemon = true
        priority = Thread.MIN_PRIORITY
    }
}.asCoroutineDispatcher()

internal class SaveRequest(val tab: DesktopTab, val target: File, val format: SaveFormat, val completed: () -> Unit) {
    val document = tab.document
    val revision = document.edits
    val snapshot = document.snapshot()
    val shape: DocumentEncoder.SaveShape = document.saveShapeFor(target)
    val pdf: File? = if (format == SaveFormat.MOBIX && !tab.embedPdf) null else document.pdfSource()
    val embedPdf: Boolean = tab.embedPdf
    val audio = document.audioStore
    val readOnly = document.readOnly
    val gateNote: String? = document.gateNote
    val pageCount = snapshot.model.pages.size

    /**
     * Whether this save writes the file the tab is already open on.
     *
     * The one question the input gate asks: a save over its own file renames a staged copy into place, and
     * nothing the reader is doing touches that path — the `.mobix` reader holds a copy in the cache
     * (`DesktopReadCopies`), so a stroke may land mid-move. A save to **another** file replaces the document the
     * tab is reading, and that is the case the canvas has to be still for.
     */
    val same: Boolean = DesktopTabs.keyOf(target) == tab.key
}

internal class SaveState {
    var request: SaveRequest? by mutableStateOf(null)
    var uiBound = false

    /** A tab close asked for while this save owned the document ([flushPendingClose]). */
    var closeAfterSave: DesktopTab? = null

    /** The window's X, pressed while this save owned the document. */
    var exitAfterSave = false
}

internal val DesktopShellState.isSaving: Boolean get() = saveState.request != null

/**
 * Whether [command] has to wait for the save in flight — and only **Save As** does.
 *
 * The window used to refuse **every** command while a save ran, because the guard stood at the top of the
 * command table: Settings, the tools and the sidebar answered nothing until the bytes landed, which is what
 * a reader meets as "the window hangs while it saves". Encoding takes its own lane from an immutable
 * snapshot, and Save already declines downstream (`requestSave`); Save As is the one command that would
 * encode the same document a second time, inline, on the thread that paints. A close is neither refused nor
 * lost: it is kept and answered when the write clears (`flushPendingClose`).
 */
internal fun DesktopShellState.saveBlocks(command: ShellCommand): Boolean =
    isSaving && command == ShellCommand.SAVE_AS

internal fun DesktopShellState.requestSave(target: File? = null, format: SaveFormat? = null,
    completed: () -> Unit = {}, origin: DesktopTab? = active) {
    if (isSaving) return
    val tab = origin ?: return
    val file = target ?: tab.file
    val sameFile = DesktopTabs.keyOf(file) == tab.key
    val cancelDrag = liveDrag
    if (cancelDrag != null && (!sameFile || cancelDrag !is CancelSelectionDrag)) {
        cancelDrag()
        liveDrag = null
    }
    val chosen = format ?: if (target == null) DesktopSaves.formatOf(tab.document.container)
        else DesktopSaves.formatFor(file.name, tab.document.container)
    saveState.request = SaveRequest(tab, file, chosen, completed)
}

/**
 * The **long half**, and the one that used to block the window: encode the snapshot.
 *
 * It runs on IO under a *read* lock, so painting and editing keep their own readers — a save and a stroke
 * no longer exclude each other. Nothing here touches the destination.
 */
internal fun stageSaveRequest(request: SaveRequest): DesktopSaves.Staged = request.document.withReader {
    val modelForSave = if (request.format == SaveFormat.MOBIX && !request.embedPdf) {
        com.mobixournal.io.DocumentEncoder.stripBundledPdfAssets(request.snapshot.model)
    } else {
        request.snapshot.model
    }
    DesktopSaves.stageSnapshot(
        model = modelForSave,
        shape = request.shape,
        readOnly = request.readOnly,
        gateNote = request.gateNote,
        target = request.target,
        format = request.format,
        pdf = request.pdf,
        audio = request.audio,
    )
}

internal class Saved(
    val document: DesktopDocument?,
    val failure: Throwable?,
    /**
     * The tab keeps the document it had: what reached the file is the snapshot, and the edits made while it
     * was written are still only in memory — so the tab is **dirty**, which is the truth about the file.
     */
    val kept: Boolean = false,
    /** An edit landed after the snapshot: the file does not hold it, so the tab stays dirty. */
    val stillDirty: Boolean = false,
    /** Another-file save refused to replace because concurrent edits advanced `original.edits`. */
    val stale: Boolean = false,
)

/**
 * The **short half**: put the staged bytes in place, and leave the tab honest about what the file holds.
 *
 * Three answers, and the middle one is what makes a save non-blocking:
 *
 *  - nothing was edited while the bytes were written → the file and the document agree: the archive (if
 *    any) is released, the move lands, and the tab is re-opened onto it, clean;
 *  - the reader kept working, and the container holds **no handle** (a `.xopp` is read whole) → the move
 *    lands and the tab keeps the pages it has, dirty, because the file does not hold them yet. Nothing is
 *    thrown away and nothing is re-read;
 *  - the reader kept working on a `.mobix`, or changed the **list** of pages → the file must not be
 *    replaced: a lazy notebook has to release its archive before the move, which would take the pages the
 *    new edits sit in, and a structural edit invalidates the snapshot's indices. The staged file is
 *    dropped and the tab is told to save again, with every page still in memory.
 */
internal fun commitSaveRequest(request: SaveRequest, staged: DesktopSaves.Staged): Saved {
    val original = request.document
    val same = DesktopTabs.keyOf(request.target) == request.tab.key
    val holdsNoHandle = original.container != DesktopContainer.MOBIX
    return try {
        // A save over the tab's **own** file takes no lock at all. The bytes come from an immutable snapshot,
        // the tab reads its own copy (`DesktopReadCopies`), and replacing the file is one rename of a staged
        // sibling — so there is nothing here to exclude, and the lease the commit used to queue for is what
        // put a save and a page read in front of each other.
        if (same) {
            staged.commit()
            // Dirty when an edit arrived after the snapshot: the file does not hold that one yet.
            return Saved(null, null, kept = true, stillDirty = original.edits != request.revision)
        }
        // Another file: the tab has to let its archive go before the move, so **this** is the one path that
        // holds the document still.
        original.withExclusive { synchronized(original) {
            if (original.edits != request.revision) {
                staged.close()
                Saved(null, null, stale = true)
            } else {
                staged.commit()
                val loaded = DocumentLoader.load(request.target).also { it.audioStore = request.audio }
                original.close()
                staged.close()
                original.pageSource.takeIf { it.absoluteFile != original.file.absoluteFile }?.delete()
                DesktopPdfIndexCache.forgetAll()
                Saved(loaded, null)
            }
        } }
    } catch (failure: Throwable) {
        if (same && original.isClosed) {
            val recovered = runCatching { DocumentLoader.adopt(original.file, staged.temp).also { it.audioStore = request.audio } }
            Saved(recovered.getOrNull(), failure)
        } else { staged.close(); Saved(null, failure) }
    }
}

/** Encoding and source-drain/replace/reopen run on IO; Compose state changes only after returning. */
@Composable internal fun SaveWorker(state: DesktopShellState) {
    DisposableEffect(state) { state.saveState.uiBound = true; onDispose { state.saveState.uiBound = false } }
    val request = state.saveState.request
    LaunchedEffect(request) {
        request ?: return@LaunchedEffect
        // Let the editing canvas leave composition before any archive can be closed.
        withFrameNanos { }
        withContext(NonCancellable) {
            var active: SaveRequest = request
            var result = Saved(null, null)
            for (attempt in 0 until MAX_STALE_SAVE_RETRIES) {
                val staged = runCatching { withContext(SAVE_IO) { stageSaveRequest(active) } }
                result = staged.fold(
                    onSuccess = { bytes -> withContext(SAVE_IO) { commitSaveRequest(active, bytes) } },
                    onFailure = { Saved(null, it) },
                )
                if (!result.stale || active.tab.document !== active.document) break
                if (attempt + 1 < MAX_STALE_SAVE_RETRIES) {
                    active = SaveRequest(active.tab, active.target, active.format, active.completed)
                }
            }
            val ownsResult = active.tab.document === active.document
            if (ownsResult) {
                when {
                    result.document != null -> {
                        state.noteSaved(active.tab)
                        active.tab.adoptSaved(result.document, result.failure != null)
                    }
                    result.failure == null && result.kept -> {
                        val dirty = result.stillDirty || active.document.edits != active.revision
                        if (!dirty) state.noteSaved(active.tab)
                        active.tab.notePublished(dirty = dirty)
                    }
                }
            } else {
                result.document?.close()
            }
            state.saveState.request = null
            state.failure = when {
                result.stale -> OpenFailure(
                    "Save paused",
                    "The document changed while saving. Save again once you finish editing.",
                )
                else -> result.failure?.let(::describeSaveFailure)
            }
            if (result.failure == null && !result.stale && ownsResult) active.completed()
            // A close asked for during the write was kept, not refused: it is answered now that the lane
            // is free — and after a failure with the reason already on screen.
            state.flushPendingClose()
        }
    }
}

private const val MAX_STALE_SAVE_RETRIES = 3



