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

    @Test
    fun `openFile resolves declared, standard, and fallback pdf entries via ZipFile`() {
        val pdfBytes = "%PDF-1.4\nlecture-file".toByteArray(Charsets.UTF_8)
        val imgBytes = byteArrayOf(1, 2, 3, 4, 5)
        val file1 = temp.newFile("declared.xopp").apply {
            writeBytes(
                buildZip(
                    listOf(
                        "mimetype" to XoppZip.MIMETYPE.toByteArray(Charsets.UTF_8),
                        "lecture.pdf" to pdfBytes,
                        "page-img.png" to imgBytes,
                        "content.xml" to contentXml("lecture.pdf"),
                    ),
                ),
            )
        }
        val loaded1 = XoppZip.openFile(file1, pdfFile = { temp.newFile() }, imageFile = { temp.newFile() })
        assertArrayEquals(pdfBytes, loaded1.pdf!!.readBytes())
        assertArrayEquals(imgBytes, loaded1.images["page-img.png"]!!.readBytes())

        val file2 = temp.newFile("standard.xopp").apply {
            writeBytes(
                buildZip(
                    listOf(
                        "mimetype" to XoppZip.MIMETYPE.toByteArray(Charsets.UTF_8),
                        "content.xml" to contentXml("bg.pdf"),
                        "bg.pdf" to pdfBytes,
                    ),
                ),
            )
        }
        val loaded2 = XoppZip.openFile(file2, pdfFile = { temp.newFile() })
        assertArrayEquals(pdfBytes, loaded2.pdf!!.readBytes())

        val file3 = temp.newFile("fallback.xopp").apply {
            writeBytes(
                buildZip(
                    listOf(
                        "mimetype" to XoppZip.MIMETYPE.toByteArray(Charsets.UTF_8),
                        "content.xml" to contentXml("missing.pdf"),
                        "nested/slides.pdf" to pdfBytes,
                    ),
                ),
            )
        }
        val loaded3 = XoppZip.openFile(file3, pdfFile = { temp.newFile() })
        assertArrayEquals(pdfBytes, loaded3.pdf!!.readBytes())
    }

    @Test
    fun `saveOver copies unchanged attachments verbatim and updates content xml`() {
        val pdfBytes = "%PDF-1.4\n".toByteArray(Charsets.US_ASCII) + ByteArray(8192) { (it % 251).toByte() }
        val imgBytes = ByteArray(4096) { ((it * 7) % 251).toByte() }
        val pdf = temp.newFile("orig.pdf").apply { writeBytes(pdfBytes) }
        val img = temp.newFile("orig.png").apply { writeBytes(imgBytes) }
        val doc1 = Document(
            title = "v1",
            pages = listOf(
                Page(
                    width = 595.0,
                    height = 842.0,
                    background = Background.Pdf(domain = "attach", filename = XoppZip.PDF_ENTRY, pageNo = 0),
                    layers = listOf(Layer(emptyList())),
                ),
            ),
        )
        val sourceFile = temp.newFile("source.xopp")
        sourceFile.outputStream().use { XoppZip.save(doc1, pdf, it, mapOf("pic.png" to img)) }

        val doc2 = doc1.copy(title = "v2")
        val updatedFile = temp.newFile("updated.xopp")
        updatedFile.outputStream().use {
            XoppZip.saveOver(
                source = sourceFile,
                doc = doc2,
                pdf = pdf,
                output = it,
                attachments = mapOf("pic.png" to img),
                unchangedEntries = setOf(XoppZip.PDF_ENTRY, "pic.png"),
            )
        }

        val reopened = XoppZip.openFile(updatedFile, pdfFile = { temp.newFile() }, imageFile = { temp.newFile() })
        assertEquals("v2", reopened.doc.title)
        assertArrayEquals(pdfBytes, reopened.pdf!!.readBytes())
        assertArrayEquals(imgBytes, reopened.images["pic.png"]!!.readBytes())
        java.util.zip.ZipFile(updatedFile).use { zip ->
            assertNotNull(zip.getEntry("mimetype"))
            assertNotNull(zip.getEntry("META-INF/version"))
            assertNotNull(zip.getEntry("content.xml"))
            assertEquals(java.util.zip.ZipEntry.STORED, zip.getEntry(XoppZip.PDF_ENTRY).method)
            assertEquals(java.util.zip.ZipEntry.STORED, zip.getEntry("pic.png").method)
        }
    }
}
