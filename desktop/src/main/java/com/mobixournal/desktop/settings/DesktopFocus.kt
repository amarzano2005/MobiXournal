package com.mobixournal.desktop.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared keyboard-only focus ring (`:focus-visible`) for Classic GTK3 desktop controls.
 *
 * Paints the accent border strictly when [focused], [enabled], and [LocalKeyboardFocusVisible] are all
 * true so pointer clicks never leave a stuck focus halo while Tab/arrow navigation stays crisp.
 */
@Composable
internal fun Modifier.desktopFocusRing(
    focused: Boolean,
    shape: Shape = DesktopTheme.controlShape,
    width: Dp = 1.dp,
    enabled: Boolean = true,
): Modifier = if (focused && enabled && LocalKeyboardFocusVisible.current) {
    border(width, DesktopTheme.accent, shape)
} else {
    this
}

/**
 * Active desktop modal stack used to trap Tab focus inside the topmost modal and silence background
 * document/tool shortcuts while any modal dialog or Preferences window is open.
 */
internal object DesktopModalGuard {
    private val stack = mutableStateListOf<Any>()

    val isActive: Boolean
        get() = synchronized(this) { stack.isNotEmpty() }

    fun isTop(token: Any): Boolean = synchronized(this) { stack.lastOrNull() === token }

    fun push(token: Any) {
        synchronized(this) {
            if (token !in stack) stack.add(token)
        }
    }

    fun pop(token: Any) {
        synchronized(this) {
            stack.remove(token)
        }
    }

    fun clearForTest() {
        synchronized(this) {
            stack.clear()
        }
    }
}

/** Registers a modal surface in [DesktopModalGuard] for as long as [active] is true. */
@Composable
internal fun rememberModalRegistration(active: Boolean): Any {
    val token = remember { Any() }
    DisposableEffect(token, active) {
        if (active) DesktopModalGuard.push(token) else DesktopModalGuard.pop(token)
        onDispose { DesktopModalGuard.pop(token) }
    }
    return token
}

/**
 * Blocks Tab/Shift+Tab focus traversal from entering a background layer or obscured modal while
 * [blocked] is true.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.desktopFocusTrapLayer(blocked: Boolean): Modifier = this
    .focusProperties {
        canFocus = !blocked
        enter = { if (blocked) FocusRequester.Cancel else FocusRequester.Default }
    }
    .focusGroup()

/**
 * Configures a modal root container as a focus-trapping group when [isTop] is true and blocks focus
 * entry while another modal sits above it.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.desktopModalContainer(
    focusRequester: FocusRequester,
    isTop: Boolean,
): Modifier = this
    .focusProperties {
        canFocus = isTop
        enter = { if (isTop) FocusRequester.Default else FocusRequester.Cancel }
        exit = { if (isTop) FocusRequester.Cancel else FocusRequester.Default }
    }
    .focusGroup()
    .focusRequester(focusRequester)
