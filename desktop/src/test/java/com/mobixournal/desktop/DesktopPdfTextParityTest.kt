package com.mobixournal.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopPdfExport
import com.mobixournal.desktop.sheet.PageBackdrop
import com.mobixournal.desktop.sheet.PageView
import com.mobixournal.format.mobix.PageSource
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.PDFRenderer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pixel-level 1:1 parity test between Desktop's live Compose canvas ([PageView]) and the exported PDF
 * ([DesktopPdfExport] rendered at 72 DPI, i.e. 1 px per pt).
 */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopPdfTextParityTest {

    @get:Rule
    val temp = TemporaryFolder()

    private data class InkBox(val minX: Int, val maxX: Int, val minY: Int, val maxY: Int)

    private fun measureInk(image: BufferedImage): InkBox {
        var minX = Int.MAX_VALUE
        var maxX = -1
        var minY = Int.MAX_VALUE
        var maxY = -1
        val pixels = IntArray(image.width * image.height)
        image.getRGB(0, 0, image.width, image.height, pixels, 0, image.width)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val argb = pixels[y * image.width + x]
                if (argb ushr 24 and 0xFF != 0xFF) continue
                val r = argb shr 16 and 0xFF
                val g = argb shr 8 and 0xFF
                val b = argb and 0xFF
                if ((r + g + b) / 3 >= 180) continue
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        assertTrue("expected dark ink pixels in rendered image", maxX >= 0 && maxY >= 0)
        return InkBox(minX, maxX, minY, maxY)
    }

    private fun renderScreen(page: Page): BufferedImage {
        val scene = ImageComposeScene(page.width.toInt(), page.height.toInt(), Density(1f)) {
            PageView(page = page, scale = 1f)
        }
        return try {
            val png = scene.render().encodeToData()?.bytes ?: error("Skia produced no image")
            ImageIO.read(ByteArrayInputStream(png))
        } finally {
            scene.close()
        }
    }

    private fun renderPdf(page: Page, name: String): BufferedImage {
        val model = Document(pages = listOf(page))
        val doc = DesktopDocument(
            file = File(temp.root, "$name.xopp"),
            source = PageSource.of(model),
            model = model,
            container = DesktopContainer.XOPP_GZIP,
            backdrop = PageBackdrop(bundled = { null }, documentDir = temp.root),
        )
        val outPdf = File(temp.root, "$name.pdf")
        DesktopPdfExport.write(doc, outPdf, doc.backdrop)
        return PDDocument.load(outPdf).use { pd ->
            PDFRenderer(pd).renderImageWithDPI(0, 72f)
        }
    }

    private fun assertBoxParity(label: String, page: Page, name: String) {
        val screenBox = measureInk(renderScreen(page))
        val pdfBox = measureInk(renderPdf(page, name))
        val dxMin = abs(screenBox.minX - pdfBox.minX)
        val dxMax = abs(screenBox.maxX - pdfBox.maxX)
        val dyMin = abs(screenBox.minY - pdfBox.minY)
        val dyMax = abs(screenBox.maxY - pdfBox.maxY)
        assertTrue(
            "$label ink bounds mismatch: screen=$screenBox vs pdf=$pdfBox (diffs: dxMin=$dxMin, dxMax=$dxMax, dyMin=$dyMin, dyMax=$dyMax)",
            dxMin <= 3 && dxMax <= 3 && dyMin <= 3 && dyMax <= 3,
        )
    }

    @Test
    fun `wrapped rich text with bold italic and list matches screen within 3 pt`() {
        val rich = TextElement(
            font = "DejaVu Sans",
            size = 16.0,
            x = 40.0,
            y = 30.0,
            color = 0xFF000000.toInt(),
            content = "First wrapped bullet line with bold and italic words across lines",
            widthPt = 200.0,
            lineSpacing = 1.15,
            listKind = TextListKind.BULLET,
            runs = listOf(
                TextRun(text = "First wrapped bullet line "),
                TextRun(text = "with bold ", bold = true),
                TextRun(text = "and italic ", italic = true),
                TextRun(text = "words across lines"),
            ),
        )
        val page = Page(
            width = 400.0,
            height = 300.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(listOf(rich))),
        )
        assertBoxParity("wrapped rich bullet", page, "wrapped-rich")
    }

    @Test
    fun `right-aligned and centered Inter text boxes match screen within 3 pt`() {
        val centered = TextElement(
            font = "Inter",
            size = 16.0,
            x = 40.0,
            y = 40.0,
            color = 0xFF000000.toInt(),
            content = "Centered Inter heading",
            widthPt = 280.0,
            align = TextAlign.CENTER,
        )
        val right = TextElement(
            font = "DejaVu Sans",
            size = 16.0,
            x = 40.0,
            y = 120.0,
            color = 0xFF000000.toInt(),
            content = "Right aligned line",
            widthPt = 280.0,
            align = TextAlign.RIGHT,
        )
        val page = Page(
            width = 400.0,
            height = 240.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(listOf(centered, right))),
        )
        assertBoxParity("aligned Inter + DejaVu", page, "aligned-inter")
    }

    @Test
    fun `plain single-line and multi-line Sans and Inter boxes match screen within 3 pt`() {
        val multiSans = TextElement(
            font = "Sans",
            size = 16.0,
            x = 40.0,
            y = 40.0,
            color = 0xFF000000.toInt(),
            content = "Plain desktop heading\nSecond line of text",
        )
        val singleInter = TextElement(
            font = "Inter",
            size = 16.0,
            x = 40.0,
            y = 140.0,
            color = 0xFF000000.toInt(),
            content = "Plain Inter caption",
        )
        val page = Page(
            width = 400.0,
            height = 240.0,
            background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
            layers = listOf(Layer(listOf(multiSans, singleInter))),
        )
        assertBoxParity("plain Sans + Inter", page, "plain-sans-inter")
    }

    @Test
    fun `italian multi-line paragraph matches screen within 3 pt across Georgia, Times New Roman, Cambria, Arial, and Courier New`() {
        val sample = "Per ogni persona che abbia preso in prestito almeno 20 libri nell'anno 2023, " +
            "restituire il libro più famoso tra i libri che questa persona abbia preso in prestito " +
            "quell'anno e la sala in cui è conservato. Un libro è più famoso di un altro se è stato " +
            "preso in prestito da più persone distinte all'interno della biblioteca, indipendentemente dall'anno."
        for (family in listOf("Georgia", "Times New Roman", "Cambria", "Arial", "Courier New")) {
            val box = TextElement(
                font = family,
                size = 12.0,
                x = 30.0,
                y = 40.0,
                color = 0xFF000000.toInt(),
                content = sample,
                widthPt = 520.0,
            )
            val page = Page(
                width = 595.0,
                height = 240.0,
                background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
                layers = listOf(Layer(listOf(box))),
            )
            val slug = family.lowercase().replace(' ', '-')
            assertBoxParity("italian paragraph [$family]", page, "italian-$slug")
        }
    }
}
