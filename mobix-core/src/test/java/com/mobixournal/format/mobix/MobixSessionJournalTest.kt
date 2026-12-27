package com.mobixournal.format.mobix

import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.withPage
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MobixSessionJournalTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun baselineArchive(): File {
        val file = File(temp.root, "session.mobix")
        SyntheticNotebook.write(file, SyntheticNotebook.pages(10))
        val opened = file.inputStream().use(MobixContainer::open)
        file.outputStream().use { out ->
            MobixContainer.save(
                opened.entries + MobixContainer.Entry("entries/future", "keep-me".toByteArray()),
                out,
            )
        }
        return file
    }

    @Test
    fun `appendDelta leaves baseline untouched, layers edits, and compacts atomically`() {
        val baseline = baselineArchive()
        val initialBytes = baseline.readBytes()
        val journal = MobixSessionJournal(baseline)

        val editedDoc = MobixEntrySource.fromFile(baseline).use { source ->
            val doc = MobixDocument.open(source).toDocument()
            val page0 = doc.pages[0]
            doc.withPage(0, page0.copy(layers = page0.layers + Layer(listOf(TextElement("Sans", 12.0, 4.0, 5.0, 0, "hello")))))
        }

        journal.layered().use { source ->
            val prev = requireNotNull(MobixManifest.read(source))
            val reuse = MobixPageReuse.of(editedDoc.pages, source, prev.canvasMode, prev)
            val plan = MobixDocument.of(editedDoc, "2.7.2", 10_000L, reuse = reuse, previousManifest = prev)
                .encode(10_000L, reuse = reuse)
            val delta = journal.appendDelta(plan, source, sequence = 100L)
            assertTrue(delta.isFile)
        }

        assertArrayEquals("baseline archive unchanged after delta append", initialBytes, baseline.readBytes())
        assertTrue(journal.hasUncompactedDeltas())
        assertEquals(1, journal.records().size)

        journal.layered().use { layered ->
            val doc = MobixDocument.open(layered).toDocument()
            val texts = doc.pages[0].layers.flatMap { it.elements }.filterIsInstance<TextElement>()
            assertEquals(listOf("hello"), texts.map { it.content })
            assertEquals("keep-me", layered.readBytes("entries/future")?.toString(Charsets.UTF_8))
        }

        journal.compact()
        assertFalse(journal.hasUncompactedDeltas())
        assertTrue("superseded deltas cleaned after watermarked compact", journal.records().isEmpty())
        assertEquals(100L, ZipCommentWatermark.read(baseline))

        MobixEntrySource.fromFile(baseline).use { source ->
            val doc = MobixDocument.open(source).toDocument()
            val texts = doc.pages[0].layers.flatMap { it.elements }.filterIsInstance<TextElement>()
            assertEquals(listOf("hello"), texts.map { it.content })
            assertEquals("keep-me", source.readBytes("entries/future")?.toString(Charsets.UTF_8))
        }
    }

    @Test
    fun `shouldCompact triggers at 16 delta records`() {
        val baseline = baselineArchive()
        val journal = MobixSessionJournal(baseline)
        repeat(15) { i ->
            File(temp.root, "${baseline.name}.delta-${(i + 1).toString().padStart(20, '0')}.zip").writeBytes(byteArrayOf(1))
        }
        assertFalse(journal.shouldCompact())
        File(temp.root, "${baseline.name}.delta-${16.toString().padStart(20, '0')}.zip").writeBytes(byteArrayOf(1))
        assertTrue(journal.shouldCompact())
    }
}
