package com.mobixournal.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.MathAuthoring
import com.mobixournal.render.MathDiagnostic
import com.mobixournal.render.MathTokenKind
import kotlinx.coroutines.delay

private const val CARET_BLINK_MS = 500L

/** Clamps both ends of [selection] into `0..length` (handling negative lengths safely). */
internal fun clampMathSelection(selection: TextRange, length: Int): TextRange {
    val max = length.coerceAtLeast(0)
    return TextRange(selection.start.coerceIn(0, max), selection.end.coerceIn(0, max))
}

/** Returns normalized `(min, max)` selection indices when non-empty after clamping, else `null`. */
internal fun mathSelectionSpan(selection: TextRange, length: Int): Pair<Int, Int>? {
    val clamped = clampMathSelection(selection, length)
    val start = clamped.min
    val end = clamped.max
    return if (end > start) start to end else null
}

/**
 * Editable source view for Math Deck mode: preserves syntax highlighting and matching delimiter
 * cues while drawing a live blinking vertical caret, selection highlight, auto-scroll, and
 * tap-to-place cursor positioning without summoning the system IME.
 */
@Composable
internal fun MathDeckSourceText(
    value: TextFieldValue,
    placeholder: String,
    visual: VisualTransformation,
    showCursor: Boolean,
    cursorColor: Color,
    selectionColor: Color,
    textColor: Color,
    placeholderColor: Color,
    onSelectionChange: (TextRange) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var cursorVisible by remember { mutableStateOf(true) }
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scrollState = rememberScrollState()

    LaunchedEffect(showCursor, value.text, value.selection) {
        if (!showCursor) {
            cursorVisible = false
            return@LaunchedEffect
        }
        cursorVisible = true
        while (true) {
            delay(CARET_BLINK_MS)
            cursorVisible = !cursorVisible
        }
    }

    val clamped = clampMathSelection(value.selection, value.text.length)
    val displayText = rememberMathDeckDisplayText(value.text, placeholder, visual, clamped, selectionColor)

    LaunchedEffect(clamped.end, layoutResult, value.text) {
        val layout = layoutResult ?: return@LaunchedEffect
        if (value.text.isEmpty()) {
            scrollState.scrollTo(0)
            return@LaunchedEffect
        }
        val offset = clamped.end.coerceIn(0, value.text.length)
        val rect = layout.getCursorRect(offset)
        val targetBottom = rect.bottom.toInt()
        val targetTop = rect.top.toInt()
        val viewport = scrollState.maxValue
        if (viewport <= 0) return@LaunchedEffect
        when {
            targetTop < scrollState.value -> scrollState.scrollTo(targetTop.coerceIn(0, viewport))
            targetBottom > scrollState.value -> {
                val desired = (targetBottom - rect.height.toInt() * 2).coerceIn(0, viewport)
                if (desired > scrollState.value) scrollState.scrollTo(desired)
            }
        }
    }

    Box(modifier = modifier.fillMaxWidth().verticalScroll(scrollState)) {
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = if (value.text.isEmpty()) placeholderColor else textColor,
            onTextLayout = { layoutResult = it },
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(value.text) {
                    detectTapGestures { pos ->
                        onTap()
                        if (value.text.isNotEmpty()) {
                            val tapped = layoutResult
                                ?.getOffsetForPosition(pos)
                                ?.coerceIn(0, value.text.length)
                            if (tapped != null) onSelectionChange(TextRange(tapped))
                        }
                    }
                }
                .drawMathCaret(
                    visible = showCursor && cursorVisible,
                    isEmpty = value.text.isEmpty(),
                    offset = clamped.end.coerceIn(0, value.text.length),
                    layoutResult = layoutResult,
                    cursorColor = cursorColor,
                ),
        )
    }
}

@Composable
private fun rememberMathDeckDisplayText(
    source: String,
    placeholder: String,
    visual: VisualTransformation,
    clamped: TextRange,
    selectionColor: Color,
): AnnotatedString = remember(source, placeholder, visual, clamped, selectionColor) {
    if (source.isEmpty()) {
        AnnotatedString(placeholder)
    } else {
        val highlighted = visual.filter(AnnotatedString(source)).text
        val span = mathSelectionSpan(clamped, source.length)
        if (span == null) {
            highlighted
        } else {
            buildAnnotatedString {
                append(highlighted)
                addStyle(SpanStyle(background = selectionColor), span.first, span.second)
            }
        }
    }
}

private fun Modifier.drawMathCaret(
    visible: Boolean,
    isEmpty: Boolean,
    offset: Int,
    layoutResult: TextLayoutResult?,
    cursorColor: Color,
): Modifier = drawWithContent {
    drawContent()
    if (!visible) return@drawWithContent
    val strokePx = 2.dp.toPx()
    val halfPx = strokePx / 2f
    if (isEmpty) {
        val bottom = (layoutResult?.getLineBottom(0) ?: size.height).coerceAtLeast(strokePx)
        drawLine(cursorColor, Offset(halfPx, 0f), Offset(halfPx, bottom), strokeWidth = strokePx)
    } else {
        val layout = layoutResult ?: return@drawWithContent
        val rect = layout.getCursorRect(offset)
        val maxX = (size.width - halfPx).coerceAtLeast(halfPx)
        val x = rect.left.coerceIn(halfPx, maxX)
        drawLine(cursorColor, Offset(x, rect.top), Offset(x, rect.bottom), strokeWidth = strokePx)
    }
}

internal class AndroidMathHighlightVisual(
    private val flavor: MathFlavor,
    private val cursor: Int,
    private val diagnostics: List<MathDiagnostic>,
    private val cmdColor: Color,
    private val delimColor: Color,
    private val errColor: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val built = buildAnnotatedString {
            append(src)
            for (span in MathAuthoring.tokenizeHighlight(src, flavor)) {
                val c = when (span.kind) {
                    MathTokenKind.COMMAND -> cmdColor
                    MathTokenKind.DELIMITER -> delimColor
                    MathTokenKind.SCRIPT -> Color(0xFFD97706)
                    MathTokenKind.NUMBER -> Color(0xFF0D9488)
                    MathTokenKind.TEXT -> Color(0xFF16A34A)
                }
                addStyle(SpanStyle(color = c), span.start, span.end.coerceAtMost(src.length))
            }
            MathAuthoring.matchingDelimiterPair(src, cursor, flavor)?.let { (a, b) ->
                if (a in src.indices) {
                    addStyle(SpanStyle(background = cmdColor.copy(alpha = 0.22f), fontWeight = FontWeight.Bold), a, a + 1)
                }
                if (b in src.indices) {
                    addStyle(SpanStyle(background = cmdColor.copy(alpha = 0.22f), fontWeight = FontWeight.Bold), b, b + 1)
                }
            }
            for (d in diagnostics) {
                val s = d.start.coerceIn(0, src.length)
                val e = d.end.coerceIn(s, src.length)
                if (e > s) addStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = errColor), s, e)
            }
        }
        return TransformedText(built, OffsetMapping.Identity)
    }
}
