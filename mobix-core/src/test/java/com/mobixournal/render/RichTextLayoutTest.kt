package com.mobixournal.render

import com.mobixournal.format.json.JsonNode
import com.mobixournal.format.mobix.MobixAssetSink
import com.mobixournal.format.mobix.MobixAssetSource
import com.mobixournal.format.mobix.MobixElementCodec
import com.mobixournal.format.mobix.MobixMetaRevival
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import com.mobixournal.format.model.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextLayoutTest {

    @Test
    fun legacyPlainTextOmitsOptionalJsonFieldsAndSynthesizesOneToOne() {
        val plain = TextElement(
            font = "Sans",
            size = 12.0,
            x = 20.0,
            y = 40.0,
            color = 0xFF000000.toInt(),
            content = "Plain note",
            id = "txt_legacy",
        )
        assertFalse(plain.isRichOrWrapped)

        val encoded = MobixElementCodec.encode(plain, MobixAssetSink()) as JsonNode.Obj
        assertFalse(encoded.has("widthPt"))
        assertFalse(encoded.has("runs"))
        assertFalse(encoded.has("align"))
        assertFalse(encoded.has("lineSpacing"))
        assertFalse(encoded.has("listKind"))

        val decoded = MobixElementCodec.decode(encoded, MobixAssetSource { null }) as TextElement
        assertEquals(plain, decoded)

        val doc = Document(
            pages = listOf(
                Page(
                    width = 595.0,
                    height = 842.0,
                    background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
                    layers = listOf(Layer(elements = listOf(plain))),
                ),
            ),
        )
        val synth = XoppSynthesis.synthesize(doc)
        assertNull(synth.document.bridge)
        assertEquals(listOf(plain), synth.document.pages.first().layers.first().elements)
    }

    @Test
    fun richTextCodecRoundTripsAllFields() {
        val rich = TextElement(
            font = "Inter",
            size = 14.0,
            x = 50.0,
            y = 80.0,
            color = 0xFF18181B.toInt(),
            content = "Bold text",
            id = "txt_rich",
            widthPt = 240.0,
            runs = listOf(
                TextRun(text = "Bold", bold = true, color = 0xFF2563EB.toInt(), highlightColor = 0xFFFEF08A.toInt()),
                TextRun(text = " text", italic = true, underline = true, strikethrough = true, font = "Georgia", size = 16.0),
            ),
            align = TextAlign.CENTER,
            lineSpacing = 1.4,
            listKind = TextListKind.BULLET,
        )
        assertTrue(rich.isRichOrWrapped)

        val encoded = MobixElementCodec.encode(rich, MobixAssetSink()) as JsonNode.Obj
        val decoded = MobixElementCodec.decode(encoded, MobixAssetSource { null }) as TextElement
        assertEquals(rich, decoded)
    }

    @Test
    fun wordWrapAndAlignmentComputeWrappedLinesAndBounds() {
        val wrapped = TextElement(
            font = "Inter",
            size = 12.0,
            x = 10.0,
            y = 10.0,
            color = 0xFF000000.toInt(),
            content = "One two three four five six seven eight",
            widthPt = 100.0,
            align = TextAlign.CENTER,
            lineSpacing = 1.5,
            listKind = TextListKind.NUMBERED,
        )
        val layout = RichTextLayout.layout(wrapped)
        assertTrue("Expected wrapped lines > 1, got ${layout.lines.size}", layout.lines.size > 1)
        assertEquals("1. ", layout.lines.first().prefix)
        assertNull(layout.lines[1].prefix)
        assertEquals(100.0, layout.boxWidthPt, 0.001)
        assertTrue(layout.lines.first().lineXOffsetPt > layout.lines.first().prefixWidthPt)

        val bounds = ElementBounds.of(wrapped)
        assertEquals(10.0, bounds.left, 0.001)
        assertEquals(110.0, bounds.right, 0.001)
        assertEquals(10.0 + layout.boxHeightPt, bounds.bottom, 0.001)
    }

    @Test
    fun richTextSynthesizesToXoppInkAndRevivesLosslessly() {
        val rich = TextElement(
            font = "Inter",
            size = 14.0,
            x = 40.0,
            y = 60.0,
            color = 0xFF18181B.toInt(),
            content = "Key point",
            id = "txt_bridge",
            widthPt = 180.0,
            runs = listOf(
                TextRun(text = "Key", bold = true, highlightColor = 0xFFFEF08A.toInt()),
                TextRun(text = " point", underline = true),
            ),
            align = TextAlign.LEFT,
            lineSpacing = 1.25,
            listKind = TextListKind.BULLET,
        )
        val doc = Document(
            pages = listOf(
                Page(
                    width = 595.0,
                    height = 842.0,
                    background = Background.Solid(0xFFFFFFFF.toInt(), "plain"),
                    layers = listOf(Layer(elements = listOf(rich))),
                ),
            ),
        )
        val synth = XoppSynthesis.synthesize(doc)
        val flatElements = synth.document.pages.first().layers.first().elements
        assertTrue(flatElements.any { it is Stroke && it.tool == Tool.HIGHLIGHTER })
        assertTrue(flatElements.any { it is Stroke && it.tool == Tool.PEN })
        assertTrue(flatElements.any { it is TextElement && it.content.contains("Key") })

        val revived = MobixMetaRevival.apply(synth.document)
        assertEquals(listOf(rich), revived.document.pages.first().layers.first().elements)
    }
}
