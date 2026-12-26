package com.mobixournal.io

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The staged archive of an open `.mobix` outlives the open call.
 *
 * A deferred recording payload, the audio index's own reader and a repack save all read those bytes
 * after the open has returned, so a copy [DocumentIo] staged is the session's to keep — and to delete
 * with the document, never with the open. A tab's own snapshot is read through the same path and is
 * **not** the session's to delete.
 */
class MobixOpenSessionsTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun aStagedOpenArchiveIsRetainedUntilTheSessionLetsTheDocumentGo() {
        val staged = temp.newFile("open-staged.mobix").apply { writeText("archive") }
        val sessions = MobixOpenSessions()
        sessions.remember("doc_a", staged, "content://doc/a", owned = true)

        assertTrue("an open document keeps the bytes its records read", sessions.retains(staged))
        sessions.prune(listOf("doc_a"))
        assertTrue("a document still open keeps its archive", staged.isFile)

        sessions.prune(emptyList())
        assertFalse("the copy is the session's, so it goes with the document", staged.isFile)
    }

    @Test
    fun aSnapshotAnOpenWasReadFromIsNeverDeletedByTheSweep() {
        val snapshot = temp.newFile("tab-1.mobix").apply { writeText("snapshot") }
        val sessions = MobixOpenSessions()
        sessions.remember("doc_b", snapshot, null, owned = false)

        sessions.prune(emptyList())

        assertTrue("a tab's own snapshot is not ours to delete", snapshot.isFile)
    }

    @Test
    fun duplicateOpensRetainBothStagedArchivesAndSnapshotHydrateKeepsRepackSource() {
        val staged1 = temp.newFile("open-1.mobix").apply { writeText("v1") }
        val staged2 = temp.newFile("open-2.mobix").apply { writeText("v2") }
        val snapshot = temp.newFile("tab-snap.mobix").apply { writeText("snap") }
        val sessions = MobixOpenSessions()

        sessions.remember("doc_dup", staged1, "content://doc/dup", owned = true)
        sessions.remember("doc_dup", staged2, "content://doc/dup", owned = true)
        sessions.remember("doc_dup", snapshot, null, owned = false)

        assertTrue("first open archive must remain retained", sessions.retains(staged1))
        assertTrue("second open archive must remain retained", sessions.retains(staged2))
        assertTrue("snapshot archive must remain retained", sessions.retains(snapshot))

        val doc = com.mobixournal.render.blankDocument().copy(documentId = "doc_dup")
        assertTrue(sessions.stagedOf(doc) == snapshot)
        assertTrue(staged1.isFile && staged2.isFile && snapshot.isFile)

        // Pruning away doc_dup deletes owned staged files but never the non-owned snapshot.
        sessions.prune(emptyList())
        assertFalse("owned staged1 should be deleted on prune", staged1.exists())
        assertFalse("owned staged2 should be deleted on prune", staged2.exists())
        assertTrue("non-owned snapshot must never be deleted on prune", snapshot.isFile)
    }

    @Test
    fun pruneKeepsStagedFileIfAnotherSurvivingDocumentStillRetainsPath() {
        val shared = temp.newFile("shared.mobix").apply { writeText("shared") }
        val sessions = MobixOpenSessions()

        sessions.remember("doc_1", shared, "content://doc/1", owned = true)
        sessions.remember("doc_2", shared, "content://doc/2", owned = false)

        sessions.prune(listOf("doc_2"))
        assertTrue("shared file must remain while doc_2 retains its path", shared.isFile)

        sessions.prune(emptyList())
        assertTrue("last surviving entry was owned=false so file stays", shared.isFile)
    }

    @Test
    fun pruneReturnsReleasedPathsAndOmitsRetainedSharedPaths() {
        val shared = temp.newFile("shared-return.mobix").apply { writeText("shared") }
        val solo = temp.newFile("solo-return.mobix").apply { writeText("solo") }
        val sessions = MobixOpenSessions()

        sessions.remember("doc_1", shared, null, owned = false)
        sessions.remember("doc_2", shared, null, owned = false)
        sessions.remember("doc_1", solo, null, owned = true)

        val releasedFirst = sessions.prune(listOf("doc_2"))
        assertTrue(solo.absolutePath in releasedFirst)
        assertFalse(shared.absolutePath in releasedFirst)

        val releasedSecond = sessions.prune(emptyList())
        assertTrue(shared.absolutePath in releasedSecond)
    }

    @Test
    fun multipleSimultaneouslyOpenedDocumentsKeepUneditedEligibility() {
        val docA = com.mobixournal.render.blankDocument().copy(title = "A")
        val docB = com.mobixournal.render.blankDocument().copy(title = "B")
        val sessions = MobixOpenSessions()

        sessions.opened(docA)
        sessions.opened(docB)

        assertTrue("docA must stay eligible for verbatim snapshot", sessions.openedUnedited(docA))
        assertTrue("docB must stay eligible for verbatim snapshot", sessions.openedUnedited(docB))
        assertFalse("edited copy must not match", sessions.openedUnedited(docA.copy(title = "A2")))
    }
}
