package com.mobixournal.update

import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * JVM regression tests for [AppUpdateSession] concurrency, context lifetime, main-thread state
 * publication, evicted-APK recovery, and attempt-numbered cleanup.
 */
class AppUpdateSessionTest {

    private val mainThreadRef = AtomicReference<Thread>()
    private val mainExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "test-main").also { mainThreadRef.set(it) }
    }
    private val ioExecutor = Executors.newFixedThreadPool(4) { r -> Thread(r, "test-io") }
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val ioDispatcher = ioExecutor.asCoroutineDispatcher()
    private val tempDir: File = Files.createTempDirectory("app-update-session-test").toFile()

    private val sampleRelease = UpdateRelease(
        version = "2.8.0",
        tag = "v2.8.0",
        notesUrl = "https://example.invalid/releases/v2.8.0",
        downloadUrl = "https://example.invalid/MobiXournal-2.8.0.apk",
        assetName = "MobiXournal-2.8.0.apk",
        sizeBytes = 100L,
    )

    private val appContext: Context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
    }

    private val activityContext: Context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = appContext
    }

    private val openSessions = mutableListOf<AppUpdateSession>()

    @After
    fun tearDown() {
        openSessions.forEach { it.close() }
        openSessions.clear()
        ioExecutor.shutdownNow()
        mainExecutor.shutdownNow()
        tempDir.deleteRecursively()
    }

    private fun track(session: AppUpdateSession): AppUpdateSession {
        openSessions += session
        return session
    }

    private fun runOnMain(block: () -> Unit) {
        mainExecutor.submit(block).get(5, TimeUnit.SECONDS)
    }

    private fun awaitLatch(latch: CountDownLatch, label: String) {
        assertTrue("timed out waiting for $label", latch.await(5, TimeUnit.SECONDS))
    }

    private fun makeFile(name: String, content: String = "apk"): File =
        File(tempDir, name).apply { writeText(content) }

    @Test
    fun `cancel and retry ignores failing stale attempt and fires its abort hook`() {
        val attempt1Started = CountDownLatch(1)
        val attempt1AbortFired = AtomicBoolean(false)
        val attempt1CanFail = CountDownLatch(1)
        val attempt1Finished = CountDownLatch(1)
        val attempt2CanFinish = CountDownLatch(1)
        val attempt2Finished = CountDownLatch(1)
        val callCount = AtomicInteger(0)
        val apk2 = makeFile("MobiXournal-2.8.0-2.apk")

        val session = track(
            AppUpdateSession(
                ioDispatcher = ioDispatcher,
                mainDispatcher = mainDispatcher,
                enabled = { true },
                fetchLatest = { sampleRelease },
                readSkipped = { null },
                writeSkipped = { _, _ -> },
                downloadApk = { _, _, token, _, registerAbort, onProgress ->
                    val call = callCount.incrementAndGet()
                    if (call == 1) {
                        registerAbort { attempt1AbortFired.set(true) }
                        onProgress(10L, 100L)
                        attempt1Started.countDown()
                        attempt1CanFail.await(5, TimeUnit.SECONDS)
                        try {
                            throw IOException("socket reset after cancel")
                        } finally {
                            attempt1Finished.countDown()
                        }
                    } else {
                        assertEquals(3, token) // cancelDownload() incremented attempt to 2 to fence attempt 1
                        onProgress(50L, 100L)
                        attempt2CanFinish.await(5, TimeUnit.SECONDS)
                        onProgress(100L, 100L)
                        attempt2Finished.countDown()
                        apk2
                    }
                },
                launchInstaller = { _, _ -> true },
                clockMs = { 0L },
            ),
        )

        runOnMain { session.check(activityContext, fromLaunch = false) }
        waitUntil { session.phase == UpdatePhase.AVAILABLE }

        runOnMain { session.updateNow(activityContext) }
        awaitLatch(attempt1Started, "attempt 1 started")

        runOnMain {
            session.cancelDownload()
            assertEquals(UpdatePhase.AVAILABLE, session.phase)
            session.updateNow(activityContext)
        }
        waitUntil { callCount.get() == 2 && session.phase == UpdatePhase.DOWNLOADING }

        attempt1CanFail.countDown()
        awaitLatch(attempt1Finished, "attempt 1 finished")
        waitUntil { attempt1AbortFired.get() }
        Thread.sleep(50)

        assertTrue("expected abort hook to fire for cancelled attempt 1", attempt1AbortFired.get())
        assertEquals(UpdatePhase.DOWNLOADING, session.phase)
        assertNull(session.failure)

        attempt2CanFinish.countDown()
        awaitLatch(attempt2Finished, "attempt 2 finished")
        waitUntil { session.phase == UpdatePhase.READY }

        assertEquals(apk2, session.downloadedFile)
        assertNull(session.failure)
        assertEquals(1f, session.progress, 0.001f)
    }

    @Test
    fun `cancel and retry deletes late file returned by stale attempt`() {
        val attempt1Started = CountDownLatch(1)
        val attempt1CanReturn = CountDownLatch(1)
        val attempt2Started = CountDownLatch(1)
        val attempt2CanFinish = CountDownLatch(1)
        val callCount = AtomicInteger(0)
        val apk1 = makeFile("MobiXournal-2.8.0-1.apk", "stale")
        val apk2 = makeFile("MobiXournal-2.8.0-2.apk", "fresh")

        val session = track(
            AppUpdateSession(
                ioDispatcher = ioDispatcher,
                mainDispatcher = mainDispatcher,
                enabled = { true },
                fetchLatest = { sampleRelease },
                readSkipped = { null },
                writeSkipped = { _, _ -> },
                downloadApk = { _, _, _, _, _, _ ->
                    if (callCount.incrementAndGet() == 1) {
                        attempt1Started.countDown()
                        attempt1CanReturn.await(5, TimeUnit.SECONDS)
                        apk1
                    } else {
                        attempt2Started.countDown()
                        attempt2CanFinish.await(5, TimeUnit.SECONDS)
                        apk2
                    }
                },
                launchInstaller = { _, _ -> true },
            ),
        )

        runOnMain { session.check(activityContext, fromLaunch = false) }
        waitUntil { session.phase == UpdatePhase.AVAILABLE }

        runOnMain { session.updateNow(activityContext) }
        awaitLatch(attempt1Started, "attempt 1 started")

        runOnMain {
            session.cancelDownload()
            session.updateNow(activityContext)
        }
        awaitLatch(attempt2Started, "attempt 2 started")

        attempt1CanReturn.countDown()
        waitUntil { !apk1.exists() }
        assertEquals(UpdatePhase.DOWNLOADING, session.phase)
        assertNull(session.downloadedFile)

        attempt2CanFinish.countDown()
        waitUntil { session.phase == UpdatePhase.READY }
        assertTrue(apk2.exists())
        assertEquals(apk2, session.downloadedFile)
    }

    @Test
    fun `all callbacks receive applicationContext instead of activity context`() {
        val seenReadSkipped = AtomicReference<Context>()
        val seenDownload = AtomicReference<Context>()
        val seenInstall = AtomicReference<Context>()
        val seenWriteSkipped = AtomicReference<Context>()
        val apk = makeFile("MobiXournal-2.8.0-1.apk")

        val session = track(
            AppUpdateSession(
                ioDispatcher = ioDispatcher,
                mainDispatcher = mainDispatcher,
                enabled = { true },
                fetchLatest = { sampleRelease },
                readSkipped = { ctx ->
                    seenReadSkipped.set(ctx)
                    null
                },
                writeSkipped = { ctx, _ -> seenWriteSkipped.set(ctx) },
                downloadApk = { ctx, _, _, _, _, _ ->
                    seenDownload.set(ctx)
                    apk
                },
                launchInstaller = { ctx, _ ->
                    seenInstall.set(ctx)
                    true
                },
            ),
        )

        runOnMain { session.check(activityContext, fromLaunch = false) }
        waitUntil { session.phase == UpdatePhase.AVAILABLE }
        assertSame(appContext, seenReadSkipped.get())

        runOnMain { session.updateNow(activityContext) }
        waitUntil { session.phase == UpdatePhase.READY }
        assertSame(appContext, seenDownload.get())
        assertSame(appContext, seenInstall.get())

        seenInstall.set(null)
        runOnMain { session.installNow(activityContext) }
        assertSame(appContext, seenInstall.get())

        runOnMain { session.skipThisVersion(activityContext) }
        assertSame(appContext, seenWriteSkipped.get())
    }

    @Test
    fun `installer runs on main thread and state transitions remain consistent`() {
        val installThread = AtomicReference<Thread>()
        val apk = makeFile("MobiXournal-2.8.0-1.apk")
        val shouldFailDownload = AtomicBoolean(false)

        val session = track(
            AppUpdateSession(
                ioDispatcher = ioDispatcher,
                mainDispatcher = mainDispatcher,
                enabled = { true },
                fetchLatest = { sampleRelease },
                readSkipped = { null },
                writeSkipped = { _, _ -> },
                downloadApk = { _, _, _, _, _, _ ->
                    if (shouldFailDownload.get()) throw IOException("network error")
                    apk
                },
                launchInstaller = { _, _ ->
                    installThread.set(Thread.currentThread())
                    true
                },
            ),
        )

        runOnMain { session.check(activityContext, fromLaunch = false) }
        waitUntil { session.phase == UpdatePhase.AVAILABLE }

        runOnMain { session.updateNow(activityContext) }
        waitUntil { session.phase == UpdatePhase.READY }
        assertSame(mainThreadRef.get(), installThread.get())
        assertTrue(session.downloadedFile?.isFile == true)

        shouldFailDownload.set(true)
        runOnMain { session.updateNow(activityContext) }
        waitUntil { session.phase == UpdatePhase.FAILED }
        assertEquals(UpdateFailure.DOWNLOAD, session.failure)
    }

    @Test
    fun `evicted cached apk reconciles cleanly and installNow never invokes installer`() {
        val installCalls = AtomicInteger(0)
        val allowInstall = AtomicBoolean(true)
        val apk = makeFile("MobiXournal-2.8.0-1.apk")

        val session = track(
            AppUpdateSession(
                ioDispatcher = ioDispatcher,
                mainDispatcher = mainDispatcher,
                enabled = { true },
                fetchLatest = { sampleRelease },
                readSkipped = { null },
                writeSkipped = { _, _ -> },
                downloadApk = { _, _, _, _, _, _ -> apk },
                launchInstaller = { _, _ ->
                    installCalls.incrementAndGet()
                    allowInstall.get()
                },
            ),
        )

        runOnMain { session.check(activityContext, fromLaunch = false) }
        waitUntil { session.phase == UpdatePhase.AVAILABLE }

        runOnMain { session.updateNow(activityContext) }
        waitUntil { session.phase == UpdatePhase.READY }
        assertTrue(session.hasDownloadedApk())
        assertEquals(1, installCalls.get())

        assertTrue(apk.delete())
        assertFalse(session.hasDownloadedApk())

        runOnMain { session.reconcileDownloadedFile() }
        assertNull(session.downloadedFile)
        assertEquals(UpdatePhase.AVAILABLE, session.phase)
        assertNull(session.failure)

        // Recreate APK, fail install, then evict and verify reconcile resets INSTALL failure to DOWNLOAD.
        apk.writeText("apk")
        allowInstall.set(false)
        runOnMain { session.updateNow(activityContext) }
        waitUntil { session.phase == UpdatePhase.FAILED && session.failure == UpdateFailure.INSTALL }
        assertEquals(2, installCalls.get())

        assertTrue(apk.delete())
        runOnMain { session.reconcileDownloadedFile() }
        assertNull(session.downloadedFile)
        assertEquals(UpdatePhase.FAILED, session.phase)
        assertEquals(UpdateFailure.DOWNLOAD, session.failure)

        // Direct installNow on an evicted file must not call the installer.
        apk.writeText("apk")
        allowInstall.set(false)
        runOnMain { session.updateNow(activityContext) }
        waitUntil { session.phase == UpdatePhase.FAILED && session.failure == UpdateFailure.INSTALL }
        assertEquals(3, installCalls.get())
        assertTrue(apk.delete())

        runOnMain { session.installNow(activityContext) }
        assertEquals(3, installCalls.get())
        assertNull(session.downloadedFile)
        assertEquals(UpdatePhase.FAILED, session.phase)
        assertEquals(UpdateFailure.DOWNLOAD, session.failure)
    }

    @Test
    fun `isOlderAttemptApk deletes unnumbered and older files while keeping current and newer`() {
        assertTrue(isOlderAttemptApk("MobiXournal-2.8.0.apk", currentToken = 3))
        assertTrue(isOlderAttemptApk("MobiXournal-2.8.0-1.apk", currentToken = 3))
        assertTrue(isOlderAttemptApk("MobiXournal-2.8.0-2.apk", currentToken = 3))
        assertFalse(isOlderAttemptApk("MobiXournal-2.8.0-3.apk", currentToken = 3))
        assertFalse(isOlderAttemptApk("MobiXournal-2.8.0-4.apk", currentToken = 3))
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) = runBlocking {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return@runBlocking
            Thread.sleep(10)
        }
        assertTrue("timed out waiting for condition", predicate())
    }
}
