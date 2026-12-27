package com.mobixournal.desktop.tools

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mobixournal.design.DesignTokens
import com.mobixournal.desktop.settings.LocalDesktopFocusVisibility
import com.mobixournal.desktop.shell.WindowKeys
import kotlinx.coroutines.delay

/**
 * Desktop surface presence and pure-alpha micro-fade (`DesignTokens.DesktopMotion`).
 *
 * Modals and floating canvas overlays fade cleanly in alpha (`80 ms` in / `60 ms` out, zero scale,
 * zero slide). Native menus open and close instantaneously through [GlassPopup]; tooltips keep their
 * single 350 ms dwell timer (`DesktopTooltip`).
 */

/** Whether the surface currently being composed is fading **out** ([GlassPresence] provides it). */
val LocalGlassClosing = compositionLocalOf { false }

/**
 * Keeps an in-shell modal or canvas overlay composed while its pure-alpha fade-out runs
 * (`DesignTokens.DesktopMotion.EXIT_HOLD_MS = 70 ms`).
 */
@Composable
fun GlassPresence(visible: Boolean, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(visible) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            closing = false
        } else if (shown) {
            closing = true
            delay(DesignTokens.DesktopMotion.EXIT_HOLD_MS.toLong())
            shown = false
            closing = false
        }
    }
    if (shown) {
        CompositionLocalProvider(LocalGlassClosing provides closing) { content() }
    }
}

/** Native desktop menus appear immediately at full size and opacity, with the caller's input policy. */
@Composable
internal fun GlassPopup(
    visible: Boolean = !LocalGlassClosing.current,
    onDismissRequest: () -> Unit,
    offset: IntOffset,
    properties: PopupProperties = FloatingSurface,
    content: @Composable () -> Unit,
) {
    if (visible) {
        DisposableEffect(Unit) {
            PointerOwnership.take()
            onDispose { PointerOwnership.release() }
        }
        if (properties.focusable) {
            DisposableEffect(Unit) {
                WindowKeys.enterPopupMenu()
                onDispose { WindowKeys.exitPopupMenu() }
            }
        }
        Popup(offset = offset, onDismissRequest = onDismissRequest, properties = properties) {
            PopupFocusVisibilityObserver(content)
        }
    }
}

/** [GlassPopup] overload that positions via a [PopupPositionProvider] (e.g. clamped edge-aware menus). */
@Composable
internal fun GlassPopup(
    popupPositionProvider: PopupPositionProvider,
    visible: Boolean = !LocalGlassClosing.current,
    onDismissRequest: () -> Unit,
    properties: PopupProperties = FloatingSurface,
    content: @Composable () -> Unit,
) {
    if (visible) {
        DisposableEffect(Unit) {
            PointerOwnership.take()
            onDispose { PointerOwnership.release() }
        }
        if (properties.focusable) {
            DisposableEffect(Unit) {
                WindowKeys.enterPopupMenu()
                onDispose { WindowKeys.exitPopupMenu() }
            }
        }
        Popup(popupPositionProvider = popupPositionProvider, onDismissRequest = onDismissRequest, properties = properties) {
            PopupFocusVisibilityObserver(content)
        }
    }
}

private val POPUP_NAV_KEYS = setOf(
    Key.Tab,
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.Home,
    Key.MoveHome,
    Key.MoveEnd,
)

@Composable
private fun PopupFocusVisibilityObserver(content: @Composable () -> Unit) {
    val focusVisibility = LocalDesktopFocusVisibility.current
    Box(
        Modifier
            .pointerInput(focusVisibility) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) {
                            focusVisibility.onPointerPress()
                        }
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key in POPUP_NAV_KEYS) {
                    focusVisibility.onKeyboardNavigation()
                }
                false
            },
    ) {
        content()
    }
}

/** Holds the last non-null subject while [GlassPresence] completes its fade-out exit hold. */
@Composable
internal fun <T : Any> rememberClosingValue(value: T?): T? {
    val held = remember { HeldValue<T>() }
    if (value != null) held.value = value
    return held.value
}

private class HeldValue<T> {
    var value: T? = null
}

/**
 * Pure-alpha micro-fade (`80 ms` in / `60 ms` out, zero scale, zero slide) for desktop modals and
 * floating canvas overlays. Place *before* `glassSurface()` / `background()` so the whole surface
 * fades as one layer.
 */
@Composable
internal fun Modifier.desktopSurfaceFade(
    visible: Boolean = !LocalGlassClosing.current,
): Modifier {
    val alpha = remember { Animatable(if (visible) 0f else 1f) }
    LaunchedEffect(visible) {
        val target = if (visible) 1f else 0f
        val duration = if (visible) DesignTokens.DesktopMotion.FADE_IN_MS else DesignTokens.DesktopMotion.FADE_OUT_MS
        alpha.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
        )
    }
    return this.graphicsLayer { this.alpha = alpha.value }
}

/**
 * Synchronized scrim alpha that starts at `0f` on first frame and fades in/out with the modal card
 * (`DesignTokens.DesktopMotion.FADE_IN_MS` / `FADE_OUT_MS`).
 */
@Composable
internal fun rememberDesktopScrimAlpha(closing: Boolean): Float {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        val target = if (closing) 0f else 1f
        val duration = if (closing) DesignTokens.DesktopMotion.FADE_OUT_MS else DesignTokens.DesktopMotion.FADE_IN_MS
        alpha.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing),
        )
    }
    return alpha.value
}
