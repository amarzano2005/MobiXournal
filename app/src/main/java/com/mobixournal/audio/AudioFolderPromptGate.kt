package com.mobixournal.audio

import com.mobixournal.format.SaveFormat

/**
 * Decides whether a completed `.xopp` save should toast the audio-folder prompt.
 *
 * Quiet auto-saves, `.mobix` archives (which bundle audio), sessions with a nominated folder, and
 * documents without local sidecar files waiting to be exported never prompt. For manual `.xopp`
 * saves with unexported local recordings, each tab prompts once per set of local recording names,
 * re-arming only if a new local recording appears, the folder is picked, or the tab closes.
 */
class AudioFolderPromptGate {

    private val promptedByTab = HashMap<String, MutableSet<String>>()

    fun shouldPrompt(
        tabId: String,
        format: SaveFormat,
        hasAudioFolder: Boolean,
        quiet: Boolean,
        localAudioFiles: Set<String>,
    ): Boolean {
        if (quiet || format == SaveFormat.MOBIX || hasAudioFolder || localAudioFiles.isEmpty()) {
            return false
        }
        val seen = promptedByTab.getOrPut(tabId) { HashSet() }
        val hasNew = localAudioFiles.any { it !in seen }
        if (!hasNew) return false
        seen.addAll(localAudioFiles)
        return true
    }

    fun onFolderChosen() {
        promptedByTab.clear()
    }

    fun clearTab(tabId: String) {
        promptedByTab.remove(tabId)
    }
}
