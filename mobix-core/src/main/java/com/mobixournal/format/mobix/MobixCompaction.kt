package com.mobixournal.format.mobix

import com.mobixournal.format.json.JsonNode
import com.mobixournal.format.json.JsonWriter
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.MathBlockElement
import com.mobixournal.format.model.OutlineNode
import com.mobixournal.format.model.ParametricShapeElement
import com.mobixournal.format.model.PlotElement
import com.mobixournal.format.model.RawElement
import com.mobixournal.format.model.SplineElement
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.TableElement
import com.mobixournal.format.model.TexImageElement
import com.mobixournal.format.model.TextElement
import com.mobixournal.portability.AssetRule
import com.mobixournal.portability.MobixAssetValidator
import com.mobixournal.portability.PortableCopy
import java.io.File

/**
 * Explicit conservative orphan-asset compaction for `.mobix` archives.
 *
 * Removes only `assets/` entries reported as [AssetRule.ORPHAN_ENTRY] by [MobixAssetValidator]
 * when neither their name nor their 64-hex SHA-256 digest appears in any opaque/unknown JSON region
 * or unknown archive entry. Entries outside `assets/` are always copied verbatim.
 */
object MobixCompaction {

    /** A compaction that refused to run, with a user-actionable reason. */
    class Refused(message: String) : IllegalStateException(message)

    /** Dry-run result describing which orphan assets are safe to drop. */
    data class CompactionPlan(
        val removableAssets: List<String>,
        val keptUnknownEntries: List<String>,
        val keptUncertainAssets: List<String>,
        val bytesToReclaim: Long,
    )

    /** Outcome of running [compact] on a file on disk. */
    data class CompactionResult(
        val removedAssets: List<String>,
        val keptUnknownEntries: List<String>,
        val bytesReclaimed: Long,
        val backup: File?,
    )

    /** Inspect [source] and return a conservative compaction plan without modifying anything. */
    fun plan(
        source: MobixEntrySource,
        appVersion: String,
        caps: MobixSafetyCaps = MobixSafetyCaps.Default,
    ): CompactionPlan {
        val manifest = runCatching { MobixManifest.read(source) }.getOrElse { failure ->
            throw Refused("Cannot read archive manifest: ${failure.message ?: "malformed archive"}")
        } ?: throw Refused("Cannot compact archive: missing manifest.")

        val verdict = MobixCapabilities.evaluate(manifest, MobixFormat.declaredCapabilities, appVersion)
        if (!verdict.mayWrite) {
            throw Refused("This document may not be modified: ${verdict.reason}")
        }

        val validation = MobixAssetValidator.validate(source, caps)
        if (!validation.clean) {
            val first = validation.errors.first()
            throw Refused("Cannot compact archive: ${first.rule} ${first.entry} ${first.detail}".trim())
        }

        val orphanAssets = validation.findings
            .filter { it.rule == AssetRule.ORPHAN_ENTRY }
            .map { it.entry }
            .filter { it.startsWith(MobixFormat.ASSETS_DIR) }
            .distinct()
            .sorted()

        val unknownEntries = source.entryNames
            .filterNot(::isKnownEntry)
            .distinct()
            .sorted()

        val opaqueChunks = collectOpaqueChunks(source, manifest, unknownEntries, caps)
        val removable = ArrayList<String>()
        val uncertain = ArrayList<String>()
        for (entry in orphanAssets) {
            val bareName = entry.removePrefix(MobixFormat.ASSETS_DIR)
            val digest = MobixDigests.digestIn(entry)
            val referenced = opaqueChunks.any { chunk ->
                chunk.contains(entry) ||
                    chunk.contains(bareName) ||
                    (digest != null && chunk.contains(digest))
            }
            if (referenced) uncertain += entry else removable += entry
        }
        val reclaimable = removable.sumOf { entry ->
            source.storedSizes(entry)?.compressed ?: 0L
        }
        return CompactionPlan(
            removableAssets = removable,
            keptUnknownEntries = unknownEntries,
            keptUncertainAssets = uncertain,
            bytesToReclaim = reclaimable,
        )
    }

    /**
     * Compact unused orphan assets from [target] atomically, keeping a backup when bytes change.
     *
     * Refuses portable copies (`.pmobix`), read-only archives, and invalid archives. When no orphan
     * is safely removable, returns immediately without modifying [target] or creating [backup].
     */
    fun compact(
        target: File,
        appVersion: String,
        backup: File? = AtomicPublish.backupFileFor(target),
        mover: ((File, File) -> Unit)? = null,
        caps: MobixSafetyCaps = MobixSafetyCaps.Default,
    ): CompactionResult {
        if (PortableCopy.isPortableCopy(target.name)) {
            throw Refused("This is a portable copy: save a working .mobix before compacting unused assets.")
        }
        val plan = try {
            MobixEntrySource.fromFile(target).use { source -> plan(source, appVersion, caps) }
        } catch (refused: Refused) {
            throw refused
        } catch (failure: Throwable) {
            throw Refused("The file is not a valid .mobix archive: ${failure.message ?: "unreadable"}")
        }
        if (plan.removableAssets.isEmpty()) {
            return CompactionResult(emptyList(), plan.keptUnknownEntries, 0L, backup = null)
        }
        val drop = plan.removableAssets.toSet()
        val validate: (File) -> Unit = { staged -> MobixPublishValidation.validate(staged, appVersion) }
        val write: (File) -> Unit = { staged -> rewriteWithout(target, staged, drop) }
        if (mover != null) {
            AtomicPublish.publish(target, validate = validate, backup = backup, mover = mover, write = write)
        } else {
            AtomicPublish.publish(target, validate = validate, backup = backup, write = write)
        }
        return CompactionResult(
            removedAssets = plan.removableAssets,
            keptUnknownEntries = plan.keptUnknownEntries,
            bytesReclaimed = plan.bytesToReclaim,
            backup = backup?.takeIf { it.isFile && it.length() > 0L },
        )
    }

    private fun rewriteWithout(sourceFile: File, outputFile: File, drop: Set<String>) {
        MobixEntrySource.fromFile(sourceFile).use { source ->
            outputFile.outputStream().use { out ->
                val zip = MobixZip.Writer(out)
                zip.putStored(MobixFormat.MIMETYPE_ENTRY, MobixFormat.MIMETYPE.toByteArray(Charsets.UTF_8))
                for (name in source.entryNames) {
                    if (name == MobixFormat.MIMETYPE_ENTRY || name in drop) continue
                    val raw = source.rawEntry(name)
                    if (raw != null) {
                        zip.putRaw(name, raw)
                    } else {
                        source.readBytes(name)?.let { bytes ->
                            if (MobixFormat.shouldStoreUncompressed(name)) {
                                zip.putStored(name, bytes)
                            } else {
                                zip.putDeflated(name, bytes)
                            }
                        }
                    }
                }
                zip.finish()
            }
        }
    }

    private fun collectOpaqueChunks(
        source: MobixEntrySource,
        manifest: MobixManifest,
        unknownEntries: List<String>,
        caps: MobixSafetyCaps,
    ): List<String> {
        val chunks = ArrayList<String>()
        addExtra(chunks, manifest.extra)
        manifest.pages.forEach { addExtra(chunks, it.extra) }
        manifest.chunks.forEach { addExtra(chunks, it.extra) }
        addExtra(chunks, manifest.outline.extra)
        manifest.outline.nodes.forEach { collectOutlineNode(chunks, it) }
        manifest.defaultPaper?.let { collectBackground(chunks, it) }
        runCatching {
            source.readBytes(MobixFormat.CANVAS_ENTRY)
                ?.toString(Charsets.UTF_8)
                ?.let(MobixCanvasFile::decode)
        }.getOrNull()?.let { canvas ->
            addExtra(chunks, canvas.extra)
            addExtra(chunks, canvas.origin.extra)
        }
        val reader = MobixPagedReader(source, caps = caps)
        try {
            for (index in 0 until reader.pageCount) {
                val page = reader.getPage(index)
                collectBackground(chunks, page.background)
                for (layer in page.layers) {
                    for (element in layer.elements) {
                        collectElement(chunks, element)
                    }
                }
            }
        } finally {
            reader.clearCache()
        }
        for (entry in unknownEntries) {
            source.openEntry(entry)?.use { input ->
                val bytes = input.readBytes()
                if (bytes.isNotEmpty()) chunks += bytes.toString(Charsets.ISO_8859_1)
            }
        }
        return chunks
    }

    private fun collectOutlineNode(chunks: MutableList<String>, node: OutlineNode) {
        addExtra(chunks, node.extra)
        node.children.forEach { collectOutlineNode(chunks, it) }
    }

    private fun collectBackground(chunks: MutableList<String>, background: Background) {
        addExtra(chunks, background.unknown)
        if (background is Background.Solid) {
            background.preserved?.let { chunks += JsonWriter.write(it) }
        }
    }

    private fun collectElement(chunks: MutableList<String>, element: Element) {
        when (element) {
            is RawElement -> {
                if (element.body.isNotEmpty()) chunks += element.body
                if (element.attrs.isNotEmpty()) chunks += element.attrs.entries.joinToString("\n") { "${it.key}=${it.value}" }
            }
            is Stroke -> {
                addExtra(chunks, element.unknown)
                element.points.forEach { addExtra(chunks, it.unknown) }
            }
            is TextElement -> addExtra(chunks, element.unknown)
            is ImageElement -> addExtra(chunks, element.unknown)
            is TexImageElement -> addExtra(chunks, element.unknown)
            is TableElement -> addExtra(chunks, element.unknown)
            is PlotElement -> addExtra(chunks, element.unknown)
            is ParametricShapeElement -> addExtra(chunks, element.unknown)
            is CircuitElement -> addExtra(chunks, element.unknown)
            is MathBlockElement -> addExtra(chunks, element.unknown)
            is SplineElement -> addExtra(chunks, element.unknown)
        }
    }

    private fun addExtra(chunks: MutableList<String>, map: Map<String, JsonNode>) {
        if (map.isNotEmpty()) chunks += JsonWriter.write(JsonNode.Obj(map))
    }

    private fun isKnownEntry(name: String): Boolean =
        name == MobixFormat.MIMETYPE_ENTRY ||
            name == MobixFormat.MANIFEST_ENTRY ||
            name == MobixFormat.CANVAS_ENTRY ||
            name == MobixFormat.BRIDGE_ENTRY ||
            name.startsWith(MobixFormat.PAGES_DIR) ||
            name.startsWith(MobixFormat.CHUNKS_DIR) ||
            name.startsWith(MobixFormat.ASSETS_DIR)
}
