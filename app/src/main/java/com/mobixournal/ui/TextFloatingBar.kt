package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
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

private enum class FloatingBarPopup { FONT, INK_COLOR, HIGHLIGHT_COLOR }

/**
 * Single-row frosted-glass formatting bar hovering directly above the IME while an inline text
 * box is open. Every control and popup disables focus acquisition so tapping never drops the
 * editor's selection or dismisses the keyboard.
 */
@Composable
internal fun TextFloatingBar(
    state: InlineTextBoxState,
    palette: ColorPaletteState,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = state.activeStyle()
    val accent = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    var openPopup by remember { mutableStateOf<FloatingBarPopup?>(null) }
    var lastHighlightArgb by remember { mutableIntStateOf(DEFAULT_HIGHLIGHT_ARGB) }
    var editingCustomInk by remember { mutableStateOf(false) }
    var editingCustomHighlight by remember { mutableStateOf(false) }

    CustomColorEditor(
        visible = editingCustomInk,
        palette = palette,
        onDismiss = { editingCustomInk = false },
    )
    CustomColorEditor(
        visible = editingCustomHighlight,
        palette = palette,
        onDismiss = { editingCustomHighlight = false },
    )

    Box(modifier = modifier) {
        FloatingBarPopups(
            openPopup = openPopup,
            active = active,
            palette = palette,
            onDismiss = { openPopup = null },
            onSelectFont = { state.setFontFamily(it); openPopup = null },
            onSelectInk = { state.setInkColor(it); openPopup = null },
            onEditCustomInk = { openPopup = null; editingCustomInk = true },
            onSelectHighlight = { hl ->
                if (hl != null) lastHighlightArgb = hl
                state.setHighlightColor(hl)
                openPopup = null
            },
            onEditCustomHighlight = { openPopup = null; editingCustomHighlight = true },
        )

        FloatingSurface(modifier = Modifier.blockCanvasPointers()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FontPickerPill(
                    family = active.font,
                    expanded = openPopup == FloatingBarPopup.FONT,
                    onClick = {
                        openPopup = if (openPopup == FloatingBarPopup.FONT) null else FloatingBarPopup.FONT
                    },
                )
                BarDivider()
                SizeStepperPill(
                    sizePt = active.size,
                    onDecrease = { state.stepSize(-2.0) },
                    onIncrease = { state.stepSize(2.0) },
                )
                BarDivider()
                StyleToggleButtons(active, accent, onSurface, state)
                BarDivider()
                InkColorPickerButton(
                    colorArgb = active.color,
                    expanded = openPopup == FloatingBarPopup.INK_COLOR,
                    onSurface = onSurface,
                    onClick = {
                        openPopup = if (openPopup == FloatingBarPopup.INK_COLOR) null else FloatingBarPopup.INK_COLOR
                    },
                )
                HighlightSplitButton(
                    activeColor = active.highlightColor,
                    fallbackColor = lastHighlightArgb,
                    expanded = openPopup == FloatingBarPopup.HIGHLIGHT_COLOR,
                    accent = accent,
                    onSurface = onSurface,
                    onToggle = { state.toggleHighlight(lastHighlightArgb) },
                    onToggleMenu = {
                        openPopup = if (openPopup == FloatingBarPopup.HIGHLIGHT_COLOR) {
                            null
                        } else {
                            FloatingBarPopup.HIGHLIGHT_COLOR
                        }
                    },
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
}

@Composable
private fun StyleToggleButtons(
    active: AndroidRichText.ResolvedRunStyle,
    accent: Color,
    onSurface: Color,
    state: InlineTextBoxState,
) {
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
}

@Composable
private fun FloatingBarPopups(
    openPopup: FloatingBarPopup?,
    active: AndroidRichText.ResolvedRunStyle,
    palette: ColorPaletteState,
    onDismiss: () -> Unit,
    onSelectFont: (String) -> Unit,
    onSelectInk: (Int) -> Unit,
    onEditCustomInk: () -> Unit,
    onSelectHighlight: (Int?) -> Unit,
    onEditCustomHighlight: () -> Unit,
) {
    if (openPopup == null) return
    val density = LocalDensity.current
    val yOffsetPx = -with(density) { 54.dp.roundToPx() }
    Popup(
        alignment = Alignment.BottomCenter,
        offset = IntOffset(0, yOffsetPx),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        FloatingSurface(modifier = Modifier.blockCanvasPointers()) {
            when (openPopup) {
                FloatingBarPopup.FONT -> FontListPopupContent(
                    current = active.font,
                    onSelect = onSelectFont,
                )
                FloatingBarPopup.INK_COLOR -> ColorPaletteRows(
                    selected = active.color,
                    palette = palette,
                    onPick = onSelectInk,
                    onEditCustom = onEditCustomInk,
                    compact = true,
                    modifier = Modifier.padding(6.dp),
                )
                FloatingBarPopup.HIGHLIGHT_COLOR -> HighlightPalettePopupContent(
                    activeHighlight = active.highlightColor,
                    palette = palette,
                    onSelect = onSelectHighlight,
                    onEditCustom = onEditCustomHighlight,
                )
            }
        }
    }
}

@Composable
private fun FontListPopupContent(current: String, onSelect: (String) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    Column(
        modifier = Modifier
            .width(156.dp)
            .heightIn(max = 180.dp)
            .verticalScroll(rememberScrollState())
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (family in INLINE_TEXT_FAMILIES) {
            val selected = family.equals(current, ignoreCase = true)
            Row(
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .clip(BAR_ITEM_SHAPE)
                    .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable(role = Role.Button) { onSelect(family) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = family,
                    style = BAR_LABEL_STYLE.copy(fontFamily = AndroidRichText.fontFamilyOf(family)),
                    color = if (selected) accent else onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = ChromeGlyph.CHECK.imageVector(),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HighlightPalettePopupContent(
    activeHighlight: Int?,
    palette: ColorPaletteState,
    onSelect: (Int?) -> Unit,
    onEditCustom: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ColorPaletteRows(
            selected = activeHighlight?.let { it or 0xFF000000.toInt() },
            palette = palette,
            onPick = { c -> onSelect((c and 0x00FFFFFF) or 0x70000000) },
            onEditCustom = onEditCustom,
            compact = true,
        )
        if (activeHighlight != null) {
            Row(
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .clip(BAR_ITEM_SHAPE)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(role = Role.Button) { onSelect(null) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = ChromeGlyph.CLOSE.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "No highlight",
                    style = BAR_LABEL_STYLE,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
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
private fun FontPickerPill(family: String, expanded: Boolean, onClick: () -> Unit) {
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
            imageVector = if (expanded) ChromeGlyph.CHEVRON_UP.imageVector() else ChromeGlyph.CHEVRON_DOWN.imageVector(),
            contentDescription = "Choose font family",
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
private fun InkColorPickerButton(
    colorArgb: Int,
    expanded: Boolean,
    onSurface: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clip(BAR_ITEM_SHAPE)
            .background(onSurface.copy(alpha = 0.06f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp)
            .semantics { contentDescription = "Text color" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "A",
                style = BAR_LABEL_STYLE.copy(fontWeight = FontWeight.Bold),
                color = onSurface,
            )
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(3.dp)
                    .background(Color(colorArgb), RoundedCornerShape(1.5.dp)),
            )
        }
        Icon(
            imageVector = if (expanded) ChromeGlyph.CHEVRON_UP.imageVector() else ChromeGlyph.CHEVRON_DOWN.imageVector(),
            contentDescription = null,
            tint = onSurface.copy(alpha = 0.72f),
            modifier = Modifier.size(12.dp),
        )
    }
}

@Composable
private fun HighlightSplitButton(
    activeColor: Int?,
    fallbackColor: Int,
    expanded: Boolean,
    accent: Color,
    onSurface: Color,
    onToggle: () -> Unit,
    onToggleMenu: () -> Unit,
) {
    val active = activeColor != null
    val barColor = Color((activeColor ?: fallbackColor)).copy(alpha = 1f)
    Row(
        modifier = Modifier
            .clip(BAR_ITEM_SHAPE)
            .background(if (active) accent.copy(alpha = 0.22f) else onSurface.copy(alpha = 0.06f))
            .then(if (active) Modifier.border(1.dp, accent.copy(alpha = 0.55f), BAR_ITEM_SHAPE) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .focusProperties { canFocus = false }
                .size(width = 28.dp, height = 32.dp)
                .clickable(role = Role.Checkbox, onClick = onToggle)
                .semantics { contentDescription = "Toggle highlight" },
            contentAlignment = Alignment.Center,
        ) {
            ColumnHighlightMark(color = if (active) accent else onSurface, swatchColor = barColor)
        }
        Box(
            modifier = Modifier
                .focusProperties { canFocus = false }
                .size(width = 20.dp, height = 32.dp)
                .clickable(role = Role.Button, onClick = onToggleMenu)
                .semantics { contentDescription = "Choose highlight color" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (expanded) ChromeGlyph.CHEVRON_UP.imageVector() else ChromeGlyph.CHEVRON_DOWN.imageVector(),
                contentDescription = null,
                tint = onSurface.copy(alpha = 0.72f),
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun ColumnHighlightMark(color: Color, swatchColor: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        drawLine(
            color = color,
            start = Offset(w * 0.2f, h * 0.62f),
            end = Offset(w * 0.72f, h * 0.14f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = swatchColor,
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
