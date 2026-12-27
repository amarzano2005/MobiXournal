package com.mobixournal.format.mobix

import java.io.IOException

/** Guard basic non-negative ZIP bounds and the 16-bit entry-name limit (numeric fields widen to ZIP64). */
internal object ClassicZipLimits {
    fun field(value: Long) {
        if (value < 0L) {
            throw IOException("ZIP field value cannot be negative: $value")
        }
    }

    fun entry(count: Int, offset: Long, nameBytes: Int, size: Long, compressed: Long) {
        if (count < 0) {
            throw IOException("ZIP entry count cannot be negative: $count")
        }
        if (nameBytes < 0 || nameBytes > 0xFFFF) {
            throw IOException("ZIP entry name exceeds 65535 UTF-8 bytes: $nameBytes")
        }
        field(offset)
        field(size)
        field(compressed)
    }
}
