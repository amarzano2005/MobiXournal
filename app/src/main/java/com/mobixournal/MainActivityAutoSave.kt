package com.mobixournal

import android.net.Uri
import androidx.lifecycle.lifecycleScope
import com.mobixournal.io.AutoSavePolicy
import com.mobixournal.io.AutoSaveTracker
import com.mobixournal.tabs.PendingSave
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * The tablet's **Auto save**: a document that has a file of its own is written by itself once the
 * strokes have been quiet for [AutoSavePolicy.QUIET_MS]. Per-tab quiet tracking lives in
 * [AutoSaveTracker], covering every visible pane in Split View and retrying after failures.
 */
private const val TICK_MS = 1_000L

internal object AutoSaveWatch {

    /** Which activity already holds a watch, held weakly: the job must not keep a closed window alive. */
    private var owner: WeakReference<MainActivity>? = null

    fun start(activity: MainActivity) {
        if (owner?.get() === activity) return
        owner = WeakReference(activity)
        activity.startAutoSaveLoop()
    }
}

/** The loop itself: measure quiet per visible tab, then ask [AutoSavePolicy] and write. */
internal fun MainActivity.startAutoSaveLoop() {
    lifecycleScope.launch {
        val tracker = AutoSaveTracker()
        while (isActive) {
            delay(TICK_MS)
            val visiblePanes = if (splitView.value) panes else listOf(panes.first())
            val candidates = visiblePanes.mapIndexedNotNull { idx, p ->
                val surface = p.surface ?: return@mapIndexedNotNull null
                val tab = p.tabs.active ?: return@mapIndexedNotNull null
                val target = tab.uri?.let(Uri::parse)?.takeIf { io.isWritable(it) }
                val liveBusy = surface.isLiveGestureActive || surface.session.open || surface.ink.inProgress
                val eligible = target != null && AutoSavePolicy.due(
                    enabled = settingsState.value.autoSave,
                    edited = tab.unsavedEdits,
                    readOnly = tab.isReadOnly || surface.isReadOnly,
                    hasTarget = true,
                    busy = busy.value != null,
                )
                AutoSaveTracker.AutoSaveCandidate(
                    paneIndex = idx,
                    tabId = tab.id,
                    docKey = tab.docKey,
                    edits = surface.edits,
                    audioVersion = finalizedAudioVersion,
                    liveBusy = liveBusy,
                    eligible = eligible,
                )
            }
            val due = tracker.tick(candidates, TICK_MS, AutoSavePolicy.QUIET_MS) ?: continue
            val ownerPane = panes.getOrNull(due.paneIndex) ?: continue
            val tab = ownerPane.tabs.active?.takeIf { it.id == due.tabId } ?: continue
            val target = tab.uri?.let(Uri::parse)?.takeIf { io.isWritable(it) } ?: continue
            val request = PendingSave(due.paneIndex, due.tabId, ownerPane.saveFormat, tab.title)
            saveDocument(target, request, quiet = true, onFailure = { tracker.clearSubmission(due.tabId) })
        }
    }
}
