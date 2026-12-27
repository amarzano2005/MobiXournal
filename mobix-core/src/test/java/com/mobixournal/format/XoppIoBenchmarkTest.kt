package com.mobixournal.format

import com.mobixournal.format.mobix.BenchmarkEnvironment
import com.mobixournal.format.model.Background
import com.mobixournal.format.model.Document
import com.mobixournal.format.model.ImageElement
import com.mobixournal.format.model.Layer
import com.mobixournal.format.model.Page
import com.mobixournal.format.model.Stroke
import com.mobixournal.format.model.StrokePoint
import com.mobixournal.format.model.Tool
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.Locale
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
 * `.xopp` I/O benchmark (`docs/benchmarks.md`) covering gzip and ZIP-package save/open paths.
 *
 * Uses 1 discarded warm-up + 9 measured runs reporting p50/p95 wall-clock ms and output bytes to
 * `mobix-core/build/reports/xopp-io.txt`. Assertions check deterministic work-done counts only
 * (pages, strokes, points, embedded PDF presence), never wall-clock thresholds.
 */
class XoppIoBenchmarkTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val measuredRuns = 9

    private fun percentile(values: List<Double>, fraction: Double): Double {
        val sorted = values.sorted()
        val index = ceil(fraction * sorted.size).toInt().coerceIn(1, sorted.size) - 1
        return sorted[index]
    }

    private fun fmtMs(ms: Double): String = "%.2f".format(Locale.ROOT, ms)

    private fun noise(size: Int, seed: Long = size.toLong()): ByteArray =
        ByteArray(size).also { Random(seed).nextBytes(it) }

    private fun denseStrokes(pageIndex: Int, strokes: Int = 40, points: Int = 30): List<Stroke> =
        List(strokes) { s ->
            val baseX = (s % 10) * 50.0 + 20.0
            val baseY = (s / 10) * 160.0 + 20.0 + (pageIndex % 3) * 1.25
            Stroke(
                tool = Tool.PEN,
                color = 0xFF102030.toInt(),
                capStyle = "round",
                uniformWidth = false,
                points = List(points) { p ->
                    val t = p * 0.2
                    StrokePoint(
                        x = baseX + p * 1.15,
                        y = baseY + sin(t) * 6.5 + cos(t * 0.5) * 2.0,
                        width = 0.8 + (p % 5) * 0.25,
                    )
                },
            )
        }

    private fun gzipDocument(): Document {
        val img0 = ImageElement(10.0, 10.0, 210.0, 210.0, noise(64 * 1024, seed = 101L))
        val img1 = ImageElement(20.0, 20.0, 220.0, 220.0, noise(64 * 1024, seed = 202L))
        val pages = List(100) { idx ->
            val extras = when (idx) {
                0 -> listOf(img0)
                1 -> listOf(img1)
                else -> emptyList()
            }
            Page(
                width = 595.276,
                height = 841.89,
                background = Background.Solid(0xFFFFFFFF.toInt(), "graph"),
                layers = listOf(Layer(denseStrokes(idx, strokes = 40, points = 30) + extras)),
            )
        }
        return Document(pages = pages)
    }

    private fun zipDocument(): Pair<Document, File> {
        val pdfBytes = noise(2 shl 20, seed = 303L)
        "%PDF-1.4\n".toByteArray(Charsets.US_ASCII).copyInto(pdfBytes, 0)
        val pdfFile = File(temp.root, "bg-2m.pdf").apply { writeBytes(pdfBytes) }
        val pages = List(50) { idx ->
            Page(
                width = 595.276,
                height = 841.89,
                background = if (idx == 0) {
                    Background.Pdf(domain = "attach", filename = XoppZip.PDF_ENTRY, pageNo = 0)
                } else {
                    Background.Pdf(domain = null, filename = null, pageNo = idx)
                },
                layers = listOf(Layer(denseStrokes(idx, strokes = 40, points = 30))),
            )
        }
        return Document(pages = pages) to pdfFile
    }

    private fun countWork(doc: Document): Triple<Int, Int, Int> {
        var strokes = 0
        var points = 0
        for (page in doc.pages) {
            for (layer in page.layers) {
                for (el in layer.elements) {
                    if (el is Stroke) {
                        strokes++
                        points += el.points.size
                    }
                }
            }
        }
        return Triple(doc.pages.size, strokes, points)
    }

    @Test
    fun reportXoppGzipAndZipIo() {
        val gzDoc = gzipDocument()
        val expectedGz = countWork(gzDoc)

        // Warm-up gzip save/open
        val gzWarm = ByteArrayOutputStream().also { Xopp.save(gzDoc, it) }.toByteArray()
        assertEquals(expectedGz, countWork(Xopp.open(ByteArrayInputStream(gzWarm))))

        val gzSaveMs = mutableListOf<Double>()
        val gzOpenMs = mutableListOf<Double>()
        var gzBytes = ByteArray(0)
        repeat(measuredRuns) {
            val out = ByteArrayOutputStream(gzWarm.size)
            val t0 = System.nanoTime()
            Xopp.save(gzDoc, out)
            gzSaveMs += (System.nanoTime() - t0) / 1_000_000.0
            gzBytes = out.toByteArray()

            val t1 = System.nanoTime()
            val opened = Xopp.open(ByteArrayInputStream(gzBytes))
            gzOpenMs += (System.nanoTime() - t1) / 1_000_000.0
            assertEquals(expectedGz, countWork(opened))
        }

        val (zipDoc, pdfFile) = zipDocument()
        val expectedZip = countWork(zipDoc)
        val zipFile = File(temp.root, "bench.xopp")

        // Warm-up zip save/open
        zipFile.outputStream().use { XoppZip.save(zipDoc, pdfFile, it) }
        val warmLoaded = zipFile.inputStream().use {
            XoppZip.open(it, pdfFile = { File.createTempFile("xopp-bench-pdf", ".pdf", temp.root) })
        }
        assertEquals(expectedZip, countWork(warmLoaded.doc))
        assertTrue(warmLoaded.pdf != null && warmLoaded.pdf!!.length() == pdfFile.length())
        warmLoaded.pdf?.delete()

        val zipSaveMs = mutableListOf<Double>()
        val zipSaveOverMs = mutableListOf<Double>()
        val zipOpenMs = mutableListOf<Double>()
        val zipOpenFileMs = mutableListOf<Double>()
        val zipOverFile = File(temp.root, "bench-over.xopp")

        // Warm-up openFile and saveOver
        val warmFileLoaded = XoppZip.openFile(zipFile, pdfFile = { File.createTempFile("xopp-bench-pdf", ".pdf", temp.root) })
        assertEquals(expectedZip, countWork(warmFileLoaded.doc))
        warmFileLoaded.pdf?.delete()
        zipOverFile.outputStream().use { XoppZip.saveOver(zipFile, zipDoc, pdfFile, it, unchangedEntries = setOf(XoppZip.PDF_ENTRY)) }

        repeat(measuredRuns) {
            val t0 = System.nanoTime()
            zipFile.outputStream().use { XoppZip.save(zipDoc, pdfFile, it) }
            zipSaveMs += (System.nanoTime() - t0) / 1_000_000.0

            val tOver = System.nanoTime()
            zipOverFile.outputStream().use {
                XoppZip.saveOver(zipFile, zipDoc, pdfFile, it, unchangedEntries = setOf(XoppZip.PDF_ENTRY))
            }
            zipSaveOverMs += (System.nanoTime() - tOver) / 1_000_000.0

            val t1 = System.nanoTime()
            val loaded = zipFile.inputStream().use {
                XoppZip.open(it, pdfFile = { File.createTempFile("xopp-bench-pdf", ".pdf", temp.root) })
            }
            zipOpenMs += (System.nanoTime() - t1) / 1_000_000.0
            assertEquals(expectedZip, countWork(loaded.doc))
            assertEquals(pdfFile.length(), loaded.pdf!!.length())
            loaded.pdf?.delete()

            val t2 = System.nanoTime()
            val loadedFile = XoppZip.openFile(zipFile, pdfFile = { File.createTempFile("xopp-bench-pdf", ".pdf", temp.root) })
            zipOpenFileMs += (System.nanoTime() - t2) / 1_000_000.0
            assertEquals(expectedZip, countWork(loadedFile.doc))
            assertEquals(pdfFile.length(), loadedFile.pdf!!.length())
            loadedFile.pdf?.delete()
        }

        val report = buildString {
            appendLine("MobiXournal .xopp I/O — gzip and ZIP-package save/open")
            appendLine("generated by com.mobixournal.format.XoppIoBenchmarkTest @ ${LocalDate.now()}")
            appendLine()
            append(
                BenchmarkEnvironment.table(
                    workload = "gzip: 100 pages (40 strokes x 30 pts + two 64 KiB images); " +
                        "zip: 50 pages (40 strokes x 30 pts) + 2 MiB PDF",
                    warmUp = "1 unmeasured save+open per workload",
                    iterations = "$measuredRuns measured runs per operation; p50 and p95 reported",
                    unit = "milliseconds (wall clock), bytes, pages/strokes/points",
                ),
            )
            appendLine()
            appendLine("| Workload | Operation | p50 (ms) | p95 (ms) | Bytes | Work (pages/strokes/points) |")
            appendLine("|---|---|---|---|---|---|")
            appendLine("| gzip 100p + 2x64KiB | Xopp.save | ${fmtMs(percentile(gzSaveMs, 0.50))} | ${fmtMs(percentile(gzSaveMs, 0.95))} | ${gzBytes.size} | ${expectedGz.first}/${expectedGz.second}/${expectedGz.third} |")
            appendLine("| gzip 100p + 2x64KiB | Xopp.open | ${fmtMs(percentile(gzOpenMs, 0.50))} | ${fmtMs(percentile(gzOpenMs, 0.95))} | ${gzBytes.size} | ${expectedGz.first}/${expectedGz.second}/${expectedGz.third} |")
            appendLine("| zip 50p + 2MiB PDF | XoppZip.save | ${fmtMs(percentile(zipSaveMs, 0.50))} | ${fmtMs(percentile(zipSaveMs, 0.95))} | ${zipFile.length()} | ${expectedZip.first}/${expectedZip.second}/${expectedZip.third} |")
            appendLine("| zip 50p + 2MiB PDF | XoppZip.saveOver | ${fmtMs(percentile(zipSaveOverMs, 0.50))} | ${fmtMs(percentile(zipSaveOverMs, 0.95))} | ${zipOverFile.length()} | ${expectedZip.first}/${expectedZip.second}/${expectedZip.third} |")
            appendLine("| zip 50p + 2MiB PDF | XoppZip.open | ${fmtMs(percentile(zipOpenMs, 0.50))} | ${fmtMs(percentile(zipOpenMs, 0.95))} | ${zipFile.length()} | ${expectedZip.first}/${expectedZip.second}/${expectedZip.third} |")
            appendLine("| zip 50p + 2MiB PDF | XoppZip.openFile | ${fmtMs(percentile(zipOpenFileMs, 0.50))} | ${fmtMs(percentile(zipOpenFileMs, 0.95))} | ${zipFile.length()} | ${expectedZip.first}/${expectedZip.second}/${expectedZip.third} |")
        }
        println(report)
        val out = File("build/reports/xopp-io.txt")
        out.parentFile?.mkdirs()
        out.writeText(report)
        assertTrue("report includes environment metadata", report.contains("| CPU |") && report.contains("| Workload |"))
    }
}
