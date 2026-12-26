package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.of

import androidx.compose.ui.window.PopupProperties

/**
 * The properties every floating surface of the window opens with: **it never takes the keyboard**.
 *
 * A Compose Desktop `Popup` is focusable by default, and a focusable popup takes the window's keyboard
 * focus while it is up — including a tool's hover pill, which appears under the pointer as it passes over
 * the strip. The window's shortcuts are dispatched from the root of the composition, so every one of
 * those surfaces silently turned the keyboard off until the reader clicked back into the page: the pen
 * stayed where it was and `Ctrl+Z`, `G`, `Esc` did nothing, which reads as the shortcuts "stopping after
 * some buttons".
 *
 * None of these surfaces edits text — the ones that do (the colour panel, page setup, the inspector's
 * fields, a tab's rename) are overlays inside the window rather than popups, so they keep their focus
 * normally. A popup is a menu: it closes on a pick or on a click outside, and neither needs the keyboard.
 */
internal val FloatingSurface = PopupProperties(focusable = false, dismissOnClickOutside = true)

/**
 * The **hamburger menu's** surface — the one popup of the window that takes the keyboard.
 *
 * It is the exception to [FloatingSurface] because the Pen block names a preset in a field of its own: a
 * popup that never takes the keyboard is a popup whose field is a picture of one. Unlike a hover pill this
 * one is opened by a deliberate click, and the window's shortcuts going quiet while a menu is up is what a
 * menu means.
 */
internal val MenuSurface = PopupProperties(focusable = true, dismissOnClickOutside = true)

/**
 * Non-modal menu bar dropdown surface: never takes keyboard focus and does not auto-dismiss on
 * outside clicks, allowing pointer hover and clicks to flow smoothly across top-level menus while
 * the shell's root press handler and OS window-focus listener handle dismissal.
 */
internal val NonModalMenuSurface = PopupProperties(focusable = false, dismissOnClickOutside = false)
