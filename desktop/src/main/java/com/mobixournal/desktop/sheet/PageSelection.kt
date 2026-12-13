package com.mobixournal.desktop.sheet
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.io.save
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.design.ChromeGlyph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * The pages picked in the sidebar, and the row a range is measured from.
 *
 * Selection is **view state**, like a hidden layer: it belongs to the window, never to the document, so a
 * save cannot carry a highlight nobody asked for and a reopened file starts with nothing picked. What the
 * selection *means* is a page-list edit, and those are the page commands' own (`PageOps.removeAll`,
 * `PageOps.moveAll`).
 */
internal data class PageSelection(
    /** The picked pages, 0-based. */
    val pages: Set<Int> = emptySet(),
    /** The row a shift-click measures from — the last row clicked on its own, or toggled. */
    val anchor: Int = -1,
) {
    val isEmpty: Boolean get() = pages.isEmpty()

    /** The selection with anything outside [pageCount] dropped — the list changes under a selection. */
    fun sanitized(pageCount: Int): PageSelection {
        val kept = pages.filter { it in 0 until pageCount }.toSet()
        if (kept == pages) return this
        return PageSelection(kept, anchor.takeIf { it in 0 until pageCount } ?: -1)
    }
}

/**
 * How a click on a row changes the selection — the one rule the sidebar reads, pure and tested.
 *
 *  - a plain click picks **only** that page (a reader pointing at a sheet means that sheet);
 *  - **Ctrl** toggles it, so a scattered handful can be collected;
 *  - **Shift** takes the run from the anchor to the clicked page, which is how a chapter of a scan is
 *    picked in two clicks.
 */
internal object PageSelectionRules {

    fun click(current: PageSelection, index: Int, ctrl: Boolean, shift: Boolean, pageCount: Int): PageSelection {
        if (index !in 0 until pageCount) return current.sanitized(pageCount)
        val known = current.sanitized(pageCount)
        return when {
            ctrl -> {
                val pages = if (index in known.pages) known.pages - index else known.pages + index
                PageSelection(pages, index)
            }
            shift -> {
                val from = known.anchor.takeIf { it in 0 until pageCount } ?: index
                val run = if (from <= index) from..index else index..from
                PageSelection(run.toSet(), if (known.anchor >= 0) known.anchor else index)
            }
            else -> PageSelection(setOf(index), index)
        }
    }

    /**
     * The pages a drag starting on [index] carries: the whole selection when the dragged row is part of
     * it (dragging one of the picked rows means the block), otherwise the row alone, which is what a
     * reader who never selected anything expects a drag to do.
     */
    fun dragging(selection: PageSelection, index: Int): Set<Int> =
        if (index in selection.pages) selection.pages else setOf(index)

    /** The bar's word: `3 pages selected`, `1 page selected` — English copy, no bare number. */
    fun title(count: Int): String = if (count == 1) "1 page selected" else "$count pages selected"
}

/**
 * A row's click, with the keyboard **at the moment of the press** — the sidebar's one input path, which
 * a plain `clickable` cannot be, because it does not say whether Ctrl or Shift was held.
 *
 * It only answers a press that ends as a press: a drag is the reorder gesture beside it and consumes its
 * own movement, which cancels this one, so a drag never also selects the row it started on. It consumes
 * nothing of its own, so the drag handler still sees the same events.
 */
internal fun Modifier.selectionTap(pick: (ctrl: Boolean, shift: Boolean) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            val modifiers = currentEvent.keyboardModifiers
            if (waitForUpOrCancellation() != null) {
                pick(modifiers.isCtrlPressed, modifiers.isShiftPressed)
            }
        }
    }

/**
 * [selectionTap] with the callback **held**, not baked in: a `pointerInput` keeps the lambda it was built
 * with, so a handler keyed on a fresh lambda restarts on every recomposition — and one keyed on `Unit`
 * would answer with the selection of the first frame forever. Both halves are the trap the lane's controls
 * document (`InspectorControls.kt`); the row picks through the latest value instead.
 */
@Composable
internal fun rememberSelectionTap(pick: (ctrl: Boolean, shift: Boolean) -> Unit): Modifier {
    val latest = rememberUpdatedState(pick)
    return remember { Modifier.selectionTap { ctrl, shift -> latest.value(ctrl, shift) } }
}

/**
 * The strip under the page list while pages are picked: how many, and the four actions a selection is for.
 *
 * A single row of four icon buttons (`Copy`, `Cut`, `Paste`, `Delete`) with tooltips keeps the `240 dp`
 * sidebar uncluttered; `Paste` dims when the page clipboard is empty, and `Delete` stands on the right
 * in the destructive outline tone.
 */
@Composable
internal fun PageSelectionBar(
    count: Int,
    onDelete: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onClear: () -> Unit = {},
    /** The pick's clipboard: pages, not the caught elements the canvas's clipboard holds. */
    onCopy: () -> Unit = {},
    onCut: () -> Unit = {},
    onPaste: () -> Unit = {},
    canPaste: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .height(PageSelectionMetrics.BAR_HEIGHT)
            .background(DesktopTheme.panelField),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                PageSelectionRules.title(count),
                color = DesktopTheme.accent,
                style = DesktopTheme.label,
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SelectionIconAction(
                    glyph = ChromeGlyph.COPY,
                    label = "Copy",
                    onClick = onCopy,
                )
                SelectionIconAction(
                    glyph = ChromeGlyph.CUT,
                    label = "Cut",
                    onClick = onCut,
                )
                SelectionIconAction(
                    glyph = ChromeGlyph.PASTE,
                    label = if (canPaste) "Paste" else "Paste (clipboard empty)",
                    enabled = canPaste,
                    onClick = onPaste,
                )
                Spacer(Modifier.weight(1f))
                SelectionIconAction(
                    glyph = ChromeGlyph.DELETE,
                    label = "Delete",
                    destructive = true,
                    onClick = onDelete,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelectionIconAction(
    glyph: ChromeGlyph,
    label: String,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val fill = when {
        !enabled -> Color.Transparent
        destructive -> DesktopTheme.danger.copy(alpha = 0.10f)
        else -> DesktopTheme.control
    }
    val rim = when {
        !enabled -> DesktopTheme.hairline
        destructive -> DesktopTheme.danger.copy(alpha = 0.38f)
        else -> DesktopTheme.hairline
    }
    val ink = when {
        destructive -> DesktopTheme.danger
        else -> DesktopTheme.ink
    }
    TooltipArea(
        tooltip = {
            Box(
                Modifier
                    .background(DesktopTheme.panelField, DesktopTheme.controlShape)
                    .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(label, color = DesktopTheme.ink, style = DesktopTheme.label)
            }
        },
        delayMillis = 350,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, (-28).dp)),
    ) {
        Box(
            Modifier
                .size(width = 36.dp, height = 30.dp)
                .graphicsLayer { alpha = if (enabled) 1f else 0.36f }
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .border(1.dp, rim, DesktopTheme.controlShape)
                .then(if (enabled) Modifier.hoverFill(DesktopTheme.controlShape).clickable(role = Role.Button, onClick = onClick) else Modifier)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(15.dp)) { drawChromeGlyph(glyph, ink) }
        }
    }
}

/** The bar's one measurement: tall enough for its count and single-row icon actions. */
internal object PageSelectionMetrics {
    val BAR_HEIGHT = 76.dp
}
