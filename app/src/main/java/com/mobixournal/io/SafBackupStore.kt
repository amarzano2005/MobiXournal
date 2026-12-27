package com.mobixournal.io

import com.mobixournal.format.FileKind
import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.MobixContainer
import com.mobixournal.format.mobix.MobixPublishValidation
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * App-private pre-write recovery backups for SAF `content://` documents.
 *
 * A SAF output stream opened with `"wt"` truncates the destination in place, so a failed or mismatched
 * write can destroy the previous notebook. This store streams the existing remote bytes into an
 * app-private `<sha256>.bak` file atomically before the write, keeps at most [MAX_BACKUPS] entries,
 * and validates any candidate backup before handing it to `stageOut`.
 */
class SafBackupStore(private val dir: File) {

    /**
     * Atomically capture the existing bytes for [uriKey] from [openExisting].
     *
     * Returns `null` without throwing when the target is new, empty, or unreadable, so backup capture
     * never blocks a save. Prunes oldest `.bak` files beyond [MAX_BACKUPS] after a successful write.
     */
    fun capture(uriKey: String, openExisting: () -> InputStream?): File? {
        val target = fileFor(uriKey)
        val captured = runCatching {
            val stream = openExisting() ?: return null
            stream.use { input ->
                AtomicPublish.publish(target) { staged ->
                    staged.outputStream().use { out -> input.copyTo(out) }
                }
            }
            target.setLastModified(System.currentTimeMillis())
            target
        }.getOrNull() ?: return null
        pruneOldest()
        return captured
    }

    /** The non-empty recovery backup for [uriKey], or `null` if none exists. */
    fun backupFor(uriKey: String): File? =
        fileFor(uriKey).takeIf { it.isFile && it.length() > 0L }

    /**
     * Validate the recovery backup for [uriKey] and push it through [stageOut].
     *
     * Throws [AtomicPublish.Refused] or [MobixPublishValidation.Invalid] before calling [stageOut]
     * when the backup is missing, corrupt, read-only, or in an unsupported format.
     */
    fun restoreTo(
        uriKey: String,
        appVersion: String,
        stageOut: (File) -> ReadBack,
    ): ReadBack {
        val backup = backupFor(uriKey)
            ?: throw AtomicPublish.Refused("No recovery backup is available for this document.")
        validateBackup(backup, appVersion)
        return stageOut(backup)
    }

    internal fun fileFor(uriKey: String): File = File(dir, "${sha256Hex(uriKey)}.bak")

    private fun validateBackup(backup: File, appVersion: String) {
        val kind = BufferedInputStream(backup.inputStream()).use(FileKind::sniff)
        when (kind) {
            FileKind.ZIP -> {
                val isMobix = runCatching { backup.inputStream().use(MobixContainer::isMobix) }
                    .getOrDefault(false)
                if (isMobix) {
                    MobixPublishValidation.validate(backup, appVersion)
                }
            }
            FileKind.GZIP, FileKind.XML -> Unit
            else -> throw AtomicPublish.Refused("The recovery backup is not a supported notebook format.")
        }
    }

    private fun pruneOldest() {
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".bak") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_BACKUPS).forEach { it.delete() }
    }

    companion object {
        const val MAX_BACKUPS = 32
        const val DIR_NAME = "saf-backups"

        internal fun sha256Hex(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
