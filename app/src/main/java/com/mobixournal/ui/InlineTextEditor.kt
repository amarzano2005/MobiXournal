package com.mobixournal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.ElementId
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextElement
import com.mobixournal.format.model.TextListKind
import com.mobixournal.format.model.TextRun
import com.mobixournal.render.ElementBounds
import com.mobixournal.render.PageTransform
import com.mobixournal.render.clearSelection
import com.mobixournal.render.commitInlineText
import com.mobixournal.render.pageTransform
import com.mobixournal.render.panForTextBox
import com.mobixournal.render.setHiddenTextElement
import kotlin.math.max
import kotlin.math.roundToInt

/** Active inline text-editing session hosted directly over the canvas. */
class InlineTextSession(
    val id: Long,
    val pageIndex: Int,
    val existing: TextElement?,
    val openedFromSelect: Boolean,
    val initialXPt: Double,
    val initialYPt: Double,
    val paneIndex: Int = 0,
)

internal val INLINE_TEXT_FAMILIES = listOf("Sans", "Serif", "Monospace")

/** Mutable Compose state for an active [InlineTextSession]. */
internal class InlineTextBoxState(
    session: InlineTextSession,
    defaults: TextDefaults,
) {
    private val existing = session.existing
    private val initialFd = existing?.let { FontDescription.parse(it.font) }

    var xPt by mutableStateOf(existing?.x ?: session.initialXPt)
    var yPt by mutableStateOf(existing?.y ?: session.initialYPt)
    var widthPt by mutableStateOf(
        existing?.widthPt
            ?: existing?.let { max(260.0, ElementBounds.of(it).width + 24.0) }
            ?: 260.0,
    )
    var minHeightPt by mutableStateOf(0.0)
    var baseFont by mutableStateOf(
        existing?.font ?: FontDescription(defaults.family, defaults.bold, defaults.italic).compose(),
    )
    var baseSize by mutableStateOf(existing?.size ?: defaults.size)
    var baseColor by mutableStateOf(existing?.color ?: defaults.color)
    var align by mutableStateOf(existing?.align ?: TextAlign.LEFT)
    var lineSpacing by mutableStateOf(existing?.lineSpacing ?: 1.15)
    var listKind by mutableStateOf(existing?.listKind ?: TextListKind.NONE)
    var runs by mutableStateOf(
        existing?.runs ?: existing?.content?.takeIf { it.isNotEmpty() }?.let {
            listOf(
                TextRun(
                    text = it,
                    bold = initialFd?.bold ?: false,
                    italic = initialFd?.italic ?: false,
                ),
            )
        } ?: emptyList(),
    )

    private val initText = existing?.content ?: ""
    var textFieldValue by mutableStateOf(
        TextFieldValue(text = initText, selection = TextRange(initText.length)),
    )
    var typingStyle by mutableStateOf(
        AndroidRichText.activeRunStyle(
            runs = runs,
            selectionStart = initText.length,
            selectionEnd = initText.length,
            baseFont = baseFont,
            baseSize = baseSize,
            baseColor = baseColor,
        ),
    )

    fun activeStyle(): AndroidRichText.ResolvedRunStyle {
        val sel = textFieldValue.selection
        return if (sel.collapsed) {
            typingStyle
        } else {
            AndroidRichText.activeRunStyle(
                runs = runs,
                selectionStart = sel.start,
                selectionEnd = sel.end,
                baseFont = baseFont,
                baseSize = baseSize,
                baseColor = baseColor,
            )
        }
    }

    fun onValueChange(next: TextFieldValue) {
        val oldText = textFieldValue.text
        if (next.text != oldText) {
            runs = AndroidRichText.syncRunsWithTextChange(
                oldRuns = runs,
                oldText = oldText,
                newText = next.text,
                baseFont = baseFont,
                typingStyle = typingStyle,
            )
        } else if (next.selection != textFieldValue.selection && next.selection.collapsed) {
            typingStyle = AndroidRichText.activeRunStyle(
                runs = runs,
                selectionStart = next.selection.start,
                selectionEnd = next.selection.end,
                baseFont = baseFont,
                baseSize = baseSize,
                baseColor = baseColor,
            )
        }
        textFieldValue = next
    }

    private fun applyOrUpdateTyping(
        updateTyping: (AndroidRichText.ResolvedRunStyle) -> AndroidRichText.ResolvedRunStyle,
        updateRun: (TextRun) -> TextRun,
    ) {
        val sel = textFieldValue.selection
        val nextTyping = updateTyping(activeStyle())
        typingStyle = nextTyping
        if (!sel.collapsed) {
            runs = AndroidRichText.applyStyle(
                runs = runs,
                plainText = textFieldValue.text,
                selStart = sel.start,
                selEnd = sel.end,
                baseFont = baseFont,
                transform = updateRun,
            )
        }
    }

    fun toggleBold() {
        val target = !activeStyle().bold
        applyOrUpdateTyping({ it.copy(bold = target) }, { it.copy(bold = target) })
    }

    fun toggleItalic() {
        val target = !activeStyle().italic
        applyOrUpdateTyping({ it.copy(italic = target) }, { it.copy(italic = target) })
    }

    fun toggleUnderline() {
        val target = !activeStyle().underline
        applyOrUpdateTyping({ it.copy(underline = target) }, { it.copy(underline = target) })
    }

    fun toggleStrikethrough() {
        val target = !activeStyle().strikethrough
        applyOrUpdateTyping({ it.copy(strikethrough = target) }, { it.copy(strikethrough = target) })
    }

    fun setFontFamily(family: String) {
        val fd = FontDescription.parse(baseFont)
        if (textFieldValue.text.isEmpty() || textFieldValue.selection.collapsed) {
            baseFont = FontDescription(family, fd.bold, fd.italic).compose()
        }
        applyOrUpdateTyping({ it.copy(font = family) }, { it.copy(font = family) })
    }

    fun cycleFontFamily() {
        val cur = activeStyle().font
        val idx = INLINE_TEXT_FAMILIES.indexOfFirst { it.equals(cur, ignoreCase = true) }
        setFontFamily(INLINE_TEXT_FAMILIES[(idx + 1) % INLINE_TEXT_FAMILIES.size])
    }

    fun stepSize(deltaPt: Double) {
        val nextSize = (activeStyle().size + deltaPt).coerceIn(TEXT_SIZE_MIN.toDouble(), TEXT_SIZE_MAX.toDouble())
        if (textFieldValue.text.isEmpty()) baseSize = nextSize
        applyOrUpdateTyping({ it.copy(size = nextSize) }, { it.copy(size = nextSize) })
    }

    fun setInkColor(colorArgb: Int) {
        if (textFieldValue.text.isEmpty()) baseColor = colorArgb
        applyOrUpdateTyping({ it.copy(color = colorArgb) }, { it.copy(color = colorArgb) })
    }

    fun setHighlightColor(highlightArgb: Int?) {
        applyOrUpdateTyping({ it.copy(highlightColor = highlightArgb) }, { it.copy(highlightColor = highlightArgb) })
    }

    fun toggleHighlight(highlightArgb: Int) {
        val nextHighlight = if (activeStyle().highlightColor != null) null else highlightArgb
        setHighlightColor(nextHighlight)
    }

    fun toggleBulletedList() {
        listKind = if (listKind == TextListKind.BULLET) TextListKind.NONE else TextListKind.BULLET
    }

    fun cycleAlign() {
        val values = TextAlign.entries
        align = values[(align.ordinal + 1) % values.size]
    }

    fun toTextElement(): TextElement? {
        val text = textFieldValue.text
        if (text.isBlank()) return null
        val effectiveRuns = runs.takeIf { it.isNotEmpty() }
        val base = TextElement(
            font = baseFont,
            size = baseSize,
            x = xPt,
            y = yPt,
            color = baseColor,
            content = text,
            widthPt = widthPt,
            runs = effectiveRuns,
            align = align,
            lineSpacing = lineSpacing,
            listKind = listKind,
            id = existing?.id,
            extraAttrs = existing?.extraAttrs ?: emptyMap(),
            unknown = existing?.unknown ?: emptyMap(),
        )
        return if (base.id != null) base else ElementId.withId(base) as TextElement
    }

    fun updateDefaults(defaults: TextDefaults) {
        val fd = FontDescription.parse(baseFont)
        defaults.family = typingStyle.font.ifBlank { fd.family }
        defaults.bold = typingStyle.bold
        defaults.italic = typingStyle.italic
        defaults.size = typingStyle.size
        defaults.color = typingStyle.color
    }
}

/** Commit [state] into [pane] and close the active [EditorUiState.inlineTextSession]. */
internal fun commitAndCloseInlineText(
    ui: EditorUiState,
    pane: PaneState,
    session: InlineTextSession,
    state: InlineTextBoxState,
) {
    val surface = pane.surface
    val edited = state.toTextElement()
    if (session.existing == null && edited != null) {
        state.updateDefaults(ui.textDefaults)
    }
    surface?.setHiddenTextElement(null)
    surface?.commitInlineText(session.pageIndex, session.existing, edited)
    if (session.openedFromSelect) {
        surface?.clearSelection()
    }
    ui.inlineTextSession = null
    ui.activeInlineTextState = null
}

/**
 * On-canvas inline rich-text editor overlay rendered inside `PaneViewport` so it tracks page zoom
 * and scroll 1:1 and supports direct touch drag/wrap handles.
 */
@Composable
internal fun BoxScope.InlineTextBoxOverlay(
    ui: EditorUiState,
    pane: PaneState,
    canvasSizePx: IntSize,
    imeBottomPx: Int,
) {
    val session = ui.inlineTextSession ?: return
    val surface = pane.surface ?: return
    val state = remember(session.id) {
        InlineTextBoxState(session, ui.textDefaults).also { ui.activeInlineTextState = it }
    }
    val density = LocalDensity.current
    val focusRequester = remember(session.id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    DisposableEffect(session.id, surface) {
        surface.setHiddenTextElement(session.existing)
        onDispose {
            surface.setHiddenTextElement(null)
            if (ui.activeInlineTextState === state) ui.activeInlineTextState = null
        }
    }

    LaunchedEffect(session.id) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    // Pan the canvas so the box stays visible above the IME + floating formatting bar.
    LaunchedEffect(session.id, imeBottomPx, canvasSizePx.height) {
        if (imeBottomPx > 0 && canvasSizePx.height > 0) {
            val barReservePx = with(density) { 76.dp.toPx() }
            val visibleBottom = (canvasSizePx.height - imeBottomPx - barReservePx).coerceAtLeast(80f)
            val estLines = max(1, state.textFieldValue.text.count { it == '\n' } + 1)
            val estHeightPt = estLines * state.baseSize * state.lineSpacing + 16.0
            surface.panForTextBox(session.pageIndex, state.yPt, estHeightPt, visibleBottom)
        }
    }

    // Recompute page transform whenever scroll/zoom/layout updates.
    val tick = pane.scrollY + pane.scrollX + pane.zoom + pane.selectionLiveTick
    val transform: PageTransform = remember(session.id, tick) {
        surface.pageTransform(session.pageIndex)
    } ?: return

    val boxLeftPx = transform.toViewX(state.xPt)
    val boxTopPx = transform.toViewY(state.yPt)
    val commitClose = { commitAndCloseInlineText(ui, pane, session, state) }

    BackHandler { commitClose() }

    // Outside-tap backdrop commits and closes cleanly (and clears selection when opened from Select).
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(session.id) {
                detectTapGestures { commitClose() }
            },
    )

    InlineTextBoxFrame(
        session = session,
        state = state,
        surface = surface,
        transform = transform,
        boxLeftPx = boxLeftPx,
        boxTopPx = boxTopPx,
        focusRequester = focusRequester,
    )
}

@Composable
private fun InlineTextBoxFrame(
    session: InlineTextSession,
    state: InlineTextBoxState,
    surface: com.mobixournal.render.DrawingSurfaceView,
    transform: PageTransform,
    boxLeftPx: Float,
    boxTopPx: Float,
    focusRequester: FocusRequester,
) {
    val density = LocalDensity.current
    val framePad = 8.dp
    val framePadPx = with(density) { framePad.roundToPx() }
    val boxWidthPx = (state.widthPt * transform.scale).toFloat().coerceAtLeast(with(density) { 72.dp.toPx() })
    val boxWidthDp = with(density) { boxWidthPx.toDp() }
    val minHeightDp = with(density) {
        max(state.baseSize * 1.4, state.minHeightPt).toFloat().let { (it * transform.scale).toDp() }
    }.coerceAtLeast(28.dp)
    var measuredSizePx by remember(session.id) { mutableStateOf(IntSize.Zero) }
    val accent = MaterialTheme.colorScheme.primary
    val selectionColors = remember(accent) {
        TextSelectionColors(handleColor = accent, backgroundColor = accent.copy(alpha = 0.42f))
    }
    val visualTransformation = remember(
        state.runs,
        state.baseFont,
        state.baseSize,
        state.baseColor,
        state.listKind,
        transform.scale,
        density,
    ) {
        AndroidRichText.richVisualTransformation(
            runs = state.runs,
            baseFont = state.baseFont,
            baseSizePt = state.baseSize,
            baseColorArgb = state.baseColor,
            listKind = state.listKind,
            scale = transform.scale,
            density = density,
        )
    }

    Box(
        modifier = Modifier
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
            .offset { IntOffset(boxLeftPx.roundToInt() - framePadPx, boxTopPx.roundToInt() - framePadPx) },
    ) {
        Box(
            modifier = Modifier
                .onSizeChanged { measuredSizePx = it }
                .border(1.dp, accent.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(4.dp))
                .padding(framePad),
        ) {
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                BasicTextField(
                    value = state.textFieldValue,
                    onValueChange = { state.onValueChange(it) },
                    textStyle = TextStyle(
                        color = Color(state.baseColor),
                        fontFamily = AndroidRichText.fontFamilyOf(FontDescription.parse(state.baseFont).family),
                        fontSize = AndroidRichText.scaledSp(state.baseSize, transform.scale, density),
                        lineHeight = AndroidRichText.scaledSp(state.baseSize * state.lineSpacing, transform.scale, density),
                        textAlign = AndroidRichText.composeAlign(state.align),
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    cursorBrush = SolidColor(accent),
                    visualTransformation = visualTransformation,
                    modifier = Modifier
                        .requiredWidth(boxWidthDp)
                        .defaultMinSize(minHeight = minHeightDp)
                        .focusRequester(focusRequester),
                )
            }
        }
        InlineTextHandles(
            sessionId = session.id,
            state = state,
            surface = surface,
            transform = transform,
            boxWidthPx = measuredSizePx.width.takeIf { it > 0 }?.toFloat() ?: (boxWidthPx + framePadPx * 2f),
            boxHeightPx = measuredSizePx.height.takeIf { it > 0 }?.toFloat()
                ?: (with(density) { minHeightDp.toPx() } + framePadPx * 2f),
            accent = accent,
        )
    }
}

@Composable
private fun InlineTextHandles(
    sessionId: Long,
    state: InlineTextBoxState,
    surface: com.mobixournal.render.DrawingSurfaceView,
    transform: PageTransform,
    boxWidthPx: Float,
    boxHeightPx: Float,
    accent: Color,
) {
    val density = LocalDensity.current
    val hitPx = with(density) { 18.dp.toPx() }
    val halfHit = hitPx / 2f

    fun curScale(): Float = surface.pageTransform(transform.pageIndex)?.scale ?: transform.scale

    fun resizeLeft(dxPx: Float) {
        val dxPt = dxPx / curScale()
        val rightPt = state.xPt + state.widthPt
        val newX = (state.xPt + dxPt).coerceIn(0.0, (rightPt - 60.0).coerceAtLeast(0.0))
        state.widthPt = (rightPt - newX).coerceAtLeast(60.0)
        state.xPt = newX
    }

    fun resizeRight(dxPx: Float) {
        val maxW = (transform.pageWidthPt - state.xPt).coerceAtLeast(60.0)
        state.widthPt = (state.widthPt + dxPx / curScale()).coerceIn(60.0, maxW)
    }

    fun resizeTop(dyPx: Float) {
        val dyPt = dyPx / curScale()
        val baseH = max(state.baseSize * 1.4, state.minHeightPt)
        val bottomPt = state.yPt + baseH
        val newY = (state.yPt + dyPt).coerceIn(0.0, (bottomPt - 24.0).coerceAtLeast(0.0))
        state.minHeightPt = (bottomPt - newY).coerceAtLeast(24.0)
        state.yPt = newY
    }

    fun resizeBottom(dyPx: Float) {
        val curH = max(state.baseSize * 1.4, state.minHeightPt)
        val maxH = (transform.pageHeightPt - state.yPt).coerceAtLeast(24.0)
        state.minHeightPt = (curH + dyPx / curScale()).coerceIn(24.0, maxH)
    }

    // 4 diagonal corner squares directly on the border
    CornerHandle(sessionId, -halfHit, -halfHit, accent) { dx, dy -> resizeLeft(dx); resizeTop(dy) }
    CornerHandle(sessionId, boxWidthPx - halfHit, -halfHit, accent) { dx, dy -> resizeRight(dx); resizeTop(dy) }
    CornerHandle(sessionId, -halfHit, boxHeightPx - halfHit, accent) { dx, dy -> resizeLeft(dx); resizeBottom(dy) }
    CornerHandle(sessionId, boxWidthPx - halfHit, boxHeightPx - halfHit, accent) { dx, dy -> resizeRight(dx); resizeBottom(dy) }

    // 4 edge pills directly on the border: top moves box, left/right/bottom resize
    EdgePillHandle(sessionId, boxWidthPx / 2f - halfHit, -halfHit, horizontal = true, accent = accent) { dx, dy ->
        val s = curScale()
        state.xPt = (state.xPt + dx / s).coerceIn(0.0, (transform.pageWidthPt - 40.0).coerceAtLeast(0.0))
        state.yPt = (state.yPt + dy / s).coerceIn(0.0, (transform.pageHeightPt - 20.0).coerceAtLeast(0.0))
    }
    EdgePillHandle(sessionId, -halfHit, boxHeightPx / 2f - halfHit, horizontal = false, accent = accent) { dx, _ -> resizeLeft(dx) }
    EdgePillHandle(sessionId, boxWidthPx - halfHit, boxHeightPx / 2f - halfHit, horizontal = false, accent = accent) { dx, _ -> resizeRight(dx) }
    EdgePillHandle(sessionId, boxWidthPx / 2f - halfHit, boxHeightPx - halfHit, horizontal = true, accent = accent) { _, dy -> resizeBottom(dy) }
}

@Composable
private fun CornerHandle(
    sessionId: Long,
    xPx: Float,
    yPx: Float,
    accent: Color,
    onDrag: (Float, Float) -> Unit,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .size(18.dp)
            .onGloballyPositioned { coords = it }
            .pointerInput(sessionId) {
                var lastWin = Offset.Zero
                detectDragGestures(
                    onDragStart = { start -> lastWin = coords?.localToWindow(start) ?: start },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = coords?.localToWindow(change.position) ?: change.position
                        onDrag(cur.x - lastWin.x, cur.y - lastWin.y)
                        lastWin = cur
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(accent, RoundedCornerShape(2.5.dp))
                .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(2.5.dp)),
        )
    }
}

@Composable
private fun EdgePillHandle(
    sessionId: Long,
    xPx: Float,
    yPx: Float,
    horizontal: Boolean,
    accent: Color,
    onDrag: (Float, Float) -> Unit,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .size(18.dp)
            .onGloballyPositioned { coords = it }
            .pointerInput(sessionId) {
                var lastWin = Offset.Zero
                detectDragGestures(
                    onDragStart = { start -> lastWin = coords?.localToWindow(start) ?: start },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = coords?.localToWindow(change.position) ?: change.position
                        onDrag(cur.x - lastWin.x, cur.y - lastWin.y)
                        lastWin = cur
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = if (horizontal) 14.dp else 5.dp, height = if (horizontal) 5.dp else 14.dp)
                .background(accent, CircleShape)
                .border(0.75.dp, Color.White.copy(alpha = 0.9f), CircleShape),
        )
    }
}
