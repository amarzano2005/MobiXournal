package com.mobixournal.io

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import java.io.File

/**
 * Moves document bytes between a `content://` URI and a local **staging file**.
 *
 * The picker happily lists files on mounted network shares (SSHFS, FTP, WebDAV, cloud providers),
 * and those arrive as ordinary `content://` URIs served by a remote `DocumentsProvider`. The only
 * thing that makes them special is *time*: a read or write can take seconds and can fail halfway.
 *
 * So every document read and write is staged through a local file rather than parsed or serialised
 * straight off the network stream:
 * - reading: [stageIn] copies the remote bytes down once (cancellable, reportable), and the sniff /
 *   parse / PDF-rasterise chain then runs against a local file that can be re-read at will;
 * - writing: the document is serialised locally first, then [stageOut] pushes the finished bytes up
 *   in one pass, so a slow or broken link can never leave a half-written `.xopp` behind mid-encode.
 *
 * Local files pay one extra copy for this, which is cheap and keeps a single code path.
 */
/** What a completed write could be checked against, once the bytes are on [UriStaging.stageOut]'s target. */
enum class ReadBack {
    /** The file read back and holds exactly the bytes written. */
    VERIFIED,

    /** The file read back and its bytes differ from the ones written. */
    MISMATCH,

    /** The provider did not let the file be read back, so nothing is known about the bytes. */
    UNREADABLE,
}

class UriStaging(private val resolver: ContentResolver, private val dir: File) {

    /** Copy the document at [uri] into a fresh local staging file and return it. */
    fun stageIn(uri: Uri, name: String = "staged-in"): File {
        val out = newFile(name)
        return runCatching {
            resolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "could not open $uri" }
                out.outputStream().use { input.copyTo(it) }
            }
            out
        }.onFailure { out.delete() }.getOrThrow()
    }

    /**
     * Push a finished local [file] out to [uri], truncating whatever was there, and report what the
     * read back could show.
     *
     * A SAF stream cannot be replaced atomically, so a write that reported success can still have landed
     * short; where the provider lets us read, the copy is compared with [file] byte for byte. The two
     * ways that check can come up short are kept apart, because they mean different things: a provider
     * that will not open the file back (a cloud provider that answers from its sync state, or a read-only
     * grant) says nothing about the bytes, while a read that returns **different** bytes is a save that
     * may be incomplete (`docs/document-session.md`). A cloud provider (Google Drive, OneDrive) can
     * answer either way for a moment while it settles, so the read is retried briefly before its answer is
     * final (`ReadBackRetry`).
     */
    fun stageOut(file: File, uri: Uri): ReadBack {
        resolver.openOutputStream(uri, "wt").use { output ->
            requireNotNull(output) { "could not write $uri" }
            file.inputStream().use { it.copyTo(output) }
        }
        return ReadBackRetry.run(done = { it == ReadBack.VERIFIED }) { compareWritten(file, uri) }
    }

    /** One read-back attempt against what was written; a refused or failed read is [ReadBack.UNREADABLE]. */
    private fun compareWritten(file: File, uri: Uri): ReadBack = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            file.inputStream().use { expected ->
                if (sameBytes(expected, input)) ReadBack.VERIFIED else ReadBack.MISMATCH
            }
        } ?: ReadBack.UNREADABLE
    }.getOrDefault(ReadBack.UNREADABLE)

    /** Byte-for-byte equality without holding either side in memory or allocating per chunk. */
    private fun sameBytes(expected: java.io.InputStream, actual: java.io.InputStream): Boolean {
        val left = ByteArray(DEFAULT_BUFFER_SIZE)
        val right = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = readUpTo(expected, left)
            val got = readUpTo(actual, right)
            if (read != got) return false
            if (read == 0) return true
            for (i in 0 until read) {
                if (left[i] != right[i]) return false
            }
        }
    }

    private fun readUpTo(stream: java.io.InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = stream.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    /**
     * Read the bytes at [uri] into a [ByteArray]. Use this for small documents (images, audio);
     * larger content should use [stageIn] to avoid holding it all in memory.
     */
    fun readBytes(uri: Uri): ByteArray =
        resolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "could not open $uri" }
            input.readBytes()
        }

    /**
     * Write to [uri] by letting [writer] populate the stream. The stream is opened with `"wt"`
     * (write + truncate) and closed here.
     */
    fun writeTo(uri: Uri, writer: (java.io.OutputStream) -> Unit) {
        resolver.openOutputStream(uri, "wt").use { output ->
            requireNotNull(output) { "could not write $uri" }
            writer(output)
        }
    }

    /**
     * A private scratch file for a caller that wants to serialise before [stageOut]. Unique per
     * call — see [ScratchDir] for why a shared `<name>.tmp` made overlapping opens clobber each
     * other. The caller deletes it when done.
     */
    fun newFile(name: String): File = scratch.newFile(name)

    private val scratch = ScratchDir(dir)

    /**
     * Hold onto [uri] across restarts, so a restored tab can still write back to the file it came
     * from. Best-effort: providers may refuse the grant (or offer read only), which just means a
     * later Save falls back to asking for a location.
     */
    fun persist(uri: Uri) {
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(uri, both) }
            .recoverCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** True when we still hold a persisted *write* grant on [uri] — i.e. Save can write it in place. */
    fun isWritable(uri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

    companion object {
        /** Copy [stream] (closed here) into a fresh file in [dir] and return it. Shared by [ImageStore] and [DocumentIo]. */
        fun copyIn(dir: File, stream: java.io.InputStream): File {
            val scratch = ScratchDir(dir)
            val out = scratch.newFile("copy")
            return runCatching {
                stream.use { input -> out.outputStream().use { input.copyTo(it) } }
                out
            }.onFailure { out.delete() }.getOrThrow()
        }
    }
}
