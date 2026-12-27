package com.mobixournal.desktop.io

import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.SAVE_IO
import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.MobixCompaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Desktop adapter for explicit conservative orphan-asset compaction (`MobixCompaction`). */
internal object DesktopCompaction {

    fun canCompact(tab: DesktopTab?): Boolean {
        tab ?: return false
        return CompactionAvailability.canCompact(
            isReadOnly = tab.document.readOnly,
            unsaved = tab.unsaved || tab.isDirty,
            format = DesktopSaves.formatOf(tab.document.container),
            name = tab.file.name,
        )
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
            val result = try {
                MobixCompaction.compact(
                    target = tab.file,
                    appVersion = appVersion,
                    backup = AtomicPublish.backupFileFor(tab.file),
                    mover = DesktopSaves::replace,
                )
            } catch (refused: MobixCompaction.Refused) {
                throw DesktopSaves.SaveRefused(refused.message ?: "Could not compact unused assets.")
            }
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

/** Run conservative orphan-asset compaction for the active desktop tab on [SAVE_IO]. */
internal fun DesktopShellState.compactActiveTab(scope: CoroutineScope) {
    val tab = tabs.active ?: return
    if (tab.unsaved || tab.isDirty) {
        failure = describeSaveFailure(DesktopSaves.SaveRefused(CompactionAvailability.UNSAVED_REFUSAL))
        return
    }
    if (!DesktopCompaction.canCompact(tab)) return
    val targetDoc = tab.document
    scope.launch {
        val result = withContext(SAVE_IO) {
            runCatching { DesktopCompaction.compactTab(tab) }
        }
        withContext(Dispatchers.Main.immediate) {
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
                DesktopExportNotice.show(outcome.message)
            }.onFailure { error ->
                failure = describeSaveFailure(error)
            }
        }
    }
}
