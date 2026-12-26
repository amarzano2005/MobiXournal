package com.mobixournal.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.mobixournal.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The tablet's **update check and its installer**, as one subject (`docs/updates.md`).
 *
 * The releases are the project's own GitHub ones: [parseRelease] reads the one document the API answers with,
 * picks the APK, and compares the release's tag with this build's `versionName`. Nothing is polled and
 * nothing is sent about the reader — the check is a GET of a public page, once per launch.
 *
 * The download lands in `cacheDir/updates/`, which the app's own `FileProvider` hands to the system
 * installer: the APK is never written where another app could read it, and the install prompt is Android's,
 * so the app cannot install anything silently. It is a singleton because it outlives the About page — a
 * check that started at launch must still be able to raise its dialog while the editor is open — and because
 * a second copy of "which release is on offer" is a second answer.
 */
object AppUpdates {

    /** Where the download lands; the provider's `updates/` path is this same folder. */
    private const val UPDATE_FOLDER = "updates"

    /** Once per process: launching the app asks GitHub one question, not one per About visit. */
    private var asked = false

    private val session = AppUpdateSession(
        enabled = { BuildConfig.ENABLE_IN_APP_UPDATER },
        fetchLatest = ::latest,
        readSkipped = { appContext -> UpdatePreferences(appContext).skippedVersion() },
        writeSkipped = { appContext, version -> UpdatePreferences(appContext).skip(version) },
        downloadApk = ::downloadApkFile,
        launchInstaller = ::launchSystemInstaller,
    )

    val phase: UpdatePhase get() = session.phase

    /** The release on offer, once one is newer than this build. */
    val release: UpdateRelease? get() = session.release

    /** How much of the APK has arrived, 0…1. */
    val progress: Float get() = session.progress

    /** How many bytes have arrived, and how many the server declared — the card's own readout. */
    val receivedBytes: Long get() = session.receivedBytes

    /** The APK's declared length, or 0 when the server declared none (then the bar is indeterminate). */
    val totalBytes: Long get() = session.totalBytes

    /** The APK already in hand, so Android's installer can be asked again without a second download. */
    val downloadedFile: File? get() = session.downloadedFile

    /**
     * Why the last attempt stopped, or null — the card and the About row word it from
     * [updateFailureSentence], so a failure is written once (`docs/updates.md`).
     */
    val failure: UpdateFailure? get() = session.failure

    /** The build the reader asked never to be offered again, or null; see [skipThisVersion]. */
    val skippedVersion: String? get() = session.skippedVersion

    /** Whether the popup is up. **Remind me later** closes it and leaves [release] in hand. */
    val dialog: Boolean get() = session.dialog

    /** Whether the downloaded APK still exists on disk and can be handed to Android's installer. */
    fun hasDownloadedApk(): Boolean = session.hasDownloadedApk()

    /** Clear stale state if Android evicted the cached APK while the offer or card was open. */
    fun reconcileDownloadedFile() = session.reconcileDownloadedFile()

    /**
     * The launch check: silent unless it finds something newer, so a working app opens to its page.
     *
     * A build the reader skipped is still recorded as the offer — About can reopen it — but it does not
     * raise the card, which is what makes **Skip this version** hold across launches. A newer release is a
     * different version string, so it is offered again.
     */
    fun checkOnLaunch(context: Context) {
        if (!BuildConfig.ENABLE_IN_APP_UPDATER || asked) return
        asked = true
        session.check(context, fromLaunch = true)
    }

    /** The About row's command — the same check, with the answer reported either way. */
    fun check(context: Context) = session.check(context, fromLaunch = false)

    /** The dialog's **Update now**: download the APK, then hand it to Android's installer. */
    fun updateNow(context: Context) = session.updateNow(context)

    /**
     * The dialog's **Cancel**: stop the download and put the offer back.
     *
     * The active connection is disconnected off the main thread and the half file is deleted by
     * [downloadApkFile], so the next attempt starts from zero and no truncated APK is ever handed to
     * Android's installer. Cancelling once the bytes are complete is a no-op, because the phase has
     * already left [UpdatePhase.DOWNLOADING].
     */
    fun cancelDownload() = session.cancelDownload()

    /** The dialog's **Install**: ask Android's installer again for a download already in hand. */
    fun installNow(context: Context) = session.installNow(context)

    /** The dialog's **Remind me later**: it goes away, and the offer stays on the About page. */
    fun remindLater() = session.remindLater()

    /**
     * The dialog's **Skip this version**: remember it and close, so the launch check stops raising this
     * build. A newer release is offered again, and About's own command reopens the offer whenever the
     * reader asks for it. Nothing is downloaded or deleted here.
     */
    fun skipThisVersion(context: Context) = session.skipThisVersion(context)

    /** Open the popup again from About, without asking GitHub a second time. */
    fun showDialog() = session.showDialog()

    /** About's one command: an offer already in hand reopens its dialog, otherwise ask GitHub. */
    fun offerOrCheck(context: Context) = session.offerOrCheck(context)

    /** The one line About prints under its command — empty on Play where updates are store-managed. */
    fun statusLine(): String = if (!BuildConfig.ENABLE_IN_APP_UPDATER) {
        ""
    } else {
        updateStatusLine(
            phase = phase,
            version = release?.version,
            current = BuildConfig.VERSION_NAME,
            failure = failure,
            progress = progress,
            totalBytes = totalBytes,
            platform = UpdatePlatform.ANDROID,
        )
    }

    /**
     * The newer release, or null when this build already is the latest.
     *
     * The API is the primary source: it alone answers whether a release is a draft or a prerelease. When it
     * **refuses** the request — GitHub answers `403` to an anonymous caller that has spent the hour's sixty
     * calls, which an entire network can do through one shared address — the same release is read through
     * the quota-free pages ([UpdateFallback]) instead of reporting a failure a reader cannot act on. A body
     * that is not the release document still answers null: a check never turns itself into an invitation to
     * install something it could not read.
     */
    private fun latest(): UpdateRelease? {
        val body = runCatching { read(UpdateFeed.LATEST, "application/vnd.github+json") }.getOrNull()
        // A refused request falls back; an answered one is trusted, even when it names no APK.
        val parsed = if (body != null) parseRelease(body, UpdatePlatform.ANDROID) else fallbackLatest()
        return parsed?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
    }

    /**
     * The release read without the API: the published-releases feed names the newest tag, and that release's
     * asset list names the APK (`docs/updates.md`). Each request is a public page, so this path costs none of
     * the API's hourly quota.
     */
    private fun fallbackLatest(): UpdateRelease? {
        val tag = UpdateFallback.tagIn(read(UpdateFallback.ATOM, "application/atom+xml")) ?: return null
        val names = UpdateFallback.assetNamesIn(read(UpdateFallback.assetsPageOf(tag), "text/html"))
        return UpdateFallback.release(tag, names, UpdatePlatform.ANDROID)
    }

    /** One public page as text; a non-200 is thrown, because only the caller knows what it means. */
    private fun read(url: String, accept: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "MobiXournal-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("the update feed answered HTTP ${connection.responseCode}")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Stream the APK into the provider's own folder, reporting its progress as it arrives.
     *
     * Older attempt files are cleaned only while this attempt is still current; any failure or
     * cancellation removes [target] so no truncated APK is ever handed to Android's installer.
     */
    private suspend fun downloadApkFile(
        appContext: Context,
        release: UpdateRelease,
        token: Int,
        isCurrentAttempt: () -> Boolean,
        registerAbort: (() -> Unit) -> Unit,
        onProgress: suspend (received: Long, total: Long) -> Unit,
    ): File {
        currentCoroutineContext().ensureActive()
        if (!isCurrentAttempt()) throw CancellationException("Superseded update download")
        val folder = File(appContext.cacheDir, UPDATE_FOLDER).apply { mkdirs() }
        val target = File(folder, "MobiXournal-${release.version}-$token.apk")
        // Only remove files strictly older than this attempt so a lagging coroutine cannot delete a newer retry.
        folder.listFiles()?.forEach { file ->
            if (file.name != target.name && isOlderAttemptApk(file.name, token)) {
                runCatching { file.delete() }
            }
        }
        val connection = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MobiXournal-Android/${BuildConfig.VERSION_NAME}")
        }
        registerAbort { connection.disconnect() }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) error("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            onProgress(0L, total)
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (!isCurrentAttempt()) throw CancellationException("Superseded update download")
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        onProgress(written, total)
                    }
                }
            }
        } catch (failed: Throwable) {
            runCatching { target.delete() }
            throw failed
        } finally {
            connection.disconnect()
        }
        return target
    }

    /**
     * Hand the APK to the system installer through the app's own provider.
     *
     * Android still asks the reader to allow installing from this app the first time (`REQUEST_INSTALL_PACKAGES`
     * in the manifest), which is the whole point: the upgrade is a prompt the person answers, not something
     * the app performs behind the page.
     */
    private fun launchSystemInstaller(appContext: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { appContext.startActivity(intent) }.isSuccess
    }
}
