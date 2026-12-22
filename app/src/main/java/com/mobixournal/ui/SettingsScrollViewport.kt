package com.mobixournal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A settings page's scrolling viewport: the state that moves the page and where its visible part sits on
 * screen.
 *
 * Controls inside a page need both to walk the page under a drag — the palette's auto-scroll reads the
 * state and the window bounds, because its rows are part of the page rather than a list of their own.
 * Bounds are in **window** pixels, the same space [androidx.compose.ui.layout.LayoutCoordinates.positionInWindow]
 * answers in, so a row's place and the strip it enters are measured from one origin.
 */
internal class SettingsScrollViewport(val state: ScrollState) {

    /** The top of the visible page in window pixels. */
    var topPx by mutableIntStateOf(0)
        private set

    /** The bottom of the visible page in window pixels. */
    var bottomPx by mutableIntStateOf(0)
        private set

    /** How much of the page is on screen, in pixels; zero until the page is first laid out. */
    val heightPx: Int get() = bottomPx - topPx

    fun bounds(top: Int, bottom: Int) {
        topPx = top
        bottomPx = bottom
    }
}

/**
 * The viewport of the settings page being composed, or null outside one (a dialog, a preview).
 *
 * The palette's drag asks for it; a host that never provides one simply does not auto-scroll, which is the
 * right answer anywhere the rows are not inside a scrolling page.
 */
internal val LocalSettingsScrollViewport = compositionLocalOf<SettingsScrollViewport?> { null }

/** A scroll state for a settings page, plus the viewport that reports where its visible part sits. */
@Composable
internal fun rememberSettingsScrollViewport(): SettingsScrollViewport {
    val state = rememberScrollState()
    return remember(state) { SettingsScrollViewport(state) }
}

/**
 * Report this node's window bounds to [viewport]. Place it on the node the scrolling clips — the page's
 * own box, before `verticalScroll` — so the strips are the visible edges, not the content's edges.
 */
internal fun Modifier.settingsViewport(viewport: SettingsScrollViewport): Modifier =
    onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        viewport.bounds(bounds.top.roundToInt(), bounds.bottom.roundToInt())
    }


/** Scroll the settings page while a drag is in an edge strip. Bounds are in window pixels. */
@Composable
internal fun SettingsDragAutoScroll(
    viewport: SettingsScrollViewport?,
    dragging: Boolean,
    draggedBounds: () -> Pair<Float, Float>?,
) {
    if (viewport == null) return
    val bounds by rememberUpdatedState(draggedBounds)
    val edgePx = with(LocalDensity.current) { AUTO_SCROLL_EDGE.toPx() }
    val speedPx = with(LocalDensity.current) { AUTO_SCROLL_SPEED.toPx() }
    LaunchedEffect(viewport, dragging, edgePx, speedPx) {
        if (!dragging) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            val (top, height) = bounds() ?: continue
            val step = autoScrollStep(top - viewport.topPx, height, viewport.heightPx, edgePx, speedPx)
            if (step != 0f) viewport.state.scrollBy(step * seconds)
        }
    }
}

/**
 * Single-tree animated swap host for Settings destinations.
 *
 * Yields one frame on initial mount so `SettingsScreen`'s opening glass spring runs smoothly before
 * heavy preference cards compose. On destination changes it fades and shifts out quickly, swaps the
 * single composed tree while resetting scroll, then fades and settles in using
 * [DesignTokens.SectionMotion] easing — keeping at most one destination tree in memory.
 */
@Composable
internal fun <T> SettingsTransitionHost(
    target: T,
    modifier: Modifier = Modifier,
    onSwap: suspend () -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    val initialized = remember { mutableStateOf(false) }
    val displayed = remember { mutableStateOf(target) }
    val alpha = remember { Animatable(0f) }
    val shiftPx = remember { Animatable(0f) }
    val latestOnSwap by rememberUpdatedState(onSwap)
    val density = LocalDensity.current
    val outShiftPx = with(density) { 4.dp.toPx() }
    val inShiftPx = with(density) { 6.dp.toPx() }
    val easing = remember {
        CubicBezierEasing(
            DesignTokens.SectionMotion.EASING_X1,
            DesignTokens.SectionMotion.EASING_Y1,
            DesignTokens.SectionMotion.EASING_X2,
            DesignTokens.SectionMotion.EASING_Y2,
        )
    }

    LaunchedEffect(target) {
        if (!initialized.value) {
            withFrameNanos { }
            displayed.value = target
            initialized.value = true
            shiftPx.snapTo(0f)
            alpha.snapTo(1f)
            return@LaunchedEffect
        }
        if (displayed.value == target) {
            coroutineScope {
                launch { alpha.animateTo(1f, tween(DesignTokens.SectionMotion.FADE_IN_MS, easing = easing)) }
                launch { shiftPx.animateTo(0f, tween(DesignTokens.SectionMotion.FADE_IN_MS, easing = easing)) }
            }
            return@LaunchedEffect
        }
        coroutineScope {
            launch { alpha.animateTo(0f, tween(110, easing = easing)) }
            launch { shiftPx.animateTo(outShiftPx, tween(110, easing = easing)) }
        }
        displayed.value = target
        latestOnSwap()
        shiftPx.snapTo(inShiftPx)
        withFrameNanos { }
        coroutineScope {
            launch { alpha.animateTo(1f, tween(DesignTokens.SectionMotion.FADE_IN_MS, easing = easing)) }
            launch { shiftPx.animateTo(0f, tween(DesignTokens.SectionMotion.FADE_IN_MS, easing = easing)) }
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val a = alpha.value
            this.alpha = a
            translationY = shiftPx.value
            compositingStrategy = if (a < 0.999f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        },
    ) {
        if (initialized.value) {
            content(displayed.value)
        }
    }
}
