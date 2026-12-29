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

    fun newBlankDocument(
        widthPt: Double = DesktopDocuments.PAGE_WIDTH_PT,
        heightPt: Double = DesktopDocuments.PAGE_HEIGHT_PT,
        format: DesktopNewDocumentFormat = DesktopNewDocumentFormat.DEFAULT,
        takenKeys: Set<String> = tabs.map { it.key }.toSet(),
    ): DesktopTab {
        val path = DesktopDocuments.newPath(takenKeys, format.extension)
        val tab = DesktopTab(
            document = DesktopDocuments.blank(path, widthPt, heightPt, format.container),
            title = path.nameWithoutExtension,
            unsaved = true,
        )
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    fun open(document: DesktopDocument, fit: FitOnOpen = FitOnOpen.DEFAULT): DesktopTab {
        val key = keyOf(document.file)
        val existing = tabs.indexOfFirst { it.key == key }
        if (existing >= 0) {
            document.close()
            activeIndex = existing
            return tabs[existing]
        }
        val tab = DesktopTab(document)
        tab.fit = fit.fit
        tabs += tab
        activeIndex = tabs.lastIndex
        return tab
    }

    /** Close tab [index], releasing its session (closing the file only on the last view). */
    fun close(index: Int): Boolean {
        if (index !in tabs.indices) return tabs.isNotEmpty()
        val closing = tabs.removeAt(index)
        closing.session.release()
        adjustActiveAfterRemoval(index)
        return tabs.isNotEmpty()
    }

    fun closeActive(): Boolean = close(activeIndex)

    /** Remove tab [index] WITHOUT releasing its session (for moving tabs between split panes). */
    internal fun detach(index: Int): DesktopTab? {
        if (index !in tabs.indices) return null
        val removed = tabs.removeAt(index)
        adjustActiveAfterRemoval(index)
        return removed
    }

    /**
     * Attach an existing [DesktopTab] to this strip. If another tab in this same pane already holds
     * the exact same [DesktopDocumentSession], releases the duplicate view and activates the existing one.
     */
    internal fun attach(tab: DesktopTab, activate: Boolean = true): DesktopTab {
        val existing = tabs.indexOfFirst { it.session === tab.session }
        if (existing >= 0) {
            tab.session.release()
            if (activate) activeIndex = existing
            return tabs[existing]
        }
        tabs += tab
        if (activate) activeIndex = tabs.lastIndex
        return tab
    }

    fun adopt(tab: DesktopTab): DesktopTab {
        val existing = tabs.indexOfFirst { it.key == tab.key }
        if (existing >= 0) {
            tab.session.release()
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

    fun next(): DesktopTab? {
        if (tabs.isEmpty()) return null
        activeIndex = (activeIndex + 1).mod(tabs.size)
        return tabs[activeIndex]
    }

    fun previous(): DesktopTab? {
        if (tabs.isEmpty()) return null
        activeIndex = (activeIndex - 1).mod(tabs.size)
        return tabs[activeIndex]
    }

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

    fun closeAll() {
        for (tab in tabs) tab.session.release()
        tabs.clear()
        activeIndex = -1
    }

    private fun adjustActiveAfterRemoval(removedIndex: Int) {
        activeIndex = when {
            tabs.isEmpty() -> -1
            removedIndex < activeIndex -> activeIndex - 1
            removedIndex == activeIndex && removedIndex >= tabs.size -> tabs.lastIndex
            else -> activeIndex.coerceAtMost(tabs.lastIndex)
        }
    }

    companion object {
        fun keyOf(file: File): String = runCatching {
            file.canonicalFile.path
        }.getOrElse { file.absoluteFile.normalize().path }
    }
}
