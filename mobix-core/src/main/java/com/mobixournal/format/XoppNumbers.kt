package com.mobixournal.format

import java.util.Base64
import java.util.Locale
import kotlin.math.abs

/**
 * Low-allocation numeric and Base64 helpers for `.xopp` XML reading and writing.
 *
 * Keeps exact equivalence with `String.format(Locale.US, "%.8f", value)` and
 * `String.toDoubleOrNull()`, delegating edge cases (non-finite, very large values, near half-way
 * decimal rounding ties, scientific notation, or >15 significant digits) to the JDK.
 */
internal object XoppNumbers {

    private const val SCALE_8 = 100_000_000.0
    private const val SCALE_8_LONG = 100_000_000L
    private const val MAX_FAST_ABS = 1_000_000.0
    private const val TIE_EPSILON = 1e-4
    private const val BASE64_CHUNK_BYTES = 48 * 1024 // exact multiple of 3 (no mid-stream '=' padding)

    private val POW10 = doubleArrayOf(
        1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7,
        1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15,
    )

    private val intBuf = ThreadLocal.withInitial { CharArray(24) }
    private val b64CharBuf = ThreadLocal.withInitial { CharArray((BASE64_CHUNK_BYTES / 3) * 4) }

    /**
     * Append [value] formatted identically to `String.format(Locale.US, "%.8f", value)` without
     * invoking `java.util.Formatter` or allocating a temporary [String] on the fast path.
     */
    fun appendFixed8(out: Appendable, value: Double) {
        if (value == 0.0) {
            if (java.lang.Double.doubleToRawLongBits(value) < 0L) {
                out.append("-0.00000000")
            } else {
                out.append("0.00000000")
            }
            return
        }
        val absVal = abs(value)
        if (!value.isFinite() || absVal >= MAX_FAST_ABS) {
            out.append(String.format(Locale.US, "%.8f", value))
            return
        }
        val scaled = absVal * SCALE_8
        val nearest = Math.rint(scaled)
        if (abs(abs(scaled - nearest) - 0.5) < TIE_EPSILON) {
            out.append(String.format(Locale.US, "%.8f", value))
            return
        }
        val rounded = nearest.toLong()
        val intPart = rounded / SCALE_8_LONG
        var fracPart = (rounded % SCALE_8_LONG).toInt()
        val buf = intBuf.get()
        var pos = buf.size
        repeat(8) {
            buf[--pos] = ('0'.code + (fracPart % 10)).toChar()
            fracPart /= 10
        }
        buf[--pos] = '.'
        var rem = intPart
        if (rem == 0L) {
            buf[--pos] = '0'
        } else {
            while (rem > 0L) {
                buf[--pos] = ('0'.code + (rem % 10L).toInt()).toChar()
                rem /= 10L
            }
        }
        if (value < 0.0) buf[--pos] = '-'
        out.append(String(buf, pos, buf.size - pos))
    }

    /**
     * Parse an ASCII decimal floating-point slice `seq[start until end)` without allocating a
     * substring on ordinary coordinates; falls back to [toDoubleOrNull] for exponents, >15
     * significant digits, or non-decimal spellings.
     */
    fun parseDouble(seq: CharSequence, start: Int, end: Int): Double? {
        if (start >= end) return null
        var i = start
        var neg = false
        val first = seq[i]
        if (first == '-') {
            neg = true
            i++
        } else if (first == '+') {
            i++
        }
        if (i >= end) return null

        var mantissa = 0L
        var sigDigits = 0
        var anyDigit = false
        var dotSeen = false
        var fracDigits = 0

        while (i < end) {
            val c = seq[i]
            when {
                c in '0'..'9' -> {
                    anyDigit = true
                    val d = c - '0'
                    if (sigDigits > 0 || d != 0) {
                        sigDigits++
                        if (sigDigits > 15) return seq.subSequence(start, end).toString().toDoubleOrNull()
                        mantissa = mantissa * 10L + d
                    }
                    if (dotSeen) {
                        fracDigits++
                        if (fracDigits > 15) return seq.subSequence(start, end).toString().toDoubleOrNull()
                    }
                }
                c == '.' && !dotSeen -> dotSeen = true
                else -> return seq.subSequence(start, end).toString().toDoubleOrNull()
            }
            i++
        }
        if (!anyDigit) return null
        val signed = if (neg) -mantissa.toDouble() else mantissa.toDouble()
        return if (fracDigits == 0) signed else signed / POW10[fracDigits]
    }

    /** Stream Base64 encoding of [bytes] directly into [out] using fixed 48 KiB chunks. */
    fun writeBase64(out: Appendable, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val encoder = Base64.getEncoder()
        val chars = b64CharBuf.get()
        var offset = 0
        while (offset < bytes.size) {
            val len = minOf(BASE64_CHUNK_BYTES, bytes.size - offset)
            val slice = if (offset == 0 && len == bytes.size) bytes else bytes.copyOfRange(offset, offset + len)
            val encoded = encoder.encode(slice)
            for (i in encoded.indices) {
                chars[i] = encoded[i].toInt().toChar()
            }
            if (out is java.io.Writer) {
                out.write(chars, 0, encoded.size)
            } else {
                out.append(String(chars, 0, encoded.size))
            }
            offset += len
        }
    }
}
