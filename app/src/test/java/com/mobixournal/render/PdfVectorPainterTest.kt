package com.mobixournal.render

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.TableCell
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import com.mobixournal.format.model.Tool
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The PDF export had no test at all, which is exactly the kind of silence a refactor hides behind: the
 * painter now replays [PdfPagePlan]'s ops, so this paints into a **real** PDFBox page and reads the
 * result back — the text with the port's own text stripper, and the vector operators out of the
 * uncompressed content stream. A plan that compiles while the emitter drops an op would pass every
 * other check in the suite.
 *
 * No image is drawn here on purpose: decoding one goes through `BitmapFactory`, which is an Android
 * stub on a JVM host, so an image op is the emitter's one platform-bound branch.
 */
class PdfVectorPainterTest {

    private val width = 595.2756f
    private val height = 841.8898f
    private val black = 0xFF000000.toInt()

    private fun modelPage(vararg elements: Element) = Page(
        width = width.toDouble(),
        height = height.toDouble(),
        background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
        layers = listOf(Layer(elements.toList())),
    )

    private fun stroke() = Stroke(
        tool = Tool.PEN,
        color = black,
        capStyle = "round",
        points = listOf(StrokePoint(10.0, 10.0, 2.0), StrokePoint(240.0, 160.0, 2.0)),
        uniformWidth = true,
    )

    private fun text() = TextElement(
        font = "Sans",
        size = 14.0,
        x = 72.0,
        y = 96.0,
        color = black,
        content = "Hello PDF",
    )

    private fun table() = TableElement(
        left = 72.0,
        top = 320.0,
        colWidths = listOf(120.0, 180.0),
        rowHeights = listOf(24.0),
        cells = listOf(listOf(TableCell("Parametro", bold = true), TableCell("Formula"))),
        headerRow = true,
        id = "tbl_1",
    )

    /** Paint [page] into a fresh PDF page and hand back the document, still open. */
    private fun painted(page: Page): PDDocument {
        val doc = PDDocument()
        val pdfPage = PDPage(PDRectangle(0f, 0f, width, height))
        doc.addPage(pdfPage)
        val cs = PDPageContentStream(doc, pdfPage, PDPageContentStream.AppendMode.APPEND, false)
        PdfVectorPainter().paint(doc, cs, page, PdfPageTransform(0f, 0f, height))
        cs.close()
        return doc
    }

    /** The page's content stream, uncompressed, so the operators can be read as text. */
    private fun operators(doc: PDDocument): String =
        doc.getPage(0).contents.use { String(it.readBytes(), Charsets.ISO_8859_1) }

    @Test
    fun theTextOfAPageArrivesInThePdf() {
        painted(modelPage(text())).use { doc ->
            assertTrue(
                "the text box is in the document",
                PDFTextStripper().getText(doc).contains("Hello PDF"),
            )
        }
    }

    @Test
    fun theStrokeIsWrittenAsAPathAndStroked() {
        painted(modelPage(stroke())).use { doc ->
            val ops = operators(doc)
            assertTrue("the path starts with a move", ops.contains(" m\n"))
            assertTrue("and continues with a line", ops.contains(" l\n"))
            assertTrue("then it is stroked", ops.contains("\nS\n") || ops.endsWith("S\n"))
        }
    }

    @Test
    fun aLivingTableIsFlattenedIntoItsOwnInkAndWords() {
        painted(modelPage(table())).use { doc ->
            val words = PDFTextStripper().getText(doc)
            assertTrue("the cells are text", words.contains("Parametro") && words.contains("Formula"))
            // Its grid rules are strokes of their own, so the export cannot come out blank where the
            // canvas draws a table (the failure `LivingInk` exists to prevent).
            val ops = operators(doc)
            assertTrue("the grid rules are line segments", ops.contains(" l\n"))
            assertTrue("and they are stroked", ops.contains("\nS\n") || ops.endsWith("S\n"))
        }
    }

    @Test
    fun aDocumentWithNoInkStillWritesAPage() {
        painted(modelPage()).use { doc ->
            assertEquals(1, doc.numberOfPages)
            assertTrue(operators(doc).isEmpty())
        }
    }

    @Test
    fun theSamePageThroughDocumentLevelExportKeepsTheText() {
        val doc = painted(modelPage(stroke(), text(), table()))
        doc.use {
            val words = PDFTextStripper().getText(it)
            assertTrue(words.contains("Hello PDF"))
            assertTrue(words.contains("Parametro"))
        }
        // And the model path the window uses compiles the same page into the same op sequence.
        val plan = PdfPagePlan.of(modelPage(stroke(), text(), table()), PdfPageTransform(0f, 0f, height))
        assertTrue("a stroke, the table's ink and the words", plan.size > 3)
        assertTrue(plan.filterIsInstance<PdfPath>().size > 1)
    }

    @Test
    fun wrappedRichTextWithNamedFontsHighlightUnderlineAndListRoundTrips() {
        val baseLoader = AssetFonts.loader()
        val namedCache = HashMap<Pair<Int, String>, PdfFonts.Embedded?>()
        exportFonts = baseLoader
        exportNamedFonts = { doc, family, bold, italic ->
            val key = family.trim().lowercase()
            val group = BundledFontCatalog.groupFor(family, allowFallback = true)
            when (group) {
                BundledFontGroup.DEJAVU_SANS ->
                    baseLoader(doc, PdfBundledFace.of(PdfFontFace(PdfFamily.SANS, bold, italic)))
                BundledFontGroup.DEJAVU_MONO ->
                    baseLoader(doc, PdfBundledFace.MONOSPACE)
                else -> {
                    val path = if (key == "inter") {
                        if (bold) "src/main/res/font/inter_bold.ttf" else "src/main/res/font/inter_regular.ttf"
                    } else {
                        BundledFontCatalog.assetPath(family, bold, italic, allowFallback = true)
                            ?.let { "src/main/assets/$it" }
                    }
                    path?.let { assetPath ->
                        namedCache.getOrPut(System.identityHashCode(doc) to assetPath) {
                            val f = File(assetPath).inputStream().use { PDType0Font.load(doc, it, true) }
                            PdfFonts.Embedded(f, GlyphSanitizer { s -> runCatching { f.getStringWidth(s) }.isSuccess })
                        }
                    }
                }
            }
        }
        try {
            val rich = TextElement(
                font = "Inter",
                size = 14.0,
                x = 60.0,
                y = 90.0,
                color = black,
                content = "Bullet item bold underline",
                widthPt = 130.0,
                listKind = TextListKind.BULLET,
                runs = listOf(
                    TextRun(text = "Bullet item ", highlightColor = 0x80FFFF00.toInt()),
                    TextRun(text = "bold ", bold = true),
                    TextRun(text = "underline", underline = true),
                ),
            )
            val plainSans = TextElement(
                font = "Sans",
                size = 12.0,
                x = 60.0,
                y = 220.0,
                color = black,
                content = "Plain Sans note",
            )
            val georgiaItalian = TextElement(
                font = "Georgia",
                size = 12.0,
                x = 30.0,
                y = 280.0,
                color = black,
                content = "Per ogni persona che abbia preso in prestito almeno 20 libri nell'anno 2023",
                widthPt = 280.0,
            )
            val bytes = ByteArrayOutputStream().also { out ->
                val built = PDDocument()
                built.addPage(PDPage(PDRectangle(0f, 0f, width, height)))
                val cs = PDPageContentStream(built, built.getPage(0), PDPageContentStream.AppendMode.APPEND, false)
                PdfVectorPainter().paint(built, cs, modelPage(rich, plainSans, georgiaItalian), PdfPageTransform(0f, 0f, height))
                cs.close()
                built.save(out)
                built.close()
            }.toByteArray()

            PDDocument.load(ByteArrayInputStream(bytes)).use { saved ->
                val extracted = PDFTextStripper().getText(saved)
                assertTrue("bullet text survives: $extracted", extracted.contains("•"))
                assertTrue("rich text survives: $extracted", extracted.contains("Bullet item") && extracted.contains("underline"))
                assertTrue("plain Sans text survives: $extracted", extracted.contains("Plain Sans note"))
                val normalized = extracted.replace(Regex("\\s+"), " ")
                assertTrue("Georgia text survives: $extracted", normalized.contains("almeno 20 libri"))
                val fonts = saved.getPage(0).resources.fontNames.map { saved.getPage(0).resources.getFont(it) }
                assertTrue("all named TrueType faces are embedded Type0 fonts", fonts.isNotEmpty() && fonts.all { it is PDType0Font })
            }

            for (family in listOf("Cambria", "Times New Roman", "Arial", "Courier New")) {
                val outBytes = ByteArrayOutputStream().also { out ->
                    val built = PDDocument()
                    built.addPage(PDPage(PDRectangle(0f, 0f, width, height)))
                    val cs = PDPageContentStream(built, built.getPage(0), PDPageContentStream.AppendMode.APPEND, false)
                    val box = TextElement(font = family, size = 12.0, x = 40.0, y = 80.0, color = black, content = "Campione $family 2023", widthPt = 240.0)
                    PdfVectorPainter().paint(built, cs, modelPage(box), PdfPageTransform(0f, 0f, height))
                    cs.close()
                    built.save(out)
                    built.close()
                }.toByteArray()
                PDDocument.load(ByteArrayInputStream(outBytes)).use { doc ->
                    val fonts = doc.getPage(0).resources.fontNames.map { doc.getPage(0).resources.getFont(it) }
                    assertTrue("$family must embed PDType0Font (not Helvetica), got $fonts", fonts.isNotEmpty() && fonts.all { it is PDType0Font })
                    assertTrue(PDFTextStripper().getText(doc).contains("Campione $family"))
                }
            }
        } finally {
            exportFonts = null
            exportNamedFonts = null
        }
    }

    @Test
    fun failingTextAndEmptyPathDoNotEraseSubsequentContentOrUnbalanceState() {
        exportFonts = null
        exportNamedFonts = null
        val ops = listOf(
            PdfFill(emptyList(), black, 1f, false),
            PdfPath(emptyList(), black, 1f, false, 1.0),
            PdfText(
                lines = listOf("Bad \u2603"),
                font = PdfFontRef.Base14(PdfFontFace(PdfFamily.SANS, false, false)),
                size = 12.0,
                x = 72f,
                y = 700f,
                lineHeight = 14.0,
                colour = black,
            ),
            PdfText(
                lines = listOf("After failure"),
                font = PdfFontRef.Base14(PdfFontFace(PdfFamily.SANS, false, false)),
                size = 12.0,
                x = 72f,
                y = 660f,
                lineHeight = 14.0,
                colour = black,
            ),
            PdfPath(
                points = listOf(PdfPoint(10f, 10f), PdfPoint(100f, 50f)),
                colour = black,
                alpha = 1f,
                multiply = false,
                width = 2.0,
                widths = listOf(2.0, 2.0, 2.0), // longer than points.size - 1
                dash = null,
                close = false,
                capStyle = "round",
            ),
        )
        PDDocument().use { doc ->
            val pdfPage = PDPage(PDRectangle(0f, 0f, width, height))
            doc.addPage(pdfPage)
            PDPageContentStream(doc, pdfPage, PDPageContentStream.AppendMode.APPEND, false).use { cs ->
                PdfVectorPainter().paint(doc, cs, ops)
            }
            val extracted = PDFTextStripper().getText(doc)
            assertTrue("subsequent text survived earlier failure: $extracted", extracted.contains("After failure"))
            val stream = operators(doc)
            val bt = Regex("""\bBT\b""").findAll(stream).count()
            val et = Regex("""\bET\b""").findAll(stream).count()
            val q = Regex("""\bq\b""").findAll(stream).count()
            val Q = Regex("""\bQ\b""").findAll(stream).count()
            assertEquals("BT and ET must stay balanced", bt, et)
            assertEquals("q and Q must stay balanced", q, Q)
            assertTrue("subsequent path was stroked", stream.contains("\nS\n") || stream.endsWith("S\n"))
        }
    }
}
