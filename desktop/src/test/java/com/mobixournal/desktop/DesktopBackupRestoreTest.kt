package com.mobixournal.desktop

import com.mobixournal.desktop.io.DesktopBackupStore
import com.mobixournal.desktop.io.DesktopContainer
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopRecovery
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopHome
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.openFailureFor
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.withPage
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** App-private backup creation, rotation, failure preservation, pruning, and failed-open restore on desktop. */
class DesktopBackupRestoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private var prevHome: String? = null
    private lateinit var homeDir: File

    @Before
    fun setUp() {
        prevHome = System.getProperty(DesktopHome.HOME_PROPERTY)
        homeDir = temp.newFolder("desktop-home")
        System.setProperty(DesktopHome.HOME_PROPERTY, homeDir.absolutePath)
    }

    @After
    fun tearDown() {
        if (prevHome == null) System.clearProperty(DesktopHome.HOME_PROPERTY)
        else System.setProperty(DesktopHome.HOME_PROPERTY, prevHome)
    }

    @Test
    fun saveAsCreatesNoBackupForNewFileAndOverwritesRotatePrivateBackup() {
        val file = File(temp.root, "notebook.mobix")
        val siblingBackup = AtomicPublish.backupFileFor(file)
        val privateBackup = DesktopBackupStore.fileFor(file)
        val firstDoc = File(temp.root, "source.mobix")
        SyntheticNotebook.write(firstDoc, SyntheticNotebook.pages(1))

        DocumentLoader.load(firstDoc).use { loaded ->
            DesktopSaves.save(loaded, file, SaveFormat.MOBIX)
        }
        assertFalse("new Save As target must not create sibling .bak", siblingBackup.exists())
        assertFalse("new Save As target must not create private .bak", privateBackup.exists())
        val v1Bytes = file.readBytes()

        val tab = DesktopTab(withExtraStroke(DocumentLoader.load(file), x = 12.0, id = "stk_v2"))
        try {
            tab.saveBack()
            val v2Bytes = file.readBytes()
            assertFalse("overwrite must never create sibling .bak beside document", siblingBackup.exists())
            assertTrue("overwrite must create private .bak under DesktopHome", privateBackup.isFile)
            assertArrayEquals("private backup holds v1 after saving v2", v1Bytes, privateBackup.readBytes())

            tab.adoptSaved(withExtraStroke(tab.document, x = 24.0, id = "stk_v3"), dirty = true)
            tab.saveBack()
            assertFalse(v2Bytes.contentEquals(file.readBytes()))
            assertFalse("overwrite must never create sibling .bak beside document", siblingBackup.exists())
            assertArrayEquals("private backup rotates to v2 after saving v3", v2Bytes, privateBackup.readBytes())
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun failedSaveBackLeavesTargetAndExistingPrivateBackupUntouched() {
        val file = File(temp.root, "guarded.mobix")
        SyntheticNotebook.write(file, SyntheticNotebook.pages(1))
        val targetBefore = file.readBytes()
        val backup = DesktopBackupStore.fileFor(file).apply {
            parentFile.mkdirs()
            writeBytes("older-backup".toByteArray())
        }
        val backupBefore = backup.readBytes()

        val tab = DesktopTab(withExtraStroke(DocumentLoader.load(file), x = 50.0, id = "stk_fail"))
        try {
            val failure = runCatching {
                tab.saveBack(replace = { _, dest ->
                    if (dest.canonicalFile == backup.canonicalFile) throw IOException("backup locked")
                })
            }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertArrayEquals(targetBefore, file.readBytes())
            assertArrayEquals(backupBefore, backup.readBytes())
        } finally {
            tab.document.close()
        }
    }

    @Test
    fun openFailureOffersRestoreFromPrivateBackupAndLegacySiblingFallback() {
        val file = File(temp.root, "broken.mobix")
        SyntheticNotebook.write(file, SyntheticNotebook.pages(1))
        val goodBytes = file.readBytes()
        val privateBackup = DesktopBackupStore.fileFor(file)
        val siblingBackup = AtomicPublish.backupFileFor(file)
        file.writeText("corrupt")

        val state = DesktopShellState()
        assertNull(state.openFailureFor(file, IllegalStateException("bad zip")).actionLabel)

        privateBackup.parentFile.mkdirs()
        privateBackup.writeBytes(goodBytes)
        val offered = state.openFailureFor(file, IllegalStateException("bad zip"))
        assertEquals("Restore backup", offered.actionLabel)
        assertNotNull(offered.onAction)
        offered.onAction!!.invoke()

        assertArrayEquals(goodBytes, file.readBytes())
        assertNotNull("restored notebook should open into a tab", state.tabs.active)
        assertNull(state.failure)
        state.tabs.active?.document?.close()

        // Legacy sibling .bak read-only fallback when no private backup exists.
        privateBackup.delete()
        file.writeText("corrupt-again")
        siblingBackup.writeBytes(goodBytes)
        assertEquals(siblingBackup, DesktopSaves.backupOf(file))
        DesktopSaves.restoreFromBackup(file)
        assertArrayEquals(goodBytes, file.readBytes())
    }

    @Test
    fun touchAndPruneKeepsOnlyNewestMaxBackups() {
        val dir = temp.newFolder("prune-backups")
        val baseTime = 1_700_000_000_000L
        val total = DesktopBackupStore.MAX_BACKUPS + 8
        for (i in 0 until total) {
            val f = File(dir, "entry-$i.bak")
            f.writeText("b-$i")
            f.setLastModified(baseTime + i * 1_000L)
        }
        val latest = File(dir, "entry-${total - 1}.bak")
        DesktopBackupStore.touchAndPrune(latest, dir)
        val remaining = dir.listFiles { f -> f.isFile && f.name.endsWith(".bak") }.orEmpty()
        assertEquals(DesktopBackupStore.MAX_BACKUPS, remaining.size)
        for (i in 0 until 8) {
            assertFalse("oldest entry-$i.bak should be pruned", File(dir, "entry-$i.bak").exists())
        }
        assertTrue(latest.exists())
    }

    @Test
    fun recoveryWritesCreateNoBakFiles() {
        val dir = temp.newFolder("recovery")
        val origin = File(temp.root, "origin.mobix")
        SyntheticNotebook.write(origin, SyntheticNotebook.pages(1))
        val recovery = DesktopRecovery(dir)
        val doc = DocumentLoader.load(origin)
        val tab = DesktopTab(doc)
        try {
            recovery.save(tab)
            val baks = dir.listFiles().orEmpty().filter { it.name.endsWith(".bak") }
            assertTrue("recovery folder must not contain .bak files: $baks", baks.isEmpty())
        } finally {
            doc.close()
        }
    }

    private fun withExtraStroke(document: DesktopDocument, x: Double, id: String): DesktopDocument {
        val page = document.model.pages[0]
        val layer = page.layers.first()
        val edited = page.copy(
            layers = listOf(layer.copy(elements = layer.elements + SyntheticNotebook.stroke(x, id))) +
                page.layers.drop(1),
        )
        return DesktopDocument(
            file = document.file,
            source = document.source,
            model = document.model.withPage(0, edited),
            container = DesktopContainer.MOBIX,
            backdrop = document.backdrop,
            shape = document.shape,
        )
    }
}
