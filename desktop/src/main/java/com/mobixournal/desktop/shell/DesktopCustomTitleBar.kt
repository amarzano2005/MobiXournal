package com.mobixournal.desktop.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations
import com.mobixournal.desktop.settings.DesktopTheme
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowStateListener
import java.util.Locale

internal const val UNIFIED_TITLE_BAR_HEIGHT_DP = 32f
internal const val DEFAULT_WINDOWS_CAPTION_INSET_DP = 138f

/**
 * Handle over the native JetBrains Runtime `CustomTitleBar` attached to the main window.
 *
 * Returns `null` on non-Windows hosts, headless scenes, or non-JBR runtimes so the shell degrades
 * cleanly to a standard menu bar beneath the DWM-tinted native caption.
 */
internal interface CustomTitleBarHandle {
    val leftInsetDp: Dp
    val rightInsetDp: Dp
    fun setDarkControls(dark: Boolean)
    fun setClientHitTest(isClient: Boolean)
    fun refreshInsets()
}

/**
 * Pure hit-test geometry for the unified title/menu bar.
 *
 * Interactive clusters (left: app icon + menus; right: Find pill + Preferences gear) record their
 * bar-local bounds here. Everything else — center title, gaps, and reserved native caption area —
 * stays draggable as native `HIT_TITLEBAR` so Windows Aero Snap and Snap Layouts remain intact.
 */
internal class TitleBarHitRegion {
    var leftRect: Rect = Rect.Zero
    var rightRect: Rect = Rect.Zero

    fun isClient(x: Float, y: Float, forceClient: Boolean = false): Boolean =
        forceClient || contains(leftRect, x, y) || contains(rightRect, x, y)

    private fun contains(rect: Rect, x: Float, y: Float): Boolean =
        rect.width > 0f && rect.height > 0f &&
            x >= rect.left && x <= rect.right &&
            y >= rect.top && y <= rect.bottom
}

private class JbrCustomTitleBarHandle(
    private val bar: WindowDecorations.CustomTitleBar,
) : CustomTitleBarHandle {
    private var leftInset by mutableStateOf(0.dp)
    private var rightInset by mutableStateOf(DEFAULT_WINDOWS_CAPTION_INSET_DP.dp)

    init {
        refreshInsets()
    }

    override val leftInsetDp: Dp get() = leftInset
    override val rightInsetDp: Dp get() = rightInset

    override fun setDarkControls(dark: Boolean) {
        runCatching { bar.putProperty("controls.dark", dark) }
    }

    override fun setClientHitTest(isClient: Boolean) {
        runCatching { bar.forceHitTest(isClient) }
    }

    override fun refreshInsets() {
        runCatching {
            val rawLeft = bar.leftInset
            val rawRight = bar.rightInset
            leftInset = rawLeft.coerceAtLeast(0f).dp
            rightInset = if (rawRight > 0f) rawRight.dp else DEFAULT_WINDOWS_CAPTION_INSET_DP.dp
        }
    }
}

/**
 * Installs JBR's native [WindowDecorations.CustomTitleBar] on [window] when supported.
 *
 * Sets `height` **before** attaching the bar to the frame because JBR rejects non-positive heights
 * in `Window.setCustomTitleBar`.
 */
internal fun installCustomTitleBar(
    window: Frame,
    heightDp: Float = UNIFIED_TITLE_BAR_HEIGHT_DP,
    darkControls: Boolean = !DesktopTheme.isLight,
): CustomTitleBarHandle? {
    if (GraphicsEnvironment.isHeadless()) return null
    val os = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
    if (!os.contains("windows")) return null
    return runCatching {
        if (!JBR.isWindowDecorationsSupported()) return@runCatching null
        val decorations = JBR.getWindowDecorations() ?: return@runCatching null
        val bar = decorations.createCustomTitleBar() ?: return@runCatching null
        bar.height = heightDp
        bar.putProperty("controls.dark", darkControls)
        decorations.setCustomTitleBar(window, bar)
        JbrCustomTitleBarHandle(bar)
    }.getOrNull()
}

/** Remembers and keeps native caption button insets synchronized with window resize and state changes. */
@Composable
internal fun rememberCustomTitleBar(window: Frame): CustomTitleBarHandle? {
    val handle = remember(window) {
        installCustomTitleBar(
            window = window,
            heightDp = UNIFIED_TITLE_BAR_HEIGHT_DP,
            darkControls = !DesktopTheme.isLight,
        )
    }
    LaunchedEffect(handle) {
        handle?.refreshInsets()
    }
    DisposableEffect(window, handle) {
        if (handle == null) return@DisposableEffect onDispose { }
        val componentListener = object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent?) = handle.refreshInsets()
            override fun componentShown(e: ComponentEvent?) = handle.refreshInsets()
        }
        val stateListener = WindowStateListener { handle.refreshInsets() }
        window.addComponentListener(componentListener)
        window.addWindowStateListener(stateListener)
        onDispose {
            window.removeComponentListener(componentListener)
            window.removeWindowStateListener(stateListener)
        }
    }
    return handle
}
