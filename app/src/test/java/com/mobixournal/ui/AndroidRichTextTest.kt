package com.mobixournal.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidRichTextTest {

    @Test
    fun `activeRunStyle inspects non-empty selection without trailing run bleed`() {
        val runs = listOf(
            TextRun(text = "Hello", bold = true),
            TextRun(text = " World", bold = false),
        )
        val style = AndroidRichText.activeRunStyle(
            runs = runs,
            selectionStart = 0,
            selectionEnd = 5,
            baseFont = "Sans",
            baseSize = 12.0,
            baseColor = 0xFF000000.toInt(),
        )
        assertTrue(style.bold)
    }

    @Test
    fun `applyStyle normalizes base bold so toggling off works on legacy run`() {
        val updated = AndroidRichText.applyStyle(
            runs = emptyList(),
            plainText = "Bold text",
            selStart = 0,
            selEnd = 4,
            baseFont = "Sans Bold",
        ) { it.copy(bold = false) }

        assertEquals(2, updated.size)
        assertEquals("Bold", updated[0].text)
        assertEquals(false, updated[0].bold)
        assertEquals(" text", updated[1].text)
        assertEquals(true, updated[1].bold)
    }

    @Test
    fun `syncRunsWithTextChange applies typingStyle to inserted characters`() {
        val oldRuns = listOf(TextRun(text = "ac", bold = false))
        val typing = AndroidRichText.ResolvedRunStyle(
            font = "Sans",
            size = 14.0,
            bold = true,
            italic = false,
            underline = true,
            strikethrough = false,
            color = 0xFF112233.toInt(),
            highlightColor = null,
        )
        val synced = AndroidRichText.syncRunsWithTextChange(
            oldRuns = oldRuns,
            oldText = "ac",
            newText = "abc",
            baseFont = "Sans",
            typingStyle = typing,
        )
        assertEquals(3, synced.size)
        assertEquals("a", synced[0].text)
        assertEquals(false, synced[0].bold)
        assertEquals("b", synced[1].text)
        assertEquals(true, synced[1].bold)
        assertEquals(true, synced[1].underline)
        assertEquals("c", synced[2].text)
    }

    @Test
    fun `toAnnotatedString composites selection overlay over highlight`() {
        val runs = listOf(TextRun(text = "Hi", highlightColor = 0x80FFE066.toInt()))
        val annotated = AndroidRichText.toAnnotatedString(
            plainText = "Hi",
            runs = runs,
            baseFont = "Sans",
            baseSizePt = 12.0,
            baseColorArgb = 0xFF000000.toInt(),
            scale = 1f,
            density = Density(1f),
            selStart = 0,
            selEnd = 2,
            selectionOverlay = Color(0x602563EB),
        )
        assertEquals(2, annotated.spanStyles.size)
        assertFalse(annotated.spanStyles[1].item.background == Color.Transparent)
    }

    @Test
    fun `listVisualTransformation prefixes paragraphs and maps offsets`() {
        val vt = AndroidRichText.listVisualTransformation(TextListKind.BULLET)
        val transformed = vt.filter(AnnotatedString("one\ntwo"))
        assertEquals("• one\n• two", transformed.text.text)
        assertEquals(2, transformed.offsetMapping.originalToTransformed(0))
        assertEquals(8, transformed.offsetMapping.originalToTransformed(4))
        assertEquals(0, transformed.offsetMapping.transformedToOriginal(0))
        assertEquals(4, transformed.offsetMapping.transformedToOriginal(8))
    }

    @Test
    fun `highlight toggle removes existing highlight`() {
        val session = InlineTextSession(1L, 0, null, false, 10.0, 20.0)
        val state = InlineTextBoxState(session, TextDefaults())
        state.toggleHighlight(0x80FFE066.toInt())
        assertNotNull(state.activeStyle().highlightColor)
        state.toggleHighlight(0x80FFE066.toInt())
        assertNull(state.activeStyle().highlightColor)
    }

    @Test
    fun `toAnnotatedString preserves legacy baseFont bold when runs are empty`() {
        val annotated = AndroidRichText.toAnnotatedString(
            plainText = "Legacy",
            runs = emptyList(),
            baseFont = "Sans Bold",
            baseSizePt = 12.0,
            baseColorArgb = 0xFF000000.toInt(),
            scale = 1f,
            density = Density(1f),
        )
        assertEquals(1, annotated.spanStyles.size)
        assertEquals(FontWeight.Bold, annotated.spanStyles[0].item.fontWeight)
    }

    @Test
    fun `richVisualTransformation styles runs and prepends list bullets`() {
        val vt = AndroidRichText.richVisualTransformation(
            runs = listOf(TextRun(text = "Item", bold = true)),
            baseFont = "Sans",
            baseSizePt = 12.0,
            baseColorArgb = 0xFF000000.toInt(),
            listKind = TextListKind.BULLET,
            scale = 1f,
            density = Density(1f),
            selStart = 0,
            selEnd = 0,
            selectionOverlay = null,
        )
        val transformed = vt.filter(AnnotatedString("Item"))
        assertEquals("• Item", transformed.text.text)
        assertEquals(1, transformed.text.spanStyles.size)
        assertEquals(2, transformed.text.spanStyles[0].start)
        assertEquals(6, transformed.text.spanStyles[0].end)
        assertEquals(FontWeight.Bold, transformed.text.spanStyles[0].item.fontWeight)
    }

    @Test
    fun `wordRangeAt selects whole word around interior or trailing offset`() {
        val text = "Hello, world!"
        assertEquals(TextRange(0, 5), AndroidRichText.wordRangeAt(text, 2))
        assertEquals(TextRange(0, 5), AndroidRichText.wordRangeAt(text, 5))
        assertEquals(TextRange(7, 12), AndroidRichText.wordRangeAt(text, 9))
        assertEquals(TextRange(7, 12), AndroidRichText.wordRangeAt(text, 12))
        assertEquals(TextRange.Zero, AndroidRichText.wordRangeAt("", 0))
    }

    @Test
    fun `wordRangeAt never returns collapsed range on whitespace in non-empty text`() {
        val spaced = "Hello   world  "
        val middleGap = AndroidRichText.wordRangeAt(spaced, 6)
        assertTrue(!middleGap.collapsed)
        val trailing = AndroidRichText.wordRangeAt(spaced, spaced.length)
        assertTrue(!trailing.collapsed)
        val onlySpaces = AndroidRichText.wordRangeAt("   ", 1)
        assertEquals(TextRange(0, 3), onlySpaces)
    }

    @Test
    fun `originalToTransformedOffset accounts for bullet prefix`() {
        assertEquals(2, AndroidRichText.originalToTransformedOffset(TextListKind.BULLET, "one\ntwo", 0))
        assertEquals(8, AndroidRichText.originalToTransformedOffset(TextListKind.BULLET, "one\ntwo", 4))
    }

    @Test
    fun `transformedToOriginalOffset maps bullet prefix offsets back cleanly`() {
        assertEquals(0, AndroidRichText.transformedToOriginalOffset(TextListKind.BULLET, "one\ntwo", 1))
        assertEquals(1, AndroidRichText.transformedToOriginalOffset(TextListKind.BULLET, "one\ntwo", 3))
        assertEquals(4, AndroidRichText.transformedToOriginalOffset(TextListKind.BULLET, "one\ntwo", 8))
    }
}
