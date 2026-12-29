package com.mobixournal.desktop.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.ink.HandwritingCache
import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopPdfIndex
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Background
import com.mobixournal.portability.PortableCopy
import com.mobixournal.render.EditHistory
import com.mobixournal.render.Uncompilable
import java.io.File

/** Save point no history state can hold: recovered, new, or merged tabs start dirty. */
private const val NO_SAVE_POINT = Long.MIN_VALUE

/**
 * Shared document-level state owned by one or more live [DesktopTab] views (e.g. mirrored split panes).
 *
 * View-only state (page, zoom, viewport, selection, guide, hidden layers) stays on [DesktopTab], while
 * the backing [DesktopDocument], undo history, dirty state, PDF index, handwriting cache, and reference-
 * counted close lifecycle live here so mirrored views stay automatically in step.
 */
internal class DesktopDocumentSession(
    document: DesktopDocument,
    title: String = document.file.name,
    recoveredFrom: File? = null,
    unsaved: Boolean = false,
    embedPdf: Boolean = document.container == DesktopContainer.XOPP_ZIP ||
        document.model.pages.any { (it.background as? Background.Pdf)?.bundledAsset != null },
) {
    /** Backing document; updated in place on Save As or reload so every mirrored view sees the change. */
    var document: DesktopDocument by mutableStateOf(document)
        private set

    var title: String by mutableStateOf(title)
    var unsaved: Boolean by mutableStateOf(unsaved)
        internal set
    var embedPdf: Boolean by mutableStateOf(embedPdf)

    /** Number of live [DesktopTab] views attached to this session. */
    var viewCount: Int by mutableIntStateOf(1)
        private set

    val isMirrored: Boolean get() = viewCount > 1

    /** Retain a mirrored view of this session. */
    fun retain() {
        viewCount++
    }

    /** Release one view; closes the backing [DesktopDocument] only when the last view closes. */
    fun release(): Boolean {
        if (viewCount > 0) viewCount--
        if (viewCount <= 0) {
            document.close()
            return true
        }
        return false
    }

    /** Cached PDF text layer and outline shared across all views of this document. */
    var pdfIndex: DesktopPdfIndex? by mutableStateOf(null)
    var pdfIndexKey: String? = null

    /** Cached handwriting recognition per page. */
    val handwriting = HandwritingCache()

    internal val history = EditHistory<DesktopDocument.Snapshot>()

    var canUndo: Boolean by mutableStateOf(false)
        private set

    var canRedo: Boolean by mutableStateOf(false)
        private set

    private var savePoint: Long = history.stateId
    private var pendingAudio: Boolean by mutableStateOf(false)

    var isDirty: Boolean by mutableStateOf(false)
        private set

    var recoveredFrom: File? = recoveredFrom
        private set

    init {
        if (recoveredFrom != null || unsaved || document.mergeNote != null) {
            savePoint = NO_SAVE_POINT
            isDirty = true
        }
    }

    val file: File get() = document.file
    val key: String get() = DesktopTabs.keyOf(document.file)
    val pageCount: Int get() = document.pageCount
    val canSave: Boolean get() = !document.readOnly && (unsaved || isDirty)

    fun rehome(target: File) {
        if (DesktopTabs.keyOf(target) == DesktopTabs.keyOf(document.file) && !unsaved) return
        val reloaded = DocumentLoader.load(target)
        val previous = document
        DesktopAudioSession.rehome(key, DesktopTabs.keyOf(target))
        reloaded.audioStore = previous.audioStore
        document = reloaded
        title = target.name
        unsaved = false
        forgetHistory()
        previous.close()
    }

    fun record(before: DesktopDocument.Snapshot) {
        history.record(before)
        syncHistory()
    }

    fun recordWithIntermediate(
        before: DesktopDocument.Snapshot,
        intermediate: DesktopDocument.Snapshot,
    ) {
        history.recordWithIntermediate(before, intermediate)
        syncHistory()
    }

    fun noteSelectionFrame() {
        if (savePoint != history.stateId) return
        savePoint = NO_SAVE_POINT
        syncHistory()
    }

    fun undo(): Boolean {
        val previous = history.undo(document.snapshot()) ?: return false
        document.restore(previous)
        syncHistory()
        return true
    }

    fun redo(): Boolean {
        val next = history.redo(document.snapshot()) ?: return false
        document.restore(next)
        syncHistory()
        return true
    }

    fun markAudioFinalized() {
        pendingAudio = true
        document.markAudioFinalized()
        syncHistory()
    }

    fun forgetRecovery() {
        recoveredFrom = null
    }

    fun saveBack(
        format: SaveFormat = DesktopSaves.formatOf(document.container),
        replace: (File, File) -> Unit = DesktopSaves::replace,
    ): List<Uncompilable> {
        val target = file
        if (PortableCopy.isPortableCopy(target.name)) {
            throw DesktopSaves.SaveRefused(DesktopSaves.PORTABLE_COPY_REFUSAL)
        }
        val audioStore = document.audioStore
        val adopted = document.pageSource.takeIf { it.absoluteFile != document.file.absoluteFile }
        val staged = DesktopSaves.stage(document, target, format)
        val keepsModel = document.container != DesktopContainer.MOBIX &&
            format == DesktopSaves.formatOf(document.container)
        val failure = try {
            if (!keepsModel) document.close()
            staged.commit(replace)
            null
        } catch (thrown: Throwable) {
            thrown
        }
        if (failure != null) {
            document = DocumentLoader.adopt(target, staged.temp).also { it.audioStore = audioStore }
            forgetHistory(dirty = true)
            throw failure
        }
        staged.close()
        if (!keepsModel) document = DocumentLoader.load(target).also { it.audioStore = audioStore }
        unsaved = false
        document.mergeNote = null
        forgetHistory()
        adopted?.delete()
        return staged.uncompiled
    }

    fun adoptSaved(reloaded: DesktopDocument, dirty: Boolean) {
        val oldKey = key
        document = reloaded
        if (!dirty) {
            DesktopAudioSession.rehome(oldKey, key)
            title = reloaded.file.name
            unsaved = false
            document.mergeNote = null
        }
        forgetHistory(dirty)
    }

    fun notePublished(dirty: Boolean) {
        if (dirty) {
            savePoint = NO_SAVE_POINT
            syncHistory()
            return
        }
        unsaved = false
        pendingAudio = false
        document.mergeNote = null
        savePoint = history.stateId
        syncHistory()
    }

    private fun syncHistory() {
        canUndo = history.canUndo
        canRedo = history.canRedo
        isDirty = pendingAudio || history.stateId != savePoint
    }

    private fun forgetHistory(dirty: Boolean = false) {
        history.clear()
        if (!dirty) pendingAudio = false
        savePoint = if (dirty) NO_SAVE_POINT else history.stateId
        syncHistory()
    }
}
