package com.mobixournal.format.mobix

import com.mobixournal.format.SaveFormat
import com.mobixournal.portability.PortableCopy
import java.util.Locale

/** Shared eligibility rule and byte formatting for explicit orphan-asset compaction in both shells. */
object CompactionAvailability {

    const val ACTION_LABEL = "Compact unused assets"
    const val UNSAVED_REFUSAL = "Save your changes before compacting unused assets."
    const val NO_OP_MESSAGE = "No unused assets to remove."

    /** Enabled only for a saved, editable `.mobix` document (never read-only, unsaved, `.xopp`, or `.pmobix`). */
    fun canCompact(
        isReadOnly: Boolean,
        unsaved: Boolean,
        format: SaveFormat,
        name: String,
    ): Boolean = !isReadOnly && !unsaved && format == SaveFormat.MOBIX && !PortableCopy.isPortableCopy(name)

    /** User-facing summary when [removedCount] orphan assets freed [bytesReclaimed] bytes. */
    fun compactedMessage(removedCount: Int, bytesReclaimed: Long): String =
        "Compacted $removedCount unused asset(s), freed ${formatBytes(bytesReclaimed)}."

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> "${String.format(Locale.US, "%.1f", safe / 1024.0)} KB"
            else -> "${String.format(Locale.US, "%.2f", safe / (1024.0 * 1024.0))} MB"
        }
    }
}
