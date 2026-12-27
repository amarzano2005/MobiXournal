package com.mobixournal.format.mobix

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MobixZip64Test {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `forced ZIP64 archive with entry count, offset, size, and streamed descriptor is readable by JDK ZipFile and MobixZip Index`() {
        val file = File(temp.root, "forced-zip64.zip")
        val thresholds = Zip64Thresholds(maxClassicEntries = 2, maxClassicField = 100L)
        val storedBytes = "stored-payload-over-100-bytes-".repeat(5).toByteArray(Charsets.UTF_8)
        val deflatedBytes = "deflated-payload-content-".repeat(10).toByteArray(Charsets.UTF_8)
        val streamedBytes = "streamed-payload-chunk-".repeat(12).toByteArray(Charsets.UTF_8)

        file.outputStream().use { out ->
            val writer = MobixZip.Writer(out, thresholds)
            writer.putStored("a.bin", storedBytes)
            writer.putDeflated("b.txt", deflatedBytes)
            writer.putDeflated("c-stream.txt", MobixPayload.of(streamedBytes))
            writer.finish()
        }

        // Verify ZIP64 EOCD + Locator signatures actually appeared on disk.
        val raw = file.readBytes()
        assertTrue("ZIP64 EOCD signature emitted", containsSig(raw, MobixZip64.EOCD64_SIG))
        assertTrue("ZIP64 locator signature emitted", containsSig(raw, MobixZip64.LOCATOR64_SIG))

        // JDK ZipFile must read every entry accurately (including 64-bit data descriptor).
        ZipFile(file).use { zip ->
            assertEquals(3, zip.size())
            assertArrayEquals(storedBytes, zip.getInputStream(zip.getEntry("a.bin")).use { it.readBytes() })
            assertArrayEquals(deflatedBytes, zip.getInputStream(zip.getEntry("b.txt")).use { it.readBytes() })
            assertArrayEquals(streamedBytes, zip.getInputStream(zip.getEntry("c-stream.txt")).use { it.readBytes() })
        }

        // MobixZip.Index must parse ZIP64 EOCD + 0x0001 extra fields and copy verbatim raw bytes.
        val repacked = File(temp.root, "repacked-zip64.zip")
        MobixZip.Index(file).use { index ->
            val a = index.rawEntry("a.bin")
            val b = index.rawEntry("b.txt")
            val c = index.rawEntry("c-stream.txt")
            assertNotNull("a.bin readable raw from ZIP64", a)
            assertNotNull("b.txt readable raw from ZIP64", b)
            assertNotNull("c-stream.txt readable raw from ZIP64", c)
            repacked.outputStream().use { out ->
                val writer = MobixZip.Writer(out, thresholds)
                writer.putRaw("a.bin", a!!)
                writer.putRaw("b.txt", b!!)
                writer.putRaw("c-stream.txt", c!!)
                writer.finish()
            }
        }

        ZipFile(repacked).use { zip ->
            assertEquals(3, zip.size())
            assertArrayEquals(storedBytes, zip.getInputStream(zip.getEntry("a.bin")).use { it.readBytes() })
            assertArrayEquals(deflatedBytes, zip.getInputStream(zip.getEntry("b.txt")).use { it.readBytes() })
            assertArrayEquals(streamedBytes, zip.getInputStream(zip.getEntry("c-stream.txt")).use { it.readBytes() })
        }
    }

    @Test
    fun `standard thresholds emit classic ZIP without ZIP64 records`() {
        val out = ByteArrayOutputStream()
        val payload = "ordinary notebook page json".toByteArray(Charsets.UTF_8)
        val writer = MobixZip.Writer(out, Zip64Thresholds.Standard)
        writer.putStored("mimetype", MobixFormat.MIMETYPE.toByteArray(Charsets.US_ASCII))
        writer.putDeflated("pages/p001.json", payload)
        writer.finish()
        val bytes = out.toByteArray()
        assertTrue("no ZIP64 EOCD for classic archive", !containsSig(bytes, MobixZip64.EOCD64_SIG))
        assertTrue("no ZIP64 locator for classic archive", !containsSig(bytes, MobixZip64.LOCATOR64_SIG))
        // Local header version needed to extract must remain classic 20.
        assertEquals(20, (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8))
    }

    private fun containsSig(bytes: ByteArray, sig: Int): Boolean {
        val b0 = (sig and 0xFF).toByte()
        val b1 = ((sig ushr 8) and 0xFF).toByte()
        val b2 = ((sig ushr 16) and 0xFF).toByte()
        val b3 = ((sig ushr 24) and 0xFF).toByte()
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == b0 && bytes[i + 1] == b1 && bytes[i + 2] == b2 && bytes[i + 3] == b3) return true
        }
        return false
    }
}
