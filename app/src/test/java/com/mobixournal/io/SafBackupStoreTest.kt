package com.mobixournal.io

import com.mobixournal.format.mobix.AtomicPublish
import com.mobixournal.format.mobix.MobixPublishValidation
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** App-private SAF pre-write backup capture, rotation, pruning, and validated restore tests. */
class SafBackupStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun store(): SafBackupStore = SafBackupStore(File(temp.root, SafBackupStore.DIR_NAME))

    private fun fixtureBytes(name: String): ByteArray {
        javaClass.classLoader?.getResourceAsStream("fixtures/mobix-v1/$name")?.use { return it.readBytes() }
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "mobix-core/src/test/resources/fixtures/mobix-v1/$name")
            if (candidate.isFile) return candidate.readBytes()
            dir = dir.parentFile
        }
        error("missing fixture $name")
    }

    @Test
    fun capturesRotatesAndSkipsEmptyOrUnreadableStreams() {
        val backups = store()
        val uri = "content://provider/notes/1"

        assertNull(backups.capture(uri) { null })
        assertNull(backups.capture(uri) { ByteArrayInputStream(ByteArray(0)) })
        assertNull(backups.capture(uri) { throw IOException("offline") })
        assertNull(backups.backupFor(uri))

        val first = backups.capture(uri) { ByteArrayInputStream("v1".toByteArray()) }
        assertNotNull(first)
        assertEquals("v1", first!!.readText())

        assertNull(backups.capture(uri) { ByteArrayInputStream(ByteArray(0)) })
        assertEquals("empty capture must keep previous backup", "v1", backups.backupFor(uri)!!.readText())

        val second = backups.capture(uri) { ByteArrayInputStream("v2".toByteArray()) }
        assertEquals("v2", second!!.readText())
        assertEquals(first.absolutePath, second.absolutePath)
    }

    @Test
    fun restoresValidMobixBackupAndRefusesInvalidWithoutCallingStageOut() {
        val backups = store()
        val uri = "content://provider/notes/mobix"
        val good = fixtureBytes("03-bundled-assets.mobix")
        backups.capture(uri) { ByteArrayInputStream(good) }

        var stagedBytes: ByteArray? = null
        val verdict = backups.restoreTo(uri, "9.9.9") { file ->
            stagedBytes = file.readBytes()
            ReadBack.VERIFIED
        }
        assertEquals(ReadBack.VERIFIED, verdict)
        assertArrayEquals(good, stagedBytes)

        var called = false
        val missingError = runCatching {
            backups.restoreTo("content://provider/notes/missing", "9.9.9") {
                called = true
                ReadBack.VERIFIED
            }
        }.exceptionOrNull()
        assertTrue(missingError is AtomicPublish.Refused)
        assertFalse(called)

        val corruptUri = "content://provider/notes/corrupt"
        backups.capture(corruptUri) { ByteArrayInputStream("not a notebook".toByteArray()) }
        val corruptError = runCatching {
            backups.restoreTo(corruptUri, "9.9.9") {
                called = true
                ReadBack.VERIFIED
            }
        }.exceptionOrNull()
        assertTrue(corruptError is AtomicPublish.Refused)
        assertFalse(called)

        val readOnlyUri = "content://provider/notes/readonly"
        backups.capture(readOnlyUri) { ByteArrayInputStream(fixtureBytes("13-required-capability-unknown.mobix")) }
        val readOnlyError = runCatching {
            backups.restoreTo(readOnlyUri, "9.9.9") {
                called = true
                ReadBack.VERIFIED
            }
        }.exceptionOrNull()
        assertTrue(readOnlyError is MobixPublishValidation.Invalid)
        assertFalse(called)
    }

    @Test
    fun prunesOldestBackupsPastMaxLimit() {
        val dir = File(temp.root, SafBackupStore.DIR_NAME)
        val backups = SafBackupStore(dir)
        val count = SafBackupStore.MAX_BACKUPS + 5
        for (i in 0 until count) {
            val uri = "content://provider/doc/$i"
            val file = backups.capture(uri) { ByteArrayInputStream("doc-$i".toByteArray()) }!!
            file.setLastModified(1_000_000L + i * 1_000L)
        }
        val remaining = dir.listFiles { f -> f.isFile && f.name.endsWith(".bak") }.orEmpty()
        assertEquals(SafBackupStore.MAX_BACKUPS, remaining.size)
        for (i in 0 until 5) {
            assertNull("oldest backup $i should be pruned", backups.backupFor("content://provider/doc/$i"))
        }
        for (i in 5 until count) {
            assertNotNull("newer backup $i should remain", backups.backupFor("content://provider/doc/$i"))
        }
    }
}
