package com.mobixournal.desktop.io

import com.mobixournal.format.mobix.CanvasMode
import com.mobixournal.format.mobix.MobixConflictDetector
import com.mobixournal.format.mobix.MobixDocument
import com.mobixournal.format.mobix.MobixEntrySource
import com.mobixournal.format.mobix.MobixMergeEngine
import com.mobixournal.format.mobix.MobixMergeNotice
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Checks for Syncthing/Nextcloud conflict sibling `.mobix` files beside an opened document,
 * merges them with [MobixMergeEngine], archives the merged sibling under `.mobix-conflicts/`,
 * and returns the merged document with a shared English status notice.
 */
internal object DesktopConflictMerge {

    private const val ARCHIVE_DIR = ".mobix-conflicts"

    data class MergeOutcome(val document: MobixDocument, val note: String)

    /** Merge the first readable paginated conflict sibling beside [file] into [local], or null. */
    fun mergeIfConflictExists(file: File, local: MobixDocument): MergeOutcome? {
        if (local.manifest.canvasMode != CanvasMode.PAGINATED) return null
        val dir = file.absoluteFile.parentFile ?: return null
        val siblings = dir.list()?.toList().orEmpty()
        val match = MobixConflictDetector.findConflictSiblings(file.name, siblings).firstOrNull() ?: return null
        val conflictFile = File(dir, match)
        if (!conflictFile.isFile) return null
        val remote = runCatching {
            MobixEntrySource.fromFile(conflictFile).use { MobixDocument.open(it) }
        }.getOrNull() ?: return null
        if (remote.manifest.canvasMode != CanvasMode.PAGINATED) return null
        val result = MobixMergeEngine.merge(local = local, remote = remote)
        val note = MobixMergeNotice.format(result) ?: return null
        archive(conflictFile, dir)
        return MergeOutcome(result.mergedDocument, note)
    }

    private fun archive(conflictFile: File, parentDir: File) {
        val archiveDir = File(parentDir, ARCHIVE_DIR)
        runCatching {
            archiveDir.mkdirs()
            val candidate = File(archiveDir, conflictFile.name)
            val destination = if (!candidate.exists()) {
                candidate
            } else {
                File(archiveDir, "${System.currentTimeMillis()}-${conflictFile.name}")
            }
            try {
                Files.move(conflictFile.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                conflictFile.copyTo(destination, overwrite = true)
                conflictFile.delete()
            }
        }
    }
}
