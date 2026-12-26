package com.mobixournal.audio

import android.media.MediaCodec

/**
 * Pure JVM-testable framing and drain rules shared by the compressed audio encoders and transcoder.
 */
internal object AudioCodecFraming {

    /**
     * True when a dequeued encoder output buffer carries real media samples to hand to a muxer.
     * Excludes codec-specific configuration buffers (`BUFFER_FLAG_CODEC_CONFIG`) which are not samples
     * and must not be written at `pts = 0` or counted as audio output.
     */
    fun isMediaOutputSample(flags: Int, size: Int): Boolean =
        size > 0 && (flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0

    /**
     * Largest whole-frame PCM byte count fitting both [remainingInputBytes] and [bufferCapacityBytes].
     */
    fun alignedChunkSize(remainingInputBytes: Int, bufferCapacityBytes: Int, frameBytes: Int): Int {
        if (remainingInputBytes <= 0 || frameBytes <= 0 || bufferCapacityBytes < frameBytes) return 0
        return minOf(remainingInputBytes, bufferCapacityBytes) / frameBytes * frameBytes
    }

    /** Duration in microseconds of [byteCount] PCM bytes at [sampleRate] Hz and [frameBytes] per frame. */
    fun pcmDurationUs(byteCount: Int, sampleRate: Int, frameBytes: Int = 2): Long {
        if (byteCount <= 0 || sampleRate <= 0 || frameBytes <= 0) return 0L
        return ((byteCount / frameBytes).toLong() * 1_000_000L) / sampleRate
    }

    /**
     * Queue an encoder end-of-stream marker, draining available output between retries when input
     * buffers are temporarily full. Returns true if EOS was queued within [maxAttempts].
     */
    fun queueEndOfStream(
        maxAttempts: Int,
        tryDequeueInput: () -> Int,
        queueEos: (Int) -> Unit,
        drainOutput: () -> Boolean,
    ): Boolean {
        repeat(maxAttempts.coerceAtLeast(0)) {
            val index = tryDequeueInput()
            if (index >= 0) {
                queueEos(index)
                return true
            }
            drainOutput()
        }
        return false
    }
}
