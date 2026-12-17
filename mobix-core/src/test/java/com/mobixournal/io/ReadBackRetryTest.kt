package com.mobixournal.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The short retry a save's read-back uses: a transient provider answer is retried a few times before
 * it is final, and a good answer is never delayed or repeated (`docs/data-path.md`).
 */
class ReadBackRetryTest {

    @Test
    fun aGoodAnswerIsReturnedWithoutSleepingOrRetrying() {
        val waits = ArrayList<Long>()
        var calls = 0
        val answer = ReadBackRetry.run(sleep = { waits.add(it) }, done = { it == "ok" }) {
            calls++
            "ok"
        }
        assertEquals("ok", answer)
        assertEquals("one read", 1, calls)
        assertTrue("and no wait", waits.isEmpty())
    }

    @Test
    fun aTransientFailureIsRetriedUntilTheAnswerIsGood() {
        val waits = ArrayList<Long>()
        val answers = ArrayDeque(listOf("unreadable", "different", "ok"))
        var calls = 0
        val answer = ReadBackRetry.run(sleep = { waits.add(it) }, done = { it == "ok" }) {
            calls++
            answers.removeFirst()
        }
        assertEquals("the retried read wins", "ok", answer)
        assertEquals("three reads", 3, calls)
        assertEquals("with the short linear waits", listOf(80L, 160L), waits)
    }

    @Test
    fun aFailureThatNeverClearsStopsAtTheBoundedAttempts() {
        val waits = ArrayList<Long>()
        var calls = 0
        val answer = ReadBackRetry.run(sleep = { waits.add(it) }, done = { it == "ok" }) {
            calls++
            "different"
        }
        assertEquals("the last real answer stands", "different", answer)
        assertEquals("the first read plus three retries", ReadBackRetry.ATTEMPTS, calls)
        assertEquals("and the waits stay short", listOf(80L, 160L, 240L), waits)
    }
}
