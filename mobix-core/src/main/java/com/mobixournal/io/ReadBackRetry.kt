package com.mobixournal.io

/**
 * A short, bounded retry for the read-back a save performs after writing.
 *
 * Cloud providers and synchronised folders (Google Drive, OneDrive, a mounted share) do not always
 * serve a file back the instant its stream closes: a read can fail for a moment, or return the previous
 * bytes while the provider is still settling. A single failed read used to surface as a false
 * "could not read back" warning even though the write was fine, so the read is retried a few times with
 * a small linear delay before its answer is final. The delay is small on purpose: a save that really
 * failed must still report promptly.
 */
object ReadBackRetry {

    /** The first read plus three retries. */
    const val ATTEMPTS = 4

    /** The first wait; each later wait adds one more of these (80, 160, 240 ms). */
    const val FIRST_DELAY_MS = 80L

    /** The wait before retry number [attempt] (1-based): linear, so the whole retry stays short. */
    fun delayBefore(attempt: Int, firstDelayMs: Long = FIRST_DELAY_MS): Long = firstDelayMs * attempt

    /**
     * Run [attempt] until [done] accepts its answer or [attempts] runs out, and return the last answer.
     * [sleep] is the seam a test replaces, so the retry policy is checked without waiting.
     */
    fun <T> run(
        attempts: Int = ATTEMPTS,
        firstDelayMs: Long = FIRST_DELAY_MS,
        sleep: (Long) -> Unit = { Thread.sleep(it) },
        done: (T) -> Boolean,
        attempt: () -> T,
    ): T {
        var result = attempt()
        var used = 1
        while (!done(result) && used < attempts) {
            sleep(delayBefore(used, firstDelayMs))
            used++
            result = attempt()
        }
        return result
    }
}
