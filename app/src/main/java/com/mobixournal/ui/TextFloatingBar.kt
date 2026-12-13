package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import com.mobixournal.ui.theme.FloatingSurface
import kotlin.math.roundToInt

private val DEFAULT_HIGHLIGHT_ARGB = 0x80FFE066.toInt()
private val BAR_ITEM_SHAPE = RoundedCornerShape(10.dp)
private val BAR_LABEL_STYLE = TextStyle(
    fontSize = 13.sp,
    fontWeight = FontWeight.Medium,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/**
 * Single-row frosted-glass formatting bar hovering directly above the IME while an inline text
 * box is open. Every control disables focus acquisition so tapping never drops the editor's
 * selection or dismisses the keyboard.
 */
@Composable
internal fun TextFloatingBar(
    state: InlineTextBoxState,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.activeStyle()
    val accent = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface

    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FontCyclePill(
                family = active.font,
                onClick = { state.cycleFontFamily() },
            )
            BarDivider()
            SizeStepperPill(
                sizePt = active.size,
                onDecrease = { state.stepSize(-2.0) },
                onIncrease = { state.stepSize(2.0) },
            )
            BarDivider()
            StyleToggleChip(
                label = "B",
                selected = active.bold,
                contentDesc = "Bold",
                style = BAR_LABEL_STYLE.copy(fontWeight = FontWeight.Bold),
                accent = accent,
                onSurface = onSurface,
                onClick = { state.toggleBold() },
            )
            StyleToggleChip(
                label = "I",
                selected = active.italic,
                contentDesc = "Italic",
                style = BAR_LABEL_STYLE.copy(fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium),
                accent = accent,
                onSurface = onSurface,
                onClick = { state.toggleItalic() },
            )
            StyleToggleChip(
                label = "U",
                selected = active.underline,
                contentDesc = "Underline",
                style = BAR_LABEL_STYLE.copy(textDecoration = TextDecoration.Underline),
                accent = accent,
                onSurface = onSurface,
                onClick = { state.toggleUnderline() },
            )
            StyleToggleChip(
                label = "S",
                selected = active.strikethrough,
                contentDesc = "Strikethrough",
                style = BAR_LABEL_STYLE.copy(textDecoration = TextDecoration.LineThrough),
                accent = accent,
                onSurface = onSurface,
                onClick = { state.toggleStrikethrough() },
            )
            BarDivider()
            for (c in PEN_COLORS.take(5)) {
                InkColorDot(
                    colorArgb = c,
                    selected = active.color == c,
                    accent = accent,
                    onClick = { state.setInkColor(c) },
                )
            }
            HighlightToggleChip(
                active = active.highlightColor != null,
                accent = accent,
                onSurface = onSurface,
                onClick = { state.toggleHighlight(DEFAULT_HIGHLIGHT_ARGB) },
            )
            BarDivider()
            BulletListChip(
                active = state.listKind == TextListKind.BULLET,
                accent = accent,
                onSurface = onSurface,
                onClick = { state.toggleBulletedList() },
            )
            AlignCycleChip(
                align = state.align,
                onSurface = onSurface,
                onClick = { state.cycleAlign() },
            )
            BarDivider()
            DonePillButton(accent = accent, onClick = onDone)
        }
    }
}

@Composable
private fun BarDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
    )
}

@Composable
private fun FontCyclePill(family: String, onClick: () -> Unit) {
    val label = when (family.lowercase()) {
        "serif" -> "Serif"
        "monospace", "mono" -> "Mono"
        else -> "Sans"
    }
    Row(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clip(BAR_ITEM_SHAPE)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(text = label, style = BAR_LABEL_STYLE, color = MaterialTheme.colorScheme.onSurface)
        Icon(
            imageVector = ChromeGlyph.CHEVRON_DOWN.imageVector(),
            contentDescription = "Cycle font family",
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
            modifier = Modifier.size(12.dp),
        )
    }
}

@Composable
private fun SizeStepperPill(sizePt: Double, onDecrease: () -> Unit, onIncrease: () -> Unit) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(BAR_ITEM_SHAPE)
            .background(onSurface.copy(alpha = 0.06f))
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .focusProperties { canFocus = false }
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onDecrease)
                .semantics { contentDescription = "Decrease font size" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ChromeGlyph.MINUS.imageVector(),
                contentDescription = null,
                tint = onSurface,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = "${sizePt.roundToInt()}",
            style = BAR_LABEL_STYLE,
            color = onSurface,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Box(
            modifier = Modifier
                .focusProperties { canFocus = false }
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onIncrease)
                .semantics { contentDescription = "Increase font size" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ChromeGlyph.ADD.imageVector(),
                contentDescription = null,
                tint = onSurface,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun StyleToggleChip(
    label: String,
    selected: Boolean,
    contentDesc: String,
    style: TextStyle,
    accent: Color,
    onSurface: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .size(32.dp)
            .clip(BAR_ITEM_SHAPE)
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, accent.copy(alpha = 0.55f), BAR_ITEM_SHAPE) else Modifier)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = style,
            color = if (selected) accent else onSurface,
        )
    }
}

@Composable
private fun InkColorDot(colorArgb: Int, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .size(26.dp)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "Text color" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (selected) 18.dp else 15.dp)
                .clip(CircleShape)
                .background(Color(colorArgb))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f),
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun HighlightToggleChip(active: Boolean, accent: Color, onSurface: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .size(32.dp)
            .clip(BAR_ITEM_SHAPE)
            .background(if (active) accent.copy(alpha = 0.22f) else Color.Transparent)
            .then(if (active) Modifier.border(1.dp, accent.copy(alpha = 0.55f), BAR_ITEM_SHAPE) else Modifier)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = "Toggle highlight" },
        contentAlignment = Alignment.Center,
    ) {
        ColumnHighlightMark(color = if (active) accent else onSurface)
    }
}

@Composable
private fun ColumnHighlightMark(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        drawLine(
            color = color,
            start = Offset(w * 0.2f, h * 0.65f),
            end = Offset(w * 0.72f, h * 0.14f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(DEFAULT_HIGHLIGHT_ARGB).copy(alpha = 1f),
            start = Offset(w * 0.12f, h * 0.88f),
            end = Offset(w * 0.88f, h * 0.88f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun BulletListChip(active: Boolean, accent: Color, onSurface: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .size(32.dp)
            .clip(BAR_ITEM_SHAPE)
            .background(if (active) accent.copy(alpha = 0.22f) else Color.Transparent)
            .then(if (active) Modifier.border(1.dp, accent.copy(alpha = 0.55f), BAR_ITEM_SHAPE) else Modifier)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = "Bulleted list" },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (active) accent else onSurface
        Canvas(modifier = Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            val ys = floatArrayOf(h * 0.22f, h * 0.5f, h * 0.78f)
            for (y in ys) {
                drawCircle(color = tint, radius = 1.5.dp.toPx(), center = Offset(w * 0.16f, y))
                drawLine(
                    color = tint,
                    start = Offset(w * 0.36f, y),
                    end = Offset(w * 0.92f, y),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun AlignCycleChip(align: TextAlign, onSurface: Color, onClick: () -> Unit) {
    val glyph = when (align) {
        TextAlign.LEFT -> ChromeGlyph.ALIGN_LEFT
        TextAlign.CENTER -> ChromeGlyph.ALIGN_H_CENTRE
        TextAlign.RIGHT -> ChromeGlyph.ALIGN_RIGHT
        TextAlign.JUSTIFY -> ChromeGlyph.ALIGN_LEFT
    }
    Box(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .size(32.dp)
            .clip(BAR_ITEM_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Cycle text alignment" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = glyph.imageVector(),
            contentDescription = null,
            tint = onSurface,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun DonePillButton(accent: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clip(BAR_ITEM_SHAPE)
            .background(accent.copy(alpha = 0.20f))
            .border(1.dp, accent.copy(alpha = 0.55f), BAR_ITEM_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = ChromeGlyph.CHECK.imageVector(),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(14.dp),
        )
        Text(text = "Done", style = BAR_LABEL_STYLE, color = accent)
    }
}
