package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Text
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.text.style.TextAlign as ComposeTextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import java.awt.Cursor
import java.io.File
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
    val onResizeHeight: (heightPt: Double) -> Unit = {},
    val onBold: () -> Unit = {},
    val onItalic: () -> Unit = {},
    val onUnderline: () -> Unit = {},
    val onInkColor: (Int) -> Unit = {},
    val onHighlight: (Int?) -> Unit = {},
    val onAlign: (TextAlign) -> Unit = {},
    val onCommit: () -> Unit = {},
    val onDismissOutside: () -> Unit = {},
)

/**
 * The Text tool's **field, drawn on the page**: a real text box where the press landed, in the ink's own
 * colour and size, with no fill slab over the sheet (`DesktopTextPaintTest`).
 */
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
    val focus = remember { FocusRequester() }
    val leftPx = ((box.x.toFloat() * zoom + offsetX) * density).roundToInt()
    val topPx = ((box.y.toFloat() * zoom + offsetY) * density).roundToInt()
    val face = textFace(box.font)
    val measurer = rememberTextMeasurer()
    val composeAlign = when (box.align) {
        TextAlign.LEFT -> ComposeTextAlign.Start
        TextAlign.CENTER -> ComposeTextAlign.Center
        TextAlign.RIGHT -> ComposeTextAlign.End
        TextAlign.JUSTIFY -> ComposeTextAlign.Justify
    }
    val densityObj = LocalDensity.current
    val fontSizeSp = with(densityObj) { (box.size.toFloat() * zoom * density).toSp() }
    val lineHeightSp = with(densityObj) { (box.size.toFloat() * zoom * density * 1.3f * box.lineSpacing.toFloat()).toSp() }
    val style = TextStyle(
        color = Color(box.colour),
        fontSize = fontSizeSp,
        fontFamily = face.family,
        fontWeight = face.weight,
        fontStyle = face.style,
        textAlign = composeAlign,
        lineHeight = lineHeightSp,
    )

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

    val visual = rememberRichVisualTransformation(box, zoom, density, densityObj.fontScale)
    val scalePx = (zoom * density).coerceAtLeast(0.1f)
    val hasFrame = box.widthPt != null
    val padHPx = if (hasFrame) with(densityObj) { 5.dp.roundToPx() } else 0
    val padVPx = if (hasFrame) with(densityObj) { 3.dp.roundToPx() } else 0
    val widthMod = if (box.widthPt != null) Modifier.requiredWidth((box.widthPt.toFloat() * zoom).dp) else Modifier.wrapContentWidth(unbounded = true)
    val minHMod = box.minHeightPt?.let { Modifier.requiredHeightIn(min = (it.toFloat() * zoom).dp) } ?: Modifier
    val frameBorderMod = if (hasFrame) {
        Modifier
            .border(1.dp, DesktopTheme.accent.copy(alpha = 0.7f), DesktopTheme.controlShape)
            .padding(horizontal = 5.dp, vertical = 3.dp)
    } else {
        Modifier
    }

    Box(
        modifier
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
            .offset { IntOffset(leftPx - padHPx, topPx - padVPx) },
    ) {
        Box(frameBorderMod) {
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
                    modifier = Modifier.focusRequester(focus).then(widthMod).then(minHMod).onPreviewKeyEvent { handleTextShortcut(it, textUi) },
                )
            }
            TextBoxHandles(box, box.widthPt ?: box.width, scalePx, textUi, onDragCursor, onEdgeScroll)
        }
    }
}

@Composable
private fun rememberRichVisualTransformation(
    box: TextBoxDraft,
    zoom: Float,
    density: Float,
    fontScale: Float,
): VisualTransformation {
    val selTint = DesktopTheme.accent.copy(alpha = 0.38f)
    val hasHighlight = box.runs?.any { it.highlightColor != null } == true
    val selKey = if (hasHighlight) box.typing.selection else TextRange.Zero
    return remember(box.runs, box.text, box.listKind, box.font, box.size, box.colour, zoom, density, fontScale, selKey, selTint) {
        val runs = box.runs
        if (runs == null && box.listKind == TextListKind.NONE) {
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
            val withSelection = if (!selKey.collapsed && runs != null) {
                val minSel = minOf(selKey.start, selKey.end).coerceIn(0, box.text.length)
                val maxSel = maxOf(selKey.start, selKey.end).coerceIn(0, box.text.length)
                androidx.compose.ui.text.buildAnnotatedString {
                    append(base)
                    var offset = 0
                    for (run in runs) {
                        val rEnd = offset + run.text.length
                        val hl = run.highlightColor
                        if (hl != null && rEnd > minSel && offset < maxSel) {
                            val s = maxOf(offset, minSel)
                            val e = minOf(rEnd, maxSel)
                            if (e > s) {
                                addStyle(
                                    androidx.compose.ui.text.SpanStyle(
                                        background = selTint.compositeOver(Color(hl)),
                                    ),
                                    s,
                                    e,
                                )
                            }
                        }
                        offset = rEnd
                    }
                }
            } else {
                base
            }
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

@Composable
private fun BoxScope.TextBoxHandles(
    box: TextBoxDraft,
    widthPt: Double,
    scalePx: Float,
    textUi: TextBoxUi,
    onDragCursor: (Int?) -> Unit,
    onEdgeScroll: (winX: Float, winY: Float, dtMs: Float) -> Pair<Double, Double>,
) {
    val latestOnMoveBy by rememberUpdatedState(textUi.onMoveBy)
    val latestOnResizeWidth by rememberUpdatedState(textUi.onResizeWidth)
    val latestOnResizeLeft by rememberUpdatedState(textUi.onResizeFromLeft)
    val latestOnResizeHeight by rememberUpdatedState(textUi.onResizeHeight)
    val latestOnDragCursor by rememberUpdatedState(onDragCursor)
    val latestWidthPt by rememberUpdatedState(widthPt)
    val latestHeightPt by rememberUpdatedState(box.minHeightPt ?: (box.lines() * box.lineHeight))
    val latestScalePx by rememberUpdatedState(scalePx)
    val latestMaxW by rememberUpdatedState((box.pageW - box.x).coerceAtLeast(60.0))
    val latestMaxH by rememberUpdatedState((box.pageH - box.y).coerceAtLeast(box.lineHeight))
    var leftCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    TopMovePillHandle(
        box = box,
        scalePx = scalePx,
        onMoveBy = latestOnMoveBy,
        onDragCursor = latestOnDragCursor,
        onEdgeScroll = onEdgeScroll,
        modifier = Modifier.align(Alignment.TopStart).offset(x = 2.dp, y = (-12).dp),
    )

    // Left-edge resize pill
    Box(
        Modifier
            .align(Alignment.CenterStart)
            .offset(x = (-8).dp)
            .width(7.dp)
            .height(20.dp)
            .clip(DesktopTheme.controlShape)
            .background(Color.White)
            .border(1.5.dp, DesktopTheme.accent, DesktopTheme.controlShape)
            .onGloballyPositioned { leftCoords = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.W_RESIZE_CURSOR)))
            .pointerInput(box.tabKey, box.page) {
                var lastX = 0f
                detectDragGestures(
                    onDragStart = { start ->
                        latestOnDragCursor(Cursor.W_RESIZE_CURSOR)
                        lastX = leftCoords?.localToWindow(start)?.x ?: start.x
                    },
                    onDragEnd = { latestOnDragCursor(null) },
                    onDragCancel = { latestOnDragCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val curX = leftCoords?.localToWindow(change.position)?.x ?: change.position.x
                        latestOnResizeLeft(((curX - lastX) / latestScalePx).toDouble())
                        lastX = curX
                    },
                )
            },
    )

    EdgeResizeHandles(
        boxKey = box.tabKey to box.page,
        latestWidthPt = { latestWidthPt },
        latestHeightPt = { latestHeightPt },
        latestScalePx = { latestScalePx },
        latestMaxW = { latestMaxW },
        latestMaxH = { latestMaxH },
        onResizeWidth = { latestOnResizeWidth(it) },
        onResizeHeight = { latestOnResizeHeight(it) },
        onDragCursor = { latestOnDragCursor(it) },
    )
}

@Composable
private fun BoxScope.EdgeResizeHandles(
    boxKey: Pair<String, Int>,
    latestWidthPt: () -> Double,
    latestHeightPt: () -> Double,
    latestScalePx: () -> Float,
    latestMaxW: () -> Double,
    latestMaxH: () -> Double,
    onResizeWidth: (Double) -> Unit,
    onResizeHeight: (Double) -> Unit,
    onDragCursor: (Int?) -> Unit,
) {
    var rightCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var bottomCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // Right-edge word-wrap resize pill
    Box(
        Modifier
            .align(Alignment.CenterEnd)
            .offset(x = 8.dp)
            .width(7.dp)
            .height(20.dp)
            .clip(DesktopTheme.controlShape)
            .background(Color.White)
            .border(1.5.dp, DesktopTheme.accent, DesktopTheme.controlShape)
            .onGloballyPositioned { rightCoords = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
            .pointerInput(boxKey) {
                var lastX = 0f
                var liveW = latestWidthPt()
                detectDragGestures(
                    onDragStart = { start ->
                        onDragCursor(Cursor.E_RESIZE_CURSOR)
                        lastX = rightCoords?.localToWindow(start)?.x ?: start.x
                        liveW = latestWidthPt()
                    },
                    onDragEnd = { onDragCursor(null) },
                    onDragCancel = { onDragCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val curX = rightCoords?.localToWindow(change.position)?.x ?: change.position.x
                        liveW = (liveW + (curX - lastX) / latestScalePx()).coerceIn(60.0, latestMaxW())
                        lastX = curX
                        onResizeWidth(liveW)
                    },
                )
            },
    )

    // Bottom-edge height resize pill
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .offset(y = 6.dp)
            .width(20.dp)
            .height(7.dp)
            .clip(DesktopTheme.controlShape)
            .background(Color.White)
            .border(1.5.dp, DesktopTheme.accent, DesktopTheme.controlShape)
            .onGloballyPositioned { bottomCoords = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.S_RESIZE_CURSOR)))
            .pointerInput(boxKey) {
                var lastY = 0f
                var liveH = latestHeightPt()
                detectDragGestures(
                    onDragStart = { start ->
                        onDragCursor(Cursor.S_RESIZE_CURSOR)
                        lastY = bottomCoords?.localToWindow(start)?.y ?: start.y
                        liveH = latestHeightPt()
                    },
                    onDragEnd = { onDragCursor(null) },
                    onDragCancel = { onDragCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val curY = bottomCoords?.localToWindow(change.position)?.y ?: change.position.y
                        liveH = (liveH + (curY - lastY) / latestScalePx()).coerceIn(20.0, latestMaxH())
                        lastY = curY
                        onResizeHeight(liveH)
                    },
                )
            },
    )

    CornerResizeHandle(
        boxKey = boxKey,
        latestWidthPt = latestWidthPt,
        latestHeightPt = latestHeightPt,
        latestScalePx = latestScalePx,
        latestMaxW = latestMaxW,
        latestMaxH = latestMaxH,
        onResizeWidth = onResizeWidth,
        onResizeHeight = onResizeHeight,
        onDragCursor = onDragCursor,
    )
}

@Composable
private fun BoxScope.CornerResizeHandle(
    boxKey: Pair<String, Int>,
    latestWidthPt: () -> Double,
    latestHeightPt: () -> Double,
    latestScalePx: () -> Float,
    latestMaxW: () -> Double,
    latestMaxH: () -> Double,
    onResizeWidth: (Double) -> Unit,
    onResizeHeight: (Double) -> Unit,
    onDragCursor: (Int?) -> Unit,
) {
    var cornerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Bottom-right corner resize handle (width + height together)
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .offset(x = 7.dp, y = 6.dp)
            .size(10.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(1.5.dp, DesktopTheme.accent, CircleShape)
            .onGloballyPositioned { cornerCoords = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR)))
            .pointerInput(boxKey) {
                var lastPos = androidx.compose.ui.geometry.Offset.Zero
                var liveW = latestWidthPt()
                var liveH = latestHeightPt()
                detectDragGestures(
                    onDragStart = { start ->
                        onDragCursor(Cursor.SE_RESIZE_CURSOR)
                        lastPos = cornerCoords?.localToWindow(start) ?: start
                        liveW = latestWidthPt()
                        liveH = latestHeightPt()
                    },
                    onDragEnd = { onDragCursor(null) },
                    onDragCancel = { onDragCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = cornerCoords?.localToWindow(change.position) ?: change.position
                        val s = latestScalePx()
                        liveW = (liveW + (cur.x - lastPos.x) / s).coerceIn(60.0, latestMaxW())
                        liveH = (liveH + (cur.y - lastPos.y) / s).coerceIn(20.0, latestMaxH())
                        lastPos = cur
                        onResizeWidth(liveW)
                        onResizeHeight(liveH)
                    },
                )
            },
    )
}

@Composable
private fun TopMovePillHandle(
    box: TextBoxDraft,
    scalePx: Float,
    onMoveBy: (Double, Double) -> Unit,
    onDragCursor: (Int?) -> Unit,
    onEdgeScroll: (winX: Float, winY: Float, dtMs: Float) -> Pair<Double, Double>,
    modifier: Modifier = Modifier,
) {
    val latestScalePx by rememberUpdatedState(scalePx)
    val latestOnMoveBy by rememberUpdatedState(onMoveBy)
    val latestOnDragCursor by rememberUpdatedState(onDragCursor)
    val latestOnEdgeScroll by rememberUpdatedState(onEdgeScroll)
    var moveCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var pointerWin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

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

    Box(
        modifier
            .width(28.dp)
            .height(10.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.accent)
            .border(1.dp, Color.White, DesktopTheme.controlShape)
            .onGloballyPositioned { moveCoords = it }
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)))
            .pointerInput(box.tabKey, box.page) {
                var lastPos = androidx.compose.ui.geometry.Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        latestOnDragCursor(Cursor.MOVE_CURSOR)
                        lastPos = moveCoords?.localToWindow(start) ?: start
                        pointerWin = lastPos
                        latestOnEdgeScroll(lastPos.x, lastPos.y, 0f)
                        dragging = true
                    },
                    onDragEnd = { dragging = false; latestOnDragCursor(null) },
                    onDragCancel = { dragging = false; latestOnDragCursor(null) },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = moveCoords?.localToWindow(change.position) ?: change.position
                        pointerWin = cur
                        val s = latestScalePx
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
        key == "arial" -> systemFontFamily("arial.ttf", "arialbd.ttf", "ariali.ttf", "arialbi.ttf") ?: dejaVuSans
        key == "sans" || key == "sans-serif" || key == "dejavu sans" || key == "dejavusans" -> dejaVuSans
        key == "monospace" || key == "mono" || key == "dejavu sans mono" || key == "dejavusansmono" -> dejaVuSansMono
        key == "inter" -> DesktopTheme.inter
        key == "georgia" -> systemFontFamily("georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf") ?: FontFamily.Serif
        key == "times new roman" -> systemFontFamily("times.ttf", "timesbd.ttf", "timesi.ttf", "timesbi.ttf") ?: FontFamily.Serif
        key == "cambria" -> systemFontFamily("cambria.ttc", "cambriab.ttf", "cambriai.ttf", "cambriaz.ttf") ?: FontFamily.Serif
        key == "segoe ui" -> systemFontFamily("segoeui.ttf", "segoeuib.ttf", "segoeuii.ttf", "segoeuiz.ttf") ?: FontFamily.SansSerif
        key == "jetbrains mono" -> systemFontFamily("JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf", null, null)
            ?: systemFontFamily("consola.ttf", "consolab.ttf", "consolai.ttf", "consolaz.ttf")
            ?: FontFamily.Monospace
        else -> installedSystemFontFamily(key) ?: when {
            key.contains("mono") -> FontFamily.Monospace
            key.contains("serif") && !key.contains("sans") -> FontFamily.Serif
            else -> FontFamily.SansSerif
        }
    }
}

private val installedFontFilesByFamily: Map<String, List<File>> by lazy {
    val dirs = buildList {
        val winDir = System.getenv("WINDIR") ?: "C:\\Windows"
        add(File(winDir, "Fonts"))
        System.getenv("LOCALAPPDATA")?.let { add(File(it, "Microsoft\\Windows\\Fonts")) }
    }
    val map = HashMap<String, MutableList<File>>()
    for (dir in dirs) {
        if (!dir.isDirectory) continue
        val files = dir.listFiles { f ->
            f.isFile && (f.extension.equals("ttf", true) || f.extension.equals("otf", true))
        } ?: continue
        for (file in files) {
            val fam = runCatching {
                java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, file).family
            }.getOrNull()?.trim()?.lowercase() ?: continue
            if (fam.isNotEmpty()) map.getOrPut(fam) { ArrayList(4) }.add(file)
        }
    }
    map
}

private fun installedSystemFontFamily(familyLower: String): FontFamily? {
    val files = installedFontFilesByFamily[familyLower] ?: return null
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
    val winDir = System.getenv("WINDIR") ?: "C:\\Windows"
    val fontDir = File(winDir, "Fonts")
    val regFile = File(fontDir, regular).takeIf { it.isFile } ?: return null
    val fonts = mutableListOf(PlatformFont(regFile, FontWeight.Normal, FontStyle.Normal))
    bold?.let { File(fontDir, it).takeIf(File::isFile) }?.let { fonts += PlatformFont(it, FontWeight.Bold, FontStyle.Normal) }
    italic?.let { File(fontDir, it).takeIf(File::isFile) }?.let { fonts += PlatformFont(it, FontWeight.Normal, FontStyle.Italic) }
    boldItalic?.let { File(fontDir, it).takeIf(File::isFile) }?.let { fonts += PlatformFont(it, FontWeight.Bold, FontStyle.Italic) }
    return FontFamily(fonts)
}
