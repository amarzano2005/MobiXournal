package com.mobixournal

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.CompactionOffer
import com.mobixournal.format.mobix.MobixCompaction
import com.mobixournal.format.mobix.MobixEntrySource
import com.mobixournal.io.ReadBack
import com.mobixournal.ui.theme.InWindowFloatingDialog
import java.util.WeakHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AndroidCompactionPrompt(
    val uri: Uri,
    val name: String,
    val docKey: String,
    val offer: CompactionOffer,
    val willSaveFirst: Boolean,
)

private class AndroidCompactionState {
    val offers = mutableStateMapOf<String, CompactionOffer>()
    val probedStaged = HashMap<String, String>()
    val pendingPrompt = mutableStateOf<AndroidCompactionPrompt?>(null)
}

private val compactionStates = WeakHashMap<MainActivity, AndroidCompactionState>()

private fun MainActivity.compactionState(): AndroidCompactionState =
    synchronized(compactionStates) { compactionStates.getOrPut(this) { AndroidCompactionState() } }

private sealed interface CompactOutcome {
    data object NoOp : CompactOutcome
    data class Done(
        val removedCount: Int,
        val bytesReclaimed: Long,
        val readBack: ReadBack,
        val hasBackup: Boolean,
    ) : CompactOutcome
}

/** Update the cached proactive offer for [docKey] after a local save or compaction. */
internal fun MainActivity.updateCompactionOffer(docKey: String?, offer: CompactionOffer?) {
    if (docKey == null) return
    val state = compactionState()
    if (offer == null) state.offers.remove(docKey) else state.offers[docKey] = offer
}

/** Current proactive orphan-asset offer for the active tab, or null when hidden. */
internal fun MainActivity.currentCompactionOffer(): CompactionOffer? {
    val tab = tabs.active ?: return null
    val uriText = tab.uri ?: return null
    val name = runCatching { displayName(Uri.parse(uriText)) }.getOrDefault(tab.title)
    val offer = compactionState().offers[tab.docKey]
    return offer.takeIf {
        CompactionAvailability.shouldShowAction(
            isReadOnly = tab.isReadOnly,
            format = tab.format,
            name = name,
            hasBackedFile = true,
            offer = it,
        )
    }
}

/** Open the preview confirmation dialog before freeing unused items in the active `.mobix` tab. */
internal fun MainActivity.requestCompactActiveAssets() {
    val tab = tabs.active ?: return
    val uri = tab.uri?.let(Uri::parse) ?: return
    val name = displayName(uri)
    val offer = currentCompactionOffer() ?: return
    if (!io.isWritable(uri)) {
        toast("Save your changes to a .mobix file first.")
        return
    }
    compactionState().pendingPrompt.value = AndroidCompactionPrompt(
        uri = uri,
        name = name,
        docKey = tab.docKey,
        offer = offer,
        willSaveFirst = tab.unsavedEdits,
    )
}

/** Explicitly compact unused orphan assets in the active saved `.mobix` tab on a worker thread. */
internal fun MainActivity.executeCompactActiveAssets() {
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
    val docKey = tab.docKey
    inBackground("Freeing up space…", {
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
                CompactOutcome.NoOp -> {
                    updateCompactionOffer(docKey, null)
                    toast(CompactionAvailability.NO_OP_MESSAGE)
                }
                is CompactOutcome.Done -> {
                    if (result.readBack == ReadBack.MISMATCH) {
                        val msg = "The cleaned file reads back different from what was written."
                        if (result.hasBackup) {
                            promptSafRestore(uri, "$msg You can restore the backup saved before cleanup.")
                        } else {
                            toast(msg)
                        }
                    } else {
                        updateCompactionOffer(docKey, null)
                        toast(CompactionAvailability.compactedMessage(result.removedCount, result.bytesReclaimed))
                    }
                }
            }
        }.onFailure { failure ->
            toast("Could not free up space: ${failure.message ?: "unknown error"}")
        }
    }
}

/** Advisory local-only staged probe and Free up space confirmation card for Android. */
@Composable
internal fun MainActivity.PendingCompactionCard() {
    val state = compactionState()
    val tab = tabs.active
    val tabKey = tab?.docKey
    val tabUri = tab?.uri
    val hydrated = tab?.hydrated == true && tab.opening.not()
    val dirty = tab?.unsavedEdits == true
    val doc = tab?.document
    LaunchedEffect(tabKey, tabUri, hydrated, dirty, doc) {
        if (tab == null || tabKey == null || tabUri == null || !hydrated || dirty || doc == null) return@LaunchedEffect
        val name = runCatching { displayName(Uri.parse(tabUri)) }.getOrDefault(tab.title)
        if (!CompactionAvailability.isEligibleDocument(tab.isReadOnly, tab.format, name)) return@LaunchedEffect
        val staged = io.stagedArchiveFor(doc) ?: return@LaunchedEffect
        val sig = "${staged.absolutePath}:${staged.length()}:${staged.lastModified()}"
        if (state.probedStaged[tabKey] == sig) return@LaunchedEffect
        val offer = withContext(Dispatchers.IO) {
            CompactionAvailability.probeFile(staged, BuildConfig.VERSION_NAME)
        }
        state.probedStaged[tabKey] = sig
        updateCompactionOffer(tabKey, offer)
    }
    val active = state.pendingPrompt.value
    com.mobixournal.ui.theme.DialogPresence(active != null) {
        val prompt = com.mobixournal.ui.theme.rememberClosingArgument(active) ?: return@DialogPresence
        InWindowFloatingDialog(onDismissRequest = { state.pendingPrompt.value = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(CompactionAvailability.confirmTitle(), style = MaterialTheme.typography.titleMedium)
                Text("\"${prompt.name}\"", style = MaterialTheme.typography.bodyMedium)
                Text(
                    CompactionAvailability.confirmBody(
                        removedCount = prompt.offer.removableCount,
                        bytesReclaimed = prompt.offer.bytesToReclaim,
                        willSaveFirst = prompt.willSaveFirst,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { state.pendingPrompt.value = null }) {
                        Text("Cancel")
                    }
                    TextButton(onClick = {
                        state.pendingPrompt.value = null
                        if (prompt.willSaveFirst) {
                            saveDocument(prompt.uri, onSuccess = { executeCompactActiveAssets() })
                        } else {
                            executeCompactActiveAssets()
                        }
                    }) {
                        Text(CompactionAvailability.confirmButtonLabel(prompt.willSaveFirst))
                    }
                }
            }
        }
    }
}
