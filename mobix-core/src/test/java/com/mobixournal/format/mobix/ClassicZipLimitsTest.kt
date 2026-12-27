package com.mobixournal.format.mobix

import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicZipLimitsTest {
    @Test fun allowsZip64ValuesAndRejectsNegativeOrOversizedNames() {
        // Large 64-bit sizes, offsets, and entry counts are allowed (MobixZip widens to ZIP64).
        ClassicZipLimits.entry(0, 0, 1, 0xFFFFFFFFL, 0xFFFFFFFFL)
        ClassicZipLimits.entry(0xFFFE, 0, 1, 0, 0)
        ClassicZipLimits.entry(0, 0xFFFFFFFFL, 1, 0, 0)

        // Negative values and names beyond classic 16-bit UTF-8 length remain rejected.
        assertThrows(IOException::class.java) { ClassicZipLimits.entry(-1, 0, 1, 0, 0) }
        assertThrows(IOException::class.java) { ClassicZipLimits.entry(0, -1, 1, 0, 0) }
        assertThrows(IOException::class.java) { ClassicZipLimits.entry(0, 0, 1, -1, 0) }
        assertThrows(IOException::class.java) { ClassicZipLimits.entry(0, 0, 65_536, 0, 0) }
    }

    @Test fun writerWidensRawEntryToZip64HeaderInsteadOfRejecting() {
        val out = java.io.ByteArrayOutputStream()
        var copied = false
        val entry = object : MobixRawEntry {
            override val method = ZipEntry.STORED
            override val crc = 0L
            override val size = 0xFFFFFFFFL
            override val compressedSize = 0L
            override fun copyTo(sink: OutputStream) {
                copied = true
            }
        }
        MobixZip.Writer(out).putRaw("asset", entry)
        assertTrue("ZIP64-capable writer copies raw payload", copied)
        val header = out.toByteArray()
        assertTrue("local header version needed is 45 (ZIP64)", header[4].toInt() == MobixZip64.VERSION_NEEDED_ZIP64)
    }
}
