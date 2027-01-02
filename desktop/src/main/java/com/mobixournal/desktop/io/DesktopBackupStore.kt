package com.mobixournal.desktop.io

import com.mobixournal.desktop.settings.DesktopHome
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * App-private pre-write backup store for desktop document overwrites.
 *
 * Mirrors Android's `SafBackupStore`: backups live under `DesktopHome.dir()/backups/<sha256>.bak`
 * instead of beside user notebooks, keeping document folders and cloud-synced directories clean
 * while retaining at most [MAX_BACKUPS] newest recovery snapshots.
 */
internal object DesktopBackupStore {
    const val MAX_BACKUPS = 32
    const val DIR_NAME = "backups"

    fun defaultDir(): File = File(DesktopHome.dir(), DIR_NAME)

    fun canonicalKey(target: File): String {
        val path = runCatching { target.canonicalFile.path }.getOrElse { target.absoluteFile.path }
        return if (File.separatorChar == '\\') path.lowercase(Locale.ROOT) else path
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun fileFor(target: File, dir: File = defaultDir()): File =
        File(dir, "${sha256Hex(canonicalKey(target))}.bak")

    fun backupFor(target: File, dir: File = defaultDir()): File? =
        fileFor(target, dir).takeIf { it.isFile && it.length() > 0L }

    fun touchAndPrune(backup: File, dir: File = backup.parentFile ?: defaultDir()) {
        if (backup.isFile && backup.length() > 0L) {
            backup.setLastModified(System.currentTimeMillis())
        }
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".bak") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_BACKUPS).forEach { it.delete() }
    }
}
