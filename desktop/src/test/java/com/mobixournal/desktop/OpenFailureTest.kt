package com.mobixournal.desktop

import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.DesktopSaves
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.io.OpenFailure
import com.mobixournal.desktop.io.describeOpenFailure
import com.mobixournal.desktop.settings.DesktopHome
import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.SyntheticNotebook

import java.io.File
import java.io.FileNotFoundException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * What the window says when an open fails, and what it does with the path it was handed.
 *
 * Both rules here were broken by real runs of the preview: a stale window reported a `LinkageError` as
 * if the document were damaged (the detail read `…/DocumentLoader$openMobix$1`), and a notebook opened
 * from the command line with a space in its path arrived as two arguments and became `File("…/Il")`.
 */
class OpenFailureTest {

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
        if (prevHome == null) System.clearProperty(DesktopHome.HOME_PROPERTY)
        else System.setProperty(DesktopHome.HOME_PROPERTY, prevHome)
    }

    /** The accident: the code was recompiled under the live window, so a class is gone. */
    @Test
    fun `a missing class blames the window, not the document`() {
        val reported = describeOpenFailure(
            NoClassDefFoundError("com/mobixournal/desktop/DocumentLoader\$openMobix\$1"),
        )
        assertTrue(reported.title, reported.title.contains("fallen behind"))
        assertTrue(reported.detail, reported.detail.contains("not at fault"))
        assertTrue(reported.detail, reported.detail.contains("relaunch"))
        // The raw synthetic name is what the old notice showed — it must not reach the user.
        assertFalse(reported.detail, reported.detail.contains("DocumentLoader"))
    }

    /** The loader's own refusals already explain themselves; they keep their words. */
    @Test
    fun `an unsupported file keeps the loader's explanation`() {
        val text = temp.newFile("note.txt").apply { writeText("ciao") }
        val failure = runCatching { DocumentLoader.load(text) }.exceptionOrNull()
        assertTrue("expected a refusal, got $failure", failure is UnsupportedOperationException)

        val reported = describeOpenFailure(failure!!)
        assertEquals("Unsupported format", reported.title)
        assertTrue(reported.detail, reported.detail.contains("not a MobiXournal document"))
    }

    /** Anything else carries its class name, which is what makes a bug report possible. */
    @Test
    fun `an unexpected failure names its class and message`() {
        val reported = describeOpenFailure(IllegalStateException("the reader gave up on page 12"))
        assertEquals("Could not open the document", reported.title)
        assertTrue(reported.detail, reported.detail.startsWith("IllegalStateException:"))
        assertTrue(reported.detail, reported.detail.contains("page 12"))
    }

    /** A failure with no message is still readable. */
    @Test
    fun `a silent failure still says something`() {
        val reported = describeOpenFailure(RuntimeException())
        assertEquals("Could not open the document", reported.title)
        assertEquals("RuntimeException: no detail available", reported.detail)
    }

    /** A page too big for the heap is a memory problem, and says so instead of a class name. */
    @Test
    fun `running out of memory is reported as memory`() {
        val reported = describeOpenFailure(OutOfMemoryError("Java heap space"))
        assertEquals("Not enough memory", reported.title)
    }

    @Test
    fun `a plain path on the command line is the document`() {
        val file = temp.newFile("udiff.xopp")
        assertEquals(file, initialDocument(arrayOf(file.path)))
    }

    /** `--args` splits on spaces; the pieces are the same path with the gaps put back. */
    @Test
    fun `a path with spaces split into arguments is put back together`() {
        val folder = temp.newFolder("Il mio Drive")
        val file = File(folder, "Appunti 01.mobix").apply { writeText("x") }
        val pieces = file.path.split(" ")
        assertTrue("the fixture must actually split", pieces.size > 1)

        assertEquals(file, initialDocument(pieces.toTypedArray()))
    }

    @Test
    fun `no argument starts empty`() {
        assertEquals(null, initialDocument(emptyArray()))
    }

    @Test
    fun `a missing path is handed back for the loader to report`() {
        val missing = File(temp.root, "assente.mobix")
        assertEquals(missing, initialDocument(arrayOf(missing.path)))
    }

    @Test
    fun `open failure carries an optional action callback`() {
        var clicked = 0
        val failure = OpenFailure("Could not open", "detail", actionLabel = "Restore backup", onAction = { clicked++ })
        assertEquals("Restore backup", failure.actionLabel)
        failure.onAction?.invoke()
        assertEquals(1, clicked)
    }

    @Test
    fun `restoreFromBackup restores valid mobix and refuses missing corrupt or unsupported backups`() {
        val target = File(temp.root, "notes.mobix")
        SyntheticNotebook.write(target, SyntheticNotebook.pages(1))
        val goodBytes = target.readBytes()
        val backup = AtomicPublish.backupFileFor(target)

        assertEquals(null, DesktopSaves.backupOf(target))
        val missing = runCatching { DesktopSaves.restoreFromBackup(target) }.exceptionOrNull()
        assertTrue(missing is DesktopSaves.SaveRefused)

        backup.writeBytes(goodBytes)
        target.writeText("corrupt")
        assertEquals(backup, DesktopSaves.backupOf(target))
        DesktopSaves.restoreFromBackup(target)
        assertTrue(goodBytes.contentEquals(target.readBytes()))
        assertTrue("backup stays intact", goodBytes.contentEquals(backup.readBytes()))

        backup.writeText("not a notebook")
        target.writeText("keep-me")
        val unsupported = runCatching { DesktopSaves.restoreFromBackup(target) }.exceptionOrNull()
        assertTrue(unsupported is DesktopSaves.SaveRefused)
        assertEquals("keep-me", target.readText())

        val readOnlyFixture = run {
            javaClass.classLoader?.getResourceAsStream("fixtures/mobix-v1/13-required-capability-unknown.mobix")
                ?.use { return@run it.readBytes() }
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null) {
                val candidate = File(dir, "mobix-core/src/test/resources/fixtures/mobix-v1/13-required-capability-unknown.mobix")
                if (candidate.isFile) return@run candidate.readBytes()
                dir = dir.parentFile
            }
            error("missing fixture 13-required-capability-unknown.mobix")
        }
        backup.writeBytes(readOnlyFixture)
        val unwritable = runCatching { DesktopSaves.restoreFromBackup(target) }.exceptionOrNull()
        assertTrue(unwritable is DesktopSaves.SaveRefused)
        assertEquals("keep-me", target.readText())
    }
}
