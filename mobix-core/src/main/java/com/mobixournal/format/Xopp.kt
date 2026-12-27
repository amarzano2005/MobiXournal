package com.mobixournal.format

import com.mobixournal.format.model.Document
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Top-level `.xopp` I/O: gzip on the outside, XML within. This is the whole round-trip surface
 * the app builds on. Uses only the JDK's `java.util.zip` — no third-party format libraries (see
 * `docs/xopp-format.md`).
 */
object Xopp {

    /** Stream buffer size used across `.xopp` gzip/ZIP I/O to avoid JDK 512 B default churn. */
    internal const val IO_BUFFER_BYTES = 64 * 1024

    /**
     * The tag of the comment a `.mobix` **bridge block** rides in (`Document.bridge`):
     * `<!-- mobix:meta {…} -->`. Desktop Xournal++ ignores it and may drop it on its own save, which is
     * why the block is a claim to be verified rather than trusted (`docs/mobix-format.md`).
     */
    const val BRIDGE_COMMENT: String = "mobix:meta"

    /** Read a `.xopp` stream (gzip + XML) into a [Document]. Does not close [input]. */
    fun open(input: InputStream): Document {
        val protected = object : FilterInputStream(input) { override fun close() = Unit }
        val buffered = BufferedInputStream(protected, IO_BUFFER_BYTES)
        return GZIPInputStream(buffered, IO_BUFFER_BYTES).use { gz ->
            BufferedReader(InputStreamReader(gz, Charsets.UTF_8), IO_BUFFER_BYTES).use { parseXml(it) }
        }
    }

    /**
     * Parse decompressed XML directly (used by tests and drift checks).
     *
     * The XML reader skips comments, so the bridge block — if the file carries one — is taken from the
     * text here: it is a payload beside the document, not part of it (`Document.bridge`).
     */
    fun parseXml(xml: String): Document = parseXml(java.io.StringReader(xml))

    /** Parse incrementally without taking ownership of the caller's reader. */
    fun parseXml(reader: java.io.Reader): Document = XoppReader(reader).read()

    /** Serialise a [Document] to `.xopp` bytes (XML + fast gzip) on [output]. Does not close it. */
    fun save(doc: Document, output: OutputStream) {
        val protected = object : FilterOutputStream(output) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() = out.flush()
        }
        val buffered = BufferedOutputStream(protected, IO_BUFFER_BYTES)
        object : GZIPOutputStream(buffered, IO_BUFFER_BYTES) {
            init {
                def.setLevel(Deflater.BEST_SPEED)
            }
        }.use { gz ->
            val writer = BufferedWriter(OutputStreamWriter(gz, Charsets.UTF_8), IO_BUFFER_BYTES)
            XoppWriter(writer).write(doc)
            writer.flush()
            gz.finish()
        }
        buffered.flush()
    }

    /** Serialise a [Document] to XML text (no gzip) — for tests and drift checks. */
    fun toXml(doc: Document): String = StringBuilder().also { XoppWriter(it).write(doc) }.toString()
}
