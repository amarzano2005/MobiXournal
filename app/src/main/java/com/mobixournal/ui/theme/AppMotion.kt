package com.mobixournal.ui.theme

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.MotionTokens

/** Standard non-bouncy cubic-bezier curve shared by section swaps, micro-interactions, and expands. */
internal val MotionStandardEasing = CubicBezierEasing(
    DesignTokens.SectionMotion.EASING_X1,
    DesignTokens.SectionMotion.EASING_Y1,
    DesignTokens.SectionMotion.EASING_X2,
    DesignTokens.SectionMotion.EASING_Y2,
)

/** True when Android's animator duration scale disables transitions (`<= 0`). */
internal fun isReducedMotionScale(scale: Float): Boolean = scale <= 0f

/** Reads the system animator duration scale so wall-clock holds and custom physics honor Reduced Motion. */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val scale = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    return isReducedMotionScale(scale)
}

internal fun chromeSlideSpringSpec(): SpringSpec<Float> = spring(
    dampingRatio = MotionTokens.Chrome.SLIDE_DAMPING,
    stiffness = MotionTokens.Chrome.SLIDE_STIFFNESS,
    visibilityThreshold = MotionTokens.Chrome.VISIBILITY_THRESHOLD,
)

internal fun splitTransitionSpringSpec(): SpringSpec<Float> = spring(
    dampingRatio = MotionTokens.Chrome.SPLIT_DAMPING,
    stiffness = MotionTokens.Chrome.SPLIT_STIFFNESS,
    visibilityThreshold = MotionTokens.Chrome.VISIBILITY_THRESHOLD,
)

internal fun microColorSpec(durationMs: Int = MotionTokens.Micro.STATE_COLOR_MS): TweenSpec<Color> =
    tween(durationMillis = durationMs, easing = MotionStandardEasing)

internal fun microDpSpec(durationMs: Int = MotionTokens.Micro.STATE_SIZE_MS): TweenSpec<Dp> =
    tween(durationMillis = durationMs, easing = MotionStandardEasing)

internal fun microFloatSpec(durationMs: Int = MotionTokens.Micro.STATE_COLOR_MS): TweenSpec<Float> =
    tween(durationMillis = durationMs, easing = MotionStandardEasing)

internal fun switchThumbSpec(): SpringSpec<Dp> = spring(
    dampingRatio = MotionTokens.Micro.SWITCH_DAMPING,
    stiffness = MotionTokens.Micro.SWITCH_STIFFNESS,
)

internal fun splitGripSpec(): TweenSpec<Float> =
    tween(durationMillis = MotionTokens.Micro.SPLIT_GRIP_MS, easing = MotionStandardEasing)

internal fun pagePreviewSpec(): TweenSpec<Dp> =
    tween(durationMillis = MotionTokens.Micro.PAGE_PREVIEW_MS, easing = MotionStandardEasing)

internal fun focusDockJumpSpec(): SpringSpec<Float> = spring(
    dampingRatio = MotionTokens.FocusBar.DOCK_JUMP_DAMPING,
    stiffness = MotionTokens.FocusBar.DOCK_JUMP_STIFFNESS,
)

internal fun focusSnapSpec(): SpringSpec<Float> = spring(
    dampingRatio = MotionTokens.FocusBar.SNAP_DAMPING,
    stiffness = MotionTokens.FocusBar.SNAP_STIFFNESS,
)

internal fun focusJellySpec(): SpringSpec<Float> = spring(
    dampingRatio = MotionTokens.FocusBar.JELLY_DAMPING,
    stiffness = MotionTokens.FocusBar.JELLY_STIFFNESS,
)

internal fun focusEdgeSpec(closing: Boolean): TweenSpec<Float> = tween(
    durationMillis = if (closing) MotionTokens.FocusBar.EDGE_EXIT_MS else MotionTokens.FocusBar.EDGE_ENTER_MS,
    easing = MotionStandardEasing,
)

internal fun settingsExitSpec(): TweenSpec<Float> =
    tween(durationMillis = MotionTokens.Settings.EXIT_MS, easing = MotionStandardEasing)

internal fun settingsEnterSpec(): TweenSpec<Float> =
    tween(durationMillis = MotionTokens.Settings.ENTER_MS, easing = MotionStandardEasing)

internal fun reorderSlotSpringSpec(): SpringSpec<Float> = spring(
    dampingRatio = com.mobixournal.design.ReorderTokens.SPRING_DAMPING_RATIO,
    stiffness = com.mobixournal.design.ReorderTokens.SPRING_STIFFNESS,
)

internal fun reorderSettleSpringSpec(): SpringSpec<Float> = spring(
    dampingRatio = com.mobixournal.design.ReorderTokens.SPRING_DAMPING_RATIO,
    stiffness = com.mobixournal.design.ReorderTokens.SPRING_STIFFNESS,
    visibilityThreshold = 0.002f,
)

internal fun popoverProgressSpringSpec(open: Boolean): SpringSpec<Float> {
    val spec = DesignTokens.GlassMotion.spec(DesignTokens.GlassMotion.SurfaceRole.POPOVER)
    return spring(
        dampingRatio = if (open) spec.openDamping else spec.closeDamping,
        stiffness = if (open) spec.openStiffness else spec.closeStiffness,
        visibilityThreshold = MotionTokens.Chrome.VISIBILITY_THRESHOLD,
    )
}

/** Shared horizontal expand/shrink with balanced fade for inline drawers such as quick color trays. */
@Composable
internal fun SmoothHorizontalVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(MotionTokens.Micro.EXPAND_HORIZONTAL_IN_MS, easing = MotionStandardEasing)) +
            expandHorizontally(
                expandFrom = Alignment.Start,
                animationSpec = tween(MotionTokens.Micro.EXPAND_HORIZONTAL_IN_MS, easing = MotionStandardEasing),
            ),
        exit = fadeOut(tween(MotionTokens.Micro.EXPAND_HORIZONTAL_OUT_MS, easing = MotionStandardEasing)) +
            shrinkHorizontally(
                shrinkTowards = Alignment.Start,
                animationSpec = tween(MotionTokens.Micro.EXPAND_HORIZONTAL_OUT_MS, easing = MotionStandardEasing),
            ),
    ) {
        content()
    }
}

/**
 * Option A subtle micro-press scale feedback (`0.95x`) driven in draw phase via [graphicsLayer]
 * so pressing a tool slot or swatch never triggers child recomposition. Automatically disabled
 * when system Reduced Motion is active.
 */
@Composable
internal fun Modifier.pressScaleFeedback(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val scaleState = animateFloatAsState(
        targetValue = if (enabled && !reducedMotion && pressed) MotionTokens.Micro.PRESS_SCALE else 1f,
        animationSpec = spring(
            dampingRatio = MotionTokens.Micro.PRESS_DAMPING,
            stiffness = MotionTokens.Micro.PRESS_STIFFNESS,
        ),
        label = "pressScale",
    )
    return this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}

/** Progressive draw-phase scale/shift/alpha transform for Android 14+ Predictive Back gestures. */
internal fun Modifier.predictiveBackTransform(
    progress: () -> Float,
    swipeEdge: () -> Int,
    reducedMotion: Boolean,
    shiftPxPerDp: Float,
): Modifier = this.graphicsLayer {
    val p = progress()
    if (p > 0f && !reducedMotion) {
        val s = predictiveBackScale(p)
        scaleX = s
        scaleY = s
        translationX = predictiveBackShiftDp(p, swipeEdge()) * shiftPxPerDp
        alpha = predictiveBackAlpha(p)
    }
}

/** Progressive scale factor for Android 14+ Predictive Back gestures (`progress` in `0..1`). */
internal fun predictiveBackScale(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 1f - MotionTokens.PredictiveBack.MAX_SCALE_REDUCTION * p
}

/** Progressive horizontal shift in dp for Predictive Back (`swipeEdge == 0` is left edge). */
internal fun predictiveBackShiftDp(progress: Float, swipeEdge: Int): Float {
    val p = progress.coerceIn(0f, 1f)
    val sign = if (swipeEdge == 0) 1f else -1f
    return sign * MotionTokens.PredictiveBack.MAX_SHIFT_DP * p
}

/** Progressive alpha attenuation for Predictive Back (`progress` in `0..1`). */
internal fun predictiveBackAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 1f - MotionTokens.PredictiveBack.MAX_ALPHA_REDUCTION * p
}
