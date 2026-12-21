package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.of

import com.mobixournal.format.model.CircuitElement
import com.mobixournal.format.model.Element
import com.mobixournal.format.model.Page
import com.mobixournal.render.CircuitSnapping
import com.mobixournal.render.ElementBounds
import com.mobixournal.render.ElementInteraction
import com.mobixournal.render.ElementRef
import com.mobixournal.render.PointerPrecision
import com.mobixournal.render.SelectionTester
import kotlin.math.hypot

/**
 * The **pin** a press caught, when one is in reach: the circuit element that press would join.
 *
 * A pin sits at a part's very end, so a press aimed at one lands on the part's edge and often a few points
 * *outside* its drawn ink. The element picker only answers for ink, which meant a press on a pin traced a
 * new marquee instead of picking the part up — and a part that cannot be picked up by its pin is a part
 * whose pins never attach, however well the magnet works once it is moving.
 *
 * Topmost first, so a pin lying under another part still picks the one the eye is on. [radiusPt] is the
 * magnet's own reach (`CircuitSnapping.thresholdFor`), so what a press can catch and what a drag can pull
 * together are the same distance on screen.
 */
internal fun pinnedElementAt(page: Page, x: Double, y: Double, radiusPt: Double): ElementRef? {
    if (radiusPt <= 0.0) return null
    for (layerIndex in page.layers.indices.reversed()) {
        val elements = page.layers[layerIndex].elements
        for (elementIndex in elements.indices.reversed()) {
            val part = elements[elementIndex] as? CircuitElement ?: continue
            for (pin in part.pins) {
                val (px, py) = CircuitSnapping.pinAbsolutePosition(part, pin)
                if (hypot(px - x, py - y) <= radiusPt) return ElementRef(layerIndex, elementIndex)
            }
        }
    }
    return null
}

/**
 * The element a selection press catches: the ink under the pointer, or — when the pointer is on a **pin**
 * rather than on ink — the part that pin belongs to.
 *
 * One call, because the two answers have to be asked in that order: a part lying over another part is
 * picked as ink first, and only empty paper near a pin falls through to the magnet's reach.
 */
/** The ink pick radius for a click on desktop, in screen pixels (capped at [ElementBounds.TAP_PAD]). */
internal const val PICK_PX = 4f

/** Converts [PICK_PX] to page points at [pxPerPt], via [ElementInteraction.pickPadPt]. */
internal fun desktopPickPadPt(pxPerPt: Float, density: Float = 1f): Double =
    ElementInteraction.pickPadPt(pxPerPt, PointerPrecision.DESKTOP, density)

internal fun pickForDrag(
    page: Page,
    x: Double,
    y: Double,
    radiusPt: Double,
    padPt: Double = ElementBounds.TAP_PAD,
): ElementRef? =
    SelectionTester.pickTopmost(page, x, y, padPt) ?: pinnedElementAt(page, x, y, radiusPt)

/**
 * Whether a press at ([x], [y]) lands on a **pin** of [element] — the grab that must *move* the part.
 *
 * A pin sits on the part's own edge, which is also where the selection's corner handles are, and a corner
 * handle is grabbed first. Within the magnet's reach a press aimed at the pin therefore hit a corner and
 * **scaled** the part: the hand pulled the terminal towards the other one and the symbol grew instead of
 * travelling, and a scale never magnetises — the report that the pins were "there but would not attach".
 * On its own pin, a part is moved; its corners still scale it when the press is off the terminal.
 */
internal fun pressesOwnPin(element: Element?, x: Double, y: Double, radiusPt: Double): Boolean {
    val part = element as? CircuitElement ?: return false
    if (radiusPt <= 0.0) return false
    return part.pins.any { pin ->
        val (px, py) = CircuitSnapping.pinAbsolutePosition(part, pin)
        hypot(px - x, py - y) <= radiusPt
    }
}

