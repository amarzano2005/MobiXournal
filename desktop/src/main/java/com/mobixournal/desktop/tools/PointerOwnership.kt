package com.mobixournal.desktop.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.concurrent.ConcurrentHashMap

/**
 * **Who owns the pointer**: a surface shown *over* the page reports in while it is up, and the canvas stands
 * down.
 *
 * Compose delivers a press to every node under the pointer, not only to the topmost one — and the page reads
 * its own presses with `requireUnconsumed = false` on purpose, because a contact the ring already answered is
 * still the contact that arrived ([com.mobixournal.desktop.sheet.pageGestureLoop]). Consuming the event above
 * it therefore changed nothing: a panel that merely *covers* the sheet still handed it the click, and a click
 * on a Settings row also inked the page behind it.
 *
 * So the layer that has the pointer says so, and the canvas **drops its input chain** while it does
 * (`SheetCanvas`) — no press handler rather than a handler that refuses, one rule for every tool. The gesture
 * reads it again as it starts, for the frame between a surface appearing and the canvas recomposing. It is
 * **counted** rather than a flag: a surface can be shown from inside another (a dialog over the panel), and
 * the page must stay inert until the last one is gone.
 *
 * The count is a snapshot state, because the canvas's decision is made in composition: a plain `Int` would
 * silence the gesture and leave the surface's own presses unanswered, since nothing would recompose.
 *
 * The tablet's **packet stream** bypasses Compose hit testing altogether (`PenPacketStroke`), so the same
 * ownership is checked there too: a full surface (`take`/`release` — dialogs, popups, Settings) stops packets
 * everywhere, while a compact bar over the sheet registers its own window rectangle (`pointerBarrier`) and
 * blocks only the packets that land on it.
 */
internal object PointerOwnership {

    private val holders = mutableStateOf(0)

    /** Compact surfaces over the sheet, keyed by owner, in window pixels. */
    private val areas = ConcurrentHashMap<Any, Rect>()

    /** True while nothing is over the page: a press here is the reader's drawing, not a surface's. */
    val pageIsLive: Boolean get() = holders.value == 0

    /** The surface that just appeared takes the pointer. Pair it with [release]. */
    fun take() {
        holders.value++
    }

    /** The surface closed: the page takes the pointer back, unless another surface still holds it. */
    fun release() {
        holders.value = (holders.value - 1).coerceAtLeast(0)
    }

    /** One compact surface's current rectangle in window pixels. */
    fun holdArea(id: Any, bounds: Rect) {
        areas[id] = bounds
    }

    /** The surface left the composition: its rectangle must no longer block the page. */
    fun dropArea(id: Any) {
        areas.remove(id)
    }

    /**
     * True while a surface owns this window point: a full surface is up, or [at] lies inside one of the
     * compact surfaces over the sheet. The coordinates are window pixels, the same space as a Wintab
     * packet and `boundsInWindow`.
     */
    fun blocksAt(at: Offset): Boolean {
        if (!pageIsLive) return true
        for (bounds in areas.values) {
            if (at.x >= bounds.left && at.x <= bounds.right && at.y >= bounds.top && at.y <= bounds.bottom) {
                return true
            }
        }
        return false
    }
}

/**
 * Registers this composable's bounds as a compact surface over the sheet: a packet whose tip lands here
 * belongs to the overlay and never starts a stroke or pan on the page underneath. The surface's own Compose
 * pointer handling is unchanged.
 */
@Composable
internal fun pointerBarrier(): Modifier {
    val id = remember { Any() }
    DisposableEffect(id) { onDispose { PointerOwnership.dropArea(id) } }
    return Modifier.onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) PointerOwnership.holdArea(id, coordinates.boundsInWindow())
        else PointerOwnership.dropArea(id)
    }
}
