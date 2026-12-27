package com.mobixournal.desktop

import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.format.mobix.MobixDocument
import com.mobixournal.format.mobix.MobixMergeNotice
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.TextElement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopConflictMergeTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `opening mobix beside conflict sibling merges pages, archives sibling, and marks tab dirty`() {
        val dir = temp.newFolder("synced")
        val mainFile = File(dir, "notes.mobix")
        val conflictFile = File(dir, "notes.sync-conflict-20261227-120000-DEVICE1.mobix")

        val basePages = SyntheticNotebook.pages(2)
        val localDoc = Document(title = "notes", documentId = "doc_merge_1", pages = basePages)
        mainFile.writeBytes(MobixDocument.of(localDoc, "2.7.2", 1_000L).toBytes(1_000L))

        val remotePage1 = basePages[1].copy(
            layers = basePages[1].layers + Layer(listOf(TextElement("Sans", 12.0, 5.0, 5.0, 0, "from-remote"))),
        )
        val remoteDoc = Document(
            title = "notes",
            documentId = "doc_merge_1",
            pages = listOf(basePages[0], remotePage1),
        )
        conflictFile.writeBytes(MobixDocument.of(remoteDoc, "2.7.2", 2_000L).toBytes(2_000L))

        val loaded = DocumentLoader.load(mainFile)
        try {
            assertNotNull("merge note populated on open", loaded.mergeNote)
            assertTrue(loaded.mergeNote!!.startsWith("Sync conflict resolved:"))
            assertFalse("conflict sibling moved out of workspace dir", conflictFile.exists())
            val archived = File(dir, ".mobix-conflicts/${conflictFile.name}")
            assertTrue("conflict sibling archived under .mobix-conflicts/", archived.isFile)

            val texts = loaded.page(1).layers.flatMap { it.elements }.filterIsInstance<TextElement>()
            assertEquals(listOf("from-remote"), texts.map { it.content })

            val tab = DesktopTab(loaded)
            assertTrue("merged tab starts dirty so Save is enabled", tab.canSave)
            assertEquals(MobixMergeNotice.DESKTOP_BADGE_LABEL, "conflict merged")
            tab.notePublished(dirty = false)
            assertNull("merge note clears after clean save", loaded.mergeNote)
        } finally {
            loaded.close()
        }
    }
}
