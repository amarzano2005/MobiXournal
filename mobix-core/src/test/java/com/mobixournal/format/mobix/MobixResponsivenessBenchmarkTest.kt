package com.mobixournal.format.mobix

import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import com.mobixournal.format.model.withPage
import com.mobixournal.render.InkGeometry
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.Random
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Scroll, zoom, and autosave responsiveness benchmark (`docs/benchmarks.md`).
 *
 * Measures three user-facing workloads without asserting wall-clock limits (assertions check only
 * deterministic work-done counts: inflations, discs/quads, rewritten vs streamed entries, and bytes):
 *
 * 1. **Lazy scroll page-in**: 200-page dense `.mobix` (40 strokes × 20 points/page), walking a
 *    sliding 20-page forward/backward scroll through [MobixPagedReader] over [TrackedEntrySource].
 * 2. **Dense-page tessellation & zoom transition**: 2 000-stroke page (30 points/stroke), timing
 *    [InkGeometry.taperShapes] at `0.25x`, `1.0x`, and `4.0x`, reporting disc and quad totals.
 * 3. **Autosave burst overhead**: 200-page `.mobix` carrying a 2 MiB PDF asset, running 16
 *    sequential single-page edits through [MobixIncrementalSave.saveOver] (pre-WAL baseline).
 *
 * Each scenario runs 1 discarded warm-up plus 9 measured runs, reporting p50 and p95 in
 * `mobix-core/build/reports/mobix-responsiveness.txt`.
 */
class MobixResponsivenessBenchmarkTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val now = 1_700_000_000_000L
    private val measuredRuns = 9
    private val scrollWindowSize = 20
    private val burstEdits = 16
    private val zoomScales = listOf(0.25f, 1.0f, 4.0f)

    private fun percentile(values: List<Double>, fraction: Double): Double {
        val sorted = values.sorted()
        val index = ceil(fraction * sorted.size).toInt().coerceIn(1, sorted.size) - 1
        return sorted[index]
    }

    private fun fmtMs(ms: Double): String = "%.2f".format(java.util.Locale.ROOT, ms)

    private fun noise(size: Int): ByteArray = ByteArray(size).also { Random(size.toLong()).nextBytes(it) }

    private data class ScrollSample(
        val coldPageMs: List<Double>,
        val hitPageMs: List<Double>,
        val forwardInflations: Int,
        val hitInflations: Int,
        val backEvictedInflations: Int,
        val cacheBudget: Int,
    )

    private fun runScrollOnce(file: File): ScrollSample {
        val tracked = TrackedEntrySource(MobixEntrySource.fromFile(file))
        val reader = MobixPagedReader(tracked)
        try {
            val coldMs = mutableListOf<Double>()
            val hitMs = mutableListOf<Double>()
            val budget = reader.cacheBudget.coerceAtMost(scrollWindowSize)

            // Forward sweep across pages 0..19: every visit is a cold miss.
            for (i in 0 until scrollWindowSize) {
                val t0 = System.nanoTime()
                reader.getPage(i)
                coldMs += (System.nanoTime() - t0) / 1_000_000.0
            }
            val forwardInflations = (0 until scrollWindowSize).sumOf {
                tracked.inflateCount(SyntheticNotebook.entryOf(it))
            }

            // Revisit the warm tail still resident in the LRU cache: zero inflations expected.
            val hitRange = (scrollWindowSize - budget) until scrollWindowSize
            for (i in hitRange.reversed()) {
                val t0 = System.nanoTime()
                reader.getPage(i)
                hitMs += (System.nanoTime() - t0) / 1_000_000.0
            }
            val afterHitInflations = (0 until scrollWindowSize).sumOf {
                tracked.inflateCount(SyntheticNotebook.entryOf(it))
            }

            // Walk back across the evicted prefix: each evicted page inflates once more.
            val evictedRange = 0 until (scrollWindowSize - budget)
            for (i in evictedRange.reversed()) {
                reader.getPage(i)
            }
            val backEvictedInflations = evictedRange.sumOf {
                tracked.inflateCount(SyntheticNotebook.entryOf(it)) - 1
            }

            return ScrollSample(
                coldPageMs = coldMs,
                hitPageMs = hitMs,
                forwardInflations = forwardInflations,
                hitInflations = afterHitInflations - forwardInflations,
                backEvictedInflations = backEvictedInflations,
                cacheBudget = reader.cacheBudget,
            )
        } finally {
            reader.close()
        }
    }

    private fun buildDenseStrokeList(strokeCount: Int = 2_000, pointsPerStroke: Int = 30): List<Stroke> =
        List(strokeCount) { s ->
            val baseX = (s % 40) * 14.0 + 10.0
            val baseY = (s / 40) * 16.0 + 10.0
            Stroke(
                tool = Tool.PEN,
                color = 0xFF1A1A1A.toInt(),
                capStyle = "round",
                uniformWidth = false,
                points = List(pointsPerStroke) { p ->
                    val t = p * 0.25
                    StrokePoint(
                        x = baseX + p * 0.9,
                        y = baseY + sin(t) * 4.5 + cos(t * 0.5) * 1.5,
                        width = 0.8 + (p % 5) * 0.35,
                        pressure = 0.4f + (p % 5) * 0.12f,
                    )
                },
                id = "dense_$s",
            )
        }

    private data class TessellationSample(val ms: Double, val discs: Long, val quads: Long)

    private fun tessellateOnce(strokes: List<Stroke>, scale: Float): TessellationSample {
        var discs = 0L
        var quads = 0L
        val t0 = System.nanoTime()
        for (stroke in strokes) {
            val shapes = InkGeometry.taperShapes(stroke.points, scale, 0f, 0f)
            discs += shapes.discs.size / 3
            quads += shapes.quads.size / 8
        }
        val ms = (System.nanoTime() - t0) / 1_000_000.0
        return TessellationSample(ms, discs, quads)
    }

    private data class BurstSample(
        val totalMs: Double,
        val perEditMs: List<Double>,
        val rewrittenTotal: Long,
        val streamedTotal: Long,
        val totalBytesWritten: Long,
        val pdfInflations: Int,
    )

    private fun buildPdfNotebook(): File {
        val basePages = SyntheticNotebook.pages(200)
        val pages = basePages.mapIndexed { idx, page ->
            if (idx == 0) {
                page.copy(background = Background.Pdf(filename = "lecture.pdf", pageNo = 1, domain = "absolute"))
            } else {
                page
            }
        }
        val pdfPayload = MobixPayload.of(noise(2 shl 20))
        val file = File(temp.root, "responsiveness-burst-200p.mobix")
        SyntheticNotebook.write(
            file = file,
            pages = pages,
            backgrounds = { bg -> if (bg is Background.Pdf) pdfPayload else null },
        )
        return file
    }

    private fun runAutosaveBurstOnce(baseFile: File): BurstSample {
        var currentFile = baseFile
        var reader = MobixPagedReader(MobixEntrySource.fromFile(baseFile))
        val tempFiles = mutableListOf<File>()
        val perEditMs = mutableListOf<Double>()
        var rewrittenTotal = 0L
        var streamedTotal = 0L
        var totalBytesWritten = 0L
        var pdfInflations = 0
        try {
            var document: Document = MobixDocument.openPaged(reader, PageSource.of(reader)).toDocument()

            // Re-open reader against each latest saved file just like a real document session.
            val tBurst0 = System.nanoTime()
            for (edit in 1..burstEdits) {
                val pageIndex = (edit - 1) % 20
                val prevPage = document.pages[pageIndex]
                val nextPage = prevPage.copy(
                    layers = prevPage.layers + Layer(listOf(SyntheticNotebook.stroke(100.0 + edit, id = "stk_burst_$edit"))),
                )
                document = document.withPage(pageIndex, nextPage)

                val tracked = TrackedEntrySource(MobixEntrySource.fromFile(currentFile))
                val outBytes = ByteArrayOutputStream()
                val t0 = System.nanoTime()
                val stats = MobixIncrementalSave.saveOver(
                    source = tracked,
                    document = document,
                    appVersion = "2.7.2",
                    nowMillis = now + edit * 1_000L,
                    output = outBytes,
                )
                perEditMs += (System.nanoTime() - t0) / 1_000_000.0
                rewrittenTotal += stats.rewrittenEntries
                streamedTotal += stats.streamedEntries
                totalBytesWritten += stats.totalOutputBytes
                pdfInflations += tracked.entryNames.count {
                    it.startsWith(MobixFormat.ASSETS_DIR) && tracked.inflateCount(it) > 0
                }
                tracked.close()

                val nextFile = File(temp.root, "burst-step-${System.nanoTime()}-$edit.mobix")
                nextFile.writeBytes(outBytes.toByteArray())
                tempFiles += nextFile
                currentFile = nextFile
                reader.close()
                reader = MobixPagedReader(MobixEntrySource.fromFile(currentFile))
                document = MobixDocument.openPaged(reader, PageSource.of(reader)).toDocument()
            }
            val totalMs = (System.nanoTime() - tBurst0) / 1_000_000.0
            return BurstSample(totalMs, perEditMs, rewrittenTotal, streamedTotal, totalBytesWritten, pdfInflations)
        } finally {
            runCatching { reader.close() }
            tempFiles.forEach { it.delete() }
        }
    }

    @Test
    fun reportScrollZoomAndAutosaveResponsiveness() {
        // 1. Lazy scroll page-in
        val scrollFile = File(temp.root, "responsiveness-scroll-200p-heavy.mobix")
        SyntheticNotebook.write(scrollFile, SyntheticNotebook.densePages(200, strokes = 40, points = 20))
        runScrollOnce(scrollFile) // warm-up
        val scrollRuns = (1..measuredRuns).map { runScrollOnce(scrollFile) }
        val coldAll = scrollRuns.flatMap { it.coldPageMs }
        val hitAll = scrollRuns.flatMap { it.hitPageMs }
        val budget = scrollRuns.last().cacheBudget
        val expectedBackEvicted = (scrollWindowSize - budget.coerceAtMost(scrollWindowSize)).coerceAtLeast(0)
        for (sample in scrollRuns) {
            assertEquals("forward sweep inflates each page exactly once", scrollWindowSize, sample.forwardInflations)
            assertEquals("warm cache revisit performs zero inflations", 0, sample.hitInflations)
            assertEquals("evicted prefix inflates once per evicted page", expectedBackEvicted, sample.backEvictedInflations)
        }

        // 2. Dense-page tessellation across zoom scales
        val denseStrokes = buildDenseStrokeList(strokeCount = 2_000, pointsPerStroke = 30)
        val zoomRows = mutableListOf<String>()
        for (scale in zoomScales) {
            tessellateOnce(denseStrokes, scale) // warm-up
            val runs = (1..measuredRuns).map { tessellateOnce(denseStrokes, scale) }
            val discs = runs.first().discs
            val quads = runs.first().quads
            assertEquals("2000 strokes x 30 points yields 60000 discs", 60_000L, discs)
            assertTrue("every stroke segment yields a bitangent quad", quads > 0L)
            assertTrue("all runs produce identical disc counts", runs.all { it.discs == discs })
            assertTrue("all runs produce identical quad counts", runs.all { it.quads == quads })
            zoomRows += "| ${scale}x | ${fmtMs(percentile(runs.map { it.ms }, 0.50))} | " +
                "${fmtMs(percentile(runs.map { it.ms }, 0.95))} | $discs | $quads |"
        }

        // 3. Autosave burst overhead
        val burstFile = buildPdfNotebook()
        runAutosaveBurstOnce(burstFile) // warm-up
        val burstRuns = (1..measuredRuns).map { runAutosaveBurstOnce(burstFile) }
        val editTimes = burstRuns.flatMap { it.perEditMs }
        val lastBurst = burstRuns.last()
        assertEquals("autosave burst never inflates the bundled PDF asset", 0, lastBurst.pdfInflations)
        assertEquals(
            "edit 1 normalizes the envelope (3 entries); edits 2..16 rewrite only manifest + edited page (2 entries each)",
            burstEdits * 2L + 1L,
            lastBurst.rewrittenTotal,
        )
        assertTrue("streamed entries dominate across 200-page burst", lastBurst.streamedTotal >= burstEdits * 198L)

        val report = buildString {
            appendLine("MobiXournal responsiveness — scroll, zoom tessellation, and autosave burst")
            appendLine("generated by com.mobixournal.format.mobix.MobixResponsivenessBenchmarkTest @ ${LocalDate.now()}")
            appendLine()
            append(
                BenchmarkEnvironment.table(
                    workload = "200-page dense scroll (40 strokes x 20 pts/page, window 20); " +
                        "2 000-stroke tessellation (30 pts/stroke at 0.25x, 1.0x, 4.0x); " +
                        "16-edit autosave burst on 200-page .mobix carrying a 2 MiB PDF asset",
                    warmUp = "1 unmeasured run per scenario before measured runs",
                    iterations = "$measuredRuns measured runs per scenario; p50 and p95 reported",
                    unit = "milliseconds (wall clock), inflations, discs/quads, entries, bytes",
                ),
            )
            appendLine()
            appendLine("## 1. Lazy scroll page-in (cacheBudget=$budget)")
            appendLine()
            appendLine("| Phase | p50/page (ms) | p95/page (ms) | Inflations per run |")
            appendLine("|---|---|---|---|")
            appendLine("| Cold miss (0..19) | ${fmtMs(percentile(coldAll, 0.50))} | ${fmtMs(percentile(coldAll, 0.95))} | ${scrollRuns.last().forwardInflations} |")
            appendLine("| Cache hit (warm tail) | ${fmtMs(percentile(hitAll, 0.50))} | ${fmtMs(percentile(hitAll, 0.95))} | ${scrollRuns.last().hitInflations} |")
            appendLine("| Back-scroll evicted prefix | — | — | ${scrollRuns.last().backEvictedInflations} |")
            appendLine()
            appendLine("## 2. Dense-page tessellation (2 000 strokes x 30 points)")
            appendLine()
            appendLine("| Scale | p50 (ms) | p95 (ms) | Discs | Quads |")
            appendLine("|---|---|---|---|---|")
            zoomRows.forEach(::appendLine)
            appendLine()
            appendLine("## 3. Autosave burst (16 single-page edits, 200 pages + 2 MiB PDF)")
            appendLine()
            appendLine("| Metric | Value |")
            appendLine("|---|---|")
            appendLine("| Per-edit p50 (ms) | ${fmtMs(percentile(editTimes, 0.50))} |")
            appendLine("| Per-edit p95 (ms) | ${fmtMs(percentile(editTimes, 0.95))} |")
            appendLine("| Burst total p50 (ms) | ${fmtMs(percentile(burstRuns.map { it.totalMs }, 0.50))} |")
            appendLine("| Burst total p95 (ms) | ${fmtMs(percentile(burstRuns.map { it.totalMs }, 0.95))} |")
            appendLine("| Rewritten entries (total) | ${lastBurst.rewrittenTotal} |")
            appendLine("| Streamed entries (total) | ${lastBurst.streamedTotal} |")
            appendLine("| Total bytes written | ${lastBurst.totalBytesWritten} |")
            appendLine("| PDF asset inflations | ${lastBurst.pdfInflations} |")
        }
        println(report)
        val out = File("build/reports/mobix-responsiveness.txt")
        out.parentFile?.mkdirs()
        out.writeText(report)
        assertTrue("the report includes environment metadata", report.contains("| CPU |") && report.contains("| Workload |"))
    }
}
