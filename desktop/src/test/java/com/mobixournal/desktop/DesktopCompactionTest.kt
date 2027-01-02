package com.mobixournal.desktop

import com.mobixournal.desktop.io.DesktopBackupStore
import com.mobixournal.desktop.io.DesktopCompaction
import com.mobixournal.desktop.io.DesktopCompactionState
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.settings.DesktopHome
import com.mobixournal.desktop.shell.DesktopMenuBarActions
import com.mobixournal.desktop.shell.DesktopMenuId
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.MenuBarEntry
import com.mobixournal.desktop.shell.buildMenuItems
import com.mobixournal.format.Xopp
import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.CompactionOffer
import com.mobixournal.format.mobix.MobixAssetSink
import com.mobixournal.format.mobix.MobixFormat
import com.mobixournal.format.mobix.SyntheticNotebook
import com.mobixournal.format.model.Document
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Desktop gating, proactive File menu visibility, probing, and live tab compaction tests. */
class DesktopCompactionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private var prevHome: String? = null

    @Before
    fun setUp() {
        prevHome = System.getProperty(DesktopHome.HOME_PROPERTY)
        System.setProperty(DesktopHome.HOME_PROPERTY, temp.newFolder("desktop-home").absolutePath)
    }

    @After
    fun tearDown() {
        DesktopCompactionState.clearForTest()
        if (prevHome == null) System.clearProperty(DesktopHome.HOME_PROPERTY)
        else System.setProperty(DesktopHome.HOME_PROPERTY, prevHome)
    }

    private fun writeMobixWithOrphan(target: File): String {
        val base = File(temp.root, "base-${System.nanoTime()}.mobix")
        SyntheticNotebook.write(base, SyntheticNotebook.pages(1))
        val payload = "unused-orphan-bytes-".repeat(64).toByteArray(Charsets.UTF_8)
        val orphan = MobixFormat.assetEntry(MobixAssetSink.sha256(payload), MobixFormat.AssetKind.IMAGE, "png")
        ZipFile(base).use { input ->
            ZipOutputStream(target.outputStream()).use { out ->
                val mimeBytes = MobixFormat.MIMETYPE.toByteArray(Charsets.UTF_8)
                val mimeEntry = ZipEntry(MobixFormat.MIMETYPE_ENTRY).apply {
                    method = ZipEntry.STORED
                    size = mimeBytes.size.toLong()
                    compressedSize = mimeBytes.size.toLong()
                    crc = CRC32().apply { update(mimeBytes) }.value
                }
                out.putNextEntry(mimeEntry)
                out.write(mimeBytes)
                out.closeEntry()

                val entries = input.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name == MobixFormat.MIMETYPE_ENTRY) continue
                    val bytes = input.getInputStream(entry).use { it.readBytes() }
                    out.putNextEntry(ZipEntry(entry.name))
                    out.write(bytes)
                    out.closeEntry()
                }
                out.putNextEntry(ZipEntry(orphan))
                out.write(payload)
                out.closeEntry()
            }
        }
        return orphan
    }

    @Test
    fun menuItemHiddenWithoutOfferAndShownWithSizeBelowExportAs() {
        val hiddenItems = buildMenuItems(DesktopMenuId.FILE, DesktopMenuBarActions(canExport = true, compactAssetsOffer = null))
        assertFalse(hiddenItems.any { it is MenuBarEntry.Item && it.id == "compact_assets" })

        val offer = CompactionOffer(removableCount = 2, bytesToReclaim = 1536L)
        val items = buildMenuItems(DesktopMenuId.FILE, DesktopMenuBarActions(canExport = true, compactAssetsOffer = offer))
        val exportIndex = items.indexOfFirst { it is MenuBarEntry.Item && it.id == "export_as" }
        val compact = items[exportIndex + 1] as MenuBarEntry.Item
        assertEquals("compact_assets", compact.id)
        assertEquals("Free up space (1.5 KB)", compact.label)
        assertEquals(com.mobixournal.design.SettingsGlyph.STORAGE, compact.settingsGlyph)
        assertTrue(compact.enabled)
    }

    @Test
    fun gatingMatchesSavedEditableMobixOnly() {
        val mobix = File(temp.root, "clean.mobix")
        SyntheticNotebook.write(mobix, SyntheticNotebook.pages(1))
        val xopp = File(temp.root, "clean.xopp")
        xopp.outputStream().use { Xopp.save(Document(pages = SyntheticNotebook.pages(1)), it) }
        val pmobix = File(temp.root, "hand.pmobix")
        SyntheticNotebook.write(pmobix, SyntheticNotebook.pages(1))

        val mobixTab = DesktopTab(DocumentLoader.load(mobix))
        val unsavedTab = DesktopTab(DocumentLoader.load(mobix), unsaved = true)
        val xoppTab = DesktopTab(DocumentLoader.load(xopp))
        val portableTab = DesktopTab(DocumentLoader.load(pmobix))
        try {
            assertTrue(DesktopCompaction.canCompact(mobixTab))
            assertTrue(DesktopCompaction.isEligible(mobixTab))
            assertFalse(DesktopCompaction.canCompact(unsavedTab))
            assertFalse(DesktopCompaction.isEligible(unsavedTab))
            assertFalse(DesktopCompaction.canCompact(xoppTab))
            assertFalse(DesktopCompaction.isEligible(xoppTab))
            assertFalse(DesktopCompaction.canCompact(portableTab))
            assertFalse(DesktopCompaction.isEligible(portableTab))
            assertFalse(DesktopCompaction.canCompact(null))

            val offer = CompactionOffer(removableCount = 1, bytesToReclaim = 512L)
            DesktopCompactionState.setOffer(mobixTab.key, offer)
            DesktopCompactionState.setOffer(xoppTab.key, offer)
            DesktopCompactionState.setOffer(portableTab.key, offer)
            assertEquals(offer, DesktopCompaction.visibleOfferFor(mobixTab))
            assertNull(DesktopCompaction.visibleOfferFor(xoppTab))
            assertNull(DesktopCompaction.visibleOfferFor(portableTab))
        } finally {
            mobixTab.document.close()
            unsavedTab.document.close()
            xoppTab.document.close()
            portableTab.document.close()
        }
    }

    @Test
    fun probesAndCompactsOrphanCreatesBackupReloadsAndRefusesDirtyTab() {
        val target = File(temp.root, "work.mobix")
        val orphan = writeMobixWithOrphan(target)
        val offer = CompactionAvailability.probeFile(target, DesktopSaves.APP_VERSION)
        assertNotNull(offer)
        assertEquals(1, offer!!.removableCount)

        val tab = DesktopTab(DocumentLoader.load(target))
        try {
            tab.page = 0
            val outcome = DesktopCompaction.compactTab(tab)
            assertTrue(outcome.message.startsWith("Removed 1 unused item, freed "))
            assertNotNull(outcome.reloaded)
            assertFalse(AtomicPublish.backupFileFor(target).exists())
            assertTrue(DesktopBackupStore.fileFor(target).isFile)
            ZipFile(target).use { zip -> assertNull(zip.getEntry(orphan)) }
            outcome.oldDocument?.close()
            tab.adoptSaved(outcome.reloaded!!, dirty = false)

            assertNull(CompactionAvailability.probeFile(target, DesktopSaves.APP_VERSION))
            val noop = DesktopCompaction.compactTab(tab)
            assertEquals(CompactionAvailability.NO_OP_MESSAGE, noop.message)
            assertNull(noop.reloaded)

            val page = tab.document.model.pages[0]
            tab.record(tab.document.snapshot())
            tab.document.editPage(0) { page.copy(width = 700.0) }
            val refused = runCatching { DesktopCompaction.compactTab(tab) }.exceptionOrNull()
            assertTrue(refused is DesktopSaves.SaveRefused)
            assertEquals(CompactionAvailability.UNSAVED_REFUSAL, refused!!.message)
        } finally {
            tab.document.close()
        }
    }
}
