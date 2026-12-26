package com.mobixournal.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pins [AudioStore] path sanitization/MIME mapping, [CompressedWaveform.peakOfPcm16] byte order,
 * and [AudioStandaloneExporter.writeMediaStoreEntry] error cleanup.
 */
class AudioStoreAndWaveformTest {

    @Test
    fun `sanitize blocks path traversal and null bytes`() {
        assertEquals("audio.wav", AudioStore.sanitize(".."))
        assertEquals("audio.wav", AudioStore.sanitize("."))
        assertEquals("audio.wav", AudioStore.sanitize(""))
        assertEquals("audio.wav", AudioStore.sanitize("   "))
        assertEquals("audio.wav", AudioStore.sanitize("bad\u0000name.wav"))
        assertEquals("c.wav", AudioStore.sanitize("a/b/c.wav"))
        assertEquals("evil.ogg", AudioStore.sanitize("..\\evil.ogg"))
    }

    @Test
    fun `mimeFor maps opus ogg m4a aac and wav accurately`() {
        assertEquals("audio/ogg", AudioStore.mimeFor("take.ogg"))
        assertEquals("audio/ogg", AudioStore.mimeFor("take.OPUS"))
        assertEquals("audio/mp4", AudioStore.mimeFor("take.m4a"))
        assertEquals("audio/mp4", AudioStore.mimeFor("take.AAC"))
        assertEquals("audio/x-wav", AudioStore.mimeFor("take.wav"))
    }

    @Test
    fun `peakOfPcm16 reads little-endian PCM from a default big-endian direct ByteBuffer`() {
        val buf = ByteBuffer.allocateDirect(4)
        assertEquals(ByteOrder.BIG_ENDIAN, buf.order())
        // 0x007F (127) and -127 (0xFF81) encoded as little-endian 16-bit PCM.
        buf.put(0x7F.toByte())
        buf.put(0x00.toByte())
        buf.put(0x81.toByte())
        buf.put(0xFF.toByte())
        buf.flip()

        assertEquals(127, CompressedWaveform.peakOfPcm16(buf, offset = 0, size = 4))
        assertEquals(0, CompressedWaveform.peakOfPcm16(buf, offset = 0, size = 0))
    }

    @Test
    fun `writeMediaStoreEntry deletes row and returns false when stream is null or copy fails`() {
        var completed = false
        var deleted = false
        val nullResult = AudioStandaloneExporter.writeMediaStoreEntry(
            openOutput = { null },
            copyFrom = { },
            markComplete = { completed = true },
            deleteEntry = { deleted = true },
        )
        assertFalse(nullResult)
        assertFalse(completed)
        assertTrue(deleted)

        completed = false
        deleted = false
        val throwResult = AudioStandaloneExporter.writeMediaStoreEntry(
            openOutput = { ByteArrayOutputStream() },
            copyFrom = { throw java.io.IOException("disk full") },
            markComplete = { completed = true },
            deleteEntry = { deleted = true },
        )
        assertFalse(throwResult)
        assertFalse(completed)
        assertTrue(deleted)

        completed = false
        deleted = false
        val out = ByteArrayOutputStream()
        val okResult = AudioStandaloneExporter.writeMediaStoreEntry(
            openOutput = { out },
            copyFrom = { it.write(byteArrayOf(1, 2, 3)) },
            markComplete = { completed = true },
            deleteEntry = { deleted = true },
        )
        assertTrue(okResult)
        assertTrue(completed)
        assertFalse(deleted)
        assertEquals(3, out.size())
    }
}
