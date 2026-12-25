package com.mobixournal.tabs

import com.mobixournal.format.SaveFormat
import com.mobixournal.io.DocumentIo
import com.mobixournal.io.LoadedFile
import java.io.File

/**
 * The app's snapshot format: a tab whose document is a **`.mobix`** snapshots into the native
 * container, and every other tab stays gzip XML.
 *
 * This is what keeps a bundled payload — a page's picture, a stroke's recording — alive across a
 * restart. The session cache is the only copy of unsaved edits, so `docs/data-path.md` has the whole
 * argument; the short version is that a `.xopp` has nowhere to put an asset, so writing one for a
 * `.mobix` document drops the reference before any save can carry its bytes.
 *
 * The write is the **save's own**, minus the target: no archive matches a snapshot's name, so     * `DocumentIo.encode` builds the whole document and carries the payloads the model still names out of
     * the archive this session read it from (`DocumentIo` → `carriedPayloads`) — which is exactly what a
 * `.mobix` holding a picture on a page nobody has drawn yet needs. Reading goes back through the same
 * open path as a picked file (`DocumentIo.read`), so the restored document's pages adopt their
 * bundled assets when a page is read, and the snapshot is remembered as that document's source, which
 * is what lets a save *after* the restart carry the payloads into the user's own file.
 *
 * Not unit-tested as a class: it needs a [DocumentIo], which needs a device. What it decides is one
 * branch (which suffix) and two calls to the layer that owns them, and `TabStoreTest` pins the store's
 * half of the contract with a seam built on the pure format layer.
 */
class MobixTabSnapshots(
    private val io: DocumentIo,
    /** The file of the recording a stroke names, when the audio store holds it — streamed into the snapshot. */
    private val audio: (String) -> File? = { null },
    private val audioIsRecording: () -> Boolean = { false },
    private val audioState: () -> Any? = { null },
    /**
     * The archive a tab can be snapshotted **as**, when nothing has been edited since it was opened.
     *
     * A `.mobix` that was just opened *is* its archive: re-writing it — rebuilding every page's JSON,
     * deflating it, streaming the bundled recording back out through a payload — is the background I/O
     * that made opening a document with audio take seconds, and it produces the same bytes. So the open
     * hands this hook the file it copied in, and the snapshot is that copy (a sequential file copy)
     * instead of an encode.
     */
    private val uneditedArchive: (OpenTab) -> File? = { null },
) : TabSnapshots {
    override fun reuseToken(tab: OpenTab): Any? = if (tab.format == SaveFormat.MOBIX) audioState() else null

    override fun canReuse(tab: OpenTab): Boolean = tab.format != SaveFormat.MOBIX || !audioIsRecording()

    override fun isFileRetained(file: File): Boolean = io.retainsStaged(file)

    override fun suffixFor(tab: OpenTab): String =
        if (tab.format == SaveFormat.MOBIX) TabSnapshots.MOBIX_SUFFIX else TabSnapshots.XOPP_SUFFIX

    override fun write(file: File, tab: OpenTab, sources: SnapshotSources) {
        if (tab.format == SaveFormat.MOBIX) {
            val verbatim = uneditedArchive(tab)
            if (verbatim != null && verbatim.isFile) {
                // Published the way an encode is: a half-copied archive must never be what a tab restores.
                val pending = File(file.absolutePath + ".part")
                verbatim.copyTo(pending, overwrite = true)
                if (!pending.renameTo(file)) {
                    pending.copyTo(file, overwrite = true)
                    pending.delete()
                }
                return
            }
        }
        val encoded = io.encode(
            document = tab.document,
            pdf = sources.pdf,
            format = tab.format,
            // No target: a snapshot is never the file the document came from, so the write builds the
            // full container (synthesizing .xopp living entities and bundling ZIPPED PDFs/images too).
            target = null,
            images = sources.images,
            audioFiles = if (tab.format == SaveFormat.MOBIX) audio else { _ -> null },
        )
        try {
            if (!encoded.file.renameTo(file)) encoded.file.copyTo(file, overwrite = true)
        } finally {
            encoded.file.delete()
        }
    }

    override fun read(file: File, tab: OpenTab): SnapshotRead? = runCatching {
        // Sniff the written snapshot container via io.read so .mobix, ZIPPED .xopp (with bg.pdf +
        // images), and ORIGINAL .xopp all restore bundled assets and revive mobix:meta living entities.
        (io.read(file, file.name, null) as? LoadedFile.Doc)
            ?.let { SnapshotRead(it.document, it.backgrounds, it.pdf, it.images) }
    }.getOrNull()
}
