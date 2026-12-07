package com.mobixournal.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens

/** Axis along which a reorderable container arranges and drags its items. */
internal enum class ReorderAxis { Vertical, Horizontal }

/** Shared spring spec matching `ReorderTokens` / `DesignTokens.GlassMotion`. */
internal fun reorderSpringSpec(): SpringSpec<Float> = spring(
    dampingRatio = ReorderTokens.SPRING_DAMPING_RATIO,
    stiffness = ReorderTokens.SPRING_STIFFNESS,
)

/**
 * Animates neighbor gap-opening while [activeDrag] is true, and snaps synchronously to `0f`
 * on drop so a stale residual offset never collides with the newly committed layout order.
 */
@Composable
internal fun rememberReorderGlide(
    activeDrag: Boolean,
    carried: Boolean,
    targetShift: Float,
): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(activeDrag, carried, targetShift) {
        if (!activeDrag || carried) anim.snapTo(0f) else anim.animateTo(targetShift, reorderSpringSpec())
    }
    return if (!activeDrag || carried) 0f else anim.value
}

/**
 * Live-slot displacement for virtualized lists: initializes at [targetShift] so recycled items
 * enter already in their shifted slot without pop-in, glides on slot changes (`stiffness = 420f`),
 * and snaps synchronously to `0f` when [activeDrag] ends.
 */
@Composable
internal fun rememberLiveSlotShift(
    activeDrag: Boolean,
    carried: Boolean,
    targetShift: Float,
): () -> Float {
    val anim = remember { Animatable(if (activeDrag && !carried) targetShift else 0f) }
    val active by rememberUpdatedState(activeDrag && !carried)
    LaunchedEffect(activeDrag, carried, targetShift) {
        if (!activeDrag || carried) anim.snapTo(0f)
        else anim.animateTo(targetShift, spring(ReorderTokens.SPRING_DAMPING_RATIO, 420f))
    }
    return { if (active) anim.value else 0f }
}

/**
 * Shared drag-to-reorder state for non-lazy vertical lists and horizontal strips.
 * Delegates all target and neighbor-shift math to [ReorderMath].
 */
internal class ReorderListState {
    var from by mutableIntStateOf(-1)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var fallbackPx by mutableIntStateOf(0)
        private set

    private val sizes = mutableStateMapOf<Int, Int>()
    private var startScroll by mutableIntStateOf(0)

    fun start(index: Int, scroll: Int = 0) {
        clearSettle()
        from = index
        offset = 0f
        startScroll = scroll
    }

    fun by(delta: Float) {
        if (from >= 0) offset += delta
    }

    fun cancel() {
        from = -1
        offset = 0f
    }

    fun measured(index: Int, px: Int) {
        if (px <= 0) return
        sizes[index] = px
        if (fallbackPx == 0) fallbackPx = px
    }

    fun effectiveOffset(scroll: Int = startScroll): Float = offset + (scroll - startScroll)

    fun carriedSizePx(): Float = (sizes[from] ?: fallbackPx).toFloat()

    fun landing(count: Int, scroll: Int = startScroll): Int = ReorderMath.dropTarget(
        from = from,
        offsetPx = effectiveOffset(scroll),
        sizes = List(count) { sizes[it] ?: 0 },
        fallbackPx = fallbackPx,
        count = count,
    )

    fun shift(index: Int, count: Int, scroll: Int = startScroll): Float {
        if (from < 0) return 0f
        return ReorderMath.neighborShift(index, from, landing(count, scroll), carriedSizePx())
    }

    var settlingIndex by mutableIntStateOf(-1)
        private set
    var settlingResidual by mutableFloatStateOf(0f)
        private set
    var settlingToken by mutableIntStateOf(0)
        private set

    fun clearSettle() {
        settlingIndex = -1
        settlingResidual = 0f
    }

    fun drop(count: Int, scroll: Int = startScroll): Int? {
        val fromIndex = from
        val to = landing(count, scroll)
        val moved = if (fromIndex >= 0 && to != fromIndex) to else null
        if (fromIndex >= 0) {
            settlingResidual = ReorderMath.settleResidual(
                from = fromIndex,
                to = to,
                releaseOffsetPx = effectiveOffset(scroll),
                sizes = List(count) { sizes[it] ?: 0 },
                fallbackPx = fallbackPx,
            )
            settlingIndex = to
            settlingToken++
        }
        cancel()
        return moved
    }
}

/**
 * Animates a single dropped item's residual settle (`1f -> 0f`) over the shared critically-damped
 * spring so offset, scale, elevation, and rim return to rest cleanly without bouncing neighbors.
 */
@Composable
internal fun rememberReorderSettle(
    settling: Boolean,
    settleToken: Int,
    onDone: () -> Unit = {},
): Float {
    val latestOnDone by rememberUpdatedState(onDone)
    val anim = remember(settleToken) { Animatable(if (settling) 1f else 0f) }
    LaunchedEffect(settleToken, settling) {
        if (!settling) {
            anim.snapTo(0f)
        } else {
            anim.animateTo(
                0f,
                spring(
                    dampingRatio = ReorderTokens.SPRING_DAMPING_RATIO,
                    stiffness = ReorderTokens.SPRING_STIFFNESS,
                    visibilityThreshold = 0.002f,
                ),
            )
            latestOnDone()
        }
    }
    return if (settling) anim.value else 0f
}

/**
 * Wraps an item inside a reorderable list or strip with spring-animated neighbor glide,
 * lifted scale/elevation/accent-rim feedback, and an accent landing-line indicator.
 */
@Composable
internal fun ReorderableItemContainer(
    state: ReorderListState,
    index: Int,
    count: Int,
    axis: ReorderAxis,
    modifier: Modifier = Modifier,
    scroll: Int = 0,
    shape: Shape = RectangleShape,
    liftedColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    restingColor: Color = Color.Transparent,
    showLandingLine: Boolean = true,
    showLiftRim: Boolean = true,
    showLiftShadow: Boolean = true,
    content: @Composable () -> Unit,
) {
    val activeDrag = state.from >= 0
    val carried = state.from == index
    val settling = !activeDrag && state.settlingIndex == index
    val landing = if (activeDrag) state.landing(count, scroll) else -1
    val isLanding = showLandingLine && activeDrag && !carried && landing == index
    val liftScale = if (axis == ReorderAxis.Vertical) ReorderTokens.VERTICAL_LIFT_SCALE else ReorderTokens.HORIZONTAL_LIFT_SCALE
    val glide = rememberReorderGlide(activeDrag, carried, state.shift(index, count, scroll))
    val settleProgress = rememberReorderSettle(settling, state.settlingToken) { state.clearSettle() }
    val pickupLift by animateFloatAsState(
        targetValue = if (carried) 1f else 0f,
        animationSpec = reorderSpringSpec(),
        label = "reorderLift",
    )
    val lift = when {
        carried -> pickupLift
        settling -> settleProgress
        else -> 0f
    }
    val scale = 1f + (liftScale - 1f) * lift
    val elevation = if (showLiftShadow) ReorderTokens.LIFT_ELEVATION_DP * lift else 0f
    val accent = MaterialTheme.colorScheme.primary
    val rimModifier = if (showLiftRim && lift > 0.001f) {
        Modifier.border(1.dp, accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA * lift), shape)
    } else {
        Modifier
    }
    val travel = when {
        carried -> state.effectiveOffset(scroll)
        settling -> state.settlingResidual * settleProgress
        else -> glide
    }
    val bg = when {
        lift <= 0.001f -> restingColor
        lift >= 0.999f -> liftedColor
        else -> lerp(restingColor, liftedColor, lift)
    }

    Box(
        modifier = modifier
            .zIndex(if (carried || settling) 1f else 0f)
            .graphicsLayer {
                if (axis == ReorderAxis.Vertical) translationY = travel else translationX = travel
                scaleX = scale
                scaleY = scale
                shadowElevation = elevation.dp.toPx()
                this.shape = shape
                clip = false
            }
            .background(bg, shape)
            .then(rimModifier)
            .drawBehind {
                if (!isLanding) return@drawBehind
                val linePx = ReorderTokens.LANDING_LINE_DP.dp.toPx()
                val after = landing > state.from
                if (axis == ReorderAxis.Vertical) {
                    val y = if (after) size.height - linePx else 0f
                    drawRect(accent, Offset(0f, y), Size(size.width, linePx))
                } else {
                    val x = if (after) size.width - linePx else 0f
                    drawRect(accent, Offset(x, 0f), Size(linePx, size.height))
                }
            }
            .onSizeChanged {
                state.measured(index, if (axis == ReorderAxis.Vertical) it.height else it.width)
            },
    ) {
        content()
    }
}

/**
 * Standard monoline drag handle (`ChromeGlyph.DRAG_HANDLE`) with immediate drag gesture,
 * haptic pickup feedback, and accessibility step actions.
 */
@Composable
internal fun ReorderGrip(
    label: String,
    axis: ReorderAxis,
    index: Int,
    lastIndex: Int,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onStep: ((Int) -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    val cancel by rememberUpdatedState(onDragCancel)
    val step by rememberUpdatedState(onStep)
    val prevLabel = if (axis == ReorderAxis.Vertical) "Move up" else "Move left"
    val nextLabel = if (axis == ReorderAxis.Vertical) "Move down" else "Move right"

    val interaction = if (enabled) {
        Modifier
            .semantics {
                contentDescription = "Drag to reorder $label"
                step?.let { stepFn ->
                    customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction(prevLabel) { stepFn(-1); true })
                        if (index < lastIndex) add(CustomAccessibilityAction(nextLabel) { stepFn(1); true })
                    }
                }
            }
            .pointerInput(label, axis) {
                detectDragGestures(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        start()
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        move(if (axis == ReorderAxis.Vertical) amount.y else amount.x)
                    },
                    onDragEnd = { end() },
                    onDragCancel = { cancel() },
                )
            }
    } else {
        Modifier
    }

    Box(Modifier.size(size).then(interaction), contentAlignment = Alignment.Center) {
        Icon(
            ChromeGlyph.DRAG_HANDLE.imageVector(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
