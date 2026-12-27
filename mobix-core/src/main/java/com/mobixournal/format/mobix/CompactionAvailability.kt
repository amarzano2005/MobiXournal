package com.mobixournal.format.mobix

import com.mobixournal.format.SaveFormat
import com.mobixournal.portability.PortableCopy
import java.io.File
import java.util.Locale

/** Summary of safely removable orphan assets discovered in a `.mobix` archive without modifying it. */
data class CompactionOffer(
    val removableCount: Int,
    val bytesToReclaim: Long,
) {
    init {
        require(removableCount > 0) { "CompactionOffer requires at least one removable item." }
    }
}

/** Shared eligibility rules, advisory probing, and user-facing copy for orphan-asset cleanup in both shells. */
object CompactionAvailability {

    const val ACTION_LABEL = "Free up space"
    const val UNSAVED_REFUSAL = "Save your changes before freeing up space."
    const val NO_OP_MESSAGE = "This file is already optimized."

    /** True for editable `.mobix` documents (excludes read-only, `.xopp`, and `.pmobix` exports). */
    fun isEligibleDocument(
        isReadOnly: Boolean,
        format: SaveFormat,
        name: String,
    ): Boolean = !isReadOnly && format == SaveFormat.MOBIX && !PortableCopy.isPortableCopy(name)

    /** Enabled for direct in-place compaction only when saved, clean, editable, and `.mobix`. */
    fun canCompact(
        isReadOnly: Boolean,
        unsaved: Boolean,
        format: SaveFormat,
        name: String,
    ): Boolean = isEligibleDocument(isReadOnly, format, name) && !unsaved

    /** Proactive visibility gate: shown only on backed, editable `.mobix` files with removable orphans. */
    fun shouldShowAction(
        isReadOnly: Boolean,
        format: SaveFormat,
        name: String,
        hasBackedFile: Boolean,
        offer: CompactionOffer?,
    ): Boolean = hasBackedFile && isEligibleDocument(isReadOnly, format, name) && offer != null && offer.removableCount > 0

    /** Menu item label showing the reclaimable space inline (used on Desktop menus). */
    fun menuLabel(bytesReclaimed: Long): String = "$ACTION_LABEL (${formatBytes(bytesReclaimed)})"

    /** Confirmation dialog title shared by both shells. */
    fun confirmTitle(): String = "Free up space?"

    /** Confirmation dialog body explaining exact savings and backup safety. */
    fun confirmBody(removedCount: Int, bytesReclaimed: Long, willSaveFirst: Boolean): String {
        val items = "$removedCount unused ${itemWord(removedCount)}"
        val freed = formatBytes(bytesReclaimed)
        return if (willSaveFirst) {
            "Save your changes and remove $items to free $freed? A backup is kept."
        } else {
            "Remove $items to free $freed? A backup is kept."
        }
    }

    /** Primary button label inside the confirmation dialog. */
    fun confirmButtonLabel(willSaveFirst: Boolean): String =
        if (willSaveFirst) "Save & free up space" else ACTION_LABEL

    /** User-facing summary after [removedCount] orphan assets freed [bytesReclaimed] bytes. */
    fun compactedMessage(removedCount: Int, bytesReclaimed: Long): String =
        "Removed $removedCount unused ${itemWord(removedCount)}, freed ${formatBytes(bytesReclaimed)}."

    /**
     * Inspect [file] conservatively and return a [CompactionOffer] if orphan assets can be removed.
     *
     * Advisory only: returns null when the archive is clean, ineligible, missing, or unreadable.
     */
    fun probeFile(file: File, appVersion: String): CompactionOffer? {
        if (!file.isFile || PortableCopy.isPortableCopy(file.name)) return null
        return runCatching {
            MobixEntrySource.fromFile(file).use { source ->
                val plan = MobixCompaction.plan(source, appVersion)
                if (plan.removableAssets.isEmpty()) {
                    null
                } else {
                    CompactionOffer(
                        removableCount = plan.removableAssets.size,
                        bytesToReclaim = plan.bytesToReclaim.coerceAtLeast(0L),
                    )
                }
            }
        }.getOrNull()
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> "${String.format(Locale.US, "%.1f", safe / 1024.0)} KB"
            else -> "${String.format(Locale.US, "%.2f", safe / (1024.0 * 1024.0))} MB"
        }
    }

    private fun itemWord(count: Int): String = if (count == 1) "item" else "items"
}
