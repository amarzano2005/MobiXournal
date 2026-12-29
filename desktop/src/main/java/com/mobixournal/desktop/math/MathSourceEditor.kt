package com.mobixournal.desktop.math

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.DesktopFontFiles
import com.mobixournal.render.MathAuthoring
import com.mobixournal.render.MathCompletion
import com.mobixournal.render.MathDiagnostic
import com.mobixournal.render.MathDiagnosticSeverity
import com.mobixournal.render.MathTokenKind
import com.mobixournal.render.applyMathQuickFix
import com.mobixournal.format.model.MathFlavor

/**
 * Vertically scrollable LaTeX/Typst source editor with syntax highlighting, matching bracket
 * highlights, bracket auto-pairing, Tab-stop slot jumping, contextual autocomplete popup,
 * and clickable diagnostic quick-fixes.
 */
@Composable
internal fun MathSourceEditor(
    value: TextFieldValue,
    flavor: MathFlavor,
    diagnostics: List<MathDiagnostic>,
    height: Dp,
    onValueChange: (TextFieldValue) -> Unit,
    onBlur: () -> Unit = {},
    onSubmit: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    var dismissedQuery by remember { mutableStateOf<String?>(null) }
    var selectedIdx by remember { mutableIntStateOf(0) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val scroll = rememberScrollState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusField(owner, false) } }

    val completions = remember(value.text, value.selection.end, flavor, focused) {
        if (!focused) emptyList() else MathAuthoring.completions(value.text, value.selection.end, flavor, limit = 6)
    }
    val showPopup = completions.isNotEmpty() && dismissedQuery != value.text
    val safeSelected = selectedIdx.coerceIn(0, (completions.size - 1).coerceAtLeast(0))
    val hasError = diagnostics.any { it.severity == MathDiagnosticSeverity.ERROR }
    val borderColor = when {
        hasError -> DesktopTheme.danger
        focused -> DesktopTheme.accent
        hovered -> DesktopTheme.inspectorWellHoverBorder
        else -> Color.Transparent
    }
    val commandColor = DesktopTheme.accent
    val matchBg = DesktopTheme.accent.copy(alpha = 0.22f)
    val errorColor = DesktopTheme.danger
    val delimColor = DesktopTheme.inkSecondary
    val visual = remember(flavor, value.selection.end, diagnostics, commandColor, delimColor, errorColor) {
        MathHighlightTransformation(
            flavor = flavor, cursor = value.selection.end, diagnostics = diagnostics,
            commandColor = commandColor, delimColor = delimColor,
            scriptColor = Color(0xFFD97706), numberColor = Color(0xFF0D9488),
            textColor = Color(0xFF16A34A), matchBg = matchBg, errorColor = errorColor,
        )
    }

    fun acceptCompletion(c: MathCompletion) {
        val next = MathAuthoring.applyCompletion(value.text, value.selection.end, c, flavor)
        dismissedQuery = null; selectedIdx = 0
        onValueChange(TextFieldValue(next.text, TextRange(next.cursorStart, next.cursorEnd)))
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MathSourceInputBox(
            value = value,
            flavor = flavor,
            height = height,
            borderColor = borderColor,
            interactions = interactions,
            scroll = scroll,
            visual = visual,
            completions = completions,
            showPopup = showPopup,
            safeSelected = safeSelected,
            owner = owner,
            onFocusChange = { isFocused ->
                val had = focused
                focused = isFocused
                WindowKeys.focusField(owner, isFocused)
                if (had && !isFocused) onBlur()
            },
            onValueChange = { incoming ->
                dismissedQuery = null
                selectedIdx = 0
                val paired = MathAuthoring.applyAutoPair(value.text, incoming.text, incoming.selection.end, flavor)
                onValueChange(
                    if (paired != null) TextFieldValue(paired.text, TextRange(paired.cursorStart, paired.cursorEnd))
                    else incoming,
                )
            },
            onSelectIdx = { selectedIdx = it },
            onDismissPopup = { dismissedQuery = value.text },
            onAcceptCompletion = ::acceptCompletion,
            onSubmit = onSubmit,
        )
        diagnostics.firstOrNull()?.let { diag ->
            MathDiagnosticBanner(diag) { fix ->
                val (fixed, cursor) = applyMathQuickFix(value.text, fix)
                onValueChange(TextFieldValue(fixed, TextRange(cursor)))
            }
        }
    }
}

@Composable
private fun MathSourceInputBox(
    value: TextFieldValue,
    flavor: MathFlavor,
    height: Dp,
    borderColor: Color,
    interactions: MutableInteractionSource,
    scroll: androidx.compose.foundation.ScrollState,
    visual: VisualTransformation,
    completions: List<MathCompletion>,
    showPopup: Boolean,
    safeSelected: Int,
    owner: Any,
    onFocusChange: (Boolean) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onSelectIdx: (Int) -> Unit,
    onDismissPopup: () -> Unit,
    onAcceptCompletion: (MathCompletion) -> Unit,
    onSubmit: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.inspectorWell, DesktopTheme.controlShape)
            .border(1.dp, borderColor, DesktopTheme.controlShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (value.text.isEmpty()) {
            Text(
                text = if (flavor == MathFlavor.TYPST) "frac(a, b)" else "\\frac{a}{b}",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.field.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
            )
        }
        Box(Modifier.fillMaxWidth().verticalScroll(scroll)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = false,
                interactionSource = interactions,
                visualTransformation = visual,
                textStyle = DesktopTheme.field.copy(color = DesktopTheme.ink, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(DesktopTheme.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { onFocusChange(it.isFocused) }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.isCtrlPressed && event.key == Key.Enter -> { onSubmit(); true }
                            showPopup && event.key == Key.DirectionDown -> {
                                onSelectIdx((safeSelected + 1) % completions.size); true
                            }
                            showPopup && event.key == Key.DirectionUp -> {
                                onSelectIdx((safeSelected - 1 + completions.size) % completions.size); true
                            }
                            showPopup && event.key == Key.Escape -> { onDismissPopup(); true }
                            event.key == Key.Tab -> {
                                if (showPopup) {
                                    onAcceptCompletion(completions[safeSelected]); true
                                } else {
                                    val nextSlot = MathAuthoring.jumpToNextSlot(value.text, value.selection.end, event.isShiftPressed)
                                    if (nextSlot != null) {
                                        onValueChange(value.copy(selection = TextRange(nextSlot))); true
                                    } else false
                                }
                            }
                            else -> false
                        }
                    },
            )
        }
        if (showPopup) {
            Popup(
                alignment = Alignment.BottomStart,
                offset = IntOffset(0, 6),
                onDismissRequest = onDismissPopup,
            ) {
                MathAutocompletePopup(completions, safeSelected, onAcceptCompletion)
            }
        }
    }
}

@Composable
private fun MathAutocompletePopup(
    items: List<MathCompletion>,
    selectedIdx: Int,
    onPick: (MathCompletion) -> Unit,
) {
    Column(
        Modifier
            .widthIn(min = 210.dp, max = 264.dp)
            .shadow(6.dp, DesktopTheme.controlShape)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panel)
            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
            .padding(vertical = 3.dp),
    ) {
        items.forEachIndexed { idx, item ->
            val selected = idx == selectedIdx
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (selected) DesktopTheme.activeSlot else Color.Transparent)
                    .clickable { onPick(item) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.glyph,
                    color = DesktopTheme.accent,
                    style = DesktopTheme.label.copy(fontFamily = DesktopFontFiles.stixTwoMath),
                    modifier = Modifier.widthIn(min = 22.dp),
                    maxLines = 1,
                )
                Text(
                    text = item.label,
                    color = DesktopTheme.ink,
                    style = DesktopTheme.label.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.description,
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.label,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MathDiagnosticBanner(
    diag: MathDiagnostic,
    onFix: (com.mobixournal.render.MathQuickFix) -> Unit,
) {
    val tint = if (diag.severity == MathDiagnosticSeverity.ERROR) DesktopTheme.danger else Color(0xFFD97706)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = diag.message,
            color = tint,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        diag.quickFix?.let { fix ->
            Box(
                Modifier
                    .clip(DesktopTheme.controlShape)
                    .background(DesktopTheme.activeSlot)
                    .border(1.dp, DesktopTheme.accent, DesktopTheme.controlShape)
                    .clickable { onFix(fix) }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(fix.label, color = DesktopTheme.accent, style = DesktopTheme.label, maxLines = 1)
            }
        }
    }
}

private class MathHighlightTransformation(
    private val flavor: MathFlavor,
    private val cursor: Int,
    private val diagnostics: List<MathDiagnostic>,
    private val commandColor: Color,
    private val delimColor: Color,
    private val scriptColor: Color,
    private val numberColor: Color,
    private val textColor: Color,
    private val matchBg: Color,
    private val errorColor: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val built = buildAnnotatedString {
            append(src)
            for (span in MathAuthoring.tokenizeHighlight(src, flavor)) {
                val color = when (span.kind) {
                    MathTokenKind.COMMAND -> commandColor
                    MathTokenKind.DELIMITER -> delimColor
                    MathTokenKind.SCRIPT -> scriptColor
                    MathTokenKind.NUMBER -> numberColor
                    MathTokenKind.TEXT -> textColor
                }
                addStyle(SpanStyle(color = color), span.start, span.end.coerceAtMost(src.length))
            }
            MathAuthoring.matchingDelimiterPair(src, cursor, flavor)?.let { (a, b) ->
                if (a in src.indices) addStyle(SpanStyle(background = matchBg, fontWeight = FontWeight.Bold), a, a + 1)
                if (b in src.indices) addStyle(SpanStyle(background = matchBg, fontWeight = FontWeight.Bold), b, b + 1)
            }
            for (d in diagnostics) {
                val s = d.start.coerceIn(0, src.length)
                val e = d.end.coerceIn(s, src.length)
                if (e > s) {
                    addStyle(SpanStyle(textDecoration = TextDecoration.Underline, color = errorColor), s, e)
                }
            }
        }
        return TransformedText(built, OffsetMapping.Identity)
    }
}
