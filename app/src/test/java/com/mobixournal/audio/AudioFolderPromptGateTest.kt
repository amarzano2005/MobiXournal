package com.mobixournal.audio

import com.mobixournal.format.SaveFormat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFolderPromptGateTest {

    @Test
    fun `quiet autosave never prompts and does not consume later manual prompt`() {
        val gate = AudioFolderPromptGate()
        val files = setOf("2026-12-26T10-00-00.wav")

        assertFalse(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = true, localAudioFiles = files))
        assertTrue(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = files))
    }

    @Test
    fun `mobix, nominated folder, and missing local audio never prompt`() {
        val gate = AudioFolderPromptGate()
        val files = setOf("2026-12-26T10-00-00.wav")

        assertFalse(gate.shouldPrompt("tab-1", SaveFormat.MOBIX, hasAudioFolder = false, quiet = false, localAudioFiles = files))
        assertFalse(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = true, quiet = false, localAudioFiles = files))
        assertFalse(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = emptySet()))
    }

    @Test
    fun `manual save prompts once per set of local recordings and re-arms on new recording`() {
        val gate = AudioFolderPromptGate()
        val first = setOf("a.wav")
        val withSecond = setOf("a.wav", "b.wav")

        assertTrue(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = first))
        assertFalse(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = first))
        assertTrue(gate.shouldPrompt("tab-1", SaveFormat.ZIPPED, hasAudioFolder = false, quiet = false, localAudioFiles = withSecond))
        assertFalse(gate.shouldPrompt("tab-1", SaveFormat.ZIPPED, hasAudioFolder = false, quiet = false, localAudioFiles = withSecond))
    }

    @Test
    fun `onFolderChosen and clearTab reset prompt state`() {
        val gate = AudioFolderPromptGate()
        val files = setOf("a.wav")

        assertTrue(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = files))
        assertTrue(gate.shouldPrompt("tab-2", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = files))

        gate.clearTab("tab-1")
        assertTrue(gate.shouldPrompt("tab-1", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = files))
        assertFalse(gate.shouldPrompt("tab-2", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = files))

        gate.onFolderChosen()
        assertTrue(gate.shouldPrompt("tab-2", SaveFormat.ORIGINAL, hasAudioFolder = false, quiet = false, localAudioFiles = files))
    }
}
