package com.mobixournal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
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
import com.mobixournal.render.setInlineTextOverlayActive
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

internal val INLINE_TEXT_FAMILIES = listOf(
    "Arial",
    "Sans",
    "DejaVu Sans",
    "Inter",
    "Serif",
    "Times New Roman",
    "Georgia",
    "Cambria",
    "Monospace",
    "Courier New",
    "Segoe UI",
)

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

/** Commit [state] into the session's owning pane and close [EditorUiState.inlineTextSession]. */
internal fun commitAndCloseInlineText(
    ui: EditorUiState,
    @Suppress("UNUSED_PARAMETER") pane: PaneState,
    session: InlineTextSession,
    state: InlineTextBoxState,
) {
    val targetPane = ui.pane(session.paneIndex)
    val surface = targetPane.surface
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

/** Commit (or discard if no Compose state is mounted) the active inline text session for [paneIndex]. */
internal fun commitActiveInlineText(ui: EditorUiState, paneIndex: Int? = null) {
    val session = ui.inlineTextSession ?: return
    if (paneIndex != null && session.paneIndex != paneIndex) return
    val state = ui.activeInlineTextState
    val targetPane = ui.pane(session.paneIndex)
    if (state != null) {
        commitAndCloseInlineText(ui, targetPane, session, state)
    } else {
        targetPane.surface?.setHiddenTextElement(null)
        ui.inlineTextSession = null
        ui.activeInlineTextState = null
    }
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
        surface.setInlineTextOverlayActive(true)
        onDispose {
            surface.setInlineTextOverlayActive(false)
            surface.setHiddenTextElement(null)
            if (ui.activeInlineTextState === state) ui.activeInlineTextState = null
            if (ui.inlineTextSession?.id == session.id) ui.inlineTextSession = null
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

    // Recompute page transform whenever scroll/zoom/layout updates (separate keys avoid sum cancellation).
    val transform: PageTransform = remember(
        session.id,
        pane.scrollY,
        pane.scrollX,
        pane.zoom,
        pane.selectionLiveTick,
        canvasSizePx,
    ) {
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

    val visibleBottomPx = if (imeBottomPx > 0 && canvasSizePx.height > 0) {
        val barReservePx = with(density) { 76.dp.toPx() }
        (canvasSizePx.height - imeBottomPx - barReservePx).coerceAtLeast(80f)
    } else {
        Float.MAX_VALUE
    }

    InlineTextBoxFrame(
        session = session,
        state = state,
        surface = surface,
        transform = transform,
        boxLeftPx = boxLeftPx,
        boxTopPx = boxTopPx,
        visibleBottomPx = visibleBottomPx,
        focusRequester = focusRequester,
    )
}

private const val INLINE_FRAME_PAD_PT = 8.0
private const val INLINE_MIN_HEIGHT_PT = 24.0

@Composable
private fun InlineTextBoxFrame(
    session: InlineTextSession,
    state: InlineTextBoxState,
    surface: com.mobixournal.render.DrawingSurfaceView,
    transform: PageTransform,
    boxLeftPx: Float,
    boxTopPx: Float,
    visibleBottomPx: Float,
    focusRequester: FocusRequester,
) {
    val density = LocalDensity.current
    val framePadPx = (INLINE_FRAME_PAD_PT * transform.scale).roundToInt().coerceAtLeast(0)
    val framePad = with(density) { framePadPx.toDp() }
    val boxWidthPx = (state.widthPt * transform.scale).toFloat().coerceAtLeast(1f)
    val boxWidthDp = with(density) { boxWidthPx.toDp() }
    val minHeightPt = maxOf(state.baseSize * 1.4, state.minHeightPt, INLINE_MIN_HEIGHT_PT)
    val minHeightDp = with(density) { (minHeightPt * transform.scale).toFloat().coerceAtLeast(1f).toDp() }
    var measuredSizePx by remember(session.id) { mutableStateOf(IntSize.Zero) }
    var textLayoutResult by remember(session.id) { mutableStateOf<TextLayoutResult?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val selectionColors = remember(accent) {
        TextSelectionColors(handleColor = accent, backgroundColor = accent.copy(alpha = 0.42f))
    }
    val visualTransformation = rememberInlineVisualTransformation(state, transform.scale, density)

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
                    textStyle = inlineBoxTextStyle(state, transform.scale, density),
                    cursorBrush = SolidColor(accent),
                    visualTransformation = visualTransformation,
                    onTextLayout = { textLayoutResult = it },
                    modifier = Modifier
                        .requiredWidth(boxWidthDp)
                        .defaultMinSize(minHeight = minHeightDp)
                        .focusRequester(focusRequester)
                        .inlineTextSelectionGestures(
                            sessionId = session.id,
                            state = state,
                            focusRequester = focusRequester,
                            keyboard = keyboard,
                            haptic = haptic,
                            layoutProvider = { textLayoutResult },
                        ),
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
            visibleBottomPx = visibleBottomPx,
        )
        InlineTextSelectionHandles(
            sessionId = session.id,
            state = state,
            layout = textLayoutResult,
            framePadPx = framePadPx,
            accent = accent,
        )
    }
}

private fun inlineBoxTextStyle(
    state: InlineTextBoxState,
    scale: Float,
    density: androidx.compose.ui.unit.Density,
): TextStyle {
    val fd = FontDescription.parse(state.baseFont)
    val ratio = com.mobixournal.render.RichTextLayout.naturalLineHeightRatio(state.baseFont)
    val lineH = if (state.lineSpacing == 1.0) {
        TextUnit.Unspecified
    } else {
        AndroidRichText.scaledSp(state.baseSize * ratio * state.lineSpacing, scale, density)
    }
    return TextStyle(
        color = Color(state.baseColor),
        fontFamily = AndroidRichText.fontFamilyOf(fd.family),
        fontWeight = if (fd.bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (fd.italic) FontStyle.Italic else FontStyle.Normal,
        fontSize = AndroidRichText.scaledSp(state.baseSize, scale, density),
        lineHeight = lineH,
        textAlign = AndroidRichText.composeAlign(state.align),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Top,
            trim = LineHeightStyle.Trim.None,
        ),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
}

@Composable
private fun rememberInlineVisualTransformation(
    state: InlineTextBoxState,
    scale: Float,
    density: androidx.compose.ui.unit.Density,
) = remember(
    state.runs,
    state.baseFont,
    state.baseSize,
    state.baseColor,
    state.listKind,
    scale,
    density,
) {
    AndroidRichText.richVisualTransformation(
        runs = state.runs,
        baseFont = state.baseFont,
        baseSizePt = state.baseSize,
        baseColorArgb = state.baseColor,
        listKind = state.listKind,
        scale = scale,
        density = density,
    )
}
