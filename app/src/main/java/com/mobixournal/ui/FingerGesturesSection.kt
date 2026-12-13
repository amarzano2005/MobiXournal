package com.mobixournal.ui

import androidx.compose.runtime.Composable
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

/**
 * The canvas's finger gestures: what a still **two-finger tap** and a still **three-finger tap** do.
 *
 * Both are eyes-free gestures for the hand not holding the stylus, so each is a choice from one
 * shared vocabulary ([QuickAction]) rather than a fixed meaning — undo and redo by default, because
 * that is what most writers want without reaching for the toolbar, but a tool or chrome flip is just
 * as reasonable a pairing. `Off` switches a tap out entirely: a finger tap that silently rewrites the
 * document has to be something the user chose.
 *
 * A tap only counts while it stays still — the fingers must not travel past the touch slop, and the
 * whole gesture must finish inside a third of a second — so panning, pinching and drawing never
 * trigger one.
 */
@Composable
fun FingerGesturesSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    SettingsGroup("Two-finger tap") {
        QuickGestureControls(settings, GestureTrigger.TWO_FINGERS, onChange)
    }
    SettingsGroup("Three-finger tap") {
        QuickGestureControls(settings, GestureTrigger.THREE_FINGERS, onChange)
    }
    SettingsGroup("Touch double-tap") {
        SwitchRow(
            title = "Canvas double-tap",
            subtitle = "Double-tap empty paper with a finger: left third for previous page, centre for Focus mode, right third for next page.",
            checked = settings.touchDoubleTapEnabled,
            onCheckedChange = { onChange(settings.copy(touchDoubleTapEnabled = it)) },
        )
    }
}
