package com.mobixournal.io

import com.mobixournal.format.SaveFormat
import com.mobixournal.format.mobix.CompactionAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared compaction gating and message formatting tests for Android and Desktop parity. */
class CompactionAvailabilityTest {

    @Test
    fun enablesOnlySavedEditableMobix() {
        assertTrue(CompactionAvailability.canCompact(isReadOnly = false, unsaved = false, SaveFormat.MOBIX, "notes.mobix"))
        assertFalse(CompactionAvailability.canCompact(isReadOnly = true, unsaved = false, SaveFormat.MOBIX, "notes.mobix"))
        assertFalse(CompactionAvailability.canCompact(isReadOnly = false, unsaved = true, SaveFormat.MOBIX, "notes.mobix"))
        assertFalse(CompactionAvailability.canCompact(isReadOnly = false, unsaved = false, SaveFormat.ORIGINAL, "notes.xopp"))
        assertFalse(CompactionAvailability.canCompact(isReadOnly = false, unsaved = false, SaveFormat.ZIPPED, "notes.xopp"))
        assertFalse(CompactionAvailability.canCompact(isReadOnly = false, unsaved = false, SaveFormat.MOBIX, "hand.pmobix"))
    }

    @Test
    fun formatsBytesAndMessagesDeterministicallyInEnglish() {
        assertEquals("512 B", CompactionAvailability.formatBytes(512L))
        assertEquals("1.5 KB", CompactionAvailability.formatBytes(1536L))
        assertEquals("2.00 MB", CompactionAvailability.formatBytes(2L * 1024L * 1024L))
        assertEquals(
            "Compacted 2 unused asset(s), freed 1.5 KB.",
            CompactionAvailability.compactedMessage(2, 1536L),
        )
    }
}
