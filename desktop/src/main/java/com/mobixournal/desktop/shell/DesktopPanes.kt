package com.mobixournal.desktop.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mobixournal.design.MirrorDocColors
import com.mobixournal.design.SplitLayoutMath
import com.mobixournal.desktop.io.DesktopDocument
import com.mobixournal.desktop.settings.FitOnOpen

/**
 * Manages Left | Right split view across two [DesktopTabs] strips and the active pane focus.
 *
 * Closing the last tab in either pane collapses cleanly back to single-pane view, and mirrored
 * views share one [DesktopDocumentSession] with live edits, undo/redo, and reference-counted close.
 */
class DesktopPaneManager {
    val primary = DesktopTabs()
    val secondary = DesktopTabs()

    var splitActive: Boolean by mutableStateOf(false)
        private set

    var activePane: Int by mutableIntStateOf(0)
        private set

    var splitFraction: Float by mutableFloatStateOf(SplitLayoutMath.EVEN_FRACTION)
        private set

    val activeTabs: DesktopTabs get() = if (splitActive && activePane == 1) secondary else primary
    val active: DesktopTab? get() = activeTabs.active ?: primary.active

    fun tabsFor(paneIndex: Int): DesktopTabs = if (paneIndex == 1) secondary else primary

    fun allTabs(): List<DesktopTab> = if (splitActive) primary.all + secondary.all else primary.all

    /** One representative tab per distinct [DesktopDocumentSession] across both panes. */
    fun uniqueSessionTabs(): List<DesktopTab> {
        val seen = HashSet<DesktopDocumentSession>()
        return buildList {
            for (tab in allTabs()) {
                if (seen.add(tab.session)) add(tab)
            }
        }
    }

    fun paneOf(tab: DesktopTab): Int = when {
        tab in primary.all -> 0
        splitActive && tab in secondary.all -> 1
        else -> -1
    }

    fun focusPane(paneIndex: Int) {
        activePane = if (splitActive) paneIndex.coerceIn(0, 1) else 0
    }

    fun switchActivePane() {
        if (!splitActive) return
        activePane = 1 - activePane
    }

    fun focusTab(tab: DesktopTab): Boolean {
        val p0 = primary.all.indexOf(tab)
        if (p0 >= 0) {
            primary.activate(p0)
            activePane = 0
            return true
        }
        if (splitActive) {
            val p1 = secondary.all.indexOf(tab)
            if (p1 >= 0) {
                secondary.activate(p1)
                activePane = 1
                return true
            }
        }
        return false
    }

    /**
     * Toggle split view. When entering split with 2+ tabs, moves the adjacent tab to the right pane;
     * with a single tab open, invokes [newBlank] so the user gets a fresh sheet beside the open file.
     */
    fun toggleSplit(newBlank: () -> DesktopTab) {
        if (splitActive) {
            exitSplit()
            return
        }
        if (primary.isEmpty) return
        if (primary.size >= 2) {
            val activeIdx = primary.activeIndex.coerceAtLeast(0)
            val moveIdx = if (activeIdx < primary.size - 1) activeIdx + 1 else activeIdx - 1
            val moved = primary.detach(moveIdx) ?: return
            secondary.attach(moved, activate = true)
        } else {
            secondary.attach(newBlank(), activate = true)
        }
        splitActive = true
        activePane = 1
    }

    /** Collapse split view back to a single strip, deduplicating mirrored views and keeping focus. */
    fun exitSplit() {
        if (!splitActive) return
        val focused = active
        val secondaryTabs = drain(secondary)
        for (tab in secondaryTabs) {
            val existing = primary.all.firstOrNull { it.session === tab.session }
            if (existing != null) {
                if (tab === focused) existing.copyViewportFrom(tab)
                tab.session.release()
            } else {
                primary.attach(tab, activate = false)
            }
        }
        splitActive = false
        activePane = 0
        if (focused != null) {
            val survivor = primary.all.firstOrNull { it.session === focused.session }
            if (survivor != null) primary.activate(survivor)
        }
    }

    /** Open or focus a live mirror of [tabIndex] in [paneIndex] inside the opposite pane. */
    fun mirrorTab(paneIndex: Int, tabIndex: Int) {
        val source = tabsFor(paneIndex).all.getOrNull(tabIndex) ?: return
        val targetPane = 1 - paneIndex.coerceIn(0, 1)
        val mirror = source.mirror()
        if (!splitActive) {
            splitActive = true
            secondary.attach(mirror, activate = true)
            activePane = 1
            return
        }
        tabsFor(targetPane).attach(mirror, activate = true)
        activePane = targetPane
    }

    /** Move [tabIndex] from [paneIndex] into split view (or the other pane when already split). */
    fun openInSplit(paneIndex: Int, tabIndex: Int, newBlank: () -> DesktopTab) {
        if (!splitActive) {
            if (primary.size >= 2) {
                val moved = primary.detach(tabIndex) ?: return
                secondary.attach(moved, activate = true)
                splitActive = true
                activePane = 1
            } else {
                toggleSplit(newBlank)
            }
            return
        }
        moveTabToPane(paneIndex, tabIndex, 1 - paneIndex.coerceIn(0, 1))
    }

    /** Move [tabIndex] from [fromPane] to [toPane], collapsing back to single view if emptied. */
    fun moveTabToPane(fromPane: Int, tabIndex: Int, toPane: Int) {
        val src = fromPane.coerceIn(0, 1)
        val dst = toPane.coerceIn(0, 1)
        if (src == dst || !splitActive) return
        val moved = tabsFor(src).detach(tabIndex) ?: return
        tabsFor(dst).attach(moved, activate = true)
        if (tabsFor(src).isEmpty) {
            collapseToSurvivingPane(dst)
        } else {
            activePane = dst
        }
    }

    /** Swap left and right panes cleanly while keeping the same document focused. */
    fun swapPanes() {
        if (!splitActive) return
        val leftActive = primary.active
        val rightActive = secondary.active
        val leftTabs = drain(primary)
        val rightTabs = drain(secondary)
        rightTabs.forEach { primary.attach(it, activate = false) }
        leftTabs.forEach { secondary.attach(it, activate = false) }
        rightActive?.let { primary.activate(it) }
        leftActive?.let { secondary.activate(it) }
        activePane = 1 - activePane
    }

    /** Close [tab] in whichever pane owns it; collapses split if that pane becomes empty. */
    fun closeTab(tab: DesktopTab): Boolean {
        val p0 = primary.all.indexOf(tab)
        if (p0 >= 0) {
            primary.close(p0)
            if (splitActive && primary.isEmpty) collapseToSurvivingPane(survivingPane = 1)
            return !primary.isEmpty || (splitActive && !secondary.isEmpty)
        }
        if (splitActive) {
            val p1 = secondary.all.indexOf(tab)
            if (p1 >= 0) {
                secondary.close(p1)
                if (secondary.isEmpty) collapseToSurvivingPane(survivingPane = 0)
                return !primary.isEmpty || (splitActive && !secondary.isEmpty)
            }
        }
        return allTabs().isNotEmpty()
    }

    fun setFraction(fraction: Float, snap: Boolean = false) {
        splitFraction = if (snap) SplitLayoutMath.snapFraction(fraction)
        else SplitLayoutMath.clampFraction(fraction)
    }

    fun resetFraction() {
        splitFraction = SplitLayoutMath.EVEN_FRACTION
    }

    /** Deterministic mirror dot colours keyed by document key across both panes. */
    fun mirrorDotColors(): Map<String, Int> = MirrorDocColors.assign(allTabs().map { it.key })

    /** Activate an existing tab matching [document]'s file across either pane, or open in active pane. */
    fun openOrFocus(document: DesktopDocument, fit: FitOnOpen): DesktopTab {
        val key = DesktopTabs.keyOf(document.file)
        val inPrimary = primary.all.indexOfFirst { it.key == key }
        if (inPrimary >= 0) {
            document.close()
            primary.activate(inPrimary)
            activePane = 0
            return primary.all[inPrimary]
        }
        if (splitActive) {
            val inSecondary = secondary.all.indexOfFirst { it.key == key }
            if (inSecondary >= 0) {
                document.close()
                secondary.activate(inSecondary)
                activePane = 1
                return secondary.all[inSecondary]
            }
        }
        return activeTabs.open(document, fit)
    }

    fun closeAll() {
        secondary.closeAll()
        primary.closeAll()
        splitActive = false
        activePane = 0
    }

    private fun collapseToSurvivingPane(survivingPane: Int) {
        if (survivingPane == 1) {
            val survivingActive = secondary.active
            val surviving = drain(secondary)
            surviving.forEach { primary.attach(it, activate = false) }
            survivingActive?.let { primary.activate(it) }
        }
        splitActive = false
        activePane = 0
    }

    private fun drain(strip: DesktopTabs): List<DesktopTab> {
        val out = ArrayList<DesktopTab>(strip.size)
        while (!strip.isEmpty) {
            strip.detach(0)?.let { out += it }
        }
        return out
    }
}
