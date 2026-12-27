package com.mobixournal.format.mobix

import com.mobixournal.format.json.JsonNode
import com.mobixournal.format.json.JsonWriter
import com.mobixournal.format.mobix.migration.FormatMigration
import com.mobixournal.format.mobix.migration.MigrationRegistry
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Golden v1 migration corpus verification, identity-migration proofs, and a test-local synthetic
 * `v1 -> v2 -> v1` harness (leaving `CURRENT_FORMAT_VERSION == 1` and `MobixMigrations.steps` empty).
 */
class MobixGoldenMigrationTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun resourceDir(relative: String): File {
        val url = javaClass.classLoader!!.getResource(relative)
            ?: error("missing resource directory $relative")
        return File(url.toURI())
    }

    private fun migrationFixtures(): List<File> =
        resourceDir("fixtures/mobix-v1-migration")
            .listFiles { f -> f.isFile && f.name.endsWith(".mobix") }
            .orEmpty()
            .sortedBy { it.name }

    private fun v1Fixtures(): List<File> =
        resourceDir("fixtures/mobix-v1")
            .listFiles { f -> f.isFile && f.name.endsWith(".mobix") }
            .orEmpty()
            .sortedBy { it.name }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun migrationCorpusMatchesChecksumsAndAllFixturesArePresent() {
        val dir = resourceDir("fixtures/mobix-v1-migration")
        val checksums = File(dir, "checksums.sha256").readLines()
            .filter { it.isNotBlank() }
            .associate { line ->
                val (digest, name) = line.split(Regex("\\s+"), limit = 2)
                name to digest
            }
        val files = migrationFixtures()
        assertEquals(5, files.size)
        assertEquals(checksums.keys, files.map { it.name }.toSet())
        for (file in files) {
            assertEquals("checksum mismatch for ${file.name}", checksums[file.name], sha256(file.readBytes()))
        }
        assertEquals(19, v1Fixtures().size)
    }

    @Test
    fun identityMigrationsPreserveBytesKeyOrderAndUnknownsAcrossBothCorpora() {
        assertEquals(1, MobixManifest.CURRENT_FORMAT_VERSION)
        assertTrue(MobixMigrations.steps.isEmpty())
        assertNull(MigrationRegistry.CURRENT.plan(1, 1))

        val allFixtures = v1Fixtures() + migrationFixtures()
        assertEquals(24, allFixtures.size)

        for (fixture in allFixtures) {
            val copy = File(temp.root, fixture.name).apply { writeBytes(fixture.readBytes()) }
            val bytesBefore = copy.readBytes()
            val manifestText = MobixEntrySource.fromFile(copy).use { source ->
                val text = source.readBytes(MobixFormat.MANIFEST_ENTRY)!!.toString(Charsets.UTF_8)
                val reader = MobixPagedReader(source)
                try {
                    val doc = MobixDocument.openPaged(reader)
                    assertEquals(1, doc.manifest.formatVersion)
                    reader.pageCount // verify envelope opens without mutating disk
                } finally {
                    reader.clearCache()
                }
                text
            }
            assertArrayEquals("opening must leave ${fixture.name} unchanged", bytesBefore, copy.readBytes())

            val parsed = MobixJson.parseJson(manifestText, "manifest") as JsonNode.Obj
            val canonical = JsonWriter.write(parsed)
            val forward = MobixMigrations.migrateForward(parsed, fromVersion = 1, toVersion = 1)
            val backward = MobixMigrations.migrateBackward(forward, fromVersion = 1, targetVersion = 1)
            assertEquals("key order drifted forward for ${fixture.name}", parsed.map.keys.toList(), forward.map.keys.toList())
            assertEquals("key order drifted backward for ${fixture.name}", parsed.map.keys.toList(), backward.map.keys.toList())
            assertEquals("content drifted forward for ${fixture.name}", canonical, JsonWriter.write(forward))
            assertEquals("content drifted backward for ${fixture.name}", canonical, JsonWriter.write(backward))
        }
    }

    @Test
    fun syntheticV1ToV2ToV1HarnessChecksPreconditionsAbortAndRoundTrip() {
        val sourceFixture = migrationFixtures().first { it.name == "02-v1-assets-and-unknowns.mobix" }
        val target = File(temp.root, "roundtrip.mobix").apply { writeBytes(sourceFixture.readBytes()) }
        val originalBytes = target.readBytes()
        val backup = AtomicPublish.backupFileFor(target)

        val plan = FormatMigration(
            fromVersion = 1,
            toVersion = 2,
            preconditions = listOf(FormatMigration.Precondition.Capability("mobix/future-check:1")),
            steps = listOf(
                FormatMigration.Step(
                    toVersion = 2,
                    description = "add synthetic v2 marker",
                    checkpoint = FormatMigration.Checkpoint(2, "reopen and verify digests"),
                ),
            ),
            revertible = true,
        )
        val unmet = plan.diagnostics(FormatMigration.Evidence(capabilities = emptySet()))
        assertEquals(1, unmet.size)
        assertArrayEquals("refused precondition must not touch disk", originalBytes, target.readBytes())

        val step = MobixMigrations.Step(
            fromVersion = 1,
            upgrade = { node ->
                val map = LinkedHashMap<String, JsonNode>(node.map)
                map["syntheticV2Marker"] = JsonNode.of("active")
                JsonNode.Obj(map)
            },
            downgrade = { node ->
                val map = LinkedHashMap<String, JsonNode>(node.map)
                map.remove("syntheticV2Marker")
                JsonNode.Obj(map)
            },
        )
        val registered = listOf(step)

        val aborted = runCatching {
            AtomicPublish.publish(
                target,
                validate = { throw IOException("simulated checkpoint failure") },
                backup = backup,
            ) { staged ->
                rewriteManifest(target, staged) { node ->
                    MobixMigrations.migrateForward(node, 1, toVersion = 2, registered = registered)
                }
            }
        }.exceptionOrNull()
        assertTrue(aborted is IOException)
        assertArrayEquals("aborted checkpoint leaves v1 untouched", originalBytes, target.readBytes())

        val beforeSnapshot = readEntryMap(target)
        AtomicPublish.publish(
            target,
            validate = { MobixPublishValidation.validate(it, "9.9.9") },
            backup = backup,
        ) { staged ->
            rewriteManifest(target, staged) { node ->
                MobixMigrations.migrateForward(node, 1, toVersion = 2, registered = registered)
            }
        }
        assertTrue(backup.isFile)
        assertArrayEquals(originalBytes, backup.readBytes())

        AtomicPublish.publish(
            target,
            validate = { MobixPublishValidation.validate(it, "9.9.9") },
            backup = null,
        ) { staged ->
            rewriteManifest(target, staged) { node ->
                MobixMigrations.migrateBackward(node, 2, targetVersion = 1, registered = registered)
            }
        }
        val afterSnapshot = readEntryMap(target)
        assertEquals(beforeSnapshot.keys, afterSnapshot.keys)
        for ((name, bytes) in beforeSnapshot) {
            assertArrayEquals("entry $name drifted across v1->v2->v1", bytes, afterSnapshot[name])
        }

        // Verify .bak can restore target cleanly.
        target.writeText("corrupt-after-migration")
        AtomicPublish.restore(backup, target, validate = { MobixPublishValidation.validate(it, "9.9.9") })
        assertArrayEquals(originalBytes, target.readBytes())
        assertTrue(MobixMigrations.steps.isEmpty())
    }

    private fun rewriteManifest(
        inputFile: File,
        outputFile: File,
        transform: (JsonNode.Obj) -> JsonNode.Obj,
    ) {
        MobixEntrySource.fromFile(inputFile).use { source ->
            outputFile.outputStream().use { out ->
                val zip = MobixZip.Writer(out)
                zip.putStored(MobixFormat.MIMETYPE_ENTRY, MobixFormat.MIMETYPE.toByteArray(Charsets.UTF_8))
                for (name in source.entryNames) {
                    if (name == MobixFormat.MIMETYPE_ENTRY) continue
                    if (name == MobixFormat.MANIFEST_ENTRY) {
                        val parsed = MobixJson.parseJson(source.readBytes(name)!!.toString(Charsets.UTF_8), "manifest") as JsonNode.Obj
                        zip.putDeflated(name, JsonWriter.write(transform(parsed)).toByteArray(Charsets.UTF_8))
                    } else {
                        source.rawEntry(name)?.let { zip.putRaw(name, it) }
                    }
                }
                zip.finish()
            }
        }
    }

    private fun readEntryMap(file: File): LinkedHashMap<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        MobixEntrySource.fromFile(file).use { source ->
            for (name in source.entryNames) {
                out[name] = source.readBytes(name)!!
            }
        }
        return out
    }
}
