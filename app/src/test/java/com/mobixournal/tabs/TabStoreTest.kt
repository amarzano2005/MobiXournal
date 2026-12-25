package com.mobixournal.tabs

import com.mobixournal.format.SaveFormat
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Two documents open at once must come back as two documents. The per-document background PDF fix
 * only holds if the tab it belongs to carries its own `pdfPath` all the way through a restart —
 * a session that collapsed both tabs onto one path is exactly the bug that blanked a pane.
 */
class TabStoreTest {

    @get:Rule val tmp = TemporaryFolder()

    /** The gzip shape, which is what the rest of this file is about; `TabSnapshotsTest` owns the native one. */
    private fun xoppStore(dir: java.io.File) = TabStore(dir, XoppSnapshots)

    private fun doc(width: Double) = Document(
        pages = listOf(Page(width, 100.0, Background.Solid(-1, "plain"), listOf(Layer(emptyList())))),
    )

    @Test fun aDroppedTabLeavesTheStoredSessionAndItsSnapshot() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        val session = TabSession(
            tabs = listOf(
                OpenTab("t1", "first.xopp", doc(111.0), "content://docs/1"),
                OpenTab("t2", "second.xopp", doc(222.0), "content://docs/2"),
            ),
            activeIndex = 1,
        )
        assertEquals(true, store.save(session))

        store.dropTab("t1")

        val back = store.load()!!
        assertEquals(listOf("second.xopp"), back.tabs.map { it.title })
        assertTrue("the dropped tab's snapshot is gone", !java.io.File(dir, "t1.xopp").exists())
    }

    @Test fun droppingTheLastTabLeavesNoSessionAtAll() {
        val store = xoppStore(tmp.newFolder())
        assertEquals(true, store.save(TabSession(listOf(OpenTab("t1", "only.xopp", doc(1.0))), 0)))

        store.dropTab("t1")

        assertNull(store.load())
    }

    @Test fun aTwoTabSessionRoundTripsWithItsOwnPdfPathPerTab() {
        val store = xoppStore(tmp.newFolder())
        val session = TabSession(
            tabs = listOf(
                OpenTab("t1", "first.xopp", doc(111.0), "content://docs/1", SaveFormat.ZIPPED, "/cache/pdf-1.pdf", 2),
                OpenTab("t2", "second.xopp", doc(222.0), "content://docs/2", SaveFormat.ZIPPED, "/cache/pdf-2.pdf", 5),
            ),
            activeIndex = 1,
        )

        assertEquals(true, store.save(session))
        val back = store.load()!!

        assertEquals(listOf("/cache/pdf-1.pdf", "/cache/pdf-2.pdf"), back.tabs.map { it.pdfPath })
        assertNotEquals(back.tabs[0].pdfPath, back.tabs[1].pdfPath)
        // Loading parses nothing: every tab comes back as a placeholder awaiting [hydrate].
        assertEquals(listOf(false, false), back.tabs.map { it.hydrated })
        // Each tab's snapshot is its own document, not the other tab's.
        assertEquals(111.0, store.hydrate(back.tabs[0]).document.pages[0].width, 0.0)
        assertEquals(222.0, store.hydrate(back.tabs[1]).document.pages[0].width, 0.0)
        assertEquals(listOf("t1", "t2"), back.tabs.map { it.id })
        assertEquals(listOf(2, 5), back.tabs.map { it.page })
        assertEquals(1, back.activeIndex)
    }

    @Test fun aTabWithNoPdfBackgroundRestoresWithoutOne() {
        val store = xoppStore(tmp.newFolder())
        store.save(TabSession(listOf(OpenTab("t1", "plain.xopp", doc(100.0))), 0))
        assertNull(store.load()!!.tabs[0].pdfPath)
    }

    @Test fun aTabWhoseSnapshotVanishedIsDroppedRatherThanRestoredEmpty() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        store.save(
            TabSession(
                listOf(OpenTab("t1", "a", doc(111.0), pdfPath = "/cache/pdf-1.pdf"), OpenTab("t2", "b", doc(222.0))),
                1,
            ),
        )
        java.io.File(dir, "t2.xopp").delete()

        val back = store.load()!!
        assertEquals(listOf("t1"), back.tabs.map { it.id })
        assertEquals("/cache/pdf-1.pdf", back.tabs[0].pdfPath)
        assertEquals(0, back.activeIndex)
    }

    @Test fun closingATabDeletesItsSnapshot() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        store.save(TabSession(listOf(OpenTab("t1", "a", doc(111.0)), OpenTab("t2", "b", doc(222.0))), 0))
        store.save(TabSession(listOf(OpenTab("t1", "a", doc(111.0))), 0))

        assertEquals(false, java.io.File(dir, "t2.xopp").exists())
        assertEquals(listOf("t1"), store.load()!!.tabs.map { it.id })
    }

    /** The lazy-restore hazard: persisting a session must not write placeholders over real snapshots. */
    @Test fun savingAnUnhydratedTabLeavesItsSnapshotAlone() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        store.save(TabSession(listOf(OpenTab("t1", "a", doc(111.0)), OpenTab("t2", "b", doc(222.0))), 1))

        // Restore (t1 comes back unhydrated) and persist again, as a tab switch would.
        val back = store.load()!!
        store.save(back)

        assertEquals(111.0, store.hydrate(store.load()!!.tabs[0]).document.pages[0].width, 0.0)
    }

    /** Handing a not-yet-parsed tab to the other pane copies its snapshot under the copy's new id. */
    @Test fun adoptingATabCarriesItsSnapshotToTheOtherStore() {
        val left = xoppStore(tmp.newFolder())
        val right = xoppStore(tmp.newFolder())
        left.save(TabSession(listOf(OpenTab("t1", "a", doc(111.0))), 0))

        assertEquals(true, right.adopt(left, "t1", "t9"))

        val copy = right.hydrate(OpenTab("t9", "a", doc(1.0), hydrated = false))
        assertEquals(111.0, copy.document.pages[0].width, 0.0)
    }

    @Test fun hydratingAnAlreadyLoadedTabIsANoOp() {
        val tab = OpenTab("t1", "a", doc(111.0))
        assertEquals(tab, xoppStore(tmp.newFolder()).hydrate(tab))
    }

    @Test fun noSessionOnDiskLoadsAsNull() {
        assertNull(xoppStore(tmp.newFolder()).load())
    }

    /**
     * A snapshot that can't be parsed must never be replaced by the blank placeholder that stands in
     * for it. A truncated file (a kill mid-write) used to hydrate to an empty document that the next
     * persist wrote straight back over the file — the strokes were then gone for good.
     */
    @Test fun anUnreadableSnapshotIsNotOverwrittenByABlankPlaceholder() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        store.save(TabSession(listOf(OpenTab("t1", "a", doc(111.0))), 0))
        // Truncate the snapshot so it exists but no longer parses.
        java.io.File(dir, "t1.xopp").writeText("not gzip")

        val back = store.load()!!
        val hydrated = store.hydrate(back.tabs[0])

        // It stays unhydrated, so nothing can blank it...
        assertEquals(false, hydrated.hydrated)
        // ...and re-persisting the session leaves the bytes exactly as they were.
        store.save(back)
        assertEquals("not gzip", java.io.File(dir, "t1.xopp").readText())
    }

    /**
     * A tab whose document is still being fetched (a slow remote/cloud open) must not be written:
     * its placeholder is not the tab's content, and the canvas still holds the previous document.
     */
    @Test fun aTabStillOpeningKeepsItsPreviousSnapshot() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        store.save(TabSession(listOf(OpenTab("t1", "a", doc(111.0))), 0))

        // Re-save the same id as an in-flight fetch: placeholder document, opening = true.
        store.save(TabSession(listOf(OpenTab("t1", "a", doc(999.0), opening = true)), 0))

        assertEquals(111.0, store.hydrate(store.load()!!.tabs[0]).document.pages[0].width, 0.0)
    }

    /** A tab with no snapshot at all is an honest blank, not a permanently stuck placeholder. */
    @Test fun aMissingSnapshotHydratesToABlankDocument() {
        val store = xoppStore(tmp.newFolder())
        val tab = OpenTab("gone", "x", doc(1.0), hydrated = false)
        assertEquals(true, store.hydrate(tab).hydrated)
    }

    @Test fun saveAndDropTabLeaveNoTempFilesAndKeepIndexIntact() {
        val dir = tmp.newFolder()
        val store = xoppStore(dir)
        val s = TabSession(listOf(OpenTab("t1", "a.xopp", doc(100.0)), OpenTab("t2", "b.xopp", doc(200.0))), 1)
        assertTrue(store.save(s))
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        store.dropTab("t1")
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        val loaded = store.load()!!
        assertEquals(listOf("t2"), loaded.tabs.map { it.id })
    }

    @Test fun adoptedSnapshotSurvivesConcurrentStaleSaveUntilClaimed() {
        val leftDir = tmp.newFolder()
        val rightDir = tmp.newFolder()
        val left = xoppStore(leftDir)
        val right = xoppStore(rightDir)
        val t1 = OpenTab("t1", "a.xopp", doc(111.0))
        val t2 = OpenTab("t2", "b.xopp", doc(222.0))
        assertTrue(left.save(TabSession(listOf(t1), 0)))
        assertTrue(right.save(TabSession(listOf(t2), 0)))

        // Right adopts t1 as t9, then a stale save containing only t2 runs before t9 is persisted.
        assertTrue(right.adopt(left, "t1", "t9"))
        assertTrue(right.save(TabSession(listOf(t2), 0)))
        assertTrue("pending adopted snapshot must survive stale save", java.io.File(rightDir, "t9.xopp").isFile)

        // Once t9 is claimed by a session save, a later save without t9 sweeps it normally.
        assertTrue(right.save(TabSession(listOf(t2, OpenTab("t9", "a.xopp", doc(111.0), hydrated = false)), 0)))
        assertTrue(right.save(TabSession(listOf(t2), 0)))
        assertTrue("claimed then closed snapshot must be swept", !java.io.File(rightDir, "t9.xopp").exists())
    }

    @Test fun formatSwitchDoesNotDeleteRetainedPreviousSnapshot() {
        val dir = tmp.newFolder()
        val retained = mutableSetOf<String>()
        val seam = object : TabSnapshots {
            override fun suffixFor(tab: OpenTab) =
                if (tab.format == SaveFormat.MOBIX) TabSnapshots.MOBIX_SUFFIX else TabSnapshots.XOPP_SUFFIX
            override fun write(file: java.io.File, tab: OpenTab, sources: SnapshotSources) {
                file.writeText("${tab.format.name}:${tab.document.pages[0].width}")
            }
            override fun read(file: java.io.File, tab: OpenTab): SnapshotRead? = null
            override fun isFileRetained(file: java.io.File): Boolean = file.absolutePath in retained
        }
        val store = TabStore(dir, seam)
        val mobixFile = java.io.File(dir, "t1.mobix")
        val xoppFile = java.io.File(dir, "t1.xopp")

        assertTrue(store.save(TabSession(listOf(OpenTab("t1", "a.mobix", doc(111.0), format = SaveFormat.MOBIX)), 0)))
        assertTrue(mobixFile.isFile)
        retained.add(mobixFile.absolutePath)

        // Switching format to ORIGINAL (.xopp) must keep the retained .mobix archive alive.
        assertTrue(store.save(TabSession(listOf(OpenTab("t1", "a.xopp", doc(111.0), format = SaveFormat.ORIGINAL)), 0)))
        assertTrue(xoppFile.isFile)
        assertTrue("retained .mobix snapshot must not be deleted on format switch", mobixFile.isFile)

        // Once no longer retained, the next save removes the stale .mobix sibling.
        retained.clear()
        assertTrue(store.save(TabSession(listOf(OpenTab("t1", "a.xopp", doc(111.0), format = SaveFormat.ORIGINAL)), 0)))
        assertTrue("unretained stale .mobix snapshot should be deleted", !mobixFile.exists())
        assertTrue(xoppFile.isFile)
    }
}
