package com.mobixournal.ui

import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Document
import com.mobixournal.io.saveNameFor
import com.mobixournal.tabs.OpenTab
import com.mobixournal.tabs.retargetUntitledFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The format policy's user-facing half: a **new** document is born in the user's chosen format, the
 * recommended one is `.mobix`, and each choice's label says which file it writes.
 *
 * The policy itself lives in `docs/mobix-format.md`; what is pinned here is the part a code change can
 * break silently — a default that drifts back to `.xopp`, a choice mapped to the wrong [SaveFormat]
 * (so the picker offers `notes.xopp` and the writer emits `.mobix`), or a label that stops naming the
 * extension the file lands with.
 */
class NewDocumentFormatTest {

    @Test
    fun `the recommended default is the app's own document`() {
        assertEquals(NewDocumentFormat.MOBIX, AppSettings().newDocumentFormat)
        assertEquals(SaveFormat.MOBIX, NewDocumentFormat.MOBIX.format)
    }

    @Test
    fun `the choice is between the two documents, not the legacy ZIP package`() {
        assertEquals(
            "one choice per document kind: the app's own, and the desktop's",
            listOf(SaveFormat.MOBIX, SaveFormat.ORIGINAL),
            NewDocumentFormat.values().map { it.format },
        )
    }

    @Test
    fun `each choice writes the extension its label names`() {
        // The label is what the user reads and what the file manager shows, so it has to be the suffix
        // that actually lands on disk — the picker's name comes from the format, not from the label.
        for (choice in NewDocumentFormat.values()) {
            val suffix = saveNameFor("notes", choice.format).substringAfterLast('.')
            assertTrue(
                "${choice.name}'s label \"${choice.label}\" must name the .$suffix file it writes",
                choice.label.contains(".$suffix"),
            )
        }
    }

    @Test
    fun `the interchange choice is the one desktop Xournal++ opens without an export`() {
        // `.mobix` opens in MobiXournal Desktop (or Save As to .xopp for third-party tools); .xopp does not need conversion.
        assertEquals(1, NewDocumentFormat.values().count { it.format == SaveFormat.ORIGINAL })
        assertTrue(NewDocumentFormat.XOPP.label.contains(".xopp"))
    }

    @Test
    fun `changing the new-document format retargets open untitled tabs only`() {
        val untitled = OpenTab(
            id = "t1",
            title = "Untitled",
            document = Document(),
            uri = null,
            format = SaveFormat.MOBIX,
        )
        assertEquals(SaveFormat.ORIGINAL, retargetUntitledFormat(untitled, "Untitled", SaveFormat.ORIGINAL).format)

        val opened = untitled.copy(uri = "content://docs/1", format = SaveFormat.MOBIX)
        assertEquals(SaveFormat.MOBIX, retargetUntitledFormat(opened, "Untitled", SaveFormat.ORIGINAL).format)

        val readOnly = untitled.copy(isReadOnly = true, format = SaveFormat.MOBIX)
        assertEquals(SaveFormat.MOBIX, retargetUntitledFormat(readOnly, "Untitled", SaveFormat.ORIGINAL).format)

        val named = untitled.copy(title = "lecture.mobix", format = SaveFormat.MOBIX)
        assertEquals(SaveFormat.MOBIX, retargetUntitledFormat(named, "Untitled", SaveFormat.ORIGINAL).format)
    }

    @Test
    fun `overflow hero card format badge reflects sticky SaveFormat even when untitled`() {
        assertEquals(".xopp", documentFormatBadge("Untitled", SaveFormat.ORIGINAL, isReadOnly = false, hasPdfBackground = false, embedPdf = false))
        assertEquals(".mobix", documentFormatBadge("Untitled", SaveFormat.MOBIX, isReadOnly = false, hasPdfBackground = false, embedPdf = false))
        assertEquals(".xopp", documentFormatBadge("notes", SaveFormat.ZIPPED, isReadOnly = false, hasPdfBackground = true, embedPdf = true))
        assertEquals("Read-only", documentFormatBadge("notes.xopp", SaveFormat.ORIGINAL, isReadOnly = true, hasPdfBackground = true, embedPdf = true))
    }

    @Test
    fun `overflow hero card title strips known document extensions`() {
        assertEquals("00) APPUNTI COMPLETI", displayDocumentTitle("00) APPUNTI COMPLETI.mobix"))
        assertEquals("notes", displayDocumentTitle("notes.XOPP"))
        assertEquals("slides", displayDocumentTitle("slides.pdf"))
        assertEquals("legacy", displayDocumentTitle("legacy.xoj"))
        assertEquals("Untitled", displayDocumentTitle("Untitled"))
        assertEquals(".mobix", displayDocumentTitle(".mobix"))
    }
}
