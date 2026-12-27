package com.mobixournal.format.mobix

import com.mobixournal.portability.MobixAssetValidator
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Conservative orphan-asset compaction tests (`docs/mobix-assets.md`). */
class MobixCompactionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun fixtureBytes(name: String): ByteArray {
        return javaClass.classLoader!!.getResourceAsStream("fixtures/mobix-v1/$name")
            ?.use { it.readBytes() }
            ?: error("missing fixture $name")
    }

    private fun writeWithExtraEntries(
        target: File,
        baseFixture: String = "03-bundled-assets.mobix",
        extraEntries: Map<String, ByteArray> = emptyMap(),
        mutateManifest: ((String) -> String)? = null,
    ) {
        val base = temp.newFile("base-${System.nanoTime()}.mobix").apply { writeBytes(fixtureBytes(baseFixture)) }
        MobixEntrySource.fromFile(base).use { source ->
            target.outputStream().use { out ->
                val zip = MobixZip.Writer(out)
                zip.putStored(MobixFormat.MIMETYPE_ENTRY, MobixFormat.MIMETYPE.toByteArray(Charsets.UTF_8))
                for (name in source.entryNames) {
                    if (name == MobixFormat.MIMETYPE_ENTRY) continue
                    if (name == MobixFormat.MANIFEST_ENTRY && mutateManifest != null) {
                        val updated = mutateManifest(source.readBytes(name)!!.toString(Charsets.UTF_8))
                        zip.putDeflated(name, updated.toByteArray(Charsets.UTF_8))
                    } else {
                        source.rawEntry(name)?.let { zip.putRaw(name, it) }
                    }
                }
                for ((name, bytes) in extraEntries) {
                    zip.putDeflated(name, bytes)
                }
                zip.finish()
            }
        }
    }

    private fun orphanAsset(seed: String): Pair<String, ByteArray> {
        val bytes = seed.repeat(128).toByteArray(Charsets.UTF_8)
        val name = MobixFormat.assetEntry(MobixAssetSink.sha256(bytes), MobixFormat.AssetKind.IMAGE, "png")
        return name to bytes
    }

    @Test
    fun removesUnreferencedOrphanCreatesBackupAndShrinksArchive() {
        val (orphanName, orphanBytes) = orphanAsset("unused-image-payload-")
        val target = File(temp.root, "compact.mobix")
        writeWithExtraEntries(target, extraEntries = mapOf(orphanName to orphanBytes))
        val sizeBefore = target.length()
        val beforeBytes = target.readBytes()

        val result = MobixCompaction.compact(target, "9.9.9")
        assertEquals(listOf(orphanName), result.removedAssets)
        assertTrue(result.bytesReclaimed > 0L)
        assertNotNull(result.backup)
        assertArrayEquals(beforeBytes, result.backup!!.readBytes())
        assertTrue("compacted file should be smaller", target.length() < sizeBefore)

        MobixPublishValidation.validate(target, "9.9.9")
        val validation = MobixAssetValidator.validate(target)
        assertTrue(validation.clean)
        ZipFile(target).use { zip -> assertNull(zip.getEntry(orphanName)) }
    }

    @Test
    fun zeroOrphanIsANoOpWithoutBackup() {
        val target = File(temp.root, "clean.mobix").apply { writeBytes(fixtureBytes("03-bundled-assets.mobix")) }
        val backup = AtomicPublish.backupFileFor(target)
        val before = target.readBytes()

        val result = MobixCompaction.compact(target, "9.9.9", backup = backup)
        assertTrue(result.removedAssets.isEmpty())
        assertEquals(0L, result.bytesReclaimed)
        assertNull(result.backup)
        assertFalse(backup.exists())
        assertArrayEquals(before, target.readBytes())
    }

    @Test
    fun keepsOrphansReferencedInManifestExtraOrUnknownEntryAndPreservesUnknownBytes() {
        val (byManifest, byManifestBytes) = orphanAsset("manifest-ref-")
        val (byUnknownEntry, byUnknownBytes) = orphanAsset("future-entry-ref-")
        val (trulyUnused, unusedBytes) = orphanAsset("truly-unused-")
        val digest = MobixDigests.digestIn(byManifest)!!
        val unknownPayload = "opaque future metadata mentioning $byUnknownEntry".toByteArray(Charsets.UTF_8)

        val target = File(temp.root, "preserve.mobix")
        writeWithExtraEntries(
            target,
            extraEntries = mapOf(
                byManifest to byManifestBytes,
                byUnknownEntry to byUnknownBytes,
                trulyUnused to unusedBytes,
                "future/thing.bin" to unknownPayload,
            ),
            mutateManifest = { json ->
                json.removeSuffix("}").trimEnd() + ",\"futureAssetDigest\":\"$digest\"}"
            },
        )

        val plan = MobixEntrySource.fromFile(target).use { MobixCompaction.plan(it, "9.9.9") }
        assertEquals(listOf(trulyUnused), plan.removableAssets)
        assertEquals(listOf(byManifest, byUnknownEntry).sorted(), plan.keptUncertainAssets.sorted())
        assertEquals(listOf("future/thing.bin"), plan.keptUnknownEntries)

        val result = MobixCompaction.compact(target, "9.9.9")
        assertEquals(listOf(trulyUnused), result.removedAssets)
        assertEquals(listOf("future/thing.bin"), result.keptUnknownEntries)
        ZipFile(target).use { zip ->
            assertNull(zip.getEntry(trulyUnused))
            assertNotNull(zip.getEntry(byManifest))
            assertNotNull(zip.getEntry(byUnknownEntry))
            assertArrayEquals(unknownPayload, zip.getInputStream(zip.getEntry("future/thing.bin")).use { it.readBytes() })
        }
    }

    @Test
    fun refusesReadOnlyNewerMinAppPortableCopyAndCorruptArchives() {
        val readOnly = File(temp.root, "cap.mobix").apply {
            writeBytes(fixtureBytes("13-required-capability-unknown.mobix"))
        }
        assertTrue(runCatching { MobixCompaction.compact(readOnly, "9.9.9") }.exceptionOrNull() is MobixCompaction.Refused)

        val newer = File(temp.root, "newer.mobix")
        writeWithExtraEntries(
            newer,
            mutateManifest = { json -> json.replace(Regex("\"minAppVersion\"\\s*:\\s*\"[^\"]+\""), "\"minAppVersion\":\"99.0.0\"") },
        )
        assertTrue(runCatching { MobixCompaction.compact(newer, "2.7.2") }.exceptionOrNull() is MobixCompaction.Refused)

        val portable = File(temp.root, "handed.pmobix").apply { writeBytes(fixtureBytes("03-bundled-assets.mobix")) }
        assertTrue(runCatching { MobixCompaction.compact(portable, "9.9.9") }.exceptionOrNull() is MobixCompaction.Refused)

        val corrupt = File(temp.root, "broken.mobix").apply { writeText("not a zip") }
        assertTrue(runCatching { MobixCompaction.compact(corrupt, "9.9.9") }.exceptionOrNull() is MobixCompaction.Refused)
    }
}
