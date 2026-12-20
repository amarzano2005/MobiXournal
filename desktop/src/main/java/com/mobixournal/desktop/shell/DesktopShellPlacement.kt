package com.mobixournal.desktop.shell
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.sheet.livingElementFor
import com.mobixournal.desktop.sheet.placeLivingElement
import com.mobixournal.desktop.tools.DesktopTool
import com.mobixournal.desktop.tools.PendingPlacement
import com.mobixournal.desktop.tools.selectTool

import com.mobixournal.render.Bounds
import com.mobixournal.render.LivingSlot

/**
 * The shell's **living placement**: what a lifted slot drag means before the element exists.
 *
 * [DesktopShellState] is the window's whole command surface in one class, and `DesktopShell.kt` is kept
 * under the module's 700-line ratchet (`SourceStructureTest`); placing a plot, a table or a component is a
 * self-contained decision — ask, answer, or drop — so it reads better here than in the middle of the key
 * handling. These are extension functions, so every call site still says `state.placeOrAsk(…)`, and the
 * state they touch is the shell's own surface (`tabs`, `shapeInk`, `pendingPlacement`).
 */

/**
 * What a lifted living-slot drag means: the family's question for a plot or a table, the placement
 * itself for a component (whose question was the palette).
 *
 * A placement that lands **keeps its slot in hand**, exactly as the tablet does: the new element is what
 * stays selected, and a press with that slot on an object it made selects it (`PlacementPick`), so the
 * next drag carries or resizes what was placed instead of placing a second one. Picking the marquee over
 * the reader's head is what the window used to do, and it cost the slot they had just chosen.
 */
fun DesktopShellState.placeOrAsk(
    tab: DesktopTab,
    slot: LivingSlot,
    bounds: Bounds,
    /** The width the box was dragged at; null for a caller with no drag (a test, a command). */
    widthPt: Double? = null,
) {
    if (slot == LivingSlot.CIRCUIT) {
        val element = livingElementFor(slot, bounds, shapeInk, activeCircuitKind) ?: return
        placeLivingElement(tab, element) { index -> edited(tab, index) }
        return
    }
    // A graph's first equation starts in the pen's ink until a curve is given its own colour. The width the
    // box was dragged at rides along: a table's rules follow it, and a plot or a formula keeps the setting.
    pendingPlacement = PendingPlacement(slot, bounds, tab.key, shapeInk.colour, dragWidthPt = widthPt)
}

/** Pick the selection tool, so the element just placed can be moved with the next press. */
internal fun DesktopShellState.handToSelection() {
    selectTool(DesktopTool.MARQUEE)
}

/** The question's answer: build the element from it and write it as **one** edit and one undo step. */
fun DesktopShellState.confirmPlacement() {
    val pending = pendingPlacement ?: return
    val tab = tabs.active ?: return
    // The question was asked on a page; answering it on another tab would place the box of one
    // document on the sheet of another.
    if (tab.key != pending.tabKey) {
        pendingPlacement = null
        return
    }
    val element = pending.element(shapeInk, activeCircuitKind) ?: return
    if (placeLivingElement(tab, element) { index -> edited(tab, index) }) {
        val placed = tab.selection
        pendingPlacement = null
        if (pending.slot == LivingSlot.MATH) {
            handToSelection()
            tab.selection = placed
        }
    }
}

/** Drop the question without placing anything — the page is exactly what it was before the drag. */
fun DesktopShellState.cancelPlacement() {
    pendingPlacement = null
}
