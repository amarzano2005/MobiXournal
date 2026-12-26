package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderMathAndGuardsTest {

    private fun map(m: FloatArray, u: Float, v: Float): Pair<Float, Float> =
        (m[0] * u + m[1] * v + m[2]) to (m[3] * u + m[4] * v + m[5])

    @Test
    fun `subsampled image normalize transform fills the entire target rect`() {
        val cases = listOf(
            // (orientation, decodedW, decodedH, targetW, targetH)
            Triple(ExifOrientation.NORMAL, 2048 to 1536, 2048 to 1536),
            Triple(ExifOrientation.ROTATE_90_CW, 2048 to 1536, 1536 to 2048),
            Triple(ExifOrientation.ROTATE_180, 2500 to 1500, 2048 to 1229),
            Triple(ExifOrientation.ROTATE_270_CW, 1024 to 768, 1536 to 2048),
        )
        for ((orientation, decoded, target) in cases) {
            val (dw, dh) = decoded
            val (tw, th) = target
            val m = ImageNormalize.buildTransformMatrixValues(orientation, dw, dh, tw, th)
            assertNotNull("matrix for $orientation", m)
            val corners = listOf(
                map(m!!, 0f, 0f),
                map(m, dw.toFloat(), 0f),
                map(m, 0f, dh.toFloat()),
                map(m, dw.toFloat(), dh.toFloat()),
            )
            assertEquals("$orientation minX", 0f, corners.minOf { it.first }, 0.5f)
            assertEquals("$orientation maxX", tw.toFloat(), corners.maxOf { it.first }, 0.5f)
            assertEquals("$orientation minY", 0f, corners.minOf { it.second }, 0.5f)
            assertEquals("$orientation maxY", th.toFloat(), corners.maxOf { it.second }, 0.5f)
        }
    }

    @Test
    fun `isometric segment culling keeps segments when viewport size is zero`() {
        assertTrue(isIsometricSegmentVisible(100f, 200f, 300f, 400f, 0f, 0f))
        assertTrue(isIsometricSegmentVisible(-50f, -50f, 1000f, 1000f, 0f, 0f))
        assertFalse(isIsometricSegmentVisible(500f, 10f, 600f, 20f, 400f, 400f))
        assertFalse(isIsometricSegmentVisible(-50f, 10f, -5f, 20f, 400f, 400f))
        assertFalse(isIsometricSegmentVisible(10f, 500f, 20f, 600f, 400f, 400f))
        assertTrue(isIsometricSegmentVisible(10f, 10f, 100f, 100f, 400f, 400f))
    }

    @Test
    fun `formulaFallbackTextSize never throws across low zoom or degenerate scales`() {
        for (scale in listOf(-1f, 0f, 0.1f, 0.25f, 0.5f, 0.57f, 1f, 3f)) {
            val size = formulaFallbackTextSize(boxHeightPx = 24f, scale = scale)
            assertTrue("size must be positive for scale=$scale, got $size", size >= 1f)
            val maxExpected = (14f * scale).coerceAtLeast(1f)
            assertTrue("size must not exceed max=$maxExpected for scale=$scale, got $size", size <= maxExpected)
        }
    }
}
