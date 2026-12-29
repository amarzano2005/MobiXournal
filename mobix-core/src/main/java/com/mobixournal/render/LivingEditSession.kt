package com.mobixournal.render

/**
 * Tracks a live editing session for a single living element so every edit made while the
 * inspector stays open collapses into **one** undo step, and `Revert` restores the original
 * [baseline] without adding another snapshot to the undo stack.
 *
 * Pure JVM helper consumed by both Android (`rememberLivingEditSession`) and Desktop
 * (`DesktopShellState.livingSession`).
 */
class LivingEditSession<T : Any>(val baseline: T) {
    /** Latest element state known to this session (may differ from [baseline] when [dirty]). */
    var current: T = baseline
        private set

    /** True once the first distinct edit has requested an undo snapshot for this session. */
    var hasRecordedUndo: Boolean = false
        private set

    /** True when [current] differs from the [baseline] captured when the inspector opened. */
    val dirty: Boolean get() = current != baseline

    /** Result of applying an edit or reverting back to [baseline]. */
    data class Step<T>(
        val changed: Boolean,
        val recordUndo: Boolean,
        val element: T,
    )

    /**
     * Record a user edit to [next].
     *
     * Only the **first** distinct edit in the session sets [Step.recordUndo] = `true`; subsequent
     * edits — including edits performed after [revert] — return `recordUndo = false` so a single
     * Undo restores the document straight back to [baseline].
     */
    fun apply(next: T): Step<T> {
        if (next == current) {
            return Step(changed = false, recordUndo = false, element = current)
        }
        val shouldRecord = !hasRecordedUndo
        if (shouldRecord) hasRecordedUndo = true
        current = next
        return Step(changed = true, recordUndo = shouldRecord, element = next)
    }

    /**
     * Synchronise [current] with an external on-canvas update (for example dragging or resizing
     * the element while the inspector stays open) without altering [baseline] or [hasRecordedUndo].
     */
    fun syncExternal(live: T) {
        current = live
    }

    /** Restore [current] back to [baseline] without creating an extra undo snapshot. */
    fun revert(): Step<T> {
        if (current == baseline) {
            return Step(changed = false, recordUndo = false, element = baseline)
        }
        current = baseline
        return Step(changed = true, recordUndo = false, element = baseline)
    }
}
