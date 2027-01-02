package com.mobixournal.desktop.io
import com.mobixournal.desktop.audio.DesktopAudioStore
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.sheet.number
import com.mobixournal.desktop.shell.DesktopTab

import com.mobixournal.format.FileKind
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.MobixContainer
import com.mobixournal.format.mobix.MobixFormat
import com.mobixournal.format.mobix.MobixPublishValidation
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.io.DocumentEncoder
import com.mobixournal.render.ATTACH_DOMAIN
import com.mobixournal.render.Uncompilable
import java.io.BufferedInputStream
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Saving from the window — the write half of `desktop-save-and-save-as-through-the-core-encoder`.
 *
 * The bytes are the **core's** ([DocumentEncoder]): the three format arms, the `.xopp` synthesis and
 * the `.mobix` repack are one implementation, shared with the tablet. What lives here is what a
 * desktop save adds on top of it: which container a document is written as, and the atomic replace —
 * a file on a PC is written through a temp file in the same folder and moved over the original, so a
 * crash mid-write cannot leave a truncated notebook where a whole one was.
 *
 * The **sticky format** is `docs/data-path.md`'s rule and applies to both shells: a document opened as
 * a `.mobix` writes a `.mobix`, one opened as a gzip `.xopp` writes that, and one opened as a ZIP
 * package writes a package. Save As is the only place the format changes.
 */
object DesktopSaves {

    /**
     * This build's version, written into a `.mobix` as its `minAppVersion` — the version that must be
     * present to open the file safely (`docs/mobix-schema-spec.md`).
     *
     * The app reads its own from `BuildConfig`; the window has no such field, so the number lives here
     * and `DesktopSaveTest` fails the build when it drifts from `app/build.gradle.kts`'s `versionName`.
     */
    const val APP_VERSION = "2.7.3"

    /** The container a save writes for a document opened as [this]. */
    fun formatOf(container: DesktopContainer): SaveFormat = when (container) {
        DesktopContainer.XOPP_GZIP -> SaveFormat.ORIGINAL
        DesktopContainer.XOPP_ZIP -> SaveFormat.ZIPPED
        DesktopContainer.MOBIX -> SaveFormat.MOBIX
    }

    /**
     * The container Save As writes for a destination named [name], coming from a document opened as
     * [from]: the **name the user gave it** decides, which is the one place the sticky format changes
     * (`docs/data-path.md`). A name with no recognised suffix keeps the document's own container, so a
     * typo types nothing away.
     */
    fun formatFor(name: String, from: DesktopContainer): SaveFormat = when {
        name.endsWith(MobixFormat.EXTENSION, ignoreCase = true) -> SaveFormat.MOBIX
        name.endsWith(".xopp", ignoreCase = true) -> when (from) {
            // A packaged `.xopp` stays a package when it is written to another `.xopp`; a native
            // document, or a gzip one, gets the gzip form desktop Xournal++ reads everywhere.
            DesktopContainer.XOPP_ZIP -> SaveFormat.ZIPPED
            else -> SaveFormat.ORIGINAL
        }
        else -> formatOf(from)
    }

    /**
     * Write [document] as [format] into [target], atomically, and answer what a `.xopp` could not draw.
     *
     * A destination the window cannot write faithfully is **refused before anything is written**, with
     * a sentence rather than a broken file: a packaged `.xopp` carries its backgrounds *inside* the
     * package, and this window has no image or PDF store to bundle them from, so re-writing one that
     * has attachments would emit references to entries it does not write.
     *
     * This writes to a destination the document is **not** open on. Saving a document over its own file
     * has one more step on Windows — the open archive has to be released before the move — which is
     * [DesktopTab.saveBack]'s job, not this one's.
     */
    fun save(
        document: DesktopDocument,
        target: File,
        format: SaveFormat = formatOf(document.container),
        /** The PDF a page sits on, when its bytes are a file — see [DesktopDocument.pdfSource]. */
        pdf: File? = document.pdfSource(),
    ): List<Uncompilable> = stage(document, target, format, pdf).use { staged ->
        staged.commit()
        // A save can rewrite the PDF a reference names (a bundled copy carried into the file), and the
        // text/outline indexes are keyed by the bytes they were read from: drop them, and the next open
        // re-extracts instead of answering with the old PDF's words.
        DesktopPdfIndexCache.forgetAll()
        staged.uncompiled
    }

    /** A save that has produced its bytes but has not replaced the destination yet. */
    class Staged internal constructor(
        val temp: File,
        val target: File,
        val uncompiled: List<Uncompilable>,
    ) : AutoCloseable {

        /** Move the staged file over [target] — keeping a private backup of any previous file. */
        fun commit(mover: (File, File) -> Unit = DesktopSaves::replace) {
            val backup = DesktopBackupStore.fileFor(target)
            AtomicPublish.commitStaged(temp, target, backup, mover)
            DesktopBackupStore.touchAndPrune(backup)
        }

        /** Drop the staged file. After a commit there is nothing left to drop. */
        override fun close() {
            temp.delete()
        }
    }

    /** Write [document] into a temp file beside [target], without touching [target]. */
    fun stage(
        document: DesktopDocument,
        target: File,
        format: SaveFormat = formatOf(document.container),
        /**
         * The PDF a page sits on, when its bytes are a file of their own: a `.mobix` bundles it and a
         * zipped `.xopp` attaches it, while a plain `.xopp` keeps the path (made relative to the target
         * when the two share a folder). Defaulted, because the answer is the document's own.
         */
        pdf: File? = document.pdfSource(),
        /**
         * Where the recordings a stroke's `fn` names are found — the window's store. Passed to the
         * encoder so a `.mobix` **bundles** them instead of writing page references to entries it does
         * not carry: that omission is what used to delete a document's audio on a PC edit.
         */
        audio: DesktopAudioStore = document.audioStore,
    ): Staged {
        // A plain `.xopp` names its background PDF by **path**, and the join that produced it wrote the
        // file into scratch: publishing it first is what makes the saved document still resolve after
        // the temp folder is swept. The other two containers carry the bytes, so there is nothing to
        // publish — and a PDF the reader picked is never moved.
        val linked = if (format == SaveFormat.ORIGINAL) {
            DesktopPdfSources.durable(document.model, pdf)
        } else {
            DesktopPdfSources.Linked(document.model, pdf)
        }
        return stageSnapshot(
            model = linked.model,
            shape = document.saveShapeFor(target),
            readOnly = document.readOnly,
            gateNote = document.gateNote,
            target = target,
            format = format,
            pdf = linked.pdf,
            audio = audio,
        )
    }

    /**
     * The same write, from a **snapshot** instead of a live document — the form a save uses when the canvas
     * keeps working while the bytes go out (`SaveRequest.snapshot`).
     *
     * Everything it needs is a value handed in: the model, the shape, the two refusals' answers, the PDF and
     * the audio store. Nothing is read from the document on screen, which is the point — a stroke landing
     * mid-write changes that document, never these.
     */
    fun stageSnapshot(
        model: Document,
        shape: DocumentEncoder.SaveShape,
        readOnly: Boolean,
        gateNote: String?,
        target: File,
        format: SaveFormat,
        pdf: File?,
        audio: DesktopAudioStore,
    ): Staged {
        // Every write in the window funnels through a staged save, so the gate's refusal lands here once
        // and Save, Save As and the header's own button cannot drift apart.
        if (readOnly) {
            throw SaveRefused(
                gateNote ?: "This notebook opens read-only, so there is nothing to write.",
            )
        }
        if (format == SaveFormat.ZIPPED && hasAttachments(model)) {
            throw SaveRefused(
                "This document's background is attached inside its package, and this window cannot " +
                    "bundle a picture or a PDF it has no copy of. Save it as a .xopp or a .mobix instead.",
            )
        }
        if (com.mobixournal.portability.PortableCopy.isPortableCopy(target.name)) {
            throw SaveRefused(PORTABLE_COPY_REFUSAL)
        }
        val folder = target.absoluteFile.parentFile
            ?: throw SaveRefused("That destination has no folder to write into.")
        val temp = stagingFile(folder)
        return try {
            val uncompiled = temp.outputStream().use { out ->
                DocumentEncoder.write(
                    document = model,
                    format = format,
                    target = DocumentEncoder.FileSaveTarget(target),
                    out = out,
                    appVersion = APP_VERSION,
                    shape = shape,
                    pdf = pdf,
                    audioFiles = audio::file,
                )
            }
            // A `.mobix` is proved by reopening it before it can replace anything: container, manifest,
            // capabilities and every asset digest (`docs/document-session.md`). A synchronised folder
            // (Google Drive, OneDrive) can refuse that reopen for a moment while it settles, so a failed
            // validation is retried briefly before it is final (`ReadBackRetry`).
            if (format == SaveFormat.MOBIX) {
                com.mobixournal.io.ReadBackRetry.run(done = { it == null }) {
                    runCatching {
                        com.mobixournal.format.mobix.MobixPublishValidation.validate(temp, APP_VERSION)
                    }.exceptionOrNull()
                }?.let { throw it }
            }
            // The `.xopp` half of the same promise: the sidecars a save names are pushed out beside the
            // file, so the `fn` in the XML resolves to a recording that is actually there.
            if (format != SaveFormat.MOBIX) audio.exportSidecars(target, model)
            Staged(temp, target, uncompiled)
        } catch (failure: Throwable) {
            temp.delete()
            throw failure
        }
    }

    /**
     * The non-empty backup for [target], preferring the app-private store and falling back read-only
     * to any legacy sibling `.bak` written by older builds.
     */
    fun backupOf(target: File): File? =
        DesktopBackupStore.backupFor(target)
            ?: AtomicPublish.backupFileFor(target).takeIf { it.isFile && it.length() > 0L }

    /**
     * Validate and restore [target] from its backup (app-private store or legacy sibling `.bak`),
     * keeping the backup intact.
     *
     * Refuses missing, corrupt, read-only, or unsupported backups before touching [target].
     */
    fun restoreFromBackup(target: File, appVersion: String = APP_VERSION): File {
        val backup = backupOf(target)
            ?: throw SaveRefused("No backup file is available for ${target.name}.")
        val validate: (File) -> Unit = { candidate ->
            val kind = BufferedInputStream(candidate.inputStream()).use(FileKind::sniff)
            when (kind) {
                FileKind.ZIP -> {
                    val isMobix = runCatching { candidate.inputStream().use(MobixContainer::isMobix) }
                        .getOrDefault(false)
                    if (isMobix) {
                        try {
                            MobixPublishValidation.validate(candidate, appVersion)
                        } catch (invalid: MobixPublishValidation.Invalid) {
                            throw SaveRefused(invalid.message ?: "The backup notebook failed validation.")
                        }
                    }
                }
                FileKind.GZIP, FileKind.XML -> Unit
                else -> throw SaveRefused("The backup file is not a supported notebook format.")
            }
        }
        try {
            AtomicPublish.restore(backup, target, validate = validate, mover = DesktopSaves::replace)
        } catch (refused: AtomicPublish.Refused) {
            throw SaveRefused(refused.message ?: "The backup file could not be restored.")
        }
        DesktopPdfIndexCache.forgetAll()
        return target
    }

    /** A save that would produce a file it could not open again, said in words the user can act on. */
    class SaveRefused(message: String) : IllegalStateException(message)

    /** What a save to a portable copy is told instead, in one sentence both doors reuse. */
    internal const val PORTABLE_COPY_REFUSAL =
        "This is a portable copy, made to hand on: use Save As to keep working in a .mobix."

    /**
     * A staging file in [folder] — the same folder as the target, so the replace is one rename.
     *
     * Its name is deliberately **short and fixed**: it used to be the document's own name with 19 random
     * digits appended, which repeated a long name inside a path that was already long. On Windows a save
     * into a deep folder (`…\28-10-2026\Materiale\Le caratteristiche statiche…, il CMOS.mobix`) then
     * failed on the staging file, and again on the move — the 260-character limit, reached by the copy of
     * a name that was only there to make the temp file recognisable. A fixed prefix costs nothing: the
     * file lives beside the target for the length of one write.
     */
    internal fun stagingFile(folder: File): File {
        // The folder the window proposes for a new document does not exist on a fresh install, and
        // `createTempFile` refuses a folder that is not there: writing the first notebook includes making its
        // folder, or Save dies on a path nobody typed.
        folder.mkdirs()
        return File.createTempFile("mobix-", ".writing", folder)
    }

    /**
     * Move [temp] over [target] — one rename where the filesystem allows it, **retried** where Windows says no.
     *
     * `MoveFileEx` refuses to replace a file another handle has open without delete sharing, and on a
     * synchronised folder that happens constantly: the folder's own client, the antivirus scanner and the search
     * indexer each hold the destination for tens of milliseconds at a time. A save into such a folder therefore
     * failed on the first refusal, which a reader meets as "it saved and did not". Only the transient reasons are
     * retried ([transient]) — a missing folder or a full disk is not going to clear — and only a bounded number of
     * times, because a *long* hold needs a person, not a tighter loop.
     */
    internal fun replace(temp: File, target: File) {
        var attempt = 1
        while (true) {
            try {
                return move(temp, target)
            } catch (failure: FileSystemException) {
                if (attempt >= REPLACE_ATTEMPTS || !transient(failure)) throw failure
                // 40, 80, 120, 160, 200 ms: long enough for a scanner's turn, short enough to stay a save.
                Thread.sleep(REPLACE_BACKOFF_MS * attempt)
                attempt++
            }
        }
    }

    /** The rename itself: atomic where the volume allows it, a plain replace where it does not. */
    private fun move(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            // A share or a network drive: still one replace, just not guaranteed atomic by the OS.
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Whether [failure] is the "someone else has it open for a moment" kind, and so worth another attempt. */
    private fun transient(failure: FileSystemException): Boolean {
        val reason = (failure.reason ?: failure.message ?: "").lowercase()
        return reason.contains("denied") || reason.contains("used by another process") ||
            reason.contains("sharing") || reason.contains("busy") || reason.contains("permission")
    }

    /** Attempts at one replace: the first, plus five retries. */
    private const val REPLACE_ATTEMPTS = 6

    /** The first wait, multiplied by the attempt: 40 ms to 200 ms. */
    private const val REPLACE_BACKOFF_MS = 40L

    /**
     * Whether any page's background is a payload the file must carry — a bundled `assets/` entry, or a
     * `domain="attach"` reference the package is expected to hold. A plain path is not an attachment:
     * the `.xopp` points at the picture beside it and the write preserves that pointer.
     */
    private fun hasAttachments(model: Document): Boolean = model.pages.any { page ->
        when (val background = page.background) {
            is Background.Pdf -> background.bundledAsset != null ||
                (background.domain == ATTACH_DOMAIN && !background.filename.isNullOrEmpty())
            is Background.Pixmap -> background.bundledAsset != null ||
                (background.domain == ATTACH_DOMAIN && background.filename.isNotEmpty())
            is Background.Solid -> false
        }
    }
}
