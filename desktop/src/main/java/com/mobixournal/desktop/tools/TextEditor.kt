package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.platform.Font as PlatformFont
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign as ComposeTextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import com.mobixournal.render.RichTextLayout
import java.awt.Cursor
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The Text tool as the canvas receives it: the box being typed, the press that opens one, and what the
 * field hands back.
 */
data class TextBoxUi(
    val box: TextBoxDraft? = null,
    val onPress: ((x: Double, y: Double, pageW: Double, pageH: Double) -> Unit)? = null,
    val onChange: (TextFieldValue) -> Unit = {},
    val onMoveBy: (dxPt: Double, dyPt: Double) -> Unit = { _, _ -> },
    val onResizeWidth: (widthPt: Double) -> Unit = {},
    val onResizeFromLeft: (dxPt: Double) -> Unit = {},
    val onResizeFromTop: (dyPt: Double) -> Unit = {},
    val onResizeHeight: (heightPt: Double) -> Unit = {},
    val onBold: () -> Unit = {},
    val onItalic: () -> Unit = {},
    val onUnderline: () -> Unit = {},
    val onInkColor: (Int) -> Unit = {},
    val onHighlight: (Int?) -> Unit = {},
    val onAlign: (TextAlign) -> Unit = {},
    val onCommit: () -> Unit = {},
    val onDismissOutside: () -> Unit = {},
    val focusTick: Int = 0,
)

/**
 * The Text tool's **field, drawn on the page**: a real text box where the press landed, in the ink's own
 * colour and size, with no fill slab over the sheet (`DesktopTextPaintTest`).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TextBoxHost(
    box: TextBoxDraft?,
    zoom: Float,
    density: Float,
    offsetX: Float,
    offsetY: Float,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    textUi: TextBoxUi = TextBoxUi(),
    onDragCursor: (Int?) -> Unit = {},
    onEdgeScroll: (winX: Float, winY: Float, dtMs: Float) -> Pair<Double, Double> = { _, _, _ -> 0.0 to 0.0 },
) {
    if (box == null) return
    val barrier = pointerBarrier()
    val focus = remember { FocusRequester() }
    val leftPx = ((box.x.toFloat() * zoom + offsetX) * density).roundToInt()
    val topPx = ((box.y.toFloat() * zoom + offsetY) * density).roundToInt()
    val face = textFace(box.font)
    val measurer = rememberTextMeasurer()
    val densityObj = LocalDensity.current
    val style = rememberTextBoxStyle(box, face, zoom, density)

    LaunchedEffect(box.tabKey, box.page, box.editing, box.pressX, box.pressY) {
        runCatching { focus.requestFocus() }
        val editing = box.editing ?: return@LaunchedEffect
        val anchor = box.caretAnchorPx(zoom, density)
        val layout = runCatching {
            measurer.measure(AnnotatedString(editing.plainText), style = style)
        }.getOrNull() ?: return@LaunchedEffect
        val offset = layout.getOffsetForPosition(anchor)
        if (box.typing.selection.start != offset || box.typing.selection.end != offset) {
            onChange(box.typing.copy(selection = TextRange(offset)))
        }
    }

    var fieldFocused by remember { mutableStateOf(false) }
    var borderMoveActive by remember { mutableStateOf(false) }
    LaunchedEffect(textUi.focusTick) {
        if (textUi.focusTick > 0) runCatching { focus.requestFocus() }
    }

    val visual = rememberRichVisualTransformation(box, zoom, density, densityObj.fontScale, showUnfocusedSelection = !fieldFocused)
    val scalePx = (zoom * density).coerceAtLeast(0.1f)
    val hasFrame = box.widthPt != null
    val padDp = if (hasFrame) (TEXT_FRAME_PAD_PT * zoom).toFloat().coerceAtLeast(0f).dp else 0.dp
    val padPx = if (hasFrame) with(densityObj) { padDp.roundToPx() } else 0
    val widthMod = if (box.widthPt != null) Modifier.requiredWidth((box.widthPt.toFloat() * zoom).coerceAtLeast(1f).dp) else Modifier.wrapContentWidth(unbounded = true)
    val minHMod = Modifier.requiredHeightIn(min = textFrameMinHeight(box, zoom).dp)
    val frameBorderMod = if (hasFrame) textFrameModifier(borderMoveActive, padDp) else Modifier

    Box(
        modifier
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
            .offset { IntOffset(leftPx - padPx, topPx - padPx) },
    ) {
        Box(frameBorderMod.then(barrier)) {
            val selectionColors = remember(DesktopTheme.accent) {
                TextSelectionColors(
                    handleColor = DesktopTheme.accent,
                    backgroundColor = DesktopTheme.accent.copy(alpha = 0.32f),
                )
            }
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                BasicTextField(
                    value = box.typing,
                    onValueChange = onChange,
                    textStyle = style,
                    cursorBrush = SolidColor(DesktopTheme.accent),
                    visualTransformation = visual,
                    modifier = Modifier
                        .focusRequester(focus)
                        .onFocusChanged { fieldFocused = it.isFocused }
                        .then(widthMod)
                        .then(minHMod)
                        .onPreviewKeyEvent { handleTextShortcut(it, textUi) },
                )
            }
        }
        // The handles and draggable perimeter strips sit on the outer edge of the frame. The matched box
        // keeps their measured size out of the frame's own layout, so the border stays its true width.
        Box(Modifier.matchParentSize()) {
            TextBoxHandles(box, box.widthPt ?: box.width, scalePx, textUi, hasFrame, padDp, { borderMoveActive = it }, onDragCursor, onEdgeScroll)
        }
    }
}

@Composable
private fun rememberTextBoxStyle(box: TextBoxDraft, face: TextFace, zoom: Float, density: Float): TextStyle {
    val composeAlign = when (box.align) {
        TextAlign.LEFT -> ComposeTextAlign.Start
        TextAlign.CENTER -> ComposeTextAlign.Center
        TextAlign.RIGHT -> ComposeTextAlign.End
        TextAlign.JUSTIFY -> ComposeTextAlign.Justify
    }
    val densityObj = LocalDensity.current
    val fontSizeSp = with(densityObj) { (box.size.toFloat() * zoom * density).toSp() }
    val lineHeightSp = if (box.lineSpacing == 1.0) {
        TextUnit.Unspecified
    } else {
        with(densityObj) {
            (box.size.toFloat() * zoom * density * RichTextLayout.naturalLineHeightRatio(box.font).toFloat() * box.lineSpacing.toFloat()).toSp()
        }
    }
    return TextStyle(
        color = Color(box.colour),
        fontSize = fontSizeSp,
        fontFamily = face.family,
        fontWeight = face.weight,
        fontStyle = face.style,
        textAlign = composeAlign,
        lineHeight = lineHeightSp,
        lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Top, trim = LineHeightStyle.Trim.None),
    )
}

@Composable
private fun rememberRichVisualTransformation(
    box: TextBoxDraft,
    zoom: Float,
    density: Float,
    fontScale: Float,
    showUnfocusedSelection: Boolean = false,
): VisualTransformation {
    val selTint = DesktopTheme.accent.copy(alpha = 0.38f)
    val unfocusedTint = DesktopTheme.accent.copy(alpha = 0.22f)
    val hasHighlight = box.runs?.any { it.highlightColor != null } == true
    val selKey = if (hasHighlight || showUnfocusedSelection) box.typing.selection else TextRange.Zero
    return remember(box.runs, box.text, box.listKind, box.font, box.size, box.colour, zoom, density, fontScale, selKey, selTint, unfocusedTint, showUnfocusedSelection) {
        val runs = box.runs
        val needsUnfocused = showUnfocusedSelection && !selKey.collapsed
        if (runs == null && box.listKind == TextListKind.NONE && !needsUnfocused) {
            VisualTransformation.None
        } else {
            val base = if (runs != null) {
                DesktopRichText.toAnnotatedString(
                    runs = runs,
                    fallbackText = box.text,
                    defaultFont = box.font,
                    defaultSize = box.size,
                    defaultColor = box.colour,
                    scaleForToSp = zoom * density,
                    useToSp = true,
                    density = density,
                    fontScale = fontScale,
                )
            } else {
                AnnotatedString(box.text)
            }
            val withSelection = applySelectionOverlay(base, runs, box.text.length, selKey, selTint, unfocusedTint, needsUnfocused)
            val (finalAnnotated, mapping) = DesktopRichText.toListVisualAnnotatedString(
                annotated = withSelection,
                rawText = box.text,
                listKind = box.listKind,
                defaultSize = box.size,
                defaultColor = box.colour,
                scaleForToSp = zoom * density,
                useToSp = true,
                density = density,
                fontScale = fontScale,
            )
            VisualTransformation { TransformedText(finalAnnotated, mapping) }
        }
    }
}

private fun applySelectionOverlay(
    base: AnnotatedString,
    runs: List<com.mobixournal.format.model.TextRun>?,
    textLength: Int,
    selKey: TextRange,
    selTint: Color,
    unfocusedTint: Color,
    showUnfocused: Boolean,
): AnnotatedString {
    if (selKey.collapsed) return base
    val minSel = minOf(selKey.start, selKey.end).coerceIn(0, textLength)
    val maxSel = maxOf(selKey.start, selKey.end).coerceIn(0, textLength)
    if (maxSel <= minSel) return base
    return androidx.compose.ui.text.buildAnnotatedString {
        append(base)
        if (showUnfocused) {
            addStyle(androidx.compose.ui.text.SpanStyle(background = unfocusedTint), minSel, maxSel)
        }
        if (runs != null) {
            val tint = if (showUnfocused) unfocusedTint else selTint
            var offset = 0
            for (run in runs) {
                val rEnd = offset + run.text.length
                val hl = run.highlightColor
                if (hl != null && rEnd > minSel && offset < maxSel) {
                    val s = maxOf(offset, minSel)
                    val e = minOf(rEnd, maxSel)
                    if (e > s) {
                        addStyle(androidx.compose.ui.text.SpanStyle(background = tint.compositeOver(Color(hl))), s, e)
                    }
                }
                offset = rEnd
            }
        }
    }
}

private val HANDLE_HIT = 18.dp
private val HANDLE_BORDER = Color.White.copy(alpha = 0.9f)
private const val TEXT_FRAME_PAD_PT = 8.0
private const val TEXT_FRAME_MIN_HEIGHT_PT = 24.0
private val BORDER_MOVE_BAND = 10.dp
private val BORDER_MOVE_OUTSET = 4.dp
private val BORDER_MOVE_BAND_UNFRAMED = 8.dp
private val BORDER_MOVE_OUTSET_UNFRAMED = 6.dp

private fun textFrameModifier(emphasized: Boolean, padDp: Dp): Modifier = Modifier
    .border(1.dp, DesktopTheme.accent.copy(alpha = if (emphasized) 1f else 0.78f), DesktopTheme.controlShape)
    .background(Color.White.copy(alpha = 0.03f), DesktopTheme.controlShape)
    .padding(padDp)

private fun textFrameMinHeight(box: TextBoxDraft, zoom: Float): Float =
    (maxOf(box.minHeightPt ?: 0.0, box.lineHeight, TEXT_FRAME_MIN_HEIGHT_PT) * zoom).toFloat().coerceAtLeast(1f)

@Composable
private fun BoxScope.TextBoxHandles(
    box: TextBoxDraft,
    widthPt: Double,
    scalePx: Float,
    textUi: TextBoxUi,
    hasFrame: Boolean,
    padDp: Dp,
    onBorderMoveActive: (Boolean) -> Unit,
    onDragCursor: (Int?) -> Unit,
    onEdgeScroll: (winX: Float, winY: Float, dtMs: Float) -> Pair<Double, Double>,
) {
    val latestOnMoveBy by rememberUpdatedState(textUi.onMoveBy)
    val latestOnResizeWidth by rememberUpdatedState(textUi.onResizeWidth)
    val latestOnResizeLeft by rememberUpdatedState(textUi.onResizeFromLeft)
    val latestOnResizeTop by rememberUpdatedState(textUi.onResizeFromTop)
    val latestOnResizeHeight by rememberUpdatedState(textUi.onResizeHeight)
    val latestOnDragCursor by rememberUpdatedState(onDragCursor)
    val latestWidthPt by rememberUpdatedState(widthPt)
    val latestHeightPt by rememberUpdatedState(box.minHeightPt ?: (box.lines() * box.lineHeight))
    val latestScalePx by rememberUpdatedState(scalePx)
    val latestMaxW by rememberUpdatedState((box.pageW - box.x).coerceAtLeast(60.0))
    val latestMaxH by rememberUpdatedState((box.pageH - box.y).coerceAtLeast(24.0))
    val key = box.tabKey to box.page
    var liveW by remember(box.tabKey, box.page) { mutableStateOf(0.0) }
    var liveH by remember(box.tabKey, box.page) { mutableStateOf(0.0) }
    val beginLive = { liveW = latestWidthPt; liveH = latestHeightPt }
    val scale = { latestScalePx }
    val cursor: (Int?) -> Unit = { latestOnDragCursor(it) }
    val resizeRight: (Double) -> Unit = { dx ->
        liveW = (liveW + dx).coerceIn(60.0, latestMaxW)
        latestOnResizeWidth(liveW)
    }
    val resizeBottom: (Double) -> Unit = { dy ->
        liveH = (liveH + dy).coerceIn(24.0, latestMaxH)
        latestOnResizeHeight(liveH)
    }

    // Perimeter drag strips sit below the resize grips in z-order so corners and edge resize handles win.
    BorderMoveStrips(
        box = box,
        hasFrame = hasFrame,
        padDp = padDp,
        scalePx = scalePx,
        onMoveBy = latestOnMoveBy,
        onDragCursor = latestOnDragCursor,
        onEdgeScroll = onEdgeScroll,
        onActiveChange = onBorderMoveActive,
    )

    ResizeGrip(Modifier.align(Alignment.TopStart).offset(x = (-9).dp, y = (-9).dp),
        key, Cursor.NW_RESIZE_CURSOR, scale, cursor, beginLive,
        { dx, dy -> latestOnResizeLeft(dx); latestOnResizeTop(dy) }) { CornerMark() }
    ResizeGrip(Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-9).dp),
        key, Cursor.NE_RESIZE_CURSOR, scale, cursor, beginLive,
        { dx, dy -> resizeRight(dx); latestOnResizeTop(dy) }) { CornerMark() }
    ResizeGrip(Modifier.align(Alignment.BottomStart).offset(x = (-9).dp, y = 9.dp),
        key, Cursor.SW_RESIZE_CURSOR, scale, cursor, beginLive,
        { dx, dy -> latestOnResizeLeft(dx); resizeBottom(dy) }) { CornerMark() }
    ResizeGrip(Modifier.align(Alignment.BottomEnd).offset(x = 9.dp, y = 9.dp),
        key, Cursor.SE_RESIZE_CURSOR, scale, cursor, beginLive,
        { dx, dy -> resizeRight(dx); resizeBottom(dy) }) { CornerMark() }
    ResizeGrip(Modifier.align(Alignment.CenterStart).offset(x = (-9).dp),
        key, Cursor.W_RESIZE_CURSOR, scale, cursor, beginLive,
        { dx, _ -> latestOnResizeLeft(dx) }) { EdgeMark(horizontal = false) }
    ResizeGrip(Modifier.align(Alignment.CenterEnd).offset(x = 9.dp),
        key, Cursor.E_RESIZE_CURSOR, scale, cursor, beginLive,
        { dx, _ -> resizeRight(dx) }) { EdgeMark(horizontal = false) }
    ResizeGrip(Modifier.align(Alignment.BottomCenter).offset(y = 9.dp),
        key, Cursor.S_RESIZE_CURSOR, scale, cursor, beginLive,
        { _, dy -> resizeBottom(dy) }) { EdgeMark(horizontal = true) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ResizeGrip(
    modifier: Modifier,
    key: Any,
    cursor: Int,
    scalePx: () -> Float,
    onDragCursor: (Int?) -> Unit,
    onStart: () -> Unit,
    onDelta: (Double, Double) -> Unit,
    content: @Composable () -> Unit,
) {
    val latestScale by rememberUpdatedState(scalePx)
    val latestCursor by rememberUpdatedState(onDragCursor)
    val latestStart by rememberUpdatedState(onStart)
    val latestDelta by rememberUpdatedState(onDelta)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val barrier = pointerBarrier()
    Box(
        modifier
            .then(barrier)
            .size(HANDLE_HIT)
            .onGloballyPositioned { coords = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor)))
            .onPointerEvent(PointerEventType.Press) { latestCursor(cursor) }
            .onPointerEvent(PointerEventType.Release) { latestCursor(null) }
            .pointerInput(key) {
                var last = Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        latestCursor(cursor)
                        last = coords?.localToWindow(start) ?: start
                        latestStart()
                    },
                    onDragEnd = { latestCursor(null) },
                    onDragCancel = { latestCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = coords?.localToWindow(change.position) ?: change.position
                        val s = latestScale().coerceAtLeast(0.001f)
                        latestDelta(((cur.x - last.x) / s).toDouble(), ((cur.y - last.y) / s).toDouble())
                        last = cur
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun CornerMark() {
    val shape = DesktopTheme.controlShape
    Box(
        Modifier
            .size(10.dp)
            .background(DesktopTheme.accent, shape)
            .border(1.dp, HANDLE_BORDER, shape),
    )
}

@Composable
private fun EdgeMark(horizontal: Boolean) {
    val shape = DesktopTheme.controlShape
    Box(
        Modifier
            .size(width = if (horizontal) 14.dp else 5.dp, height = if (horizontal) 5.dp else 14.dp)
            .background(DesktopTheme.accent, shape)
            .border(0.75.dp, HANDLE_BORDER, shape),
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BoxScope.BorderMoveStrips(
    box: TextBoxDraft,
    hasFrame: Boolean,
    padDp: Dp,
    scalePx: Float,
    onMoveBy: (Double, Double) -> Unit,
    onDragCursor: (Int?) -> Unit,
    onEdgeScroll: (winX: Float, winY: Float, dtMs: Float) -> Pair<Double, Double>,
    onActiveChange: (Boolean) -> Unit,
) {
    val latestOnMoveBy by rememberUpdatedState(onMoveBy)
    val latestOnEdgeScroll by rememberUpdatedState(onEdgeScroll)
    val latestOnActiveChange by rememberUpdatedState(onActiveChange)
    var dragging by remember { mutableStateOf(false) }
    var hoveredCount by remember { mutableStateOf(0) }
    var pointerWin by remember { mutableStateOf(Offset.Zero) }
    val key = box.tabKey to box.page
    val outset = if (hasFrame) BORDER_MOVE_OUTSET else BORDER_MOVE_OUTSET_UNFRAMED
    val band = if (hasFrame) outset + minOf(BORDER_MOVE_BAND - BORDER_MOVE_OUTSET, padDp) else BORDER_MOVE_BAND_UNFRAMED

    LaunchedEffect(dragging, hoveredCount) {
        latestOnActiveChange(dragging || hoveredCount > 0)
    }

    LaunchedEffect(box.tabKey, box.page, dragging) {
        if (!dragging) return@LaunchedEffect
        var prevNanos = 0L
        while (dragging) {
            withFrameNanos { now ->
                val dtMs = if (prevNanos == 0L) 16f else ((now - prevNanos) / 1_000_000f).coerceIn(1f, 50f)
                prevNanos = now
                val (dxPt, dyPt) = latestOnEdgeScroll(pointerWin.x, pointerWin.y, dtMs)
                if (dxPt != 0.0 || dyPt != 0.0) latestOnMoveBy(dxPt, dyPt)
            }
        }
    }

    val onHover: (Boolean) -> Unit = { entering ->
        hoveredCount = (hoveredCount + if (entering) 1 else -1).coerceAtLeast(0)
    }
    val onDragState: (Boolean) -> Unit = { dragging = it }
    val onPointerWin: (Offset) -> Unit = { pointerWin = it }

    val strips = listOf(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(band).offset(y = -outset).semantics { contentDescription = "Move text box" },
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(band).offset(y = outset),
        Modifier.align(Alignment.CenterStart).fillMaxHeight().width(band).offset(x = -outset),
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(band).offset(x = outset),
    )
    for (stripMod in strips) {
        BorderMoveStrip(stripMod, key, scalePx, onMoveBy, onDragCursor, onEdgeScroll, onHover, onDragState, onPointerWin)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BorderMoveStrip(
    modifier: Modifier,
    key: Any,
    scalePx: Float,
    onMoveBy: (Double, Double) -> Unit,
    onDragCursor: (Int?) -> Unit,
    onEdgeScroll: (winX: Float, winY: Float, dtMs: Float) -> Pair<Double, Double>,
    onHover: (Boolean) -> Unit,
    onDragState: (Boolean) -> Unit,
    onPointerWin: (Offset) -> Unit,
) {
    val latestScalePx by rememberUpdatedState(scalePx)
    val latestOnMoveBy by rememberUpdatedState(onMoveBy)
    val latestOnDragCursor by rememberUpdatedState(onDragCursor)
    val latestOnEdgeScroll by rememberUpdatedState(onEdgeScroll)
    val latestOnHover by rememberUpdatedState(onHover)
    val latestOnDragState by rememberUpdatedState(onDragState)
    val latestOnPointerWin by rememberUpdatedState(onPointerWin)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val barrier = pointerBarrier()

    Box(
        modifier
            .then(barrier)
            .onGloballyPositioned { coords = it }
            .onPointerEvent(PointerEventType.Enter) { latestOnHover(true) }
            .onPointerEvent(PointerEventType.Exit) { latestOnHover(false) }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)))
            .onPointerEvent(PointerEventType.Press) { latestOnDragCursor(Cursor.MOVE_CURSOR) }
            .onPointerEvent(PointerEventType.Release) { latestOnDragCursor(null) }
            .pointerInput(key) {
                var lastPos = Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        latestOnDragCursor(Cursor.MOVE_CURSOR)
                        lastPos = coords?.localToWindow(start) ?: start
                        latestOnPointerWin(lastPos)
                        latestOnEdgeScroll(lastPos.x, lastPos.y, 0f)
                        latestOnDragState(true)
                    },
                    onDragEnd = { latestOnDragState(false); latestOnDragCursor(null) },
                    onDragCancel = { latestOnDragState(false); latestOnDragCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = coords?.localToWindow(change.position) ?: change.position
                        latestOnPointerWin(cur)
                        val s = latestScalePx.coerceAtLeast(0.001f)
                        latestOnMoveBy(((cur.x - lastPos.x) / s).toDouble(), ((cur.y - lastPos.y) / s).toDouble())
                        lastPos = cur
                    },
                )
            },
    )
}

private fun handleTextShortcut(ev: androidx.compose.ui.input.key.KeyEvent, textUi: TextBoxUi): Boolean {
    if (ev.type != KeyEventType.KeyDown || !ev.isCtrlPressed) return false
    return when (ev.key) {
        Key.B -> { textUi.onBold(); true }
        Key.I -> { textUi.onItalic(); true }
        Key.U -> { textUi.onUnderline(); true }
        Key.L -> { textUi.onAlign(TextAlign.LEFT); true }
        Key.E -> { textUi.onAlign(TextAlign.CENTER); true }
        Key.R -> { textUi.onAlign(TextAlign.RIGHT); true }
        Key.J -> { textUi.onAlign(TextAlign.JUSTIFY); true }
        else -> false
    }
}

internal data class TextFace(
    val family: FontFamily,
    val weight: FontWeight,
    val style: FontStyle,
)

internal fun textFace(font: String): TextFace {
    val description = FontDescription.parse(font)
    return TextFace(
        family = textFontFamily(description.family),
        weight = if (description.bold) FontWeight.Bold else FontWeight.Normal,
        style = if (description.italic) FontStyle.Italic else FontStyle.Normal,
    )
}

private val dejaVuSans: FontFamily by lazy {
    FontFamily(
        PlatformFont("fonts/DejaVuSans.ttf", FontWeight.Normal, FontStyle.Normal),
        PlatformFont("fonts/DejaVuSans-Bold.ttf", FontWeight.Bold, FontStyle.Normal),
        PlatformFont("fonts/DejaVuSans-Oblique.ttf", FontWeight.Normal, FontStyle.Italic),
        PlatformFont("fonts/DejaVuSans-BoldOblique.ttf", FontWeight.Bold, FontStyle.Italic),
    )
}

private val dejaVuSansMono: FontFamily by lazy {
    FontFamily(
        PlatformFont("fonts/DejaVuSansMono.ttf", FontWeight.Normal, FontStyle.Normal),
    )
}

private val loadedSystemFonts = ConcurrentHashMap<String, FontFamily>()

internal fun textFontFamily(family: String): FontFamily = loadedSystemFonts.getOrPut(family.lowercase()) {
    val key = family.trim().lowercase()
    when {
        key == "arial" -> systemFontFamily("arial.ttf", "arialbd.ttf", "ariali.ttf", "arialbi.ttf") ?: DesktopFontFiles.liberationSans
        key == "liberation sans" || key == "liberationsans" -> DesktopFontFiles.liberationSans
        key == "sans" || key == "sans-serif" || key == "dejavu sans" || key == "dejavusans" -> dejaVuSans
        key == "monospace" || key == "mono" || key == "dejavu sans mono" || key == "dejavusansmono" -> dejaVuSansMono
        key == "inter" -> DesktopTheme.inter
        key == "serif" || key == "liberation serif" || key == "liberationserif" -> DesktopFontFiles.liberationSerif
        key == "georgia" -> systemFontFamily("georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf") ?: DesktopFontFiles.liberationSerif
        key == "times new roman" || key == "times" -> systemFontFamily("times.ttf", "timesbd.ttf", "timesi.ttf", "timesbi.ttf") ?: DesktopFontFiles.liberationSerif
        key == "cambria" -> systemFontFamily("cambria.ttc", "cambriab.ttf", "cambriai.ttf", "cambriaz.ttf") ?: DesktopFontFiles.liberationSerif
        key == "segoe ui" || key == "calibri" -> systemFontFamily("segoeui.ttf", "segoeuib.ttf", "segoeuii.ttf", "segoeuiz.ttf") ?: DesktopFontFiles.liberationSans
        key == "courier new" || key == "courier" -> systemFontFamily("cour.ttf", "courbd.ttf", "couri.ttf", "courbi.ttf") ?: DesktopFontFiles.liberationMono
        key == "liberation mono" || key == "liberationmono" -> DesktopFontFiles.liberationMono
        key == "jetbrains mono" -> systemFontFamily("JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf", null, null)
            ?: systemFontFamily("consola.ttf", "consolab.ttf", "consolai.ttf", "consolaz.ttf")
            ?: DesktopFontFiles.liberationMono
        else -> installedSystemFontFamily(key) ?: DesktopFontFiles.bundledFallbackFamily(key)
    }
}

private fun installedSystemFontFamily(familyLower: String): FontFamily? {
    val files = DesktopFontFiles.installedByFamily[familyLower] ?: return null
    val fonts = files.mapNotNull { file ->
        val name = file.nameWithoutExtension.lowercase()
        val bold = name.endsWith("bd") || name.endsWith("b") || "bold" in name
        val italic = name.endsWith("i") || name.endsWith("bi") || "italic" in name || "oblique" in name
        val weight = if (bold) FontWeight.Bold else FontWeight.Normal
        val style = if (italic) FontStyle.Italic else FontStyle.Normal
        runCatching { PlatformFont(file, weight, style) }.getOrNull()
    }
    return if (fonts.isNotEmpty()) FontFamily(fonts) else null
}

private fun systemFontFamily(regular: String, bold: String?, italic: String?, boldItalic: String?): FontFamily? {
    val regFile = DesktopFontFiles.systemFontFile(regular) ?: return null
    val fonts = mutableListOf(PlatformFont(regFile, FontWeight.Normal, FontStyle.Normal))
    bold?.let(DesktopFontFiles::systemFontFile)?.let { fonts += PlatformFont(it, FontWeight.Bold, FontStyle.Normal) }
    italic?.let(DesktopFontFiles::systemFontFile)?.let { fonts += PlatformFont(it, FontWeight.Normal, FontStyle.Italic) }
    boldItalic?.let(DesktopFontFiles::systemFontFile)?.let { fonts += PlatformFont(it, FontWeight.Bold, FontStyle.Italic) }
    return FontFamily(fonts)
}
