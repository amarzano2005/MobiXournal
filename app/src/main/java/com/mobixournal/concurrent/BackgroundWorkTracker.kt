package com.mobixournal.concurrent

/**
 * Main-thread tracker for overlapping background operations and the label shown by
 * `TransferOverlay`. Prevents a finishing `"Saving"` (or secondary) job from clearing an active
 * `"Opening…"` overlay while keeping `inFlightCount` accurate until every completion callback runs.
 */
class BackgroundWorkTracker {

    private var nextToken = 1L
    private val labels = LinkedHashMap<Long, String?>()

    val inFlightCount: Int get() = labels.size

    fun begin(label: String?): Long {
        val token = nextToken++
        labels[token] = label
        return token
    }

    /** Clear the visible label for [token] before its completion callback runs. */
    fun finishLabel(token: Long) {
        if (labels.containsKey(token)) labels[token] = null
    }

    /** Mark [token] fully finished; returns true when no work remains in flight. */
    fun complete(token: Long): Boolean {
        labels.remove(token)
        return labels.isEmpty()
    }

    /**
     * Label to display in the activity overlay: prefers the latest non-saving active transfer label
     * so silent/arc-only saves never hide or clobber a blocking document transfer.
     */
    fun effectiveLabel(): String? {
        val values = labels.values.toList()
        for (i in values.lastIndex downTo 0) {
            val v = values[i]
            if (v != null && !v.startsWith("Saving")) return v
        }
        for (i in values.lastIndex downTo 0) {
            val v = values[i]
            if (v != null) return v
        }
        return null
    }
}
