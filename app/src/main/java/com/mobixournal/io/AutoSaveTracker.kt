package com.mobixournal.io

/**
 * Pure per-tab quiet-period tracker for [com.mobixournal.MainActivityAutoSave]:
 * - Measures inactivity independently per `tabId`, so switching between two tabs with the same
 *   canvas `edits` count never skips or stalls auto-save.
 * - Deduplicates mirrored tabs sharing a `docKey` so a single document is saved once per tick.
 * - Exposes [clearSubmission] so a failed background write can retry after the next quiet period.
 */
class AutoSaveTracker {

    data class AutoSaveCandidate(
        val paneIndex: Int,
        val tabId: String,
        val docKey: String,
        val edits: Int,
        val audioVersion: Int,
        val liveBusy: Boolean,
        val eligible: Boolean,
    )

    private class TabState(
        var lastEdits: Int,
        var lastAudioVersion: Int,
        var quietMs: Long = 0L,
        var lastSubmittedEdits: Int = -1,
        var lastSubmittedAudioVersion: Int = -1,
    )

    private val states = LinkedHashMap<String, TabState>()

    fun tick(
        candidates: List<AutoSaveCandidate>,
        tickMs: Long,
        quietThresholdMs: Long,
    ): AutoSaveCandidate? {
        val activeIds = candidates.mapTo(HashSet()) { it.tabId }
        states.keys.retainAll(activeIds)

        val seenDocKeys = HashSet<String>()
        var chosen: AutoSaveCandidate? = null

        for (candidate in candidates) {
            val state = states.getOrPut(candidate.tabId) {
                TabState(candidate.edits, candidate.audioVersion)
            }
            if (candidate.liveBusy) {
                state.quietMs = 0L
                continue
            }
            if (candidate.edits == state.lastEdits && candidate.audioVersion == state.lastAudioVersion) {
                state.quietMs += tickMs
            } else {
                state.lastEdits = candidate.edits
                state.lastAudioVersion = candidate.audioVersion
                state.quietMs = 0L
            }

            if (!candidate.eligible) continue
            if (!seenDocKeys.add(candidate.docKey)) continue
            if (state.quietMs < quietThresholdMs) continue
            if (candidate.edits == state.lastSubmittedEdits &&
                candidate.audioVersion == state.lastSubmittedAudioVersion
            ) continue

            if (chosen == null) {
                chosen = candidate
            }
        }

        if (chosen != null) {
            val state = states[chosen.tabId]
            if (state != null) {
                state.quietMs = 0L
                state.lastSubmittedEdits = chosen.edits
                state.lastSubmittedAudioVersion = chosen.audioVersion
            }
        }
        return chosen
    }

    /** Forget the last submission for [tabId] after a failed write so the next quiet period retries. */
    fun clearSubmission(tabId: String) {
        states[tabId]?.apply {
            lastSubmittedEdits = -1
            lastSubmittedAudioVersion = -1
            quietMs = 0L
        }
    }
}
