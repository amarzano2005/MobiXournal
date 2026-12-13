package com.mobixournal.desktop

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mobixournal.desktop.tools.DesktopRichText
import com.mobixournal.desktop.tools.TextBoxDraft
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopRichTextTest {

    @Test
    fun selectionStyleSplitsAndMergesRunsCleanly() {
        val runs = DesktopRichText.applyStyle(
            runs = null,
            fallbackText = "Hello World",
            range = TextRange(0, 5),
        ) { it.copy(bold = true, color = 0xFF2563EB.toInt()) }

        assertEquals(2, runs.size)
        assertEquals("Hello", runs[0].text)
        assertTrue(runs[0].bold)
        assertEquals(0xFF2563EB.toInt(), runs[0].color)
        assertEquals(" World", runs[1].text)
        assertFalse(runs[1].bold)
    }

    @Test
    fun typingSyncPreservesSurroundingRunStyles() {
        val initial = listOf(
            TextRun(text = "Bold", bold = true),
            TextRun(text = " plain", bold = false),
        )
        val updated = DesktopRichText.syncRunsWithTextChange(initial, "Bold plain", "Bold! plain")
        assertEquals(2, updated.size)
        assertEquals("Bold!", updated[0].text)
        assertTrue(updated[0].bold)
        assertEquals(" plain", updated[1].text)
        assertFalse(updated[1].bold)
    }

    @Test
    fun draftMoveResizeAndFormattingProduceRichTextElement() {
        val draft = TextBoxDraft(
            tabKey = "note.mobix",
            page = 0,
            pageW = 595.0,
            pageH = 842.0,
            x = 40.0,
            y = 50.0,
            size = 14.0,
            colour = 0xFF18181B.toInt(),
            widthPt = 200.0,
            typing = TextFieldValue("Alpha Beta", TextRange(0, 5)),
        )
            .movedBy(15.0, 25.0)
            .resizedTo(280.0)
            .withRunStyle { it.copy(highlightColor = 0xFFFEF08A.toInt()) }
            .copy(align = TextAlign.CENTER, lineSpacing = 1.4, listKind = TextListKind.BULLET)

        val el = draft.element()
        assertEquals(55.0, el.x, 0.001)
        assertEquals(75.0, el.y, 0.001)
        assertEquals(280.0, el.widthPt ?: 0.0, 0.001)
        assertEquals(TextAlign.CENTER, el.align)
        assertEquals(1.4, el.lineSpacing, 0.001)
        assertEquals(TextListKind.BULLET, el.listKind)
        assertEquals(0xFFFEF08A.toInt(), el.runs?.first()?.highlightColor)
        assertNull(el.runs?.last()?.highlightColor)
    }

    @Test
    fun collapsedCursorTypingStyleAppliesOnlyToNewlyTypedCharacters() {
        val initial = TextBoxDraft(
            tabKey = "note.mobix",
            page = 0,
            pageW = 595.0,
            pageH = 842.0,
            x = 40.0,
            y = 50.0,
            size = 14.0,
            colour = 0xFF18181B.toInt(),
            typing = TextFieldValue("Hello", TextRange(5)),
        )
        val withBoldCursor = initial.withRunStyle { it.copy(bold = true) }
        val typed = withBoldCursor.withField(TextFieldValue("Hello World", TextRange(11)))
        val runs = typed.runs!!
        assertEquals(2, runs.size)
        assertEquals("Hello", runs[0].text)
        assertFalse(runs[0].bold)
        assertEquals(" World", runs[1].text)
        assertTrue(runs[1].bold)
    }
}
