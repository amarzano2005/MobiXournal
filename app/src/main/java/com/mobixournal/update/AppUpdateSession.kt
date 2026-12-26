package com.mobixournal.update

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Single immutable snapshot for all Compose-observable update state fields. */
internal data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val release: UpdateRelease? = null,
    val progress: Float = 0f,
    val receivedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedFile: File? = null,
    val failure: UpdateFailure? = null,
    val skippedVersion: String? = null,
    val dialog: Boolean = false,
)

private val ATTEMPT_APK_SUFFIX = Regex("""-(\d+)\.apk$""")

/**
 * Whether [fileName] belongs to an attempt strictly older than [currentToken].
 *
 * Unnumbered files are treated as stale leftovers and may be cleaned up; files stamped with the
 * current or a newer attempt number are left untouched so a lagging coroutine cannot delete a newer
 * download.
 */
internal fun isOlderAttemptApk(fileName: String, currentToken: Int): Boolean {
    val parsed = ATTEMPT_APK_SUFFIX.find(fileName)?.groupValues?.get(1)?.toIntOrNull() ?: return true
    return parsed < currentToken
}

/**
 * State machine and concurrency owner for Android in-app updates (`docs/updates.md`).
 *
 * Every entry point converts incoming [Context] values to `applicationContext` before capturing
 * them, every Compose [UpdateState] mutation and installer handoff executes on [mainDispatcher] as a
 * single atomic snapshot write, and every network attempt is fenced by a monotonic token so a
 * cancelled download cannot overwrite or delete a retry started immediately after it.
 */
internal class AppUpdateSession(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val enabled: () -> Boolean,
    private val fetchLatest: suspend () -> UpdateRelease?,
    private val readSkipped: (Context) -> String?,
    private val writeSkipped: (Context, String) -> Unit,
    private val downloadApk: suspend (
        appContext: Context,
        release: UpdateRelease,
        token: Int,
        isCurrentAttempt: () -> Boolean,
        registerAbort: (() -> Unit) -> Unit,
        onProgress: suspend (received: Long, total: Long) -> Unit,
    ) -> File,
    private val launchInstaller: (Context, File) -> Boolean,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val attempt = AtomicInteger(0)
    private val checkAttempt = AtomicInteger(0)
    private val activeAbort = AtomicReference<Pair<Int, () -> Unit>?>(null)

    private var downloadJob: Job? = null
    private var state by mutableStateOf(UpdateState())

    val phase: UpdatePhase get() = state.phase
    val release: UpdateRelease? get() = state.release
    val progress: Float get() = state.progress
    val receivedBytes: Long get() = state.receivedBytes
    val totalBytes: Long get() = state.totalBytes
    val downloadedFile: File? get() = state.downloadedFile
    val failure: UpdateFailure? get() = state.failure
    val skippedVersion: String? get() = state.skippedVersion
    val dialog: Boolean get() = state.dialog

    fun hasDownloadedApk(): Boolean = state.downloadedFile?.isFile == true

    fun check(context: Context, fromLaunch: Boolean) {
        if (!enabled()) return
        if (state.phase == UpdatePhase.CHECKING || state.phase == UpdatePhase.DOWNLOADING) return
        val appContext = appContextOf(context)
        val token = checkAttempt.incrementAndGet()
        state = state.copy(phase = UpdatePhase.CHECKING, failure = null)
        scope.launch(ioDispatcher) {
            val found = runCatching { fetchLatest() }
            val offer = found.getOrNull()
            val skipped = if (offer != null) readSkipped(appContext) else null
            withContext(mainDispatcher) {
                if (checkAttempt.get() != token || state.phase != UpdatePhase.CHECKING) return@withContext
                when {
                    found.isFailure -> state = state.copy(
                        phase = UpdatePhase.FAILED,
                        failure = UpdateFailure.CHECK,
                    )
                    offer == null -> state = state.copy(
                        phase = UpdatePhase.UP_TO_DATE,
                        failure = null,
                    )
                    else -> {
                        val keptFile = state.downloadedFile?.takeIf {
                            state.release?.version == offer.version && it.isFile
                        }
                        state = state.copy(
                            release = offer,
                            skippedVersion = skipped,
                            downloadedFile = keptFile,
                            phase = UpdatePhase.AVAILABLE,
                            failure = null,
                            dialog = updateShouldInterrupt(fromLaunch, offer.version, skipped),
                        )
                    }
                }
            }
        }
    }

    fun updateNow(context: Context) {
        if (!enabled()) return
        val current = state.release ?: return
        if (state.phase == UpdatePhase.DOWNLOADING) return
        val appContext = appContextOf(context)
        val token = attempt.incrementAndGet()
        downloadJob?.cancel()
        state = state.copy(
            phase = UpdatePhase.DOWNLOADING,
            progress = 0f,
            receivedBytes = 0L,
            totalBytes = 0L,
            downloadedFile = null,
            failure = null,
            dialog = true,
        )
        downloadJob = scope.launch(ioDispatcher) {
            runDownload(appContext, current, token)
        }
    }

    private suspend fun runDownload(appContext: Context, current: UpdateRelease, token: Int) {
        var lastReportMs = 0L
        var lastReportedBytes = -1L
        var reportedOnce = false
        val registerAbort: (() -> Unit) -> Unit = { abort ->
            if (attempt.get() != token) {
                runCatching { abort() }
                throw CancellationException("Superseded update download")
            }
            val entry = token to abort
            activeAbort.set(entry)
            if (attempt.get() != token) {
                activeAbort.compareAndSet(entry, null)
                runCatching { abort() }
                throw CancellationException("Superseded update download")
            }
        }
        val onProgress: suspend (Long, Long) -> Unit = { received, total ->
            if (attempt.get() != token) throw CancellationException("Superseded update download")
            val now = clockMs()
            val finished = total > 0L && received >= total
            val shouldEmit = !reportedOnce ||
                finished ||
                (now - lastReportMs) >= PROGRESS_INTERVAL_MS ||
                (received - lastReportedBytes) >= PROGRESS_BYTES_STEP
            if (shouldEmit) {
                reportedOnce = true
                lastReportMs = now
                lastReportedBytes = received
                withContext(mainDispatcher) {
                    if (attempt.get() == token && state.phase == UpdatePhase.DOWNLOADING) {
                        val nextTotal = if (total > 0L) total else state.totalBytes
                        val nextProgress = if (total > 0L) {
                            (received.toDouble() / total).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        state = state.copy(
                            receivedBytes = received,
                            totalBytes = nextTotal,
                            progress = nextProgress,
                        )
                    }
                }
            }
        }
        val file = try {
            downloadApk(appContext, current, token, { attempt.get() == token }, registerAbort, onProgress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            withContext(mainDispatcher + NonCancellable) {
                if (attempt.get() != token) return@withContext
                downloadJob = null
                state = state.copy(phase = UpdatePhase.FAILED, failure = UpdateFailure.DOWNLOAD)
            }
            return
        } finally {
            activeAbort.updateAndGet { if (it?.first == token) null else it }
        }
        if (attempt.get() != token || !currentCoroutineContext().isActive) {
            runCatching { file.delete() }
            return
        }
        withContext(mainDispatcher) {
            if (attempt.get() != token) {
                runCatching { file.delete() }
                return@withContext
            }
            downloadJob = null
            if (!file.isFile) {
                state = state.copy(
                    downloadedFile = null,
                    phase = UpdatePhase.FAILED,
                    failure = UpdateFailure.DOWNLOAD,
                )
                return@withContext
            }
            state = state.copy(downloadedFile = file, phase = UpdatePhase.READY, failure = null)
            installOnMain(appContext, file)
        }
    }

    fun cancelDownload() {
        if (state.phase != UpdatePhase.DOWNLOADING) return
        val cancelledToken = attempt.get()
        attempt.incrementAndGet()
        val abort = activeAbort
            .getAndUpdate { if (it?.first == cancelledToken) null else it }
            ?.takeIf { it.first == cancelledToken }
            ?.second
        if (abort != null) {
            scope.launch(ioDispatcher) { runCatching { abort() } }
        }
        downloadJob?.cancel()
        downloadJob = null
        state = state.copy(
            phase = UpdatePhase.AVAILABLE,
            progress = 0f,
            receivedBytes = 0L,
            totalBytes = 0L,
            failure = null,
        )
    }

    fun reconcileDownloadedFile() {
        val file = state.downloadedFile ?: return
        if (file.isFile) return
        state = when (state.phase) {
            UpdatePhase.READY -> state.copy(
                downloadedFile = null,
                phase = UpdatePhase.AVAILABLE,
                failure = null,
            )
            UpdatePhase.FAILED -> state.copy(
                downloadedFile = null,
                failure = if (state.failure == UpdateFailure.INSTALL) UpdateFailure.DOWNLOAD else state.failure,
            )
            else -> state.copy(downloadedFile = null)
        }
    }

    fun installNow(context: Context) {
        if (!enabled()) return
        val appContext = appContextOf(context)
        val file = state.downloadedFile?.takeIf { it.isFile }
        if (file == null) {
            state = state.copy(
                downloadedFile = null,
                phase = UpdatePhase.FAILED,
                failure = UpdateFailure.DOWNLOAD,
            )
            return
        }
        installOnMain(appContext, file)
    }

    private fun installOnMain(appContext: Context, file: File) {
        if (!file.isFile) {
            state = state.copy(
                downloadedFile = null,
                phase = UpdatePhase.FAILED,
                failure = UpdateFailure.DOWNLOAD,
            )
            return
        }
        if (!launchInstaller(appContext, file)) {
            state = state.copy(phase = UpdatePhase.FAILED, failure = UpdateFailure.INSTALL)
        }
    }

    fun remindLater() {
        state = state.copy(dialog = false)
    }

    fun skipThisVersion(context: Context) {
        val version = state.release?.version ?: return
        val appContext = appContextOf(context)
        writeSkipped(appContext, version)
        state = state.copy(skippedVersion = version, dialog = false)
    }

    fun showDialog() {
        reconcileDownloadedFile()
        if (state.release != null) state = state.copy(dialog = true)
    }

    fun offerOrCheck(context: Context) {
        reconcileDownloadedFile()
        if (state.release != null) showDialog() else check(context, fromLaunch = false)
    }

    internal fun close() {
        scope.cancel()
    }

    private fun appContextOf(context: Context): Context = context.applicationContext ?: context

    private companion object {
        const val PROGRESS_INTERVAL_MS = 100L
        const val PROGRESS_BYTES_STEP = 256L * 1024L
    }
}
