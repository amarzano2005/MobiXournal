package com.mobixournal.format.mobix

/**
 * User-facing English copy shared by Android and Desktop when [MobixMergeEngine] folds a sync
 * conflict sibling into an opened `.mobix` document.
 */
object MobixMergeNotice {

    /** Concise status-band label used on Desktop when a conflict merge happened on open. */
    const val DESKTOP_BADGE_LABEL = "conflict merged"

    /**
     * Format a short, plain-English summary of what [result] merged from the remote copy, or null
     * when no remote changes were adopted.
     */
    fun format(result: MobixMergeResult): String? {
        if (!result.hasRemoteChanges) return null
        val parts = ArrayList<String>(2)
        if (result.adoptedRemotePages > 0) {
            parts += "${result.adoptedRemotePages} remote page(s) adopted"
        }
        if (result.elementMergedPages > 0) {
            parts += "${result.elementMergedPages} page(s) merged at element level"
        }
        return "Sync conflict resolved: ${parts.joinToString(", ")}."
    }
}
