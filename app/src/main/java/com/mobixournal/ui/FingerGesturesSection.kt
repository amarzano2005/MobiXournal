package com.mobixournal.ui

import com.mobixournal.render.QuickAction

/**
 * The label a [QuickAction] wears wherever the user picks one — the barrel button's double-click and
 * the finger taps — so the same choice is never named two ways.
 */
fun quickActionLabel(action: QuickAction): String = when (action) {
    QuickAction.NONE -> "Off"
    QuickAction.UNDO -> "Undo"
    QuickAction.REDO -> "Redo"
    QuickAction.TOGGLE_ERASER -> "Toggle eraser"
    QuickAction.TOGGLE_SELECT -> "Toggle select"
    QuickAction.TOGGLE_ERASER_PARTIAL -> "Eraser · Partial"
    QuickAction.TOGGLE_ERASER_WHOLE -> "Eraser · Whole stroke"
    QuickAction.TOGGLE_SELECT_MARQUEE -> "Select · Marquee"
    QuickAction.TOGGLE_SELECT_LASSO -> "Select · Lasso"
    QuickAction.TOGGLE_FULL_PAGE -> "Toggle focus mode"
    QuickAction.HUD -> "Ring"
}
