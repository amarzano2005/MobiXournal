package com.mobixournal.audio

import android.media.MediaCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the pure framing, CSD filtering, PTS math, and EOS retry helpers used by the compressed
 * audio recorders, standalone tap, and transcoder.
 */
class AudioCodecFramingTest {

    @Test
    fun `alignedChunkSize clamps to codec buffer capacity and frame boundary`() {
        // 20 ms at 48 kHz mono 16-bit PCM = 1920 bytes (< 2048/4096 read buffer).
        assertEquals(1920, AudioCodecFraming.alignedChunkSize(remainingInputBytes = 2048, bufferCapacityBytes = 1920, frameBytes = 2))
        assertEquals(1918, AudioCodecFraming.alignedChunkSize(remainingInputBytes = 2048, bufferCapacityBytes = 1919, frameBytes = 2))
        assertEquals(512, AudioCodecFraming.alignedChunkSize(remainingInputBytes = 512, bufferCapacityBytes = 4096, frameBytes = 2))
        assertEquals(0, AudioCodecFraming.alignedChunkSize(remainingInputBytes = 100, bufferCapacityBytes = 1, frameBytes = 2))
        assertEquals(0, AudioCodecFraming.alignedChunkSize(remainingInputBytes = 0, bufferCapacityBytes = 4096, frameBytes = 2))
    }

    @Test
    fun `isMediaOutputSample excludes codec config buffers and empty buffers`() {
        assertFalse(AudioCodecFraming.isMediaOutputSample(MediaCodec.BUFFER_FLAG_CODEC_CONFIG, 32))
        assertFalse(AudioCodecFraming.isMediaOutputSample(0, 0))
        assertFalse(AudioCodecFraming.isMediaOutputSample(0, -1))
        assertTrue(AudioCodecFraming.isMediaOutputSample(0, 64))
        assertTrue(AudioCodecFraming.isMediaOutputSample(MediaCodec.BUFFER_FLAG_END_OF_STREAM, 16))
    }

    @Test
    fun `pcmDurationUs matches sample rate and frame width`() {
        assertEquals(20_000L, AudioCodecFraming.pcmDurationUs(byteCount = 1920, sampleRate = 48_000, frameBytes = 2))
        assertEquals(1_000_000L, AudioCodecFraming.pcmDurationUs(byteCount = 88_200, sampleRate = 44_100, frameBytes = 2))
        assertEquals(0L, AudioCodecFraming.pcmDurationUs(byteCount = 0, sampleRate = 48_000, frameBytes = 2))
    }

    @Test
    fun `queueEndOfStream drains output while waiting for a free input buffer`() {
        var attempts = 0
        var drained = 0
        var queuedIndex = -1
        val queued = AudioCodecFraming.queueEndOfStream(
            maxAttempts = 5,
            tryDequeueInput = {
                attempts++
                if (attempts < 3) -1 else 2
            },
            queueEos = { queuedIndex = it },
            drainOutput = {
                drained++
                false
            },
        )
        assertTrue(queued)
        assertEquals(2, queuedIndex)
        assertEquals(2, drained)

        var cappedDrains = 0
        val failed = AudioCodecFraming.queueEndOfStream(
            maxAttempts = 3,
            tryDequeueInput = { -1 },
            queueEos = { throw AssertionError("Should not queue EOS when no input buffer is free") },
            drainOutput = {
                cappedDrains++
                false
            },
        )
        assertFalse(failed)
        assertEquals(3, cappedDrains)
    }
}
