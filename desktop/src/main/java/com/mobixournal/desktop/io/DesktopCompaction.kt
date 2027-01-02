package com.mobixournal.desktop.io

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.SAVE_IO
import com.mobixournal.desktop.shell.requestSave
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.CompactionOffer
import com.mobixournal.format.mobix.MobixCompaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Confirmation payload shown before rewriting a desktop `.mobix` archive to free space. */
internal data class DesktopCompactionPrompt(
    val tab: DesktopTab,
    val offer: CompactionOffer,
    val willSaveFirst: Boolean,
)

internal data class FileProbeSignature(val path: String, val length: Long, val lastModified: Long)

/** Observable desktop state for proactive orphan-asset cleanup offers and confirmation. */
internal object DesktopCompactionState {
    val offers = mutableStateMapOf<String, CompactionOffer>()
    private val signatures = HashMap<String, FileProbeSignature>()
    var pendingPrompt by mutableStateOf<DesktopCompactionPrompt?>(null)

    fun setOffer(key: String, offer: CompactionOffer?, signature: FileProbeSignature? = null) {
        if (offer == null) offers.remove(key) else offers[key] = offer
        if (signature != null) signatures[key] = signature
    }

    fun matchesSignature(key: String, signature: FileProbeSignature): Boolean =
        signatures[key] == signature

    fun clearForTest() {
        offers.clear()
        signatures.clear()
        pendingPrompt = null
    }
}

/** Desktop adapter for explicit conservative orphan-asset compaction (`MobixCompaction`). */
internal object DesktopCompaction {

    /** True for a backed, editable `.mobix` tab (may still have unsaved edits for Save & free up space). */
    fun isEligible(tab: DesktopTab?): Boolean {
        tab ?: return false
        return !tab.unsaved && CompactionAvailability.isEligibleDocument(
            isReadOnly = tab.document.readOnly,
            format = DesktopSaves.formatOf(tab.document.container),
            name = tab.file.name,
        )
    }

    /** True when [tab] may be compacted in place immediately without saving first. */
    fun canCompact(tab: DesktopTab?): Boolean {
        tab ?: return false
        return CompactionAvailability.canCompact(
            isReadOnly = tab.document.readOnly,
            unsaved = tab.unsaved || tab.isDirty,
            format = DesktopSaves.formatOf(tab.document.container),
            name = tab.file.name,
        )
    }

    /** Offer to surface in the File menu, or null when hidden (ineligible or already clean). */
    fun visibleOfferFor(tab: DesktopTab?): CompactionOffer? {
        tab ?: return null
        val offer = DesktopCompactionState.offers[tab.key]
        return offer.takeIf {
            CompactionAvailability.shouldShowAction(
                isReadOnly = tab.document.readOnly,
                format = DesktopSaves.formatOf(tab.document.container),
                name = tab.file.name,
                hasBackedFile = !tab.unsaved,
                offer = it,
            )
        }
    }

    data class Outcome(
        val message: String,
        val reloaded: DesktopDocument? = null,
        val oldDocument: DesktopDocument? = null,
    )

    fun compactTab(tab: DesktopTab, appVersion: String = DesktopSaves.APP_VERSION): Outcome {
        if (tab.unsaved || tab.isDirty) {
            throw DesktopSaves.SaveRefused(CompactionAvailability.UNSAVED_REFUSAL)
        }
        val original = tab.document
        return original.withExclusive {
            val backup = DesktopBackupStore.fileFor(tab.file)
            val result = try {
                MobixCompaction.compact(
                    target = tab.file,
                    appVersion = appVersion,
                    backup = backup,
                    mover = DesktopSaves::replace,
                )
            } catch (refused: MobixCompaction.Refused) {
                throw DesktopSaves.SaveRefused(refused.message ?: "Could not free up space.")
            }
            DesktopBackupStore.touchAndPrune(backup)
            if (result.removedAssets.isEmpty()) {
                return@withExclusive Outcome(CompactionAvailability.NO_OP_MESSAGE)
            }
            val reloaded = DocumentLoader.load(tab.file).also { it.audioStore = original.audioStore }
            DesktopPdfIndexCache.forgetAll()
            Outcome(
                message = CompactionAvailability.compactedMessage(
                    result.removedAssets.size,
                    result.bytesReclaimed,
                ),
                reloaded = reloaded,
                oldDocument = original,
            )
        }
    }
}

/** Silently probe [tab] on [SAVE_IO] when eligible and its backing file signature changed. */
internal fun DesktopShellState.refreshCompactionOffer(tab: DesktopTab?, scope: CoroutineScope) {
    if (tab == null || !DesktopCompaction.isEligible(tab)) {
        if (tab != null) DesktopCompactionState.setOffer(tab.key, null)
        return
    }
    val file = tab.file
    if (!file.isFile) return
    val key = tab.key
    val sig = FileProbeSignature(file.absolutePath, file.length(), file.lastModified())
    if (DesktopCompactionState.matchesSignature(key, sig)) return
    scope.launch {
        val offer = withContext(SAVE_IO) {
            CompactionAvailability.probeFile(file, DesktopSaves.APP_VERSION)
        }
        DesktopCompactionState.setOffer(key, offer, sig)
    }
}

/** Open the preview confirmation dialog before compacting the active desktop tab. */
internal fun DesktopShellState.requestCompactActiveTab() {
    val tab = tabs.active ?: return
    val offer = DesktopCompaction.visibleOfferFor(tab) ?: return
    DesktopCompactionState.pendingPrompt = DesktopCompactionPrompt(
        tab = tab,
        offer = offer,
        willSaveFirst = tab.isDirty,
    )
}

/** Confirm the pending cleanup prompt, saving first when the tab has unsaved edits. */
internal fun DesktopShellState.confirmCompact(scope: CoroutineScope) {
    val prompt = DesktopCompactionState.pendingPrompt ?: return
    DesktopCompactionState.pendingPrompt = null
    if (prompt.willSaveFirst) {
        requestSave(
            completed = { executeCompactTab(prompt.tab, scope) },
            origin = prompt.tab,
        )
    } else {
        executeCompactTab(prompt.tab, scope)
    }
}

/** Run conservative orphan-asset compaction for [tab] on [SAVE_IO]. */
internal fun DesktopShellState.executeCompactTab(tab: DesktopTab, scope: CoroutineScope) {
    if (tab.unsaved || tab.isDirty) {
        failure = describeSaveFailure(DesktopSaves.SaveRefused(CompactionAvailability.UNSAVED_REFUSAL))
        return
    }
    if (!DesktopCompaction.canCompact(tab)) return
    val targetDoc = tab.document
    val key = tab.key
    scope.launch {
        val result = withContext(SAVE_IO) {
            runCatching { DesktopCompaction.compactTab(tab) }
        }
        result.onSuccess { outcome ->
            val reloaded = outcome.reloaded
            if (reloaded != null && tab.document === targetDoc) {
                val page = tab.page
                val viewport = tab.viewport
                tab.adoptSaved(reloaded, dirty = false)
                tab.page = page.coerceIn(0, (reloaded.model.pages.size - 1).coerceAtLeast(0))
                tab.viewport = viewport
                outcome.oldDocument?.close()
            } else {
                reloaded?.close()
            }
            val file = tab.file
            val sig = if (file.isFile) FileProbeSignature(file.absolutePath, file.length(), file.lastModified()) else null
            DesktopCompactionState.setOffer(key, null, sig)
            DesktopExportNotice.show(outcome.message)
        }.onFailure { error ->
            failure = describeSaveFailure(error)
        }
    }
}
