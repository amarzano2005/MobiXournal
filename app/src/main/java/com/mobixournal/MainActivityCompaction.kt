package com.mobixournal

import android.net.Uri
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.MobixCompaction
import com.mobixournal.format.mobix.MobixEntrySource
import com.mobixournal.io.ReadBack

private sealed interface CompactOutcome {
    data object NoOp : CompactOutcome
    data class Done(
        val removedCount: Int,
        val bytesReclaimed: Long,
        val readBack: ReadBack,
        val hasBackup: Boolean,
    ) : CompactOutcome
}

/** Explicitly compact unused orphan assets in the active saved `.mobix` tab on a worker thread. */
internal fun MainActivity.compactActiveAssets() {
    val tab = tabs.active ?: return
    val name = tab.uri?.let(Uri::parse)?.let(::displayName) ?: tab.title
    if (tab.unsavedEdits) {
        toast(CompactionAvailability.UNSAVED_REFUSAL)
        return
    }
    if (!CompactionAvailability.canCompact(tab.isReadOnly, tab.unsavedEdits, tab.format, name)) {
        return
    }
    val uri = tab.uri?.let(Uri::parse) ?: return
    val docId = tab.document.documentId
    inBackground("Compacting unused assets…", {
        val scratch = io.stageIn(uri, "compact")
        try {
            val plan = MobixEntrySource.fromFile(scratch).use {
                MobixCompaction.plan(it, BuildConfig.VERSION_NAME)
            }
            if (plan.removableAssets.isEmpty()) return@inBackground CompactOutcome.NoOp
            val result = MobixCompaction.compact(scratch, BuildConfig.VERSION_NAME, backup = null)
            val hasBackup = io.captureSafBackup(uri) != null || io.hasSafBackup(uri)
            val readBack = io.stageOut(scratch, uri)
            if (readBack != ReadBack.MISMATCH && docId != null) {
                io.rememberCompactedCopy(docId, scratch, uri)
            }
            CompactOutcome.Done(result.removedAssets.size, result.bytesReclaimed, readBack, hasBackup)
        } finally {
            scratch.delete()
        }
    }) { outcome ->
        outcome.onSuccess { result ->
            when (result) {
                CompactOutcome.NoOp -> toast(CompactionAvailability.NO_OP_MESSAGE)
                is CompactOutcome.Done -> {
                    if (result.readBack == ReadBack.MISMATCH) {
                        val msg = "The compacted file reads back different from what was written."
                        if (result.hasBackup) {
                            promptSafRestore(uri, "$msg You can restore the backup saved before compaction.")
                        } else {
                            toast(msg)
                        }
                    } else {
                        toast(CompactionAvailability.compactedMessage(result.removedCount, result.bytesReclaimed))
                    }
                }
            }
        }.onFailure { failure ->
            toast("Compact failed: ${failure.message ?: "unknown error"}")
        }
    }
}
