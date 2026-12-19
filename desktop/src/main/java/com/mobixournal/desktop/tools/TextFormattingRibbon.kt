package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import kotlin.math.roundToInt

private enum class TextFlyout { NONE, FONT, SIZE, INK, HIGHLIGHT, SPACING }

/**
 * Word-style contextual formatting ribbon for the Desktop Text tool.
 * Groups controls into 4 clear visual blocks with unified [ChromeGlyph.CHEVRON_DOWN] chevrons,
 * crisp 1.5 px vector icons, hover tooltips, and safe chevron toggle-to-close behaviour.
 */
@Composable
internal fun TextFormattingRibbon(
    textBox: DesktopTextBox,
    fallbackInk: Int,
    fallbackSizePt: Double,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val draft = textBox.box
    val activeStyle = remember(draft) { draft?.let { DesktopRichText.activeRunStyle(it) } }
    var openFlyout by remember { mutableStateOf(TextFlyout.NONE) }
    var lastDismissed by remember { mutableStateOf(TextFlyout.NONE to 0L) }
    var activeInk by remember { mutableStateOf(textBox.defaultColour ?: fallbackInk) }
    var activeHighlight by remember { mutableStateOf(textBox.defaultHighlight ?: 0xFFFEF08A.toInt()) }
    var showCustomHsv by remember { mutableStateOf(false) }
    val recentInks = remember {
        mutableStateListOf(0xFF2563EB.toInt(), 0xFFDC2626.toInt(), 0xFF15803D.toInt(), 0xFF7C3AED.toInt(), 0xFF18181B.toInt())
    }

    val toggleFlyout: (TextFlyout) -> Unit = { target ->
        val (prev, ts) = lastDismissed
        val justDismissedThis = prev == target && (System.currentTimeMillis() - ts) < 250L
        openFlyout = if (openFlyout == target || justDismissedThis) TextFlyout.NONE else target
    }
    val dismissFlyout: (TextFlyout) -> Unit = { target ->
        lastDismissed = target to System.currentTimeMillis()
        showCustomHsv = false
        if (openFlyout == target) openFlyout = TextFlyout.NONE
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

    Box(
        modifier.fillMaxWidth().height(ToolStripMetrics.ribbonHeight).bandSurface().bandDivider(BandEdge.BOTTOM),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(horizontal = ToolStripMetrics.stripPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FontAndSizeGroup(currentFont, currentSize, openFlyout, toggleFlyout, dismissFlyout, textBox)
            RibbonDivider()
            InlineStyleGroup(isBold, isItalic, isUnderline, isStrike, textBox)
            ColorAndHighlightControls(
                currentInk, activeInk, currentHighlight ?: activeHighlight, isHighlighted, openFlyout, recentInks, showCustomHsv,
                toggleFlyout, dismissFlyout, { showCustomHsv = !showCustomHsv },
                onApplyActiveInk = { textBox.setInkColor(activeInk) },
                onPickInk = { argb ->
                    activeInk = argb
                    if (!recentInks.contains(argb)) recentInks.add(0, argb)
                    textBox.setInkColor(argb)
                    openFlyout = TextFlyout.NONE
                },
                onApplyActiveHighlight = {
                    textBox.setHighlightColor(if (isHighlighted) null else activeHighlight)
                },
                onPickHighlight = { argb ->
                    if (argb != null) activeHighlight = argb
                    textBox.setHighlightColor(argb)
                    openFlyout = TextFlyout.NONE
                },
            )
            RibbonDivider()
            ParagraphControls(
                currentAlign,
                currentList,
                currentSpacing,
                openFlyout == TextFlyout.SPACING,
                textBox,
                onToggleSpacing = { toggleFlyout(TextFlyout.SPACING) },
                onDismissSpacing = { dismissFlyout(TextFlyout.SPACING) },
            )
            RibbonDivider()
            RibbonTooltipBox("Clear formatting") {
                RibbonIconButton("Clear formatting", onClick = { textBox.clearFormatting() }) { ClearFormattingGlyph() }
            }
            if (draft != null) {
                RibbonDoneButton(onDone)
            }
        }
    }
}

@Composable
private fun FontAndSizeGroup(
    currentFont: String,
    currentSize: Int,
    openFlyout: TextFlyout,
    onToggle: (TextFlyout) -> Unit,
    onDismiss: (TextFlyout) -> Unit,
    textBox: DesktopTextBox,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            RibbonTooltipBox("Font family") {
                RibbonDropdownButton(currentFont, 136.dp) { onToggle(TextFlyout.FONT) }
            }
            if (openFlyout == TextFlyout.FONT) {
                FontPickerFlyout(currentFont, { f -> textBox.setFontFamily(f); openFlyoutClose(onDismiss, TextFlyout.FONT) }) {
                    onDismiss(TextFlyout.FONT)
                }
            }
        }
        Box {
            Row(
                Modifier
                    .height(28.dp)
                    .clip(DesktopTheme.controlShape)
                    .background(DesktopTheme.control)
                    .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RibbonTooltipBox("Font size") {
                    Row(
                        Modifier
                            .height(28.dp)
                            .focusProperties { canFocus = false }
                            .clickable { onToggle(TextFlyout.SIZE) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(currentSize.toString(), style = ribbonLabelStyle(DesktopTheme.ink, 12))
                        RibbonChevron()
                    }
                }
                Box(Modifier.width(1.dp).height(18.dp).background(DesktopTheme.hairline))
                RibbonTooltipBox("Decrease size") {
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(28.dp)
                            .focusProperties { canFocus = false }
                            .clickable { textBox.setFontSize((currentSize - 2).toDouble()) },
                        contentAlignment = Alignment.Center,
                    ) {
                        MinusGlyph()
                    }
                }
                Box(Modifier.width(1.dp).height(18.dp).background(DesktopTheme.hairline))
                RibbonTooltipBox("Increase size") {
                    Box(
                        Modifier
                            .width(24.dp)
                            .height(28.dp)
                            .focusProperties { canFocus = false }
                            .clickable { textBox.setFontSize((currentSize + 2).toDouble()) },
                        contentAlignment = Alignment.Center,
                    ) {
                        PlusGlyph()
                    }
                }
            }
            if (openFlyout == TextFlyout.SIZE) {
                SizePickerFlyout(currentSize, { sz -> textBox.setFontSize(sz.toDouble()); onDismiss(TextFlyout.SIZE) }) {
                    onDismiss(TextFlyout.SIZE)
                }
            }
        }
    }
}

private fun openFlyoutClose(onDismiss: (TextFlyout) -> Unit, kind: TextFlyout) = onDismiss(kind)

@Composable
private fun InlineStyleGroup(
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    strikethrough: Boolean,
    textBox: DesktopTextBox,
) {
    Row(
        Modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.control)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RibbonTooltipBox("Bold", "Ctrl+B") {
            RibbonStyleToggle("B", bold, FontWeight.Bold, FontStyle.Normal, TextDecoration.None) { textBox.toggleBold() }
        }
        RibbonTooltipBox("Italic", "Ctrl+I") {
            RibbonStyleToggle("I", italic, FontWeight.Normal, FontStyle.Italic, TextDecoration.None) { textBox.toggleItalic() }
        }
        RibbonTooltipBox("Underline", "Ctrl+U") {
            RibbonStyleToggle("U", underline, FontWeight.Normal, FontStyle.Normal, TextDecoration.Underline) { textBox.toggleUnderline() }
        }
        RibbonTooltipBox("Strikethrough") {
            RibbonStyleToggle("S", strikethrough, FontWeight.Normal, FontStyle.Normal, TextDecoration.LineThrough) { textBox.toggleStrikethrough() }
        }
    }
}

@Composable
private fun ColorAndHighlightControls(
    currentInk: Int,
    activeInk: Int,
    activeHighlight: Int,
    isHighlighted: Boolean,
    openFlyout: TextFlyout,
    recentInks: List<Int>,
    showCustomHsv: Boolean,
    onToggle: (TextFlyout) -> Unit,
    onDismiss: (TextFlyout) -> Unit,
    onToggleCustomHsv: () -> Unit,
    onApplyActiveInk: () -> Unit,
    onPickInk: (Int) -> Unit,
    onApplyActiveHighlight: () -> Unit,
    onPickHighlight: (Int?) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            RibbonSplitColorButton(
                tooltip = "Text colour",
                barColor = Color(currentInk),
                active = false,
                onApply = onApplyActiveInk,
                onExpand = { onToggle(TextFlyout.INK) },
                glyph = { Text("A", style = ribbonLabelStyle(DesktopTheme.ink, 11, FontWeight.Bold)) },
            )
            if (openFlyout == TextFlyout.INK) {
                InkColorFlyout(currentInk, recentInks, showCustomHsv, onToggleCustomHsv, onPickInk) { onDismiss(TextFlyout.INK) }
            }
        }
        Box {
            RibbonSplitColorButton(
                tooltip = if (isHighlighted) "Remove highlight" else "Highlight colour",
                barColor = Color(activeHighlight),
                active = isHighlighted,
                onApply = onApplyActiveHighlight,
                onExpand = { onToggle(TextFlyout.HIGHLIGHT) },
                glyph = { HighlightPenGlyph(if (isHighlighted) DesktopTheme.accent else DesktopTheme.ink) },
            )
            if (openFlyout == TextFlyout.HIGHLIGHT) {
                HighlightFlyout(activeHighlight, onPickHighlight) { onDismiss(TextFlyout.HIGHLIGHT) }
            }
        }
    }
}

@Composable
private fun ParagraphControls(
    currentAlign: TextAlign,
    currentList: TextListKind,
    lineSpacing: Double,
    spacingOpen: Boolean,
    textBox: DesktopTextBox,
    onToggleSpacing: () -> Unit,
    onDismissSpacing: () -> Unit,
) {
    Row(
        Modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.control)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RibbonTooltipBox("Align left", "Ctrl+L") { AlignGlyphButton(TextAlign.LEFT, currentAlign == TextAlign.LEFT) { textBox.setAlign(TextAlign.LEFT) } }
        RibbonTooltipBox("Centre", "Ctrl+E") { AlignGlyphButton(TextAlign.CENTER, currentAlign == TextAlign.CENTER) { textBox.setAlign(TextAlign.CENTER) } }
        RibbonTooltipBox("Align right", "Ctrl+R") { AlignGlyphButton(TextAlign.RIGHT, currentAlign == TextAlign.RIGHT) { textBox.setAlign(TextAlign.RIGHT) } }
        RibbonTooltipBox("Justify") { AlignGlyphButton(TextAlign.JUSTIFY, currentAlign == TextAlign.JUSTIFY) { textBox.setAlign(TextAlign.JUSTIFY) } }
    }
    Row(
        Modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.control)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RibbonTooltipBox("Bulleted list") {
            RibbonIconToggle(currentList == TextListKind.BULLET, { textBox.toggleList(TextListKind.BULLET) }) { c -> BulletedListGlyph(c) }
        }
        RibbonTooltipBox("Numbered list") {
            RibbonIconToggle(currentList == TextListKind.NUMBERED, { textBox.toggleList(TextListKind.NUMBERED) }) { c -> NumberedListGlyph(c) }
        }
        Box {
            RibbonTooltipBox("Line spacing") {
                RibbonIconButton("Line spacing", onClick = onToggleSpacing) { LineSpacingGlyph() }
            }
            if (spacingOpen) {
                LineSpacingFlyout(lineSpacing, { v -> textBox.setLineSpacing(v); onDismissSpacing() }, onDismissSpacing)
            }
        }
    }
}

@Composable
private fun RibbonDivider() {
    Box(Modifier.width(1.dp).height(22.dp).background(DesktopTheme.hairline))
}

@Composable
private fun RibbonDropdownButton(label: String, width: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Row(
        Modifier
            .width(width)
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.control)
            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = ribbonLabelStyle(DesktopTheme.ink, 12), maxLines = 1)
        RibbonChevron()
    }
}

@Composable
private fun RibbonIconButton(description: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        Modifier
            .size(24.dp)
            .clip(DesktopTheme.controlShape)
            .focusProperties { canFocus = false }
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon() }
}

private fun ribbonToggleModifier(active: Boolean, onClick: () -> Unit): Modifier =
    Modifier
        .size(24.dp)
        .clip(DesktopTheme.controlShape)
        .background(if (active) DesktopTheme.accent.copy(alpha = 0.22f) else Color.Transparent)
        .then(
            if (active) Modifier.border(1.dp, DesktopTheme.accent.copy(alpha = 0.7f), DesktopTheme.controlShape)
            else Modifier,
        )
        .focusProperties { canFocus = false }
        .clickable(onClick = onClick)

internal fun ribbonLabelStyle(
    color: Color,
    sizeSp: Int,
    weight: FontWeight = FontWeight.Normal,
    style: FontStyle = FontStyle.Normal,
    decoration: TextDecoration = TextDecoration.None,
): TextStyle = TextStyle(
    color = color,
    fontSize = sizeSp.sp,
    lineHeight = sizeSp.sp,
    fontWeight = weight,
    fontStyle = style,
    textDecoration = decoration,
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

@Composable
private fun RibbonIconToggle(active: Boolean, onClick: () -> Unit, icon: @Composable (Color) -> Unit) {
    Box(
        ribbonToggleModifier(active, onClick),
        contentAlignment = Alignment.Center,
    ) { icon(if (active) DesktopTheme.accent else DesktopTheme.ink) }
}

@Composable
private fun RibbonStyleToggle(
    label: String,
    active: Boolean,
    weight: FontWeight,
    style: FontStyle,
    decoration: TextDecoration,
    onClick: () -> Unit,
) {
    Box(
        ribbonToggleModifier(active, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = ribbonLabelStyle(
                color = if (active) DesktopTheme.accent else DesktopTheme.ink,
                sizeSp = 12,
                weight = weight,
                style = style,
                decoration = decoration,
            ),
        )
    }
}

@Composable
private fun RibbonSplitColorButton(
    tooltip: String,
    barColor: Color,
    active: Boolean,
    onApply: () -> Unit,
    onExpand: () -> Unit,
    glyph: @Composable () -> Unit,
) {
    Row(
        Modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.accent.copy(alpha = 0.22f) else DesktopTheme.control)
            .border(
                1.dp,
                if (active) DesktopTheme.accent.copy(alpha = 0.7f) else DesktopTheme.borderStrong,
                DesktopTheme.controlShape,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RibbonTooltipBox(tooltip) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onApply)
                    .padding(horizontal = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                glyph()
                Box(
                    Modifier
                        .width(14.dp)
                        .height(3.5.dp)
                        .clip(DesktopTheme.controlShape)
                        .background(barColor)
                        .border(0.75.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
                )
            }
        }
        Box(Modifier.width(1.dp).height(20.dp).background(DesktopTheme.hairline))
        Box(
            Modifier
                .height(28.dp)
                .focusProperties { canFocus = false }
                .clickable(onClick = onExpand)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            RibbonChevron()
        }
    }
}

@Composable
private fun RibbonDoneButton(onDone: () -> Unit) {
    Box(
        Modifier
            .height(26.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.accent)
            .focusProperties { canFocus = false }
            .clickable(onClick = onDone)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("Done", style = ribbonLabelStyle(DesktopTheme.onAccent, 12, FontWeight.SemiBold))
    }
}

@Composable
private fun AlignGlyphButton(align: TextAlign, active: Boolean, onClick: () -> Unit) {
    val lineColor = if (active) DesktopTheme.accent else DesktopTheme.ink
    Box(
        ribbonToggleModifier(active, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(13.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 1.4.dp.toPx()
            val ys = listOf(0.16f, 0.39f, 0.62f, 0.85f)
            val widths = listOf(1f, 0.7f, 0.88f, 0.55f)
            ys.forEachIndexed { idx, yFrac ->
                val y = h * yFrac
                val lw = if (align == TextAlign.JUSTIFY) w else w * widths[idx]
                val x0 = when (align) {
                    TextAlign.LEFT, TextAlign.JUSTIFY -> 0f
                    TextAlign.CENTER -> (w - lw) / 2f
                    TextAlign.RIGHT -> w - lw
                }
                drawLine(lineColor, Offset(x0, y), Offset(x0 + lw, y), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}
