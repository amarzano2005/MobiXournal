package com.mobixournal.panes

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.tabs.OpenTab
import com.mobixournal.tabs.TabStore
import com.mobixournal.tabs.XoppSnapshots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** [MirrorSync] fans an edit out to the other views of a document — once per pass, not per edit. */
class MirrorSyncTest {

    @get:Rule val temp = TemporaryFolder()

    private fun pane() = EditorPane(TabStore(temp.newFolder(), XoppSnapshots))

    /** A one-page document whose page width doubles as an identity marker in the assertions. */
    private fun doc(width: Double) =
        Document(pages = listOf(Page(width, 100.0, Background.Solid(-1, "plain"), listOf(Layer(emptyList())))))

    /** Two panes, each showing a tab that is a view of the same document key. */
    private fun mirroredPanes(): Triple<EditorPane, EditorPane, MutableList<Runnable>> {
        val left = pane()
        val right = pane()
        val key = "doc-1"
        left.tabs.open(OpenTab("a", "t", doc(1.0), docKey = key))
        right.tabs.open(OpenTab("b", "t", doc(1.0), docKey = key))
        return Triple(left, right, mutableListOf())
    }

    @Test
    fun `edits are coalesced into a single scheduled pass`() {
        val (left, right, posted) = mirroredPanes()
        val sync = MirrorSync(listOf(left, right)) { posted += it }

        sync.propagate(left, doc(2.0))
        sync.propagate(left, doc(3.0))
        sync.propagate(left, doc(4.0))

        assertEquals("three edits, one scheduled pass", 1, posted.size)
        assertEquals("nothing applied before the pass runs", 1.0, right.tabs.active!!.document.pages[0].width, 0.0)

        posted.single().run()
        assertEquals("the last edit wins", 4.0, right.tabs.active!!.document.pages[0].width, 0.0)
    }

    @Test
    fun `every view of the document gets the same instance, hydrated`() {
        val (left, right, posted) = mirroredPanes()
        val sync = MirrorSync(listOf(left, right)) { posted += it }
        val edited = doc(9.0)

        sync.propagate(left, edited)
        posted.single().run()

        for (p in listOf(left, right)) {
            val tab = p.tabs.active!!
            assertSame("one shared graph, not a copy per tab", edited, tab.document)
            assertEquals(true, tab.hydrated)
        }
    }

    @Test
    fun `a mirrored edit registers one shared history for the document`() {
        val (left, right, posted) = mirroredPanes()
        val sessions = DocumentSessions()
        val sync = MirrorSync(listOf(left, right), sessions) { posted += it }

        sync.propagate(left, doc(7.0))
        posted.single().run()

        assertEquals("one stack for the key both views share", setOf("doc-1"), sessions.keys())
    }

    @Test
    fun `flush applies a pending edit immediately`() {
        val (left, right, posted) = mirroredPanes()
        val sync = MirrorSync(listOf(left, right)) { posted += it }

        sync.propagate(left, doc(5.0))
        sync.flush()

        assertEquals(5.0, right.tabs.active!!.document.pages[0].width, 0.0)
        posted.single().run() // the scheduled pass then finds nothing left to do
        assertEquals(5.0, right.tabs.active!!.document.pages[0].width, 0.0)
    }

    @Test
    fun `a document open in one pane only schedules nothing`() {
        val left = pane()
        left.tabs.open(OpenTab("a", "t", doc(1.0), docKey = "solo"))
        val posted = mutableListOf<Runnable>()
        val sync = MirrorSync(listOf(left)) { posted += it }

        sync.propagate(left, doc(2.0))

        assertEquals(0, posted.size)
    }

    @Test
    fun `adoptIdentity updates snapshot tabs without overwriting newer edits`() {
        val (left, right, posted) = mirroredPanes()
        val sync = MirrorSync(listOf(left, right)) { posted += it }
        val snapshot = left.tabs.active!!.document
        val identified = doc(1.0)
        val newer = doc(4.0)

        right.tabs.updateMatching({ true }) { it.copy(document = newer) }
        sync.propagate(left, newer)
        sync.adoptIdentity(left, snapshot, identified)

        assertSame("left tab holding snapshot adopts identified", identified, left.tabs.active!!.document)
        assertSame("right tab with newer edit is preserved", newer, right.tabs.active!!.document)
        posted.single().run()
        assertSame("pending newer edit is not clobbered by adoptIdentity", newer, left.tabs.active!!.document)
    }

    @Test
    fun `two distinct mirrored docKeys flush without overwriting each other and mark dirty`() {
        val left = pane()
        val right = pane()
        left.tabs.open(OpenTab("a1", "docA", doc(1.0), docKey = "key-A"))
        right.tabs.open(OpenTab("b1", "docA", doc(1.0), docKey = "key-A"))
        left.tabs.open(OpenTab("a2", "docB", doc(2.0), docKey = "key-B"))
        right.tabs.open(OpenTab("b2", "docB", doc(2.0), docKey = "key-B"))
        val posted = mutableListOf<Runnable>()
        val sync = MirrorSync(listOf(left, right)) { posted += it }

        val editedB = doc(20.0)
        sync.propagate(left, editedB)
        left.tabs.select(0) // switch active to key-A
        val editedA = doc(10.0)
        sync.propagate(left, editedA)

        posted.single().run()
        val rightA = right.tabs.tabs.first { it.docKey == "key-A" }
        val rightB = right.tabs.tabs.first { it.docKey == "key-B" }
        assertSame(editedA, rightA.document)
        assertEquals(true, rightA.unsavedEdits)
        assertSame(editedB, rightB.document)
        assertEquals(true, rightB.unsavedEdits)
    }

    @Test
    fun `adoptIdentity with explicit docKey updates background tabs even after active switched`() {
        val (left, right, posted) = mirroredPanes()
        val sync = MirrorSync(listOf(left, right)) { posted += it }
        val snapshot = left.tabs.active!!.document
        right.tabs.updateMatching({ it.id == "b" }) { it.copy(document = snapshot) }
        val identified = doc(1.0).copy(documentId = "id-1")
        left.tabs.open(OpenTab("other", "other", doc(5.0), docKey = "other-key"))

        sync.adoptIdentity(left, snapshot, identified, docKey = "doc-1")

        assertSame(identified, left.tabs.tabs.first { it.id == "a" }.document)
        assertSame(identified, right.tabs.tabs.first { it.id == "b" }.document)
    }
}
