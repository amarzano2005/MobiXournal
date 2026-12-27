package com.mobixournal.desktop.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * Lightweight live microphone level monitor used inside Settings ▸ Audio.
 *
 * Uses the same [CaptureLines] seam as [DesktopAudioRecorder] so unit tests can verify start,
 * peak-level reporting, and stop cleanly without real audio hardware. Does not write any file.
 */
internal class DesktopMicMonitor(
    private val lines: CaptureLines = JavaSoundCapture(),
) {
    /** True while actively monitoring the microphone. */
    var active by mutableStateOf(false)
        private set

    /** Latest chunk peak level in `0f..1f`. */
    var level by mutableFloatStateOf(0f)
        private set

    /** User-facing error sentence if the microphone could not be opened, or null. */
    var error by mutableStateOf<String?>(null)
        private set

    @Volatile
    private var stopping = false
    private var line: CaptureLine? = null
    private var worker: Thread? = null

    /** Start monitoring [device] (or system default when null/blank). */
    fun start(device: String? = AudioRoute.input): Boolean {
        if (active) return true
        error = null
        val targetDevice = device?.trim()?.takeIf { it.isNotEmpty() }
        val capture = try {
            lines.open(SAMPLE_RATE, CHANNELS, targetDevice)
        } catch (_: Throwable) {
            error = "No microphone is available to test."
            return false
        }
        val started = runCatching { capture.start() }
        if (started.isFailure) {
            runCatching { capture.close() }
            error = "The microphone could not be started. It may be in use by another app."
            return false
        }
        stopping = false
        line = capture
        level = 0f
        active = true
        worker = Thread({ pump(capture) }, "mobix-mic-test").apply {
            isDaemon = true
            start()
        }
        return true
    }

    /** Stop monitoring and close the capture line cleanly. */
    fun stop() {
        if (!active && line == null) return
        stopping = true
        val currentLine = line
        val currentWorker = worker
        line = null
        worker = null
        runCatching { currentLine?.stop() }
        runCatching { currentLine?.close() }
        currentWorker?.let { thread -> runCatching { thread.join(500) } }
        active = false
        level = 0f
    }

    private fun pump(capture: CaptureLine) {
        val buffer = ByteArray(CHUNK_BYTES)
        while (!stopping) {
            val read = runCatching { capture.read(buffer) }.getOrDefault(0)
            if (read <= 0) {
                if (stopping) break
                try {
                    Thread.sleep(10)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }
            level = peakOf(buffer, read)
        }
    }

    private fun peakOf(buffer: ByteArray, length: Int): Float {
        var peak = 0
        var i = 0
        while (i + 1 < length) {
            val sample = (buffer[i].toInt() and 0xFF) or (buffer[i + 1].toInt() shl 8)
            peak = maxOf(peak, abs(sample.toShort().toInt()))
            i += 2
        }
        return (peak / 32768f).coerceIn(0f, 1f)
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val CHANNELS = 1
        const val CHUNK_BYTES = 4_096
    }
}
