package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import kotlin.math.roundToInt

private enum class ToolbarTextFlyout { NONE, FONT, INK, HIGHLIGHT, SPACING }

/**
 * Compact 24 dp text formatting controls embedded inside Toolbar Row 2 when Text is active or a text
 * box is open. Zero height change relative to [DesktopToolbarInk] — eliminates canvas jump.
 *
 * All controls set `canFocus = false` so clicking formatting buttons never steals keyboard focus from
 * the in-place canvas text editor, and all work before typing by updating [DesktopTextBox] defaults.
 */
@Composable
internal fun DesktopToolbarText(
    textBox: DesktopTextBox,
    fallbackInk: Int,
    fallbackSizePt: Double,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val draft = textBox.box
    val activeStyle = remember(draft) { draft?.let { DesktopRichText.activeRunStyle(it) } }
    var openFlyout by remember { mutableStateOf(ToolbarTextFlyout.NONE) }
    var lastDismissed by remember { mutableStateOf(ToolbarTextFlyout.NONE to 0L) }
    var activeInk by remember { mutableStateOf(textBox.defaultColour ?: fallbackInk) }
    var activeHighlight by remember { mutableStateOf(textBox.defaultHighlight ?: DEFAULT_HIGHLIGHT_ARGB) }
    var showCustomHsv by remember { mutableStateOf(false) }
    val recentInks = remember {
        mutableStateListOf(
            DEFAULT_RECENT_BLACK,
            DEFAULT_RECENT_BLUE,
            DEFAULT_RECENT_RED,
            DEFAULT_RECENT_GREEN,
            DEFAULT_RECENT_VIOLET,
        )
    }

    val toggleFlyout: (ToolbarTextFlyout) -> Unit = { target ->
        val (prev, ts) = lastDismissed
        val justClosed = prev == target && (System.currentTimeMillis() - ts) < 250L
        openFlyout = if (openFlyout == target || justClosed) ToolbarTextFlyout.NONE else target
    }
    val dismissFlyout: (ToolbarTextFlyout) -> Unit = { target ->
        lastDismissed = target to System.currentTimeMillis()
        showCustomHsv = false
        if (openFlyout == target) openFlyout = ToolbarTextFlyout.NONE
    }

    val currentFont = activeStyle?.font ?: draft?.font ?: textBox.defaultFont
    val currentSize = (activeStyle?.size ?: draft?.size ?: textBox.defaultSizePt ?: fallbackSizePt).roundToInt()
    val currentInk = activeStyle?.color ?: draft?.colour ?: textBox.defaultColour ?: fallbackInk
    val isBold = activeStyle?.bold ?: textBox.defaultBold
    val isItalic = activeStyle?.italic ?: textBox.defaultItalic
    val isUnderline = activeStyle?.underline ?: textBox.defaultUnderline
    val isStrike = activeStyle?.strikethrough ?: textBox.defaultStrikethrough
    val currentHighlight = if (draft != null) activeStyle?.highlightColor else textBox.defaultHighlight
    val isHighlighted = currentHighlight != null
    val currentAlign = draft?.align ?: textBox.defaultAlign
    val currentList = draft?.listKind ?: textBox.defaultListKind
    val currentSpacing = draft?.lineSpacing ?: textBox.defaultLineSpacing

    ToolbarTextControlsRow(
        modifier = modifier,
        textBox = textBox,
        hasDraft = draft != null,
        currentFont = currentFont,
        currentSize = currentSize,
        currentInk = currentInk,
        activeInk = activeInk,
        highlightSwatch = currentHighlight ?: activeHighlight,
        isBold = isBold,
        isItalic = isItalic,
        isUnderline = isUnderline,
        isStrike = isStrike,
        isHighlighted = isHighlighted,
        currentAlign = currentAlign,
        currentList = currentList,
        currentSpacing = currentSpacing,
        openFlyout = openFlyout,
        recentInks = recentInks,
        showCustomHsv = showCustomHsv,
        onToggle = toggleFlyout,
        onDismiss = dismissFlyout,
        onToggleCustomHsv = { showCustomHsv = !showCustomHsv },
        onPickInk = { argb ->
            activeInk = argb
            if (!recentInks.contains(argb)) recentInks.add(0, argb)
            textBox.setInkColor(argb)
            dismissFlyout(ToolbarTextFlyout.INK)
        },
        onPickHighlight = { argb ->
            if (argb != null) activeHighlight = argb
            textBox.setHighlightColor(argb)
            dismissFlyout(ToolbarTextFlyout.HIGHLIGHT)
        },
        onDone = onDone,
    )
}

@Composable
private fun ToolbarTextControlsRow(
    modifier: Modifier,
    textBox: DesktopTextBox,
    hasDraft: Boolean,
    currentFont: String,
    currentSize: Int,
    currentInk: Int,
    activeInk: Int,
    highlightSwatch: Int,
    isBold: Boolean,
    isItalic: Boolean,
    isUnderline: Boolean,
    isStrike: Boolean,
    isHighlighted: Boolean,
    currentAlign: TextAlign,
    currentList: TextListKind,
    currentSpacing: Double,
    openFlyout: ToolbarTextFlyout,
    recentInks: List<Int>,
    showCustomHsv: Boolean,
    onToggle: (ToolbarTextFlyout) -> Unit,
    onDismiss: (ToolbarTextFlyout) -> Unit,
    onToggleCustomHsv: () -> Unit,
    onPickInk: (Int) -> Unit,
    onPickHighlight: (Int?) -> Unit,
    onDone: () -> Unit,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        ToolbarFontTrigger(
            currentFont = currentFont,
            open = openFlyout == ToolbarTextFlyout.FONT,
            onToggle = { onToggle(ToolbarTextFlyout.FONT) },
            onPick = { font -> textBox.setFontFamily(font); onDismiss(ToolbarTextFlyout.FONT) },
            onDismiss = { onDismiss(ToolbarTextFlyout.FONT) },
        )
        DesktopSpinBox(
            value = currentSize.toDouble(),
            onValueChange = { textBox.setFontSize(it) },
            range = 6.0..72.0,
            step = 1.0,
            decimals = 0,
            height = 24.dp,
            modifier = Modifier.width(56.dp),
        )
        ToolbarSep()
        TextStyleToggles(isBold, isItalic, isUnderline, isStrike, textBox)
        ToolbarSep()
        TextParagraphToggles(
            align = currentAlign,
            listKind = currentList,
            lineSpacing = currentSpacing,
            spacingOpen = openFlyout == ToolbarTextFlyout.SPACING,
            textBox = textBox,
            onToggleSpacing = { onToggle(ToolbarTextFlyout.SPACING) },
            onDismissSpacing = { onDismiss(ToolbarTextFlyout.SPACING) },
        )
        ToolbarSep()
        TextColorSplits(
            currentInk = currentInk,
            highlightSwatch = highlightSwatch,
            isHighlighted = isHighlighted,
            openFlyout = openFlyout,
            recentInks = recentInks,
            showCustomHsv = showCustomHsv,
            onToggle = onToggle,
            onDismiss = onDismiss,
            onToggleCustomHsv = onToggleCustomHsv,
            onApplyInk = { textBox.setInkColor(activeInk) },
            onPickInk = onPickInk,
            onApplyHighlight = { textBox.setHighlightColor(if (isHighlighted) null else highlightSwatch) },
            onPickHighlight = onPickHighlight,
        )
        DesktopTooltipBox("Clear formatting") {
            ToolbarGlyphToggle(DesktopChromeGlyph.CLEAR_FORMATTING, active = false) { textBox.clearFormatting() }
        }
        if (hasDraft) {
            Spacer(Modifier.width(2.dp))
            DesktopButton(
                label = "Done",
                onClick = onDone,
                variant = DesktopButtonVariant.Primary,
                minHeight = 24.dp,
                style = DesktopTheme.label,
                modifier = Modifier.focusProperties { canFocus = false },
            )
        }
    }
}

@Composable
private fun ToolbarFontTrigger(
    currentFont: String,
    open: Boolean,
    onToggle: () -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Box {
        DesktopTooltipBox("Font family") {
            Row(
                Modifier
                    .width(122.dp)
                    .height(24.dp)
                    .clip(DesktopTheme.controlShape)
                    .background(if (open) DesktopTheme.controlPressed else DesktopTheme.control, DesktopTheme.controlShape)
                    .then(
                        if (open) Modifier.border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                        else Modifier.gtkBevelBorder(DesktopTheme.border, DesktopTheme.bevelHighlight, DesktopTheme.controlRadius),
                    )
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = currentFont,
                    color = DesktopTheme.ink,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Canvas(Modifier.size(10.dp)) {
                    drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, DesktopTheme.inkSecondary)
                }
            }
        }
        if (open) FontPickerFlyout(currentFont, onPick, onDismiss)
    }
}

@Composable
private fun TextStyleToggles(
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    strikethrough: Boolean,
    textBox: DesktopTextBox,
) {
    DesktopTooltipBox("Bold", "Ctrl+B") {
        TextFormatToggle("B", bold, FontWeight.Bold, FontStyle.Normal, TextDecoration.None) { textBox.toggleBold() }
    }
    DesktopTooltipBox("Italic", "Ctrl+I") {
        TextFormatToggle("I", italic, FontWeight.Normal, FontStyle.Italic, TextDecoration.None) { textBox.toggleItalic() }
    }
    DesktopTooltipBox("Underline", "Ctrl+U") {
        TextFormatToggle("U", underline, FontWeight.Normal, FontStyle.Normal, TextDecoration.Underline) { textBox.toggleUnderline() }
    }
    DesktopTooltipBox("Strikethrough") {
        TextFormatToggle("S", strikethrough, FontWeight.Normal, FontStyle.Normal, TextDecoration.LineThrough) { textBox.toggleStrikethrough() }
    }
}

@Composable
private fun TextParagraphToggles(
    align: TextAlign,
    listKind: TextListKind,
    lineSpacing: Double,
    spacingOpen: Boolean,
    textBox: DesktopTextBox,
    onToggleSpacing: () -> Unit,
    onDismissSpacing: () -> Unit,
) {
    DesktopTooltipBox("Align left", "Ctrl+L") {
        ToolbarGlyphToggle(DesktopChromeGlyph.ALIGN_LEFT, align == TextAlign.LEFT) { textBox.setAlign(TextAlign.LEFT) }
    }
    DesktopTooltipBox("Centre", "Ctrl+E") {
        ToolbarGlyphToggle(DesktopChromeGlyph.ALIGN_H_CENTRE, align == TextAlign.CENTER) { textBox.setAlign(TextAlign.CENTER) }
    }
    DesktopTooltipBox("Align right", "Ctrl+R") {
        ToolbarGlyphToggle(DesktopChromeGlyph.ALIGN_RIGHT, align == TextAlign.RIGHT) { textBox.setAlign(TextAlign.RIGHT) }
    }
    DesktopTooltipBox("Justify") {
        ToolbarGlyphToggle(DesktopChromeGlyph.ALIGN_JUSTIFY, align == TextAlign.JUSTIFY) { textBox.setAlign(TextAlign.JUSTIFY) }
    }
    ToolbarSep()
    DesktopTooltipBox("Bulleted list") {
        ToolbarGlyphToggle(DesktopChromeGlyph.BULLET_LIST, listKind == TextListKind.BULLET) { textBox.toggleList(TextListKind.BULLET) }
    }
    DesktopTooltipBox("Numbered list") {
        ToolbarGlyphToggle(DesktopChromeGlyph.NUMBERED_LIST, listKind == TextListKind.NUMBERED) { textBox.toggleList(TextListKind.NUMBERED) }
    }
    Box {
        DesktopTooltipBox("Line spacing") {
            ToolbarGlyphToggle(DesktopChromeGlyph.LINE_SPACING, spacingOpen, onClick = onToggleSpacing)
        }
        if (spacingOpen) {
            LineSpacingFlyout(lineSpacing, { v -> textBox.setLineSpacing(v); onDismissSpacing() }, onDismissSpacing)
        }
    }
}

@Composable
private fun TextColorSplits(
    currentInk: Int,
    highlightSwatch: Int,
    isHighlighted: Boolean,
    openFlyout: ToolbarTextFlyout,
    recentInks: List<Int>,
    showCustomHsv: Boolean,
    onToggle: (ToolbarTextFlyout) -> Unit,
    onDismiss: (ToolbarTextFlyout) -> Unit,
    onToggleCustomHsv: () -> Unit,
    onApplyInk: () -> Unit,
    onPickInk: (Int) -> Unit,
    onApplyHighlight: () -> Unit,
    onPickHighlight: (Int?) -> Unit,
) {
    Box {
        ToolbarSplitSwatch(
            tooltip = "Text colour",
            barColor = Color(currentInk),
            active = openFlyout == ToolbarTextFlyout.INK,
            onApply = onApplyInk,
            onExpand = { onToggle(ToolbarTextFlyout.INK) },
        ) {
            Text("A", color = DesktopTheme.ink, style = DesktopTheme.label.copy(fontWeight = FontWeight.Bold))
        }
        if (openFlyout == ToolbarTextFlyout.INK) {
            InkColorFlyout(currentInk, recentInks, showCustomHsv, onToggleCustomHsv, onPickInk) {
                onDismiss(ToolbarTextFlyout.INK)
            }
        }
    }
    Box {
        ToolbarSplitSwatch(
            tooltip = if (isHighlighted) "Remove highlight" else "Highlight colour",
            barColor = Color(highlightSwatch),
            active = isHighlighted || openFlyout == ToolbarTextFlyout.HIGHLIGHT,
            onApply = onApplyHighlight,
            onExpand = { onToggle(ToolbarTextFlyout.HIGHLIGHT) },
        ) {
            Canvas(Modifier.size(12.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.HIGHLIGHT_PEN,
                    if (isHighlighted) DesktopTheme.accent else DesktopTheme.chromeInk,
                )
            }
        }
        if (openFlyout == ToolbarTextFlyout.HIGHLIGHT) {
            HighlightFlyout(highlightSwatch, onPickHighlight) { onDismiss(ToolbarTextFlyout.HIGHLIGHT) }
        }
    }
}

@Composable
private fun TextFormatToggle(
    label: String,
    active: Boolean,
    weight: FontWeight,
    style: FontStyle,
    decoration: TextDecoration,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.recessed else Color.Transparent, DesktopTheme.controlShape)
            .then(if (active) Modifier.border(1.dp, DesktopTheme.border, DesktopTheme.controlShape) else Modifier)
            .hoverFill(DesktopTheme.controlShape, active = active)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) DesktopTheme.accent else DesktopTheme.ink,
            style = DesktopTheme.label.copy(fontWeight = weight, fontStyle = style, textDecoration = decoration),
            maxLines = 1,
        )
    }
}

@Composable
private fun ToolbarGlyphToggle(
    glyph: DesktopChromeGlyph,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.recessed else Color.Transparent, DesktopTheme.controlShape)
            .then(if (active) Modifier.border(1.dp, DesktopTheme.border, DesktopTheme.controlShape) else Modifier)
            .hoverFill(DesktopTheme.controlShape, active = active)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(13.dp)) {
            drawDesktopChromeGlyph(glyph, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
        }
    }
}

@Composable
private fun ToolbarSplitSwatch(
    tooltip: String,
    barColor: Color,
    active: Boolean,
    onApply: () -> Unit,
    onExpand: () -> Unit,
    glyph: @Composable () -> Unit,
) {
    Row(
        Modifier
            .height(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.recessed else DesktopTheme.control, DesktopTheme.controlShape)
            .border(1.dp, if (active) DesktopTheme.accent else DesktopTheme.border, DesktopTheme.controlShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopTooltipBox(tooltip) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onApply)
                    .padding(horizontal = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                glyph()
                Box(
                    Modifier
                        .width(12.dp)
                        .height(3.dp)
                        .background(barColor)
                        .border(0.5.dp, DesktopTheme.borderStrong),
                )
            }
        }
        Box(
            Modifier
                .fillMaxHeight()
                .focusProperties { canFocus = false }
                .clickable(onClick = onExpand)
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(9.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.CHEVRON_DOWN, DesktopTheme.inkSecondary)
            }
        }
    }
}

private const val DEFAULT_HIGHLIGHT_ARGB: Int = 0xFFFEF08A.toInt()
private const val DEFAULT_RECENT_BLACK: Int = 0xFF18181B.toInt()
private const val DEFAULT_RECENT_BLUE: Int = 0xFF2563EB.toInt()
private const val DEFAULT_RECENT_RED: Int = 0xFFDC2626.toInt()
private const val DEFAULT_RECENT_GREEN: Int = 0xFF15803D.toInt()
private const val DEFAULT_RECENT_VIOLET: Int = 0xFF7C3AED.toInt()
