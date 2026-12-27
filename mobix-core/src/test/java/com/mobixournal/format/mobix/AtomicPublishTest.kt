package com.mobixournal.format.mobix

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The file half of the publish contract: the bytes land through a staging file beside the target, and a
 * failure of any kind leaves the target byte-identical (`docs/document-session.md`).
 */
class AtomicPublishTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun target(): File = File(temp.root, "notes.mobix").apply { writeBytes("old".toByteArray()) }

    @Test
    fun aSuccessfulPublishReplacesTheTargetWithTheStagedBytes() {
        val file = target()
        val answer = AtomicPublish.publish(file, validate = { assertEquals("new", it.readText()) }) { staged ->
            staged.writeText("new")
            "written"
        }
        assertEquals("written", answer)
        assertEquals("new", file.readText())
        assertNoStagingLeftovers()
    }

    @Test
    fun aFailedWriteLeavesTheTargetUntouched() {
        val file = target()
        val before = file.readBytes()
        runCatching {
            AtomicPublish.publish(file) { staged ->
                staged.writeText("partial")
                throw java.io.IOException("disk full")
            }
        }
        assertArrayEquals("the original is still the document on disk", before, file.readBytes())
        assertNoStagingLeftovers()
    }

    @Test
    fun aDocumentThatFailsValidationIsNotPublished() {
        val file = target()
        val before = file.readBytes()
        val failure = runCatching {
            AtomicPublish.publish(file, validate = { throw AtomicPublish.Refused("it did not reopen") }) {
                it.writeText("new")
            }
        }.exceptionOrNull()
        assertTrue("the refusal is the caller's, not a silent success", failure is AtomicPublish.Refused)
        assertArrayEquals("a refused document never reaches the target", before, file.readBytes())
        assertNoStagingLeftovers()
    }

    @Test
    fun anEmptyWriteIsRefusedRatherThanPublished() {
        val file = target()
        val before = file.readBytes()
        val failure = runCatching { AtomicPublish.publish(file) { /* writes nothing */ } }.exceptionOrNull()
        assertTrue(failure is AtomicPublish.Refused)
        assertArrayEquals(before, file.readBytes())
        assertNoStagingLeftovers()
    }

    @Test
    fun aPortableCopyTargetIsPublishedWithoutLookingAtItsSuffix() {
        val file = File(temp.root, "handed-on.pmobix").apply { writeBytes("old".toByteArray()) }
        AtomicPublish.publish(file) { it.writeText("new") }
        assertEquals("the suffix does not decide the container", "new", file.readText())
    }

    @Test
    fun backupFileForUsesSiblingDotBakSuffix() {
        val file = File(temp.root, "notes.mobix")
        val backup = AtomicPublish.backupFileFor(file)
        assertEquals(file.absoluteFile.parentFile, backup.parentFile)
        assertEquals("notes.mobix.bak", backup.name)
    }

    @Test
    fun publishWithBackupCreatesNoneForNewTargetAndRotatesOnOverwrite() {
        val fresh = File(temp.root, "fresh.mobix")
        val backup = AtomicPublish.backupFileFor(fresh)

        AtomicPublish.publish(fresh, backup = backup) { it.writeText("v1") }
        assertEquals("v1", fresh.readText())
        assertFalse("new target has no previous bytes to back up", backup.exists())

        AtomicPublish.publish(fresh, backup = backup) { it.writeText("v2") }
        assertEquals("v2", fresh.readText())
        assertEquals("v1", backup.readText())

        AtomicPublish.publish(fresh, backup = backup) { it.writeText("v3") }
        assertEquals("v3", fresh.readText())
        assertEquals("v2", backup.readText())
        assertNoStagingLeftovers()
    }

    @Test
    fun failedBackupMoveOrValidationLeavesTargetAndExistingBackupUntouched() {
        val file = target()
        val backup = AtomicPublish.backupFileFor(file).apply { writeText("previous-bak") }

        val writeFailure = runCatching {
            AtomicPublish.publish(file, backup = backup) {
                it.writeText("partial")
                throw IOException("disk full")
            }
        }.exceptionOrNull()
        assertTrue(writeFailure is IOException)
        assertEquals("old", file.readText())
        assertEquals("previous-bak", backup.readText())

        val validationFailure = runCatching {
            AtomicPublish.publish(file, validate = { throw AtomicPublish.Refused("invalid") }, backup = backup) {
                it.writeText("bad")
            }
        }.exceptionOrNull()
        assertTrue(validationFailure is AtomicPublish.Refused)
        assertEquals("old", file.readText())
        assertEquals("previous-bak", backup.readText())

        val moveFailure = runCatching {
            AtomicPublish.publish(
                file,
                backup = backup,
                mover = { _, dest ->
                    if (dest == backup) throw IOException("backup locked")
                },
            ) { it.writeText("new") }
        }.exceptionOrNull()
        assertTrue(moveFailure is IOException)
        assertEquals("old", file.readText())
        assertEquals("previous-bak", backup.readText())
        assertNoStagingLeftovers()
    }

    @Test
    fun commitStagedUsesCustomMoverAndRefusesEmptyFile() {
        val file = target()
        val backup = AtomicPublish.backupFileFor(file)
        val moves = mutableListOf<Pair<String, String>>()
        val staged = temp.newFile("ready.mobix.publishing").apply { writeText("staged-bytes") }

        AtomicPublish.commitStaged(staged, file, backup) { src, dest ->
            moves.add(src.name to dest.name)
            dest.writeBytes(src.readBytes())
            src.delete()
        }
        assertEquals(2, moves.size)
        assertEquals(backup.name, moves[0].second)
        assertEquals(file.name, moves[1].second)
        assertEquals("staged-bytes", file.readText())
        assertEquals("old", backup.readText())

        val empty = temp.newFile("empty.tmp")
        val failure = runCatching { AtomicPublish.commitStaged(empty, file, backup) }.exceptionOrNull()
        assertTrue(failure is AtomicPublish.Refused)
        assertNoStagingLeftovers()
    }

    @Test
    fun restoreRecoversCorruptMobixTargetAndRefusesInvalidBackups() {
        val goodBytes = fixtureBytes("03-bundled-assets.mobix")
        val target = File(temp.root, "notes.mobix").apply { writeText("corrupt") }
        val backup = AtomicPublish.backupFileFor(target).apply { writeBytes(goodBytes) }

        AtomicPublish.restore(backup, target, validate = { MobixPublishValidation.validate(it, "9.9.9") })
        assertArrayEquals(goodBytes, target.readBytes())
        assertArrayEquals("backup stays intact after restore", goodBytes, backup.readBytes())

        val corruptBackup = File(temp.root, "bad.mobix.bak").apply { writeText("not a zip") }
        val corruptTarget = File(temp.root, "keep.mobix").apply { writeText("existing") }
        val corruptFailure = runCatching {
            AtomicPublish.restore(corruptBackup, corruptTarget, validate = { MobixPublishValidation.validate(it, "9.9.9") })
        }.exceptionOrNull()
        assertTrue(corruptFailure is MobixPublishValidation.Invalid)
        assertEquals("existing", corruptTarget.readText())

        val unwritableBackup = File(temp.root, "readonly.mobix.bak").apply {
            writeBytes(fixtureBytes("13-required-capability-unknown.mobix"))
        }
        val unwritableFailure = runCatching {
            AtomicPublish.restore(unwritableBackup, corruptTarget, validate = { MobixPublishValidation.validate(it, "9.9.9") })
        }.exceptionOrNull()
        assertTrue(unwritableFailure is MobixPublishValidation.Invalid)
        assertEquals("existing", corruptTarget.readText())

        val missingFailure = runCatching {
            AtomicPublish.restore(File(temp.root, "missing.bak"), corruptTarget)
        }.exceptionOrNull()
        assertTrue(missingFailure is AtomicPublish.Refused)
        assertNoStagingLeftovers()
    }

    private fun fixtureBytes(name: String): ByteArray {
        return javaClass.classLoader!!.getResourceAsStream("fixtures/mobix-v1/$name")
            ?.use { it.readBytes() }
            ?: error("missing fixture $name")
    }

    private fun assertNoStagingLeftovers() {
        val leftovers = temp.root.listFiles().orEmpty().filter { it.name.endsWith(".publishing") }
        assertTrue("a staging file was left behind: $leftovers", leftovers.isEmpty())
    }
}
