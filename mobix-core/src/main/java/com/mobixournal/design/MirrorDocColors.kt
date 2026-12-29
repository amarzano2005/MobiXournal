package com.mobixournal.design

/**
 * Assigns a deterministic dot colour to every document key open in two or more tabs across panes,
 * so mirrored views of the same document are immediately distinguishable from unrelated files.
 */
object MirrorDocColors {

    /** Six saturated, well-separated ARGB dot colours shared by Android and desktop. */
    val PALETTE = listOf(
        0xFF1E88E5.toInt(), // blue
        0xFFE53935.toInt(), // red
        0xFF43A047.toInt(), // green
        0xFF8E24AA.toInt(), // purple
        0xFFF9A825.toInt(), // amber
        0xFF00897B.toInt(), // teal
    )

    /**
     * Map every key appearing at least twice in [keys] to its dot ARGB colour.
     * Keys open only once are omitted from the returned map.
     */
    fun assign(keys: List<String>): Map<String, Int> {
        val counts = keys.groupingBy { it }.eachCount()
        val out = LinkedHashMap<String, Int>()
        for (key in keys) {
            if (counts.getValue(key) < 2 || key in out) continue
            out[key] = PALETTE[out.size % PALETTE.size]
        }
        return out
    }
}
