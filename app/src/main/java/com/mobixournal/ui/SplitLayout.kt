package com.mobixournal.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import com.mobixournal.ui.theme.splitGripSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.rememberCanvasChromeColors
import kotlin.math.abs
import kotlin.math.roundToInt

/** How narrow either half may be dragged, as a fraction of the usable workspace width. */
internal const val SPLIT_MIN_FRACTION = 0.15f

/** The balanced split: what a double-tap on the grip restores. */
internal const val SPLIT_EVEN_FRACTION = 0.5f

/** Magnetic snap targets for split resizing (thirds and even split). */
internal val SPLIT_SNAP_TARGETS = floatArrayOf(1f / 3f, 0.5f, 2f / 3f)

/** Distance within which a dragged divider gently snaps to a target in [SPLIT_SNAP_TARGETS]. */
internal const val SPLIT_SNAP_THRESHOLD = 0.015f

/** Sleek open-gap visual spacing between the two split sheets (shared with [SplitTabRow]). */
internal val SPLIT_HANDLE_WIDTH = 6.dp

/** Full-height invisible drag corridor straddling the seam (lean so margin ink stays reachable). */
private val SEAM_DRAG_WIDTH = 12.dp

/** Generous invisible touch target centered on the floating pill grip. */
private val GRIP_TOUCH_WIDTH = 28.dp
private val GRIP_TOUCH_HEIGHT = 84.dp

/** Floating pill grip visual dimensions (idle vs dragged/menu-open). */
private val GRIP_WIDTH = 5.dp
private val GRIP_HEIGHT = 38.dp
private val GRIP_ACTIVE_WIDTH = 7.dp
private val GRIP_ACTIVE_HEIGHT = 50.dp
private val GRIP_CORE_WIDTH = 2.dp
private val GRIP_CORE_HEIGHT = 18.dp

/** Clamp a split fraction so neither pane can be dragged away entirely. */
internal fun clampSplitFraction(fraction: Float): Float =
    if (fraction.isNaN()) SPLIT_EVEN_FRACTION
    else fraction.coerceIn(SPLIT_MIN_FRACTION, 1f - SPLIT_MIN_FRACTION)

/** Snap a split fraction to the nearest target in [SPLIT_SNAP_TARGETS] within [SPLIT_SNAP_THRESHOLD]. */
internal fun snapSplitFraction(fraction: Float): Float {
    val clamped = clampSplitFraction(fraction)
    for (target in SPLIT_SNAP_TARGETS) {
        if (abs(clamped - target) <= SPLIT_SNAP_THRESHOLD) return target
    }
    return clamped
}

/**
 * The two panes' widths for a divider **centred** at [fraction] of [totalSpan], in the unit of the
 * arguments (dp or px). Together with [handleSpan] they tile [totalSpan].
 */
internal fun splitPaneSpans(
    totalSpan: Float,
    fraction: Float,
    handleSpan: Float,
): Pair<Float, Float> {
    val total = totalSpan.coerceAtLeast(0f)
    val handle = handleSpan.coerceIn(0f, total)
    val first = (clampSplitFraction(fraction) * total - handle / 2f).coerceIn(0f, total - handle)
    return first to (total - handle - first)
}

/**
 * The fraction after dragging [dragPx] from [startFraction] across a [totalPx]-wide workspace.
 */
internal fun splitFractionAfterDrag(startFraction: Float, dragPx: Float, totalPx: Float): Float =
    clampSplitFraction(startFraction + dragPx / totalPx.coerceAtLeast(1f))

/**
 * Two panes side by side separated by a clean 6 dp open gap (no vertical line) and a floating pill
 * grip with magnetic detents, ratio HUD, and quick popover menu.
 *
 * Pane 0 stays at full viewport width while [splitProgressProvider] smoothly glides both Pane 0's
 * right chrome inset and Pane 1's workspace-bounded sliding overlay in exact lockstep at 120–144 Hz.
 */
@Composable
fun SplitLayout(
    fraction: Float,
    onFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    splitView: Boolean = true,
    splitProgressProvider: () -> Float = { if (splitView) 1f else 0f },
    onSwapPanes: () -> Unit = {},
    onExitSplit: () -> Unit = {},
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    val safeFraction = clampSplitFraction(fraction)
    val latestOnFraction = rememberUpdatedState(onFraction)
    val latestFraction = rememberUpdatedState(fraction)
    val latestSplitView by rememberUpdatedState(splitView)
    val latestProgress by rememberUpdatedState(splitProgressProvider)
    var totalWidthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val controller = LocalChromeInsetController.current
    val handlePx = with(density) { SPLIT_HANDLE_WIDTH.toPx() }
    val docRowPx = with(density) { HEADER_DOC_ROW_HEIGHT.toPx() }
    val toolsRowPx = with(density) { HEADER_TOOLS_ROW_HEIGHT.toPx() }
    val splitTabPx = with(density) { SPLIT_TAB_BAR_HEIGHT.toPx() }
    val leftInsetPx = controller.settledLeftPx
    val rightInsetPx = controller.settledRightPx
    val workspaceWidthPx = (totalWidthPx - leftInsetPx - rightInsetPx).coerceAtLeast(1f)
    val (firstPx, secondPx) = splitPaneSpans(workspaceWidthPx, safeFraction, handlePx)
    val overlaySpanPx = secondPx + handlePx
    val secondDp = with(density) { secondPx.toDp() }
    val leftDp = with(density) { leftInsetPx.toDp() }
    val rightDp = with(density) { rightInsetPx.toDp() }
    val seamCenterXPx = firstPx + handlePx / 2f

    val showOverlay by remember { derivedStateOf { latestProgress() > 0.005f || latestSplitView } }
    val mountSecond by remember { derivedStateOf { latestSplitView && latestProgress() >= 0.998f } }
    val showHandle by remember { derivedStateOf { latestSplitView && latestProgress() > 0.78f } }
    val splitTransitioning by remember {
        derivedStateOf {
            val p = latestProgress()
            if (latestSplitView) p < 0.998f else p > 0.002f
        }
    }
    LaunchedEffect(controller, splitTransitioning) {
        controller.splitTransitioning = splitTransitioning
        if (!splitTransitioning) SplitStandInBus.pane0 = null
    }
    SyncSplitPaneInsets(
        controller = controller, splitView = splitView, splitTransitioning = splitTransitioning,
        dragging = dragging, overlaySpanPx = overlaySpanPx, workspaceRightPx = rightInsetPx,
        docRowPx = docRowPx, toolsRowPx = toolsRowPx, splitTabPx = splitTabPx,
    )
    val settledSplitPaneTopPx = if (controller.animatedHeaderActive) {
        controller.statusBarTopPx + toolsRowPx + splitTabPx
    } else {
        controller.settledPaneTopInsetPx()
    }
    val deskColor = Color(rememberCanvasChromeColors().backdrop)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { if (it.width > 0) totalWidthPx = it.width.toFloat() },
    ) {
        first(Modifier.fillMaxSize())
        if (showOverlay) {
            SplitPaneOverlay(
                controller = controller, leftDp = leftDp, rightDp = rightDp, secondDp = secondDp,
                workspaceWidthPx = workspaceWidthPx, overlaySpanPx = overlaySpanPx,
                seamCenterXPx = seamCenterXPx, docRowPx = docRowPx, toolsRowPx = toolsRowPx,
                splitTabPx = splitTabPx, settledSplitPaneTopPx = settledSplitPaneTopPx,
                deskColor = deskColor, splitTransitioning = splitTransitioning,
                mountSecond = mountSecond, showHandle = showHandle,
                latestFraction = latestFraction.value, dragging = dragging,
                onDraggingChange = { dragging = it }, onFraction = { latestOnFraction.value(it) },
                onSwapPanes = onSwapPanes, onExitSplit = onExitSplit,
                latestProgress = latestProgress, second = second,
            )
        }
    }
}

@Composable
private fun SplitPaneOverlay(
    controller: ChromeInsetController,
    leftDp: androidx.compose.ui.unit.Dp,
    rightDp: androidx.compose.ui.unit.Dp,
    secondDp: androidx.compose.ui.unit.Dp,
    workspaceWidthPx: Float,
    overlaySpanPx: Float,
    seamCenterXPx: Float,
    docRowPx: Float,
    toolsRowPx: Float,
    splitTabPx: Float,
    settledSplitPaneTopPx: Float,
    deskColor: Color,
    splitTransitioning: Boolean,
    mountSecond: Boolean,
    showHandle: Boolean,
    latestFraction: Float,
    dragging: Boolean,
    onDraggingChange: (Boolean) -> Unit,
    onFraction: (Float) -> Unit,
    onSwapPanes: () -> Unit,
    onExitSplit: () -> Unit,
    latestProgress: () -> Float,
    second: @Composable (Modifier) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = leftDp, end = rightDp)
            .graphicsLayer { clip = true },
    ) {
        val pane0StandIn = SplitStandInBus.pane0
        if (splitTransitioning && pane0StandIn != null && !pane0StandIn.bitmap.isRecycled) {
            SplitPane0StandIn(
                standIn = pane0StandIn,
                workspaceWidthPx = workspaceWidthPx,
                overlaySpanPx = overlaySpanPx,
                splitProgressProvider = latestProgress,
                liveTopPxProvider = { controller.livePaneTopPx(latestProgress(), docRowPx, toolsRowPx, splitTabPx) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(SPLIT_HANDLE_WIDTH + secondDp)
                .fillMaxHeight()
                .graphicsLayer {
                    val p = latestProgress().coerceIn(0f, 1f)
                    translationX = (1f - p) * overlaySpanPx
                }
                .background(deskColor)
                .blockCanvasPointers(),
        ) {
            Box(Modifier.fillMaxHeight().width(SPLIT_HANDLE_WIDTH).background(deskColor))
            Box(Modifier.fillMaxHeight().width(secondDp)) {
                if (mountSecond) second(Modifier.fillMaxSize())
                if (!mountSecond || !SplitStandInBus.pane1Ready) {
                    SplitPaneStandIn(
                        standIn = SplitStandInBus.state,
                        topInsetPx = settledSplitPaneTopPx,
                        rightInsetPx = 0f,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        if (showHandle) {
            SplitSeamOverlay(
                seamCenterXPx = seamCenterXPx,
                topInsetPxProvider = { controller.paneTopInsetPx() },
                workspaceWidthPx = workspaceWidthPx,
                latestFraction = latestFraction,
                dragging = dragging,
                onDraggingChange = onDraggingChange,
                onFraction = onFraction,
                onSwapPanes = onSwapPanes,
                onExitSplit = onExitSplit,
                alphaProvider = { ((latestProgress() - 0.78f) / 0.22f).coerceIn(0f, 1f) },
            )
        }
    }
}

@Composable
private fun SyncSplitPaneInsets(
    controller: ChromeInsetController,
    splitView: Boolean,
    splitTransitioning: Boolean,
    dragging: Boolean,
    overlaySpanPx: Float,
    workspaceRightPx: Float,
    docRowPx: Float,
    toolsRowPx: Float,
    splitTabPx: Float,
) {
    val latestSpan by rememberUpdatedState(overlaySpanPx)
    val latestRight by rememberUpdatedState(workspaceRightPx)
    val latestTransitioning by rememberUpdatedState(splitTransitioning)
    LaunchedEffect(controller, splitView) {
        if (!latestTransitioning) return@LaunchedEffect
        withFrameNanos { }
        val targetRight = if (splitView) latestRight + latestSpan else 0f
        if (controller.animatedHeaderActive) {
            val targetTop = if (splitView) {
                controller.statusBarTopPx + toolsRowPx
            } else {
                controller.statusBarTopPx + docRowPx + toolsRowPx
            }
            val targetSplitTab = if (splitView) splitTabPx else 0f
            controller.applySettledSplitChrome(targetTop, targetSplitTab, targetRight)
        } else {
            controller.updateSplit(insetPx = targetRight, settledPx = targetRight, dragging = false)
        }
    }
    LaunchedEffect(controller, splitView, splitTransitioning, overlaySpanPx, workspaceRightPx, dragging) {
        if (splitTransitioning) return@LaunchedEffect
        val targetRight = if (splitView) workspaceRightPx + overlaySpanPx else 0f
        controller.updateSplit(
            insetPx = targetRight,
            settledPx = targetRight,
            dragging = splitView && dragging,
        )
    }
    DisposableEffect(controller) {
        onDispose {
            controller.splitTransitioning = false
            controller.updateSplit(insetPx = 0f, settledPx = 0f, dragging = false)
        }
    }
}

@Composable
private fun SplitSeamOverlay(
    seamCenterXPx: Float,
    topInsetPxProvider: () -> Float,
    workspaceWidthPx: Float,
    latestFraction: Float,
    dragging: Boolean,
    onDraggingChange: (Boolean) -> Unit,
    onFraction: (Float) -> Unit,
    onSwapPanes: () -> Unit,
    onExitSplit: () -> Unit,
    alphaProvider: () -> Float = { 1f },
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentOnFraction by rememberUpdatedState(onFraction)
    val currentFraction by rememberUpdatedState(latestFraction)
    val currentWorkspacePx by rememberUpdatedState(workspaceWidthPx)
    var menuOpen by remember { mutableStateOf(false) }
    var dragStart by remember { mutableFloatStateOf(clampSplitFraction(latestFraction)) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var lastSnap by remember { mutableStateOf<Float?>(null) }

    val dragState = rememberDraggableState { delta ->
        dragPx += delta
        val raw = splitFractionAfterDrag(dragStart, dragPx, currentWorkspacePx)
        val snapped = snapSplitFraction(raw)
        val hitTarget = SPLIT_SNAP_TARGETS.firstOrNull { abs(snapped - it) < 0.0005f }
        if (hitTarget != null && hitTarget != lastSnap) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        lastSnap = hitTarget
        currentOnFraction(snapped)
    }
    val onDragStart: () -> Unit = {
        menuOpen = false
        dragStart = clampSplitFraction(currentFraction)
        dragPx = 0f
        lastSnap = null
        onDraggingChange(true)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val onDragEnd: () -> Unit = { onDraggingChange(false); lastSnap = null }
    val seamHalfPx = with(density) { SEAM_DRAG_WIDTH.toPx() / 2f }

    Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = alphaProvider() }) {
        // Lean full-height drag strip along the seam (leaves paper margins free for stylus ink).
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(SEAM_DRAG_WIDTH)
                .offset { IntOffset((seamCenterXPx - seamHalfPx).roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = dragState,
                    onDragStarted = { onDragStart() },
                    onDragStopped = { onDragEnd() },
                ),
        )
        // Centered generous invisible touch target around the floating pill grip.
        SplitGripTarget(
            seamCenterXPx = seamCenterXPx,
            topInsetPxProvider = topInsetPxProvider,
            latestFraction = latestFraction,
            dragging = dragging,
            menuOpen = menuOpen,
            dragState = dragState,
            onMenuOpenChange = { menuOpen = it },
            onReset = {
                menuOpen = false
                currentOnFraction(SPLIT_EVEN_FRACTION)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onPreset = { target ->
                currentOnFraction(target)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            onDragStart = onDragStart,
            onDragEnd = onDragEnd,
            onSwapPanes = onSwapPanes,
            onExitSplit = onExitSplit,
        )
        SplitRatioHud(
            fraction = latestFraction,
            visible = dragging,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset {
                    val gripTopPx = topInsetPxProvider().coerceAtLeast(0f)
                    IntOffset((seamCenterXPx - with(density) { 44.dp.toPx() }).roundToInt(), (gripTopPx + with(density) { 12.dp.toPx() }).roundToInt())
                },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.SplitGripTarget(
    seamCenterXPx: Float,
    topInsetPxProvider: () -> Float,
    latestFraction: Float,
    dragging: Boolean,
    menuOpen: Boolean,
    dragState: androidx.compose.foundation.gestures.DraggableState,
    onMenuOpenChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    onPreset: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onSwapPanes: () -> Unit,
    onExitSplit: () -> Unit,
) {
    val density = LocalDensity.current
    val gripHalfPx = with(density) { GRIP_TOUCH_WIDTH.toPx() / 2f }
    val latestMenuOpen by rememberUpdatedState(menuOpen)
    val latestOnMenuOpenChange by rememberUpdatedState(onMenuOpenChange)
    val latestOnReset by rememberUpdatedState(onReset)
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset((seamCenterXPx - gripHalfPx).roundToInt(), 0) }
            .topInsetLayout { topInsetPxProvider().coerceAtLeast(0f).roundToInt() }
            .fillMaxHeight(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(GRIP_TOUCH_WIDTH)
                .height(GRIP_TOUCH_HEIGHT)
                .semantics {
                    contentDescription = "Resize split"
                    customActions = listOf(
                        CustomAccessibilityAction("Reset split") { latestOnReset(); true },
                        CustomAccessibilityAction("Swap panes") { onSwapPanes(); true },
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { latestOnMenuOpenChange(!latestMenuOpen) },
                        onDoubleTap = { latestOnReset() },
                    )
                }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = dragState,
                    onDragStarted = { onDragStart() },
                    onDragStopped = { onDragEnd() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            SplitGripPill(active = dragging || menuOpen)
            SplitGripPopover(
                expanded = menuOpen,
                fraction = latestFraction,
                onDismiss = { onMenuOpenChange(false) },
                onPreset = onPreset,
                onSwapPanes = onSwapPanes,
                onExitSplit = onExitSplit,
            )
        }
    }
}

/** Delicate floating frosted pill grip inside the open 6 dp gap (zero full-height vertical rule). */
@Composable
private fun SplitGripPill(active: Boolean) {
    val colors = MaterialTheme.colorScheme
    val pillAlphaState = animateFloatAsState(if (active) 0.94f else 0.56f, splitGripSpec(), label = "SplitGripAlpha")
    val coreAlphaState = animateFloatAsState(if (active) 1f else 0f, splitGripSpec(), label = "SplitCoreAlpha")
    val activeProgressState = animateFloatAsState(if (active) 1f else 0f, splitGripSpec(), label = "SplitGripSize")
    val idleFill = colors.onSurfaceVariant
    val activeFill = colors.surfaceContainerHighest
    val primary = colors.primary
    Box(
        modifier = Modifier
            .width(GRIP_ACTIVE_WIDTH)
            .height(GRIP_ACTIVE_HEIGHT)
            .drawBehind {
                val p = activeProgressState.value
                val w = (GRIP_WIDTH + (GRIP_ACTIVE_WIDTH - GRIP_WIDTH) * p).toPx()
                val h = (GRIP_HEIGHT + (GRIP_ACTIVE_HEIGHT - GRIP_HEIGHT) * p).toPx()
                val fill = lerp(idleFill, activeFill, p)
                drawRoundRect(
                    color = fill.copy(alpha = pillAlphaState.value),
                    topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(w / 2f, w / 2f),
                )
                val coreAlpha = coreAlphaState.value
                if (coreAlpha > 0.01f) {
                    val cw = GRIP_CORE_WIDTH.toPx()
                    val ch = GRIP_CORE_HEIGHT.toPx()
                    drawRoundRect(
                        color = primary.copy(alpha = coreAlpha),
                        topLeft = Offset((size.width - cw) / 2f, (size.height - ch) / 2f),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(cw / 2f, cw / 2f),
                    )
                }
            },
    )
}
