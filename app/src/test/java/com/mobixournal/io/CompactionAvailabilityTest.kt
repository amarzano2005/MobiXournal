package com.mobixournal.io

import com.mobixournal.format.SaveFormat
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.CompactionOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shared compaction gating, proactive visibility, and copy tests for Android and Desktop parity. */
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
    fun showsActionOnlyForBackedEditableMobixWithOffer() {
        val offer = CompactionOffer(removableCount = 2, bytesToReclaim = 1536L)
        assertTrue(CompactionAvailability.shouldShowAction(isReadOnly = false, SaveFormat.MOBIX, "notes.mobix", hasBackedFile = true, offer = offer))
        assertFalse(CompactionAvailability.shouldShowAction(isReadOnly = false, SaveFormat.MOBIX, "notes.mobix", hasBackedFile = true, offer = null))
        assertFalse(CompactionAvailability.shouldShowAction(isReadOnly = false, SaveFormat.MOBIX, "notes.mobix", hasBackedFile = false, offer = offer))
        assertFalse(CompactionAvailability.shouldShowAction(isReadOnly = true, SaveFormat.MOBIX, "notes.mobix", hasBackedFile = true, offer = offer))
        assertFalse(CompactionAvailability.shouldShowAction(isReadOnly = false, SaveFormat.ORIGINAL, "notes.xopp", hasBackedFile = true, offer = offer))
        assertFalse(CompactionAvailability.shouldShowAction(isReadOnly = false, SaveFormat.MOBIX, "hand.pmobix", hasBackedFile = true, offer = offer))
    }

    @Test
    fun formatsBytesAndFriendlyCopyDeterministicallyInEnglish() {
        assertEquals("512 B", CompactionAvailability.formatBytes(512L))
        assertEquals("1.5 KB", CompactionAvailability.formatBytes(1536L))
        assertEquals("2.00 MB", CompactionAvailability.formatBytes(2L * 1024L * 1024L))
        assertEquals("Free up space", CompactionAvailability.ACTION_LABEL)
        assertEquals("Free up space (1.5 KB)", CompactionAvailability.menuLabel(1536L))
        assertEquals(
            "Removed 1 unused item, freed 512 B.",
            CompactionAvailability.compactedMessage(1, 512L),
        )
        assertEquals(
            "Removed 2 unused items, freed 1.5 KB.",
            CompactionAvailability.compactedMessage(2, 1536L),
        )
        assertEquals(
            "Remove 2 unused items to free 1.5 KB? A backup is kept.",
            CompactionAvailability.confirmBody(2, 1536L, willSaveFirst = false),
        )
        assertEquals(
            "Save your changes and remove 1 unused item to free 512 B? A backup is kept.",
            CompactionAvailability.confirmBody(1, 512L, willSaveFirst = true),
        )
        assertEquals("Free up space", CompactionAvailability.confirmButtonLabel(willSaveFirst = false))
        assertEquals("Save & free up space", CompactionAvailability.confirmButtonLabel(willSaveFirst = true))
    }
}
