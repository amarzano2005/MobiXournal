package com.mobixournal.audio

import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the static callback teardown and startForeground failure cleanup in [AudioRecordingService].
 */
class AudioRecordingServiceTest {

    @After
    fun tearDown() {
        AudioRecordingService.clearCallbacks()
    }

    @Test
    fun `clearCallbacks releases both notification callbacks`() {
        AudioRecordingService.onStopRequested = {}
        AudioRecordingService.onPauseRequested = {}
        assertNotNull(AudioRecordingService.onStopRequested)
        assertNotNull(AudioRecordingService.onPauseRequested)

        AudioRecordingService.clearCallbacks()

        assertNull(AudioRecordingService.onStopRequested)
        assertNull(AudioRecordingService.onPauseRequested)
    }

    @Test
    fun `handleStartForegroundFailure invokes cleanup to release wake lock and stop service`() {
        var cleaned = false
        AudioRecordingService.handleStartForegroundFailure { cleaned = true }
        assertTrue(cleaned)
    }
}
