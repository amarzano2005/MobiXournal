package com.mobixournal.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Records the microphone to a WAV sidecar on a background thread.
 *
 * One recorder serves one recording: [start] opens the file, [elapsedMs] is the clock strokes are
 * stamped against while it runs, and [stop] finalises the WAV. Reading the clock from the *bytes
 * written* rather than wall time keeps a stroke's `ts` pointing at the sample it was really drawn
 * over, even if the capture thread stalls.
 *
 * The caller is responsible for holding `RECORD_AUDIO` — [start] returns false rather than throwing
 * when the permission is missing or no microphone is available.
 */
class AudioRecorder {

    @Volatile private var record: AudioRecord? = null
    @Volatile private var writer: WavWriter? = null
    private var thread: Thread? = null
    private val running = AtomicBoolean(false)
    private val stopped = AtomicBoolean(true)
    private val paused = AtomicBoolean(false)
    private val pauseLock = Object()

    /** The file being written, or null when idle. */
    @Volatile var file: File? = null
        private set

    /** True between a successful [start] and its [stop]. */
    val isRecording: Boolean get() = running.get()

    /** True while recording is temporarily paused. */
    val isPaused: Boolean get() = paused.get()

    /** Optional listener receiving raw 16-bit mono PCM chunks `(buffer, bytesRead, sampleRate)`. */
    @Volatile
    var onPcmData: ((ByteArray, Int, Int) -> Unit)? = null

    fun pause() {
        if (running.get()) paused.set(true)
    }

    fun resume() {
        if (running.get()) {
            paused.set(false)
            synchronized(pauseLock) { pauseLock.notifyAll() }
        }
    }

    /**
     * Begin capturing into [target]. Returns false (leaving the recorder idle) if the microphone
     * can't be opened — a denied permission, a device with no mic, or another app holding it.
     */
    @SuppressLint("MissingPermission")
    fun start(target: File): Boolean {
        if (running.get() || !stopped.get()) return false
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, ENCODING)
        if (minBuffer <= 0) return false
        val bufferBytes = minBuffer * BUFFER_MULTIPLIER
        val rec = openAudioRecord(bufferBytes) ?: return false
        val w = runCatching { WavWriter(target, SAMPLE_RATE) }.getOrElse {
            rec.release()
            return false
        }
        val startedOk = runCatching { rec.startRecording() }.isSuccess
        if (!startedOk) {
            runCatching { synchronized(w) { w.close() } }
            runCatching { rec.stop() }
            runCatching { rec.release() }
            if (target.isFile && target.length() <= WavWriter.HEADER_BYTES) target.delete()
            resetIdleState()
            return false
        }
        record = rec
        writer = w
        file = target
        paused.set(false)
        stopped.set(false)
        running.set(true)
        thread = Thread({ pump(rec, w, bufferBytes) }, "xopp-audio-record").also { it.start() }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun openAudioRecord(bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            // VOICE_RECOGNITION first: it is the source Android tunes for speech (automatic gain
            // and noise suppression), which is what a recorded lecture needs. A device that does
            // not offer it is still recorded through the plain microphone below.
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT,
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(source, SAMPLE_RATE, CHANNEL_CONFIG, ENCODING, bufferBytes)
            }.getOrNull() ?: continue
            if (candidate.state == AudioRecord.STATE_INITIALIZED) return candidate
            candidate.release()
        }
        return null
    }

    /** Drain the capture buffer into the WAV until [stop] flips the flag. */
    private fun pump(rec: AudioRecord, w: WavWriter, bufferBytes: Int) {
        val buffer = ByteArray(bufferBytes)
        try {
            while (running.get()) {
                if (paused.get()) {
                    synchronized(pauseLock) {
                        if (paused.get() && running.get()) {
                            try { pauseLock.wait(PAUSE_WAIT_MS) } catch (_: InterruptedException) { }
                        }
                    }
                    continue
                }
                val read = rec.read(buffer, 0, buffer.size)
                if (read > 0) {
                    synchronized(w) { w.write(buffer, read) }
                    onPcmData?.invoke(buffer, read, SAMPLE_RATE)
                } else if (read < 0) {
                    break
                }
            }
        } catch (err: Throwable) {
            Log.e(TAG, "WAV recording pump failed", err)
            running.set(false)
        } finally {
            runCatching { rec.stop() }
            runCatching { rec.release() }
            synchronized(w) { runCatching { w.close() } }
            resetIdleState()
        }
    }

    private fun resetIdleState() {
        record = null
        writer = null
        running.set(false)
        paused.set(false)
    }

    /** Milliseconds captured so far — the `ts` a stroke started right now would carry. */
    fun elapsedMs(): Int {
        val w = writer ?: return 0
        return synchronized(w) { w.durationMs() }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * Stop capturing and finalise the WAV, returning the file written (null if nothing was running).
     * Safe to call twice; the second call is a no-op.
     */
    fun stop(): File? {
        if (stopped.getAndSet(true)) return null
        running.set(false)
        paused.set(false)
        synchronized(pauseLock) { pauseLock.notifyAll() }
        record?.runCatching { stop() }
        val captureThread = thread
        thread = null
        captureThread?.join(JOIN_TIMEOUT_MS)
        val finished = captureThread == null || !captureThread.isAlive
        val written = file
        file = null
        return if (finished) written else null
    }

    private companion object {
        const val TAG = "AudioRecorder"

        /** 44.1 kHz mono: the rate every Android device is required to support for capture. */
        const val SAMPLE_RATE = 44_100
        /** Mono channel config — the only input configuration guaranteed on Android. */
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        /** 16-bit PCM encoding — the only audio format guaranteed on Android. */
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** Read in chunks several times the driver minimum so a scheduling hiccup can't drop audio. */
        const val BUFFER_MULTIPLIER = 4

        const val PAUSE_WAIT_MS = 40L

        /** How long [stop] waits for the capture thread before giving up without racing close(). */
        const val JOIN_TIMEOUT_MS = 3_000L
    }
}
