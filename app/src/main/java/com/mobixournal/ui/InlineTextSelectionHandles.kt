package com.mobixournal.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders and drives two distinct, non-overlapping selection handles (start and end) whenever
 * [InlineTextBoxState.textFieldValue] has a non-collapsed selection.
 */
@Composable
internal fun InlineTextSelectionHandles(
    sessionId: Long,
    state: InlineTextBoxState,
    layout: TextLayoutResult?,
    framePadPx: Int,
    accent: Color,
) {
    val text = state.textFieldValue.text
    val sel = state.textFieldValue.selection
    if (layout == null || text.isEmpty() || sel.collapsed) return

    val selMin = sel.min.coerceIn(0, text.length - 1)
    val selMax = sel.max.coerceIn(selMin + 1, text.length)
    val maxTransformed = layout.layoutInput.text.length
    val tStart = AndroidRichText.originalToTransformedOffset(state.listKind, text, selMin)
        .coerceIn(0, maxTransformed)
    val tEnd = AndroidRichText.originalToTransformedOffset(state.listKind, text, selMax)
        .coerceIn(0, maxTransformed)
    val startRect = layout.getCursorRect(tStart)
    val endRect = layout.getCursorRect(tEnd)

    SelectionTeardropHandle(
        sessionId = sessionId,
        isStart = true,
        tipXPx = framePadPx + startRect.left,
        tipYPx = framePadPx + startRect.bottom,
        caretCenter = Offset(startRect.left, (startRect.top + startRect.bottom) * 0.5f),
        fixedAnchor = selMax,
        state = state,
        layout = layout,
        accent = accent,
    )
    SelectionTeardropHandle(
        sessionId = sessionId,
        isStart = false,
        tipXPx = framePadPx + endRect.right,
        tipYPx = framePadPx + endRect.bottom,
        caretCenter = Offset(endRect.right, (endRect.top + endRect.bottom) * 0.5f),
        fixedAnchor = selMin,
        state = state,
        layout = layout,
        accent = accent,
    )
}

@Composable
private fun SelectionTeardropHandle(
    sessionId: Long,
    isStart: Boolean,
    tipXPx: Float,
    tipYPx: Float,
    caretCenter: Offset,
    fixedAnchor: Int,
    state: InlineTextBoxState,
    layout: TextLayoutResult,
    accent: Color,
) {
    val density = LocalDensity.current
    val hitSize = 36.dp
    val hitPx = with(density) { hitSize.toPx() }
    val shape = if (isStart) {
        RoundedCornerShape(topStartPercent = 50, topEndPercent = 8, bottomStartPercent = 50, bottomEndPercent = 50)
    } else {
        RoundedCornerShape(topStartPercent = 8, topEndPercent = 50, bottomStartPercent = 50, bottomEndPercent = 50)
    }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentAnchor by rememberUpdatedState(fixedAnchor)
    val currentCaretCenter by rememberUpdatedState(caretCenter)
    val currentLayout by rememberUpdatedState(layout)

    Box(
        modifier = Modifier
            .offset {
                val x = if (isStart) tipXPx - hitPx else tipXPx
                IntOffset(x.roundToInt(), tipYPx.roundToInt())
            }
            .size(hitSize)
            .onGloballyPositioned { coords = it }
            .pointerInput(sessionId, isStart) {
                var lastWin = Offset.Zero
                var trackedTip = Offset.Zero
                var anchor = 0
                var wasBefore = isStart
                detectDragGestures(
                    onDragStart = { start ->
                        lastWin = coords?.localToWindow(start) ?: start
                        trackedTip = currentCaretCenter
                        anchor = currentAnchor
                        wasBefore = isStart
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val curWin = coords?.localToWindow(change.position) ?: change.position
                        trackedTip += (curWin - lastWin)
                        lastWin = curWin
                        val text = state.textFieldValue.text
                        if (text.isEmpty()) return@detectDragGestures
                        val tOff = currentLayout.getOffsetForPosition(trackedTip)
                        val raw = AndroidRichText.transformedToOriginalOffset(state.listKind, text, tOff)
                        val adjusted = if (raw == anchor) {
                            if (wasBefore) (anchor - 1).coerceAtLeast(0) else (anchor + 1).coerceAtMost(text.length)
                        } else {
                            wasBefore = raw < anchor
                            raw
                        }
                        if (adjusted != anchor) {
                            val newRange = TextRange(min(adjusted, anchor), max(adjusted, anchor))
                            state.onValueChange(state.textFieldValue.copy(selection = newRange))
                        }
                    },
                )
            },
        contentAlignment = if (isStart) Alignment.TopEnd else Alignment.TopStart,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .background(accent, shape)
                .border(1.25.dp, Color.White.copy(alpha = 0.92f), shape),
        )
    }
}

/**
 * Handles single-tap cursor placement, double-tap word selection, and long-press word+drag
 * selection on [PointerEventPass.Initial] so Compose's internal single-cursor handle popup
 * never conflicts with our two-handle selection overlay.
 */
internal fun Modifier.inlineTextSelectionGestures(
    sessionId: Long,
    state: InlineTextBoxState,
    focusRequester: FocusRequester,
    keyboard: SoftwareKeyboardController?,
    haptic: HapticFeedback,
    layoutProvider: () -> TextLayoutResult?,
): Modifier = pointerInput(sessionId) {
    var lastTapUpMs = 0L
    var lastTapUpPos = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val downPos = down.position
        var moved = false
        var lastPos = downPos

        fun offsetAt(pos: Offset): Int {
            val layout = layoutProvider() ?: return state.textFieldValue.text.length
            val tOff = layout.getOffsetForPosition(pos)
            return AndroidRichText.transformedToOriginalOffset(
                state.listKind,
                state.textFieldValue.text,
                tOff,
            )
        }

        val releasedBeforeLongPress = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val active = event.changes.firstOrNull { it.id == down.id }
                if (active != null) {
                    lastPos = active.position
                    if ((lastPos - downPos).getDistance() > viewConfiguration.touchSlop) moved = true
                }
                if (event.changes.all { !it.pressed }) {
                    if (!moved) event.changes.forEach { it.consume() }
                    return@withTimeoutOrNull true
                }
            }
            false
        } ?: false

        if (releasedBeforeLongPress) {
            if (!moved) {
                val upMs = SystemClock.uptimeMillis()
                val isDoubleTap = upMs - lastTapUpMs <= viewConfiguration.doubleTapTimeoutMillis &&
                    (lastPos - lastTapUpPos).getDistance() <= viewConfiguration.touchSlop * 2f
                focusRequester.requestFocus()
                keyboard?.show()
                val text = state.textFieldValue.text
                if (isDoubleTap) {
                    lastTapUpMs = 0L
                    if (text.isNotEmpty()) {
                        val range = AndroidRichText.wordRangeAt(text, offsetAt(lastPos))
                        state.onValueChange(state.textFieldValue.copy(selection = range))
                    }
                } else {
                    lastTapUpMs = upMs
                    lastTapUpPos = lastPos
                    val off = offsetAt(lastPos)
                    state.onValueChange(state.textFieldValue.copy(selection = TextRange(off)))
                }
            }
            return@awaitEachGesture
        }

        if (moved) return@awaitEachGesture

        // Long-press: select word and extend while dragging until release.
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        focusRequester.requestFocus()
        keyboard?.show()
        val text = state.textFieldValue.text
        if (text.isEmpty()) return@awaitEachGesture
        val initialRange = AndroidRichText.wordRangeAt(text, offsetAt(lastPos))
        state.onValueChange(state.textFieldValue.copy(selection = initialRange))
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val active = event.changes.firstOrNull { it.id == down.id }
            if (active != null) {
                active.consume()
                val curOff = offsetAt(active.position)
                val nextRange = when {
                    curOff < initialRange.start -> TextRange(curOff, initialRange.end)
                    curOff > initialRange.end -> TextRange(initialRange.start, curOff)
                    else -> initialRange
                }
                if (nextRange != state.textFieldValue.selection && !nextRange.collapsed) {
                    state.onValueChange(state.textFieldValue.copy(selection = nextRange))
                }
            }
            if (event.changes.all { !it.pressed }) break
        }
    }
}
