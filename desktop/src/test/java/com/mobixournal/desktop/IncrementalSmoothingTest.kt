package com.mobixournal.desktop

import androidx.compose.ui.graphics.asSkiaPath
import com.mobixournal.desktop.ink.*
import com.mobixournal.format.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test

class IncrementalSmoothingTest {
    @Test fun everyPrefixMatchesFullSmoothingAndProcessesABoundedTail() {
        val random = java.util.Random(3)
        val points = ArrayList<StrokePoint>()
        val incremental = IncrementalSmoothing()
        repeat(1000) { index ->
            points += StrokePoint(index.toDouble(), if (index % 7 == 0) 8.0 else random.nextDouble(), 1.0 + index % 4)
            incremental.update(points)
            assertEquals("curves at prefix $index", smoothedInk(points), incremental.curves)
            assertEquals("taper samples at prefix $index", smoothPointsForTaper(points), incremental.points)
        }
        assertTrue(incremental.processedControls < 4000)
        incremental.update(points.take(30).map { it.copy(x = it.x + 3) })
        assertEquals(smoothPointsForTaper(points.take(30).map { it.copy(x = it.x + 3) }), incremental.points)
    }

    @Test fun incrementalDraftTaperFreezesChunksMatchesFullPathAndResetsOnScale() {
        val points = ArrayList<StrokePoint>()
        val smoothing = IncrementalSmoothing()
        val taper = IncrementalDraftTaper()
        repeat(1000) { index ->
            points += StrokePoint(index * 1.4, kotlin.math.sin(index * 0.12) * 14.0, 1.0 + (index % 5) * 0.6)
            smoothing.update(points)
            taper.update(smoothing.points, smoothing.stablePrefix, scale = 1.0f)
        }
        assertTrue("expected frozen chunks of 64 points", taper.frozenChunkCount >= 10)
        val n = smoothing.points.size.toLong()
        assertTrue(
            "incremental tail rebuilds should stay bounded well below O(N^2): ${taper.rebuiltTailPoints} vs ${n * n / 2}",
            taper.rebuiltTailPoints < n * 80L,
        )

        // Changing scale resets frozen chunks and recomputes cleanly from scratch.
        val chunkedWarm = IncrementalDraftTaper().let { fresh ->
            val s = IncrementalSmoothing()
            val sub = points.take(300)
            s.update(sub.dropLast(1))
            s.update(sub)
            val chunks = fresh.update(s.points, s.stablePrefix, scale = 1.0f)
            assertTrue("expected frozen chunks for 300-point streamed stroke, got ${fresh.frozenChunkCount}", fresh.frozenChunkCount >= 3)
            val pixels = renderPaths(480, 120, chunks)
            val resized = fresh.update(s.points.take(10), stablePrefix = 10, scale = 0.3f)
            assertEquals("scale change resets frozen chunks", 0, fresh.frozenChunkCount)
            assertEquals(1, resized.size)
            pixels
        }
        val fullWarm = renderPaths(480, 120, listOf(com.mobixournal.desktop.sheet.PageInk.taperPath(points.take(300), 1.0f)))
        var maxChannelDelta = 0
        var differingPixels = 0
        var missedInterior = 0
        val missedDetails = ArrayList<String>()
        val solidBlack = 0xFF000000.toInt()
        for (i in fullWarm.indices) {
            val a = fullWarm[i]
            val b = chunkedWarm[i]
            if (a == solidBlack && (((b ushr 16) and 0xFF) > 16 || ((b ushr 8) and 0xFF) > 16 || (b and 0xFF) > 16)) {
                missedInterior++
                if (missedDetails.size < 8) {
                    missedDetails += "(${i % 480},${i / 480}): full=${Integer.toHexString(a)} chunk=${Integer.toHexString(b)}"
                }
            }
            if (a != b) {
                differingPixels++
                val dr = kotlin.math.abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF))
                val dg = kotlin.math.abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF))
                val db = kotlin.math.abs((a and 0xFF) - (b and 0xFF))
                maxChannelDelta = maxOf(maxChannelDelta, dr, dg, db)
            }
        }
        assertEquals("zero missed interior inked pixels: $missedDetails", 0, missedInterior)
        assertTrue("max AA seam delta exceeded: $maxChannelDelta (diff pixels=$differingPixels)", maxChannelDelta <= 64)
        assertTrue("too many differing AA seam pixels: $differingPixels (max delta=$maxChannelDelta)", differingPixels <= 80)
    }

    private fun renderPaths(w: Int, h: Int, paths: List<androidx.compose.ui.graphics.Path>): IntArray {
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(w, h)
        try {
            val canvas = surface.canvas
            canvas.clear(0xFFFFFFFF.toInt())
            canvas.translate(10f, 60f)
            val paint = org.jetbrains.skia.Paint().apply {
                color = 0xFF000000.toInt()
                isAntiAlias = true
                mode = org.jetbrains.skia.PaintMode.FILL
            }
            for (p in paths) {
                canvas.drawPath(p.asSkiaPath(), paint)
            }
            val bitmap = org.jetbrains.skia.Bitmap()
            try {
                bitmap.allocN32Pixels(w, h)
                surface.readPixels(bitmap, 0, 0)
                val bytes = bitmap.readPixels() ?: error("readPixels returned null")
                val out = IntArray(w * h)
                java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(out)
                return out
            } finally {
                bitmap.close()
            }
        } finally {
            surface.close()
        }
    }
}
