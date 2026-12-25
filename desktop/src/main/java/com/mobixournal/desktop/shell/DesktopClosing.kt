package com.mobixournal.desktop.shell
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopRecovery
import com.mobixournal.desktop.io.DocumentLoader
import com.mobixournal.desktop.io.describeSaveFailure
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.glyphs.glyph

/**
 * The window's **close path**: the one road from "the user wants this gone" to a tab that is closed,
 * written once so the strip's close glyph, `Ctrl+W`, the window's X and the confirm dialog cannot take
 * different roads.
 *
 * It lives beside `DesktopShell.kt` rather than inside it because the state class is already the window's
 * whole command surface and the module keeps files under 700 lines (`SourceStructureTest`). These are
 * extension functions, so every call site still says `state.requestCloseTab(index)`.
 *
 * Two rules run through all of it:
 *  - **nothing is lost without being asked** — a dirty tab becomes a [CloseRequest], never a close, and
 *    a failure to save leaves the tab open and dirty rather than closing on top of the loss;
 *  - **the answers are the shell's** — Save writes the tab's own file, Discard drops the crash snapshot
 *    with the edits, Cancel leaves everything exactly as it was.
 *
 * The request is about one tab at a time even when the window is closing: answering it moves to the next
 * dirty tab (the dialog stays up and its title changes), and the window goes only when there is none left.
 */

/**
 * A close the window is asking about: the tab with edits the file does not hold, and whether the request
 * came from that tab's close glyph (`exit = false`) or from the window's X (`exit = true`, the session).
 */
class CloseRequest internal constructor(
    val tab: DesktopTab,
    val exit: Boolean,
    internal val remaining: List<DesktopTab> = emptyList(),
    internal val keepAfter: DesktopTab? = null,
)

/**
 * Ask to close tab [index]. A **clean** tab closes at once (its file already holds it) and answers true;
 * a dirty one answers false and puts the question on screen. The answer is "did it close", which is what
 * `Ctrl+W` and the close glyph need to know.
 */
fun DesktopShellState.requestCloseTab(index: Int): Boolean {
    if (closeRequest != null) return false
    val tab = tabs.all.getOrNull(index) ?: return false
    // A save owns this tab's document: the close is **kept**, not refused. The glyph, `Ctrl+W` and the
    // window's X all answered nothing for as long as a write lasted, which is the one thing a reader
    // quitting the window reads as a freeze ([flushPendingClose] answers them the moment the save lands).
    if (isSaving) {
        saveState.closeAfterSave = tab
        return false
    }
    if (tab.isDirty) {
        closeRequest = CloseRequest(tab, exit = false)
        return false
    }
    settle(tab)
    return true
}

/** `Ctrl+W`: the active tab, through the same question. */
fun DesktopShellState.requestCloseActive(): Boolean = requestCloseTab(tabs.activeIndex)

/**
 * Ask to close every tab except [keepIndex]. Clean tabs close immediately; the first dirty tab
 * opens the standard Save / Discard / Cancel prompt instead of dropping edits silently.
 */
fun DesktopShellState.requestCloseOtherTabs(keepIndex: Int): Boolean {
    if (closeRequest != null || tabs.size <= 1) return false
    val keep = tabs.all.getOrNull(keepIndex) ?: return false
    val others = tabs.all.filter { it !== keep }
    if (isSaving) return false
    val dirtyOthers = others.filter { it.isDirty }
    for (other in others) {
        if (!other.isDirty) settle(other)
    }
    if (dirtyOthers.isEmpty()) {
        tabs.activate(keep)
        return true
    }
    val first = dirtyOthers.first()
    tabs.activate(first)
    closeRequest = CloseRequest(
        tab = first,
        exit = false,
        remaining = dirtyOthers.drop(1),
        keepAfter = keep,
    )
    return false
}

/**
 * Ask to close the **window** — what its X button calls.
 *
 * Answers true when it may go now (nothing dirty), false when a question is up. It activates the tab it
 * asks about: a question about a document the user cannot see is a question about the wrong document.
 */
fun DesktopShellState.requestExit(): Boolean {
    if (exitAllowed) return true
    if (closeRequest != null) return false
    // The same promise as a tab's close: the X waits for the write instead of going dead.
    if (isSaving) {
        saveState.exitAfterSave = true
        return false
    }
    val dirty = tabs.all.firstOrNull { it.isDirty }
    if (dirty == null) {
        exitAllowed = true
        return true
    }
    tabs.activate(dirty)
    closeRequest = CloseRequest(dirty, exit = true)
    return false
}

/**
 * **Save**: write the tab's own file, then let the close continue.
 *
 * A failed save closes the question but not the tab: the reason is on screen ([failure]) and the edits
 * are still in the document, which is the only outcome that cannot lose work.
 */
fun DesktopShellState.confirmCloseSave() {
    val request = closeRequest ?: return
    val tab = request.tab
    val saved = runCatching { tab.saveBack() }
        .onFailure { failure = describeSaveFailure(it) }
        .isSuccess
    closeRequest = null
    if (!saved) return
    failure = null
    settle(tab)
    continueClose(request)
}

internal fun DesktopShellState.requestCloseSave() {
    val request = closeRequest ?: return
    requestSave(origin = request.tab, completed = {
        closeRequest = null
        settle(request.tab)
        continueClose(request)
    })
}

/** **Discard**: drop the edits and the crash snapshot with them, then let the close continue. */
fun DesktopShellState.confirmCloseDiscard() {
    val request = closeRequest ?: return
    closeRequest = null
    settle(request.tab)
    continueClose(request)
}

/** **Cancel**: leave the document, its edits and the snapshot exactly as they were. */
fun DesktopShellState.cancelClose() {
    closeRequest = null
    exitAllowed = false
}

/**
 * Adopt every crash snapshot a previous run left behind as a **recovered** tab, and answer how many were
 * adopted. It runs at start, before the document named on the command line is opened, so that file's tab
 * is the recovered one — the edits are newer than the file, and activating a second view of it would show
 * the older bytes.
 */
fun DesktopShellState.recover(): Int = recovery?.entries().orEmpty().count { adoptRecovered(it) }

/**
 * Adopt one snapshot as a **recovered** tab: the edits are newer than the file, so the tab starts dirty
 * and saves back to [DesktopRecovery.Entry.origin]. False when the snapshot cannot be read.
 */
internal fun DesktopShellState.adoptRecovered(entry: DesktopRecovery.Entry): Boolean {
    val document = runCatching { DocumentLoader.loadRecovered(entry.snapshot, entry.origin) }
        .getOrNull() ?: return false
    return adoptRecovered(document, entry) != null
}

/** The tab half of that adoption, for a document a background read already decoded. */
internal fun DesktopShellState.adoptRecovered(document: DesktopDocument, entry: DesktopRecovery.Entry): DesktopTab? {
    val tab = DesktopTab(
        document,
        title = "${entry.title} (recovered)",
        recoveredFrom = entry.snapshot,
    )
    if (tabs.adopt(tab) !== tab) return null
    DesktopAudioSession.adopt(document)
    failure = null
    return tab
}

/** A committed edit: restarts the shell's quiet period for the crash snapshot. */
fun DesktopShellState.noteEdit() {
    editRevision++
}

/**
 * Write a snapshot of every dirty tab, and answer how many were written.
 *
 * Called after a burst of edits has gone quiet (`DesktopShell` debounces it), and **not** here: a
 * snapshot is the whole notebook, so the cadence is a decision the window makes, not this method.
 */
fun DesktopShellState.flushRecovery(): Int {
    return prepareRecovery().count { (store, request) -> store.save(request) != null }
}

/** Capture tab state on the UI thread before the quiet writer changes dispatcher. */
internal fun DesktopShellState.prepareRecovery(): List<Pair<DesktopRecovery, DesktopRecovery.Request>> {
    val store = recovery ?: return emptyList()
    return tabs.all.filter { it.isDirty }.map { store to store.prepare(it) }
}

/** The edits are in the file: the crash snapshot has no reason to outlive them. */
internal fun DesktopShellState.noteSaved(tab: DesktopTab) {
    recovery?.forget(tab.file)
    tab.forgetRecovery()
}

/**
 * Close the active tab, finishing the take and letting go the clip that belonged to it.
 *
 * The audio is forgotten **before** the tab goes, because the session finds a take by the tab's key: after
 * `close` there would be no document left to ask and a recording would have no tab to belong to
 * (`DesktopAudioSession.forget`).
 */
internal fun DesktopShellState.closeActiveTab() {
    DesktopAudioSession.forget(active)
    tabs.closeActive()
}

/**
 * Settle [tab]'s crash snapshot — delete the file and forget it — then close the tab if it is still
 * open. A snapshot outliving the edits it holds is the one way a recovered tab can be offered twice or
 * resurrect work the user discarded, so every close path comes through here.
 */
internal fun DesktopShellState.settle(tab: DesktopTab) {
    noteSaved(tab)
    val index = tabs.all.indexOf(tab)
    if (index >= 0) {
        // The recording and the clip belong to this document: finishing them here is what keeps a take
        // from outliving the tab whose strokes it stamps (`DesktopAudioSession.forget`).
        DesktopAudioSession.forget(tab)
        tabs.close(index)
    }
}

/**
 * Answer a close that was asked for while a save owned the document.
 *
 * `SaveWorker` calls this once the write has cleared, because only then is the question answerable: a
 * save that landed has made the tab clean, so the tab simply goes, and one that failed is reported first.
 * Without it the close glyph and the X were dead buttons for the length of a write — the difference
 * between "the window is busy" and "the window has hung" is exactly this answer.
 */
internal fun DesktopShellState.flushPendingClose() {
    val pending = saveState.closeAfterSave
    val exit = saveState.exitAfterSave
    saveState.closeAfterSave = null
    saveState.exitAfterSave = false
    // The window's X outranks a tab's glyph: it asks about this tab and then every other dirty one.
    if (exit) { requestExit(); return }
    val index = pending?.let { tabs.all.indexOf(it) } ?: -1
    if (index >= 0) requestCloseTab(index)
}

/** After a closed tab: continue exiting, walk remaining close-others tabs, or activate the kept tab. */
private fun DesktopShellState.continueClose(request: CloseRequest) {
    if (request.exit) {
        val next = tabs.all.firstOrNull { it.isDirty }
        if (next == null) {
            exitAllowed = true
            return
        }
        tabs.activate(next)
        closeRequest = CloseRequest(next, exit = true)
        return
    }
    if (request.remaining.isNotEmpty()) {
        val rest = request.remaining.toMutableList()
        while (rest.isNotEmpty()) {
            val next = rest.removeAt(0)
            if (next !in tabs.all) continue
            if (!next.isDirty) {
                settle(next)
                continue
            }
            tabs.activate(next)
            closeRequest = CloseRequest(next, exit = false, remaining = rest, keepAfter = request.keepAfter)
            return
        }
    }
    val keep = request.keepAfter
    if (keep != null && keep in tabs.all) {
        tabs.activate(keep)
    }
}
