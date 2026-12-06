package com.mobixournal.desktop.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.io.DesktopDocuments
import com.mobixournal.desktop.settings.DesktopNewDocumentFormat
import com.mobixournal.desktop.settings.FitOnOpen
import java.io.File

/**
 * The open documents, the active one, and the operations a strip and a keyboard need — a plain state
 * class with no Compose types in it, so every rule below is a JVM test rather than a window to poke at.
 *
 * The list and the active index are snapshot state too, for the same reason: opening, closing and
 * switching documents are exactly the moments the strip must be redrawn.
 *
 * The rules worth stating:
 *  - opening a file that is already open **activates its tab** instead of opening a second view of it
 *    (and closes the document the caller just loaded, so no file handle leaks);
 *  - closing a tab activates a **neighbour** — the next one, or the previous one when the last tab closed;
 *  - closing the last tab empties the shell;
 *  - reordering never changes which tab is active.
 */
class DesktopTabs {

    private val tabs = mutableStateListOf<DesktopTab>()

    /** Index of the active tab, or -1 when nothing is open. */
    var activeIndex: Int by mutableStateOf(-1)
        private set

    val all: List<DesktopTab> get() = tabs
    val size: Int get() = tabs.size
    val isEmpty: Boolean get() = tabs.isEmpty()
    val active: DesktopTab? get() = tabs.getOrNull(activeIndex)

    /**
     * A **new page**: a blank document tab, its file name still unwritten. This is what the strip's `+`,
     * the menu's New command and a window with nothing open all produce.
     *
     * Uses a sheet of [widthPt] × [heightPt] — the window's stored default page, or A4
     * when nothing is stored (`newBlankDocument()`).
     */
    fun newBlankDocument(
        widthPt: Double = DesktopDocuments.PAGE_WIDTH_PT,
        heightPt: Double = DesktopDocuments.PAGE_HEIGHT_PT,
        /** What the new tab is written as: `.mobix`, a gzip `.xopp`, or a zipped `.xopp` package. */
        format: DesktopNewDocumentFormat = DesktopNewDocumentFormat.DEFAULT,
    ): DesktopTab {
        val path = DesktopDocuments.newPath(tabs.map { it.key }.toSet(), format.extension)
        val tab = DesktopTab(
            document = DesktopDocuments.blank(path, widthPt, heightPt, format.container),
            title = path.nameWithoutExtension,
            unsaved = true,
        )
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    /**
     * Add [document] as a tab and activate it. When the same file is already open, that tab is
     * activated and [document] is closed — the caller has just decoded a document it no longer needs.
     */
    fun open(document: DesktopDocument, fit: FitOnOpen = FitOnOpen.DEFAULT): DesktopTab {
        val key = keyOf(document.file)
        val existing = tabs.indexOfFirst { it.key == key }
        if (existing >= 0) {
            document.close()
            activeIndex = existing
            return tabs[existing]
        }
        val tab = DesktopTab(document)
        // The zoom the Settings asked for, chosen once at open: a page already on screen keeps the zoom
        // its reader gave it, so changing the default never moves the sheet being written on.
        tab.fit = fit.fit
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    /** Close tab [index], closing its document. Returns true when the shell still has a tab open. */
    fun close(index: Int): Boolean {
        if (index !in tabs.indices) return tabs.isNotEmpty()
        val closing = tabs.removeAt(index)
        closing.document.close()
        activeIndex = when {
            tabs.isEmpty() -> -1
            index < activeIndex -> activeIndex - 1
            index == activeIndex && index >= tabs.size -> tabs.lastIndex
            else -> activeIndex.coerceAtMost(tabs.lastIndex)
        }
        return tabs.isNotEmpty()
    }

    /** Close the active tab; returns true when a document is still open. */
    fun closeActive(): Boolean = close(activeIndex)

    /**
     * Add an already-built tab — a **recovered** one, which carries its own snapshot and dirty state —
     * unless its document is already open: then the caller's copy is closed and the open tab activated,
     * the same rule [open] follows for a second open of one file.
     */
    fun adopt(tab: DesktopTab): DesktopTab {
        val existing = tabs.indexOfFirst { it.key == tab.key }
        if (existing >= 0) {
            tab.document.close()
            activeIndex = existing
            return tabs[existing]
        }
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    fun activate(index: Int): DesktopTab? {
        if (index !in tabs.indices) return null
        activeIndex = index
        return tabs[index]
    }

    fun activate(tab: DesktopTab): DesktopTab? = activate(tabs.indexOf(tab))

    /** The next tab (Ctrl+Tab), wrapping — null when there is nothing to switch to. */
    fun next(): DesktopTab? {
        if (tabs.isEmpty()) return null
        activeIndex = (activeIndex + 1).mod(tabs.size)
        return tabs[activeIndex]
    }

    /** The previous tab (Ctrl+Shift+Tab), wrapping. */
    fun previous(): DesktopTab? {
        if (tabs.isEmpty()) return null
        activeIndex = (activeIndex - 1).mod(tabs.size)
        return tabs[activeIndex]
    }

    /**
     * Move tab [from] to [to], keeping the **same** tab active. A drag that lands out of range is
     * clamped rather than dropped: letting go slightly past the strip must not lose the tab.
     */
    fun move(from: Int, to: Int) {
        if (from !in tabs.indices) return
        val target = to.coerceIn(0, tabs.lastIndex)
        if (target == from) return
        val moving = tabs.removeAt(from)
        tabs.add(target, moving)
        val active = activeIndex
        activeIndex = when {
            active == from -> target
            from < active && target >= active -> active - 1
            from > active && target <= active -> active + 1
            else -> active
        }
    }

    /** Close every tab (the shell is shutting down). */
    fun closeAll() {
        for (tab in tabs) tab.document.close()
        tabs.clear()
        activeIndex = -1
    }

    companion object {

        /** The identity of an open document: its absolute path, normalised so `./a.xopp` == `a.xopp`. */
        fun keyOf(file: File): String = runCatching {
            file.canonicalFile.path
        }.getOrElse { file.absoluteFile.normalize().path }
    }
}
