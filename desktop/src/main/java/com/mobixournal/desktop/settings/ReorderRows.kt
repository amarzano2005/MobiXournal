package com.mobixournal.desktop.settings
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mobixournal.design.ReorderMath
import com.mobixournal.design.ReorderTokens
import com.mobixournal.desktop.settings.rememberDesktopReorderGlide
import com.mobixournal.desktop.tools.hoverFill

/** How far a carried row sits off the page, the same lift the page list's ghost wears. */
private val DRAG_LIFT = ReorderTokens.LIFT_ELEVATION_DP.dp

/** The landing line's thickness: the accent that says where a dragged row will go. */
private val LANDING_LINE = ReorderTokens.LANDING_LINE_DP.dp

/**
 * Where the row picked up at [from] lands after [offsetPx] of travel: the place whose **own** slot is
 * nearest to where the carried row now sits, with the ends stopping rather than wrapping.
 *
 * A settings list is not one pitch. A row with a name alone is 40 dp; a row with a name and a sentence is
 * taller, and a group can hold both — the strip's slot rows and its *Insert image* row, the palette and its
 * commands. Reading every row against the first row's height made a drag land a place late under tall rows
 * and a place early under short ones, so each row contributes [heights]`[index]`, and a row that has not been
 * measured yet falls back to [fallbackPx] (the list's first pitch).
 *
 * The rule is the page sidebar's ([com.mobixournal.desktop.navigation.PageReorder]) generalised: the lifted
 * row's top is placed among the rows' tops, and the nearest one wins — ties to the later row, so a drag of
 * exactly half a row already counts as crossed. Over a uniform list it is `from + round(offset / rowHeight)`
 * exactly, which is what [stripDropTarget]'s one-pitch form has always been.
 */
internal fun stripDropTarget(
    from: Int,
    offsetPx: Float,
    heights: List<Int>,
    fallbackPx: Int,
    count: Int,
): Int = ReorderMath.dropTarget(from, offsetPx, heights, fallbackPx, count)

/** The same question over a list of one uniform height — the shape a strip of chips has. */
internal fun stripDropTarget(from: Int, offsetPx: Float, rowHeightPx: Int, count: Int): Int =
    stripDropTarget(from, offsetPx, emptyList(), rowHeightPx, count)

/**
 * One settings list being arranged: the row in flight, how far the pointer has carried it, and the
 * pitch a drop lands on.
 *
 * The gesture lives in the grip ([DragGrip]); what a row *looks like* while it travels is
 * [ReorderRow]'s, and the two decisions a drag delegates — where it lands, and whether that landing
 * is a move at all — are here, so they are pure enough to test without a window.
 */
internal class ReorderState {

    /** The row being carried, or -1 when nothing is in flight. */
    var from by mutableStateOf(-1)
        private set

    /** How far the pointer has travelled, in px, sign included. */
    var offset by mutableStateOf(0f)
        private set

    /** The list's first measured row, in px — the pitch an unmeasured row falls back to. */
    var rowHeightPx by mutableStateOf(0)
        private set

    /** Every row's own height, in px: a row with a note is taller than one without. */
    private val heights = mutableStateMapOf<Int, Int>()

    var settlingIndex by mutableStateOf(-1)
        private set
    var settlingResidual by mutableStateOf(0f)
        private set
    var settlingToken by mutableStateOf(0)
        private set

    fun clearSettle() {
        settlingIndex = -1
        settlingResidual = 0f
    }

    /** Begin carrying [index]. */
    fun start(index: Int) {
        clearSettle()
        from = index
        offset = 0f
    }

    /** Add one pointer event's worth of travel. */
    fun by(delta: Float) {
        if (from >= 0) offset += delta
    }

    /** Let go: the row in flight stays where it is until the caller writes the move. */
    fun clear() {
        from = -1
        offset = 0f
    }

    /** The row the carried one would land on right now. */
    fun landing(count: Int): Int =
        stripDropTarget(from, offset, List(count) { heights[it] ?: 0 }, rowHeightPx, count)

    /**
     * The place the carried row lands, clearing the gesture — or null when nothing moved, so a drop
     * where it started writes nothing to the settings.
     */
    fun drop(count: Int): Int? {
        val fromIndex = from
        val to = landing(count)
        val moved = if (fromIndex >= 0 && to != fromIndex) to else null
        if (fromIndex >= 0) {
            settlingResidual = ReorderMath.settleResidual(
                from = fromIndex,
                to = to,
                releaseOffsetPx = offset,
                sizes = List(count) { heights[it] ?: 0 },
                fallbackPx = rowHeightPx,
            )
            settlingIndex = to
            settlingToken++
        }
        clear()
        return moved
    }

    /** Remember row [index]'s own height, and the list's first pitch as the fallback. */
    internal fun measured(index: Int, px: Int) {
        if (px <= 0) return
        heights[index] = px
        if (rowHeightPx == 0) rowHeightPx = px
    }

    /**
     * How far row [index] shifts while the gap opens: the rows between the carried row and its
     * landing move one pitch toward the hole it left, so the gap is exactly where the row will go.
     */
    fun shift(index: Int, count: Int): Float {
        if (from < 0 || rowHeightPx <= 0) return 0f
        val landing = landing(count)
        val carried = (heights[from] ?: rowHeightPx).toFloat()
        return ReorderMath.neighborShift(index, from, landing, carried)
    }
}

/**
 * One row of a drag-arranged list: the carried row follows the pointer on its shadow, the rows
 * between glide open on a short tween, and the row a drop would land on wears the accent along its
 * top edge — the page list's own drag, at one measured row's pitch.
 *
 * [count] is the list's length, read for the landing index: a settings list is a `Column`, not a lazy
 * one, so the rows know their own number.
 */
/**
 * Animates neighbor gap-opening while [activeDrag] is true, and snaps synchronously to `0f`
 * on drop so a stale residual offset never collides with the newly committed layout order.
 */
@Composable
internal fun rememberDesktopReorderGlide(
    activeDrag: Boolean,
    carried: Boolean,
    targetShift: Float,
): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(activeDrag, carried, targetShift) {
        if (!activeDrag || carried) {
            anim.snapTo(0f)
        } else {
            anim.animateTo(
                targetShift,
                spring(ReorderTokens.SPRING_DAMPING_RATIO, ReorderTokens.SPRING_STIFFNESS),
            )
        }
    }
    return if (!activeDrag || carried) 0f else anim.value
}

/**
 * Tracks a single dropped item's residual settle (`1f -> 0f`) over a critically-damped spring so
 * offset, scale, shadow elevation, and rim return to rest cleanly when dropped.
 */
@Composable
internal fun rememberDesktopReorderSettle(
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
                spring(ReorderTokens.SPRING_DAMPING_RATIO, ReorderTokens.SPRING_STIFFNESS, 0.002f),
            )
            latestOnDone()
        }
    }
    return if (settling) anim.value else 0f
}

@Composable
internal fun ReorderRow(
    state: ReorderState,
    index: Int,
    count: Int,
    markLanding: Boolean = true,
    content: @Composable () -> Unit,
) {
    val activeDrag = state.from >= 0
    val carried = state.from == index
    val settling = !activeDrag && state.settlingIndex == index
    val landing = if (activeDrag) state.landing(count) else -1
    val isLanding = markLanding && activeDrag && !carried && landing == index
    val springSpec = spring<Float>(
        dampingRatio = ReorderTokens.SPRING_DAMPING_RATIO,
        stiffness = ReorderTokens.SPRING_STIFFNESS,
    )
    // The carried row must answer the pointer with no lag, so only the others animate.
    val glide = rememberDesktopReorderGlide(activeDrag, carried, state.shift(index, count))
    val settleProgress = rememberDesktopReorderSettle(settling, state.settlingToken) { state.clearSettle() }
    val pickupLift by animateFloatAsState(
        targetValue = if (carried) 1f else 0f,
        animationSpec = springSpec,
        label = "reorder row lift",
    )
    val lift = when {
        carried -> pickupLift
        settling -> settleProgress
        else -> 0f
    }
    val scale = 1f + (ReorderTokens.VERTICAL_LIFT_SCALE - 1f) * lift
    val elevation = ReorderTokens.LIFT_ELEVATION_DP * lift
    val rim = if (lift > 0.001f) {
        Modifier.border(1.dp, DesktopTheme.accent.copy(alpha = ReorderTokens.LIFT_RIM_ALPHA * lift), PropertyControlShape)
    } else {
        Modifier
    }
    val fill = when {
        lift <= 0.001f -> Color.Transparent
        lift >= 0.999f -> DesktopTheme.activeSlot
        else -> lerp(Color.Transparent, DesktopTheme.activeSlot, lift)
    }
    val translation = when {
        carried -> state.offset
        settling -> state.settlingResidual * settleProgress
        else -> glide
    }
    Box(
        Modifier
            .fillMaxWidth()
            .zIndex(if (carried || settling) 1f else 0f)
            .graphicsLayer {
                translationY = translation
                scaleY = scale
                shadowElevation = elevation.dp.toPx()
            }
            .background(fill, PropertyControlShape)
            .then(rim)
            .drawBehind {
                if (!isLanding) return@drawBehind
                val linePx = LANDING_LINE.toPx()
                val y = if (landing > state.from) size.height - linePx else 0f
                drawRect(DesktopTheme.accent, Offset(0f, y), Size(size.width, linePx))
            }
            .onSizeChanged { state.measured(index, it.height) },
    ) {
        content()
    }
}

/**
 * The grip a row is dragged by: the catalogue's own handle, in a control-sized hit area with the
 * window's hover step and a spoken name.
 *
 * It is a **dedicated target** rather than a long press anywhere on the row, exactly as the page
 * list's handle is: a row that starts a drag on any press is a row a reader cannot click. It also
 * holds the list's **keyboard** path — focused, an arrow key steps the row one place through
 * [onStep] — so a list that no longer draws a pair of chevrons is still arrangeable without a mouse.
 */
@Composable
internal fun DragGrip(
    label: String,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onStep: (Int) -> Unit,
    size: Dp = SettingsMetrics.CONTROL_HEIGHT,
    modifier: Modifier = Modifier,
) {
    val start = rememberUpdatedState(onDragStart)
    val move = rememberUpdatedState(onDrag)
    val end = rememberUpdatedState(onDragEnd)
    val cancel = rememberUpdatedState(onDragCancel)
    val step = rememberUpdatedState(onStep)
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val showFocus = focused && keyboard
    Box(
        modifier
            .size(size)
            .background(Color.Transparent, PropertyControlShape)
            .border(
                width = if (showFocus) 1.dp else 0.dp,
                color = if (showFocus) DesktopTheme.accent else Color.Transparent,
                shape = PropertyControlShape,
            )
            .hoverFill(PropertyControlShape)
            .focusable()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp, Key.DirectionLeft -> {
                        step.value(-1); true
                    }
                    Key.DirectionDown, Key.DirectionRight -> {
                        step.value(1); true
                    }
                    else -> false
                }
            }
            .semantics { contentDescription = "Drag to reorder $label" }
            .pointerInput(label) {
                detectDragGestures(
                    onDragStart = { start.value() },
                    onDrag = { change, amount ->
                        change.consume()
                        move.value(amount.y)
                    },
                    onDragEnd = { end.value() },
                    onDragCancel = { cancel.value() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.DRAG_HANDLE, DesktopTheme.inkSecondary)
        }
    }
}
