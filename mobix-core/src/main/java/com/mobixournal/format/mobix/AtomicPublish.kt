package com.mobixournal.format.mobix

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Replace a document file in one step, and never leave a truncated one where a whole one was.
 *
 * This is the file half of the publish contract (`docs/document-session.md`): the bytes are written to a
 * staging file **in the destination's own folder**, the finished file is handed to [validate] — the
 * document that reopened, the digests that matched — and only then moved over the target. A write that
 * throws, a file that fails validation and a move the filesystem refuses all leave the target exactly as
 * it was, and remove the staging file.
 *
 * The target may be any name a save owns, including a portable copy (`notes.pmobix`): the suffix is not
 * consulted, because the container is recognised by its `mimetype`, never by its extension.
 *
 * What this does **not** cover is a destination that is not a file — a SAF `content://` stream cannot be
 * replaced atomically by contract, so the Android path verifies its copy and keeps a backup instead
 * (`docs/data-path.md`). The Windows lock-release retry belongs to the desktop's own replace.
 */
object AtomicPublish {

    /** A publish that could not be attempted, or whose bytes were refused, said in words to act on. */
    class Refused(message: String) : IllegalStateException(message)

    /** Sibling backup file path (`<name>.bak`) beside [target]. */
    fun backupFileFor(target: File): File = File(target.absoluteFile.parentFile, "${target.name}.bak")

    /**
     * Write [target] through [write], prove it with [validate], then replace [target] with it.
     *
     * [write] receives the staging file and returns whatever the caller needs from the write; it must
     * write the complete document there, not to [target]. [validate] runs only after the staging file is
     * non-empty, and throwing from it refuses the publish. When [backup] is non-null and [target] already
     * holds non-empty bytes, that previous file is copied to [backup] atomically before replacement.
     * Both [write] and [validate] run on the caller's thread.
     */
    fun <T> publish(
        target: File,
        validate: (File) -> Unit = {},
        backup: File? = null,
        mover: (File, File) -> Unit = ::move,
        write: (File) -> T,
    ): T {
        val folder = target.absoluteFile.parentFile
            ?: throw Refused("That destination has no folder to write into.")
        if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) {
            throw Refused("That destination's folder could not be created.")
        }
        val staged = File.createTempFile("mobix-", ".publishing", folder)
        try {
            val answer = write(staged)
            if (!staged.isFile || staged.length() == 0L) {
                throw Refused("The write produced no bytes, so the document was left untouched.")
            }
            validate(staged)
            commitStaged(staged, target, backup, mover)
            return answer
        } finally {
            // After a successful move the staging name is gone; after a refusal it is litter.
            staged.delete()
        }
    }

    /**
     * Move an already-validated [staged] file over [target], optionally saving the previous [target] to [backup] first.
     *
     * Throws [Refused] if [staged] is missing or empty. When [backup] is non-null and [target] already holds
     * non-empty bytes, [target] is copied into a sibling `.bak.publishing` file and moved over [backup] via
     * [mover] before [staged] replaces [target]. If capturing the backup fails, [target] and any previous
     * [backup] stay untouched.
     */
    fun commitStaged(
        staged: File,
        target: File,
        backup: File? = null,
        mover: (File, File) -> Unit = ::move,
    ) {
        if (!staged.isFile || staged.length() == 0L) {
            throw Refused("The staged file is missing or empty, so the document was left untouched.")
        }
        if (backup != null && target.isFile && target.length() > 0L) {
            val backupDir = backup.absoluteFile.parentFile
                ?: throw Refused("That backup destination has no folder to write into.")
            if (!backupDir.isDirectory && !backupDir.mkdirs() && !backupDir.isDirectory) {
                throw Refused("That backup folder could not be created.")
            }
            val backupTemp = File.createTempFile("mobix-", ".bak.publishing", backupDir)
            try {
                target.copyTo(backupTemp, overwrite = true)
                mover(backupTemp, backup)
            } finally {
                backupTemp.delete()
            }
        }
        mover(staged, target)
    }

    /**
     * Restore [target] from [backup] after running [validate] on [backup] first.
     *
     * Refuses missing, empty, or invalid backups without touching [target]. Copies [backup] through a
     * staging sibling so [backup] remains intact after the restore succeeds.
     */
    fun restore(
        backup: File,
        target: File,
        validate: (File) -> Unit = {},
        mover: (File, File) -> Unit = ::move,
    ) {
        if (!backup.isFile || backup.length() == 0L) {
            throw Refused("No backup file is available to restore.")
        }
        validate(backup)
        publish(target, validate = validate, backup = null, mover = mover) { staged ->
            backup.copyTo(staged, overwrite = true)
        }
    }

    /** One rename where the volume allows it, a plain replace where it does not. */
    private fun move(staged: File, target: File) {
        try {
            Files.move(
                staged.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
