package com.mobixournal.format

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class XoppZipTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun buildZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun contentXml(pdfFilename: String): ByteArray {
        val doc = Document(
            pages = listOf(
                Page(
                    width = 595.0,
                    height = 842.0,
                    background = Background.Pdf(domain = "attach", filename = pdfFilename, pageNo = 1),
                    layers = listOf(Layer(elements = emptyList())),
                ),
            ),
        )
        return Xopp.toXml(doc).toByteArray(Charsets.UTF_8)
    }

    @Test
    fun `open resolves non-bg pdf entry matching content xml even before content xml`() {
        val pdfBytes = "%PDF-1.4\nlecture".toByteArray(Charsets.UTF_8)
        val zipBytes = buildZip(
            listOf(
                "mimetype" to XoppZip.MIMETYPE.toByteArray(Charsets.UTF_8),
                "lecture.pdf" to pdfBytes,
                "content.xml" to contentXml("lecture.pdf"),
            ),
        )

        val loaded = XoppZip.open(ByteArrayInputStream(zipBytes), pdfFile = { temp.newFile() }, imageFile = null)
        assertNotNull(loaded.pdf)
        assertArrayEquals(pdfBytes, loaded.pdf!!.readBytes())
        assertTrue(loaded.images.isEmpty())
    }

    @Test
    fun `open preserves standard bg pdf entry lookup`() {
        val pdfBytes = "%PDF-1.4\nstandard".toByteArray(Charsets.UTF_8)
        val zipBytes = buildZip(
            listOf(
                "mimetype" to XoppZip.MIMETYPE.toByteArray(Charsets.UTF_8),
                "content.xml" to contentXml("bg.pdf"),
                "bg.pdf" to pdfBytes,
            ),
        )

        val loaded = XoppZip.open(ByteArrayInputStream(zipBytes), pdfFile = { temp.newFile() })
        assertNotNull(loaded.pdf)
        assertArrayEquals(pdfBytes, loaded.pdf!!.readBytes())
    }

    @Test
    fun `open falls back to sole pdf entry when declared name differs`() {
        val pdfBytes = "%PDF-1.4\nsole".toByteArray(Charsets.UTF_8)
        val zipBytes = buildZip(
            listOf(
                "mimetype" to XoppZip.MIMETYPE.toByteArray(Charsets.UTF_8),
                "content.xml" to contentXml("missing-name.pdf"),
                "nested/slides.pdf" to pdfBytes,
            ),
        )

        val loaded = XoppZip.open(ByteArrayInputStream(zipBytes), pdfFile = { temp.newFile() })
        assertNotNull(loaded.pdf)
        assertArrayEquals(pdfBytes, loaded.pdf!!.readBytes())
        assertEquals(1, loaded.doc.pages.size)
    }
}
