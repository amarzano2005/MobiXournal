package com.mobixournal.desktop

import com.mobixournal.desktop.ink.TabletEventLog
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TabletEventLogTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `appends timestamped event lines and rotates at max size`() {
        val logFile = File(temp.root, "logs/tablet-events.log")
        val log = TabletEventLog(logFile, maxBytes = 60L)

        log.append("first event payload that is intentionally long enough")
        assertTrue(logFile.exists())
        val firstContent = logFile.readText()
        assertTrue(firstContent.contains("first event payload"))

        log.append("second event payload triggers rotation into prev file")
        val backup = File(logFile.parentFile, "tablet-events.log.prev")
        assertTrue(backup.exists())
        assertTrue(backup.readText().contains("first event payload"))
        assertFalse(logFile.readText().contains("first event payload"))
        assertTrue(logFile.readText().contains("second event payload"))
    }
}
