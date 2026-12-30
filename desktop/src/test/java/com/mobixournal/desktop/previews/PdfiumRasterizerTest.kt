package com.mobixournal.desktop.previews

import androidx.compose.ui.graphics.ImageBitmap
import com.mobixournal.desktop.sheet.PageBackdrop
import com.mobixournal.format.model.Background
import java.io.File
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.graphics.color.PDColor
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Verifies the native PDFium rasteriser directly on Windows x64: library load, BGRA channel order,
 * top-down orientation, tile clipping, page rotation, lifecycle safety, and end-to-end integration
 * with [PageBackdrop] and [DesktopPdfThumbnails].
 */
class PdfiumRasterizerTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun pdfiumIsLoadedOnWindows() {
        val osName = System.getProperty("os.name").lowercase()
        val osArch = System.getProperty("os.arch").lowercase()
        if (osName.contains("win") && osArch in setOf("amd64", "x86_64")) {
            assertTrue("expected native pdfium.dll to load on Windows x64", PdfiumRasterizer.isAvailable)
        }
    }

    @Test
    fun wholePagePreservesRgbChannelsAndTopDownOrientation() {
        val file = fourQuadrantPdf()
        val doc = PdfiumRasterizer.open(file)
        assertNotNull("PDFium should open a valid PDF file", doc)
        doc!!.use {
            assertEquals(1, it.pageCount)
            val bitmap = it.renderPage(0, 1f)
            assertNotNull("PDFium should render page 0", bitmap)
            assertEquals(200, bitmap!!.width)
            assertEquals(200, bitmap.height)
            assertColorClose("top-left should be red", 0xFF0000, pixelAt(bitmap, 50, 50))
            assertColorClose("top-right should be green", 0x00FF00, pixelAt(bitmap, 150, 50))
            assertColorClose("bottom-left should be blue", 0x0000FF, pixelAt(bitmap, 50, 150))
            assertColorClose("bottom-right should be white", 0xFFFFFF, pixelAt(bitmap, 150, 150))
        }
    }

    @Test
    fun tiledRenderingMatchesWholePageQuadrants() {
        val file = fourQuadrantPdf()
        PdfiumRasterizer.open(file)!!.use { doc ->
            val topLeft = doc.renderTile(0, x = 0, y = 0, w = 200, h = 200, fullW = 400, fullH = 400)!!
            val topRight = doc.renderTile(0, x = 200, y = 0, w = 200, h = 200, fullW = 400, fullH = 400)!!
            val bottomLeft = doc.renderTile(0, x = 0, y = 200, w = 200, h = 200, fullW = 400, fullH = 400)!!
            val bottomRight = doc.renderTile(0, x = 200, y = 200, w = 200, h = 200, fullW = 400, fullH = 400)!!

            assertColorClose("tile (0,0) should be red", 0xFF0000, pixelAt(topLeft, 100, 100))
            assertColorClose("tile (200,0) should be green", 0x00FF00, pixelAt(topRight, 100, 100))
            assertColorClose("tile (0,200) should be blue", 0x0000FF, pixelAt(bottomLeft, 100, 100))
            assertColorClose("tile (200,200) should be white", 0xFFFFFF, pixelAt(bottomRight, 100, 100))
        }
    }

    @Test
    fun rotatedPageReportsSwappedDimensionsAndRenders() {
        val file = temp.newFile("rotated.pdf")
        PDDocument().use { pdf ->
            val page = PDPage(PDRectangle(200f, 100f)).apply { rotation = 90 }
            pdf.addPage(page)
            pdf.save(file)
        }
        PdfiumRasterizer.open(file)!!.use { doc ->
            val size = doc.pageSizePt(0)
            assertNotNull(size)
            assertEquals(100.0, size!!.first, 0.5)
            assertEquals(200.0, size.second, 0.5)
            val bitmap = doc.renderPage(0, 1f)
            assertNotNull(bitmap)
            assertEquals(100, bitmap!!.width)
            assertEquals(200, bitmap.height)
        }
    }

    @Test
    fun closedDocumentAndCorruptBytesFailCleanly() {
        assertNull(PdfiumRasterizer.open("not a pdf".toByteArray()))
        val doc = PdfiumRasterizer.open(fourQuadrantPdf())!!
        doc.close()
        doc.close()
        assertNull(doc.pageSizePt(0))
        assertNull(doc.renderPage(0, 1f))
        assertNull(doc.renderTile(0, 0, 0, 64, 64, 128, 128))
    }

    @Test
    fun pageBackdropAndThumbnailsWorkEndToEndWithPdfium() {
        val file = fourQuadrantPdf(pages = 2)
        val backdrop = PageBackdrop(bundled = { null }, documentDir = temp.root)
        val bg = Background.Pdf(filename = file.absolutePath, pageNo = 0, domain = "absolute")

        val whole = backdrop.image(bg)
        assertNotNull("PageBackdrop.image should produce a bitmap", whole)
        assertColorClose("whole top-left red", 0xFF0000, pixelAt(whole!!, whole.width / 4, whole.height / 4))
        assertColorClose("whole bottom-left blue", 0x0000FF, pixelAt(whole, whole.width / 4, (whole.height * 3) / 4))

        // High zoom (pxPerPt = 16 -> 3200 px > 2400 px threshold) triggers tiled PDFium rendering.
        backdrop.pdfFrame(bg, 200.0, 200.0, pxPerPt = 16f, visLeft = 0f, visTop = 0f, visRight = 0.5f, visBottom = 0.5f)
        val deadline = System.currentTimeMillis() + 10_000
        var tiles = emptyList<com.mobixournal.desktop.sheet.PdfBackdropTile>()
        while (tiles.isEmpty() && System.currentTimeMillis() < deadline) {
            tiles = backdrop.pdfFrame(bg, 200.0, 200.0, pxPerPt = 16f, visLeft = 0f, visTop = 0f, visRight = 0.5f, visBottom = 0.5f).tiles
            if (tiles.isEmpty()) Thread.sleep(20)
        }
        assertTrue("expected high-zoom tiles to arrive from PDFium", tiles.isNotEmpty())
        assertColorClose("top-left tile red", 0xFF0000, pixelAt(tiles.first().bitmap, 16, 16))

        DesktopPdfThumbnails(file).use { thumbs ->
            assertEquals(2, thumbs.pageCount)
            thumbs.request(0)
            thumbs.request(1)
            val thumbDeadline = System.currentTimeMillis() + 10_000
            while ((thumbs[0] == null || thumbs[1] == null) && System.currentTimeMillis() < thumbDeadline) {
                Thread.sleep(20)
            }
            assertNotNull(thumbs[0])
            assertNotNull(thumbs[1])
            assertColorClose("thumbnail top-left red", 0xFF0000, pixelAt(thumbs[0]!!, thumbs[0]!!.width / 4, thumbs[0]!!.height / 4))
        }
    }

    private fun fourQuadrantPdf(pages: Int = 1): File {
        val file = temp.newFile("quadrants-${System.nanoTime()}.pdf")
        PDDocument().use { pdf ->
            repeat(pages) {
                val page = PDPage(PDRectangle(200f, 200f))
                pdf.addPage(page)
                PDPageContentStream(pdf, page).use { cs ->
                    // PDF origin is bottom-left: y=100..200 is the top half.
                    fillRect(cs, 0f, 100f, 100f, 100f, 1f, 0f, 0f)     // top-left: red
                    fillRect(cs, 100f, 100f, 100f, 100f, 0f, 1f, 0f)   // top-right: green
                    fillRect(cs, 0f, 0f, 100f, 100f, 0f, 0f, 1f)       // bottom-left: blue
                    fillRect(cs, 100f, 0f, 100f, 100f, 1f, 1f, 1f)     // bottom-right: white
                }
            }
            pdf.save(file)
        }
        return file
    }

    private fun fillRect(cs: PDPageContentStream, x: Float, y: Float, w: Float, h: Float, r: Float, g: Float, b: Float) {
        cs.setNonStrokingColor(PDColor(floatArrayOf(r, g, b), PDDeviceRGB.INSTANCE))
        cs.addRect(x, y, w, h)
        cs.fill()
    }

    private fun pixelAt(bitmap: ImageBitmap, x: Int, y: Int): Int {
        val buf = IntArray(1)
        bitmap.readPixels(buf, startX = x, startY = y, width = 1, height = 1)
        return buf[0] and 0xFFFFFF
    }

    private fun assertColorClose(label: String, expectedRgb: Int, actualRgb: Int, tolerance: Int = 8) {
        val er = (expectedRgb shr 16) and 0xFF
        val eg = (expectedRgb shr 8) and 0xFF
        val eb = expectedRgb and 0xFF
        val ar = (actualRgb shr 16) and 0xFF
        val ag = (actualRgb shr 8) and 0xFF
        val ab = actualRgb and 0xFF
        assertTrue(
            "$label: expected #${expectedRgb.toString(16).padStart(6, '0')}, got #${actualRgb.toString(16).padStart(6, '0')}",
            kotlin.math.abs(er - ar) <= tolerance &&
                kotlin.math.abs(eg - ag) <= tolerance &&
                kotlin.math.abs(eb - ab) <= tolerance,
        )
    }
}
