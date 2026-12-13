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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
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
 * Sits in a docked band (`ToolStripMetrics.ribbonHeight`) using `DesktopTheme` workstation tokens.
 */
@Composable
internal fun TextFormattingRibbon(
    textBox: DesktopTextBox,
    fallbackInk: Int,
    fallbackSizePt: Double,
    modifier: Modifier = Modifier,
) {
    val draft = textBox.box
    val activeStyle = remember(draft) { draft?.let { DesktopRichText.activeRunStyle(it) } }
    var openFlyout by remember { mutableStateOf(TextFlyout.NONE) }
    var activeInk by remember { mutableStateOf(fallbackInk) }
    var activeHighlight by remember { mutableStateOf(0xFFFEF08A.toInt()) }
    var showCustomHsv by remember { mutableStateOf(false) }
    val recentInks = remember {
        mutableStateListOf(0xFF2563EB.toInt(), 0xFFDC2626.toInt(), 0xFF15803D.toInt(), 0xFF7C3AED.toInt(), 0xFF18181B.toInt())
    }

    val currentFont = activeStyle?.font ?: draft?.font ?: TEXT_FONT
    val currentSize = (activeStyle?.size ?: draft?.size ?: fallbackSizePt).roundToInt()
    val currentInk = activeStyle?.color ?: draft?.colour ?: activeInk
    val scroll = rememberScrollState()

    Box(
        modifier.fillMaxWidth().height(ToolStripMetrics.ribbonHeight).bandSurface().bandDivider(BandEdge.BOTTOM),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxSize().horizontalScroll(scroll).padding(horizontal = ToolStripMetrics.stripPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FontFamilyControl(
                currentFont = currentFont,
                isOpen = openFlyout == TextFlyout.FONT,
                onToggle = { openFlyout = if (openFlyout == TextFlyout.FONT) TextFlyout.NONE else TextFlyout.FONT },
                onPick = { family -> textBox.setFontFamily(family); openFlyout = TextFlyout.NONE },
                onDismiss = { openFlyout = TextFlyout.NONE },
            )
            FontSizeControl(
                currentSize = currentSize,
                isOpen = openFlyout == TextFlyout.SIZE,
                onToggle = { openFlyout = if (openFlyout == TextFlyout.SIZE) TextFlyout.NONE else TextFlyout.SIZE },
                onPick = { sz -> textBox.setFontSize(sz.toDouble()); openFlyout = TextFlyout.NONE },
                onStep = { delta -> textBox.setFontSize((currentSize + delta).toDouble()) },
                onDismiss = { openFlyout = TextFlyout.NONE },
            )
            RibbonDivider()
            InlineStyleGroup(activeStyle, textBox)
            RibbonDivider()
            ColorAndHighlightControls(
                currentInk = currentInk,
                activeInk = activeInk,
                activeHighlight = activeHighlight,
                openFlyout = openFlyout,
                recentInks = recentInks,
                showCustomHsv = showCustomHsv,
                onToggleInk = { openFlyout = if (openFlyout == TextFlyout.INK) TextFlyout.NONE else TextFlyout.INK },
                onToggleHighlight = { openFlyout = if (openFlyout == TextFlyout.HIGHLIGHT) TextFlyout.NONE else TextFlyout.HIGHLIGHT },
                onToggleCustomHsv = { showCustomHsv = !showCustomHsv },
                onApplyActiveInk = { textBox.setInkColor(activeInk) },
                onPickInk = { argb ->
                    activeInk = argb
                    if (!recentInks.contains(argb)) recentInks.add(0, argb)
                    textBox.setInkColor(argb)
                    openFlyout = TextFlyout.NONE
                },
                onApplyActiveHighlight = { textBox.setHighlightColor(activeHighlight) },
                onPickHighlight = { argb ->
                    if (argb != null) activeHighlight = argb
                    textBox.setHighlightColor(argb)
                    openFlyout = TextFlyout.NONE
                },
                onDismiss = { showCustomHsv = false; openFlyout = TextFlyout.NONE },
            )
            RibbonDivider()
            ParagraphControls(
                currentAlign = draft?.align ?: TextAlign.LEFT,
                currentList = draft?.listKind ?: TextListKind.NONE,
                lineSpacing = draft?.lineSpacing ?: 1.0,
                spacingOpen = openFlyout == TextFlyout.SPACING,
                textBox = textBox,
                onToggleSpacing = { openFlyout = if (openFlyout == TextFlyout.SPACING) TextFlyout.NONE else TextFlyout.SPACING },
                onDismissSpacing = { openFlyout = TextFlyout.NONE },
            )
            RibbonDivider()
            RibbonTextButton("Tx", "Clear formatting") { textBox.clearFormatting() }
        }
    }
}

@Composable
private fun InlineStyleGroup(activeStyle: com.mobixournal.format.model.TextRun?, textBox: DesktopTextBox) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        RibbonStyleToggle("B", activeStyle?.bold == true, FontWeight.Bold, FontStyle.Normal, TextDecoration.None) { textBox.toggleBold() }
        RibbonStyleToggle("I", activeStyle?.italic == true, FontWeight.Normal, FontStyle.Italic, TextDecoration.None) { textBox.toggleItalic() }
        RibbonStyleToggle("U", activeStyle?.underline == true, FontWeight.Normal, FontStyle.Normal, TextDecoration.Underline) { textBox.toggleUnderline() }
        RibbonStyleToggle("S", activeStyle?.strikethrough == true, FontWeight.Normal, FontStyle.Normal, TextDecoration.LineThrough) { textBox.toggleStrikethrough() }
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
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        AlignGlyphButton(TextAlign.LEFT, currentAlign == TextAlign.LEFT) { textBox.setAlign(TextAlign.LEFT) }
        AlignGlyphButton(TextAlign.CENTER, currentAlign == TextAlign.CENTER) { textBox.setAlign(TextAlign.CENTER) }
        AlignGlyphButton(TextAlign.RIGHT, currentAlign == TextAlign.RIGHT) { textBox.setAlign(TextAlign.RIGHT) }
        AlignGlyphButton(TextAlign.JUSTIFY, currentAlign == TextAlign.JUSTIFY) { textBox.setAlign(TextAlign.JUSTIFY) }
    }
    RibbonDivider()
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        RibbonToggleChip("•", currentList == TextListKind.BULLET) { textBox.toggleList(TextListKind.BULLET) }
        RibbonToggleChip("1.", currentList == TextListKind.NUMBERED) { textBox.toggleList(TextListKind.NUMBERED) }
        Box {
            RibbonTextButton("↕", "Line spacing", onToggleSpacing)
            if (spacingOpen) {
                LineSpacingFlyout(
                    current = lineSpacing,
                    onPick = { v -> textBox.setLineSpacing(v); onDismissSpacing() },
                    onDismiss = onDismissSpacing,
                )
            }
        }
    }
}

@Composable
private fun FontFamilyControl(
    currentFont: String,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Box {
        RibbonDropdownButton(label = currentFont, width = 128.dp, onClick = onToggle)
        if (isOpen) FontPickerFlyout(selectedFont = currentFont, onPick = onPick, onDismiss = onDismiss)
    }
}

@Composable
private fun FontSizeControl(
    currentSize: Int,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onPick: (Int) -> Unit,
    onStep: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Box {
            RibbonDropdownButton(label = currentSize.toString(), width = 52.dp, onClick = onToggle)
            if (isOpen) SizePickerFlyout(selectedSize = currentSize, onPick = onPick, onDismiss = onDismiss)
        }
        RibbonTextButton("A+", "Increase size") { onStep(2) }
        RibbonTextButton("A-", "Decrease size") { onStep(-2) }
    }
}

@Composable
private fun ColorAndHighlightControls(
    currentInk: Int,
    activeInk: Int,
    activeHighlight: Int,
    openFlyout: TextFlyout,
    recentInks: List<Int>,
    showCustomHsv: Boolean,
    onToggleInk: () -> Unit,
    onToggleHighlight: () -> Unit,
    onToggleCustomHsv: () -> Unit,
    onApplyActiveInk: () -> Unit,
    onPickInk: (Int) -> Unit,
    onApplyActiveHighlight: () -> Unit,
    onPickHighlight: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    Box {
        RibbonSplitColorButton(label = "A", barColor = Color(currentInk), onApply = onApplyActiveInk, onExpand = onToggleInk)
        if (openFlyout == TextFlyout.INK) {
            InkColorFlyout(currentInk, recentInks, showCustomHsv, onToggleCustomHsv, onPickInk, onDismiss)
        }
    }
    Box {
        RibbonSplitColorButton(label = "ab", barColor = Color(activeHighlight), onApply = onApplyActiveHighlight, onExpand = onToggleHighlight)
        if (openFlyout == TextFlyout.HIGHLIGHT) {
            HighlightFlyout(activeHighlight, onPickHighlight, onDismiss)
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
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = DesktopTheme.ink, fontSize = 12.sp, maxLines = 1)
        Text("▾", color = DesktopTheme.inkMuted, fontSize = 10.sp)
    }
}

@Composable
private fun RibbonTextButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .clickable(onClickLabel = description, onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = DesktopTheme.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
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
        Modifier
            .size(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) DesktopTheme.accent else DesktopTheme.ink,
            fontSize = 12.sp,
            fontWeight = weight,
            fontStyle = style,
            textDecoration = decoration,
        )
    }
}

@Composable
private fun RibbonToggleChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) DesktopTheme.accent else DesktopTheme.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun RibbonSplitColorButton(label: String, barColor: Color, onApply: () -> Unit, onExpand: () -> Unit) {
    Row(
        Modifier
            .height(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.control)
            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.clickable(onClick = onApply).padding(horizontal = 7.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, color = DesktopTheme.ink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.width(14.dp).height(3.dp).clip(DesktopTheme.controlShape).background(barColor))
        }
        Box(Modifier.width(1.dp).height(20.dp).background(DesktopTheme.hairline))
        Box(Modifier.height(28.dp).clickable(onClick = onExpand).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            Text("▾", color = DesktopTheme.inkMuted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun AlignGlyphButton(align: TextAlign, active: Boolean, onClick: () -> Unit) {
    val lineColor = if (active) DesktopTheme.accent else DesktopTheme.ink
    Box(
        Modifier
            .size(28.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp)) {
            val w = size.width
            val ys = listOf(2f, 6f, 10f, 13f)
            val widths = listOf(1f, 0.7f, 0.88f, 0.55f)
            ys.forEachIndexed { idx, y ->
                val lw = if (align == TextAlign.JUSTIFY) w else w * widths[idx]
                val x0 = when (align) {
                    TextAlign.LEFT, TextAlign.JUSTIFY -> 0f
                    TextAlign.CENTER -> (w - lw) / 2f
                    TextAlign.RIGHT -> w - lw
                }
                drawLine(lineColor, Offset(x0, y), Offset(x0 + lw, y), strokeWidth = 1.5f, cap = StrokeCap.Round)
            }
        }
    }
}
