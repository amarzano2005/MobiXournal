package com.mobixournal.format

import java.util.Base64
import java.util.Locale
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XoppNumbersTest {

    @Test
    fun `appendFixed8 matches String format US identically on edge cases and 10000 random values`() {
        val edges = doubleArrayOf(
            0.0, -0.0, 1.0, -1.0, 0.5, -0.5, 0.000000005, 0.000000015, 0.123456785,
            595.276, 841.89, 123456789.98765432, -999999999.9999999,
            1_000_000_000.0, -1_234_567_890.1234, Double.MAX_VALUE,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
        )
        for (v in edges) {
            val expected = String.format(Locale.US, "%.8f", v)
            val actual = StringBuilder().also { XoppNumbers.appendFixed8(it, v) }.toString()
            assertEquals("mismatch for $v", expected, actual)
        }
        val rng = Random(42L)
        repeat(10_000) {
            val v = (rng.nextDouble() - 0.5) * 20_000.0
            val expected = String.format(Locale.US, "%.8f", v)
            val actual = StringBuilder().also { XoppNumbers.appendFixed8(it, v) }.toString()
            assertEquals("mismatch for random $v", expected, actual)
        }
    }

    @Test
    fun `parseDouble matches toDoubleOrNull on substrings, edges, and fallbacks`() {
        val samples = listOf(
            "0", "-0.0", "1", "+42.5", "595.27600000", "-0.00001234",
            "12345678901234567890.5", "1.25e-4", "3E+2", ".5", "5.",
            "NaN", "Infinity", "-Infinity", "", "-", "+", "abc", "1.2.3",
        )
        for (s in samples) {
            val wrapped = "  $s  "
            val expected = s.toDoubleOrNull()
            val actual = XoppNumbers.parseDouble(wrapped, 2, 2 + s.length)
            if (expected == null) {
                assertNull("expected null for '$s'", actual)
            } else {
                assertEquals("mismatch for '$s'", expected.toBits(), actual!!.toBits())
            }
        }
    }

    @Test
    fun `writeBase64 matches JDK Base64 across chunk boundaries`() {
        val sizes = intArrayOf(0, 1, 2, 3, 4, 48 * 1024 - 1, 48 * 1024, 48 * 1024 + 1, 130_000)
        val rng = Random(99L)
        for (size in sizes) {
            val data = ByteArray(size).also { rng.nextBytes(it) }
            val expected = Base64.getEncoder().encodeToString(data)
            val actual = StringBuilder().also { XoppNumbers.writeBase64(it, data) }.toString()
            assertEquals("mismatch for size $size", expected, actual)
        }
    }
}
