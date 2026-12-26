package com.mobixournal.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * High-compatibility compressed audio recorder using AAC (`audio/mp4a-latm`) in an **M4A/MP4** container.
 *
 * Supported out of the box on 100% of Android devices (hardware/software AAC encoder guaranteed by CDD).
 * Records 44.1 kHz mono speech profile at ~32 kbps (~15 MB per hour, ~1.5 MB for 7 minutes),
 * providing the ultimate reliable fallback when Opus/OGG encoder or muxer is unavailable.
 */
class AacAudioRecorder {

    @Volatile private var record: AudioRecord? = null
    @Volatile private var codec: MediaCodec? = null
    @Volatile private var muxer: MediaMuxer? = null
    @Volatile private var trackIndex: Int = -1
    @Volatile private var muxerStarted = false
    private var thread: Thread? = null
    private val running = AtomicBoolean(false)
    private val stopped = AtomicBoolean(true)
    private val paused = AtomicBoolean(false)
    private val pauseLock = Object()

    @Volatile private var presentationTimeUs: Long = 0L

    /** The file being written, or null when idle. */
    @Volatile var file: File? = null
        private set

    /** True between a successful [start] and its [stop]. */
    val isRecording: Boolean get() = running.get()

    /** True while recording is temporarily paused. */
    val isPaused: Boolean get() = paused.get()

    /** Optional listener receiving raw 16-bit mono PCM chunks `(buffer, bytesRead, sampleRate)`. */
    @Volatile var onPcmData: ((ByteArray, Int, Int) -> Unit)? = null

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
     * Start capturing microphone audio to [target] using AAC compression.
     * Returns false if mic or encoder cannot be opened.
     */
    @SuppressLint("MissingPermission")
    fun start(target: File): Boolean {
        if (running.get() || !stopped.get()) return false
        val rec = initAudioRecord() ?: return false
        val cod = initMediaCodec() ?: run {
            rec.release()
            return false
        }
        val mux = initMediaMuxer(target) ?: run {
            cod.release()
            rec.release()
            if (target.isFile && target.length() == 0L) target.delete()
            return false
        }

        val startedOk = runCatching {
            rec.startRecording()
            cod.start()
        }.isSuccess
        if (!startedOk) {
            runCatching { mux.release() }
            runCatching { cod.release() }
            runCatching { rec.stop() }
            runCatching { rec.release() }
            if (target.isFile && target.length() == 0L) target.delete()
            resetIdleState()
            return false
        }

        record = rec
        codec = cod
        muxer = mux
        file = target
        trackIndex = -1
        muxerStarted = false
        presentationTimeUs = 0L
        paused.set(false)
        stopped.set(false)
        running.set(true)

        thread = Thread({ pump(rec, cod, mux) }, "aac-audio-record").also { it.start() }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun initAudioRecord(): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, ENCODING)
        if (minBuffer <= 0) return null
        val bufferBytes = minBuffer * BUFFER_MULTIPLIER
        val sources = intArrayOf(
            // Speech-tuned source first (gain + noise suppression), plain microphone as the fallback.
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT,
        )
        for (source in sources) {
            val rec = runCatching {
                AudioRecord(source, SAMPLE_RATE, CHANNEL_CONFIG, ENCODING, bufferBytes)
            }.getOrNull() ?: continue
            if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
            rec.release()
        }
        return null
    }

    private fun initMediaCodec(): MediaCodec? = runCatching {
        val format = MediaFormat.createAudioFormat(MIME_TYPE_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_SAMPLE_RATE, SAMPLE_RATE)
            setInteger(MediaFormat.KEY_CHANNEL_COUNT, 1)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, PCM_BUFFER_BYTES)
        }
        val encoder = MediaCodec.createEncoderByType(MIME_TYPE_AAC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder
    }.getOrNull()

    private fun initMediaMuxer(target: File): MediaMuxer? = runCatching {
        MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }.getOrNull()

    /** Milliseconds captured so far — the `ts` a stroke started right now carries. */
    fun elapsedMs(): Int = (presentationTimeUs / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    private fun pump(rec: AudioRecord, cod: MediaCodec, mux: MediaMuxer) {
        val pcmBuffer = ByteArray(PCM_BUFFER_BYTES)
        val bufferInfo = MediaCodec.BufferInfo()
        try {
            while (running.get()) {
                val keepGoing = feedEncoder(rec, cod, mux, pcmBuffer, bufferInfo)
                if (!keepGoing) break
                drainEncoder(cod, mux, bufferInfo, endOfStream = false)
            }
            drainEncoder(cod, mux, bufferInfo, endOfStream = true)
        } catch (err: Throwable) {
            Log.e(TAG, "AAC recording pump failed", err)
            running.set(false)
        } finally {
            releaseResources(rec, cod, mux)
        }
    }

    private fun feedEncoder(
        rec: AudioRecord,
        cod: MediaCodec,
        mux: MediaMuxer,
        pcmBuffer: ByteArray,
        bufferInfo: MediaCodec.BufferInfo,
    ): Boolean {
        if (paused.get()) {
            synchronized(pauseLock) {
                if (paused.get() && running.get()) {
                    try { pauseLock.wait(PAUSE_WAIT_MS) } catch (_: InterruptedException) { }
                }
            }
            return true
        }
        val read = rec.read(pcmBuffer, 0, pcmBuffer.size)
        if (read < 0) return false
        if (read == 0) return true
        onPcmData?.invoke(pcmBuffer, read, SAMPLE_RATE)

        var offset = 0
        var retries = 0
        while (offset < read && running.get()) {
            val inputIndex = cod.dequeueInputBuffer(TIMEOUT_US)
            if (inputIndex < 0) {
                drainEncoder(cod, mux, bufferInfo, endOfStream = false)
                if (++retries >= MAX_INPUT_RETRIES) break
                continue
            }
            retries = 0
            val inputBuffer = cod.getInputBuffer(inputIndex) ?: break
            inputBuffer.clear()
            val take = AudioCodecFraming.alignedChunkSize(read - offset, inputBuffer.remaining(), BYTES_PER_SAMPLE)
            if (take <= 0) break
            inputBuffer.put(pcmBuffer, offset, take)
            val pts = presentationTimeUs
            presentationTimeUs += AudioCodecFraming.pcmDurationUs(take, SAMPLE_RATE, BYTES_PER_SAMPLE)
            cod.queueInputBuffer(inputIndex, 0, take, pts, 0)
            offset += take
        }
        return true
    }

    private fun drainEncoder(
        cod: MediaCodec,
        mux: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
    ): Boolean {
        if (endOfStream) {
            AudioCodecFraming.queueEndOfStream(
                maxAttempts = MAX_EOS_ATTEMPTS,
                tryDequeueInput = { cod.dequeueInputBuffer(TIMEOUT_US) },
                queueEos = { idx -> cod.queueInputBuffer(idx, 0, 0, presentationTimeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM) },
                drainOutput = { drainAvailableOutput(cod, mux, bufferInfo) },
            )
        }
        var idle = 0
        while (true) {
            val outputIndex = cod.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            when {
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    idle = 0
                    if (!muxerStarted) {
                        trackIndex = mux.addTrack(cod.outputFormat)
                        mux.start()
                        muxerStarted = true
                    }
                }
                outputIndex >= 0 -> {
                    idle = 0
                    val outBuffer = cod.getOutputBuffer(outputIndex)
                    if (outBuffer != null && muxerStarted &&
                        AudioCodecFraming.isMediaOutputSample(bufferInfo.flags, bufferInfo.size)
                    ) {
                        outBuffer.position(bufferInfo.offset)
                        outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        mux.writeSampleData(trackIndex, outBuffer, bufferInfo)
                    }
                    val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    cod.releaseOutputBuffer(outputIndex, false)
                    if (eos) return true
                }
                else -> {
                    if (!endOfStream) return false
                    if (++idle >= MAX_EOS_DRAIN_IDLE) return false
                }
            }
        }
    }

    private fun drainAvailableOutput(cod: MediaCodec, mux: MediaMuxer, bufferInfo: MediaCodec.BufferInfo): Boolean =
        drainEncoder(cod, mux, bufferInfo, endOfStream = false)

    private fun releaseResources(rec: AudioRecord, cod: MediaCodec, mux: MediaMuxer) {
        runCatching { rec.stop() }
        runCatching { rec.release() }
        runCatching { cod.stop() }
        runCatching { cod.release() }
        val wasStarted = muxerStarted
        runCatching { if (wasStarted) mux.stop() }
        runCatching { mux.release() }
        resetIdleState()
    }

    private fun resetIdleState() {
        record = null
        codec = null
        muxer = null
        muxerStarted = false
        trackIndex = -1
        running.set(false)
        paused.set(false)
    }

    /**
     * Stop capturing and finalise the file, returning the written [File] or null if not running.
     * The capture thread owns native codec/muxer release so a timed-out join never causes a
     * concurrent use-after-release crash.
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

    companion object {
        private const val TAG = "AacAudioRecorder"

        /** The extension the container this recorder writes carries — what its file is named after. */
        const val CONTAINER_SUFFIX = "m4a"

        const val SAMPLE_RATE = 44_100
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        const val BYTES_PER_SAMPLE = 2
        const val BIT_RATE = 32_000
        const val MIME_TYPE_AAC = "audio/mp4a-latm"
        private const val PCM_BUFFER_BYTES = 4096
        private const val BUFFER_MULTIPLIER = 4
        private const val PAUSE_WAIT_MS = 40L
        private const val TIMEOUT_US = 5_000L
        private const val JOIN_TIMEOUT_MS = 3_000L
        private const val MAX_INPUT_RETRIES = 20
        private const val MAX_EOS_ATTEMPTS = 40
        private const val MAX_EOS_DRAIN_IDLE = 100
    }
}
