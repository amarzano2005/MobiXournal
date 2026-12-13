package com.mobixournal.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.floatingRim
import com.mobixournal.ui.theme.glassControlBorder
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberFloatingSurfaceColor
import kotlin.math.roundToInt

private val DEFAULT_HIGHLIGHT_ARGB = (PenPalette.YELLOW and 0x00FFFFFF) or 0x55000000
private val BAR_ITEM_SHAPE = RoundedCornerShape(10.dp)
private val POPUP_CORNER_SHAPE = RoundedCornerShape(14.dp)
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
 * Positions a floating-bar popup directly above [anchorBounds] with [gapDp] clearance so it
 * never overlaps its trigger button, and reports the matching [TransformOrigin] for spring motion.
 */
private class AboveAnchorPopupPositionProvider(
    density: Density,
    gapDp: Dp = 6.dp,
    private val onOrigin: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    private val gapPx = with(density) { gapDp.roundToPx() }
    private val marginPx = with(density) { 8.dp.roundToPx() }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(marginPx, maxX)
        val y = (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(marginPx)
        val pivotX = ((anchorBounds.center.x - x).toFloat() / popupContentSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
        onOrigin(TransformOrigin(pivotX, 1f))
        return IntOffset(x, y)
    }
}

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
    var dismissedAtMs by remember { mutableLongStateOf(0L) }
    var lastHighlightArgb by remember { mutableIntStateOf(DEFAULT_HIGHLIGHT_ARGB) }
    var editingCustomInk by remember { mutableStateOf(false) }
    var editingCustomHighlight by remember { mutableStateOf(false) }

    fun togglePopup(target: FloatingBarPopup) {
        if (SystemClock.uptimeMillis() - dismissedAtMs < 250L) return
        openPopup = if (openPopup == target) null else target
    }

    fun dismissPopup() {
        dismissedAtMs = SystemClock.uptimeMillis()
        openPopup = null
    }

    FloatingBarColorEditors(
        editingInk = editingCustomInk,
        editingHighlight = editingCustomHighlight,
        palette = palette,
        onDismissInk = { editingCustomInk = false },
        onDismissHighlight = { editingCustomHighlight = false },
        onInk = { state.setInkColor(it) },
        onHighlight = { hl ->
            lastHighlightArgb = hl
            state.setHighlightColor(hl)
        },
    )

    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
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
                onClick = { togglePopup(FloatingBarPopup.FONT) },
                onDismiss = ::dismissPopup,
                onSelectFont = { state.setFontFamily(it); openPopup = null },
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
                palette = palette,
                onSurface = onSurface,
                onClick = { togglePopup(FloatingBarPopup.INK_COLOR) },
                onDismiss = ::dismissPopup,
                onPickColor = { state.setInkColor(it); openPopup = null },
                onEditCustom = { openPopup = null; editingCustomInk = true },
            )
            HighlightSplitButton(
                activeColor = active.highlightColor,
                fallbackColor = lastHighlightArgb,
                expanded = openPopup == FloatingBarPopup.HIGHLIGHT_COLOR,
                palette = palette,
                accent = accent,
                onSurface = onSurface,
                onToggle = { state.toggleHighlight(lastHighlightArgb) },
                onToggleMenu = { togglePopup(FloatingBarPopup.HIGHLIGHT_COLOR) },
                onDismiss = ::dismissPopup,
                onSelectHighlight = { hl ->
                    if (hl != null) lastHighlightArgb = hl
                    state.setHighlightColor(hl)
                    openPopup = null
                },
                onEditCustom = { openPopup = null; editingCustomHighlight = true },
            )
            BarDivider()
            FloatingBarListAndAlign(state = state, accent = accent, onSurface = onSurface)
            BarDivider()
            DonePillButton(accent = accent, onClick = onDone)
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
    StyleToggleChip("B", active.bold, "Bold", BAR_LABEL_STYLE.copy(fontWeight = FontWeight.Bold), accent, onSurface) {
        state.toggleBold()
    }
    StyleToggleChip("I", active.italic, "Italic", BAR_LABEL_STYLE.copy(fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium), accent, onSurface) {
        state.toggleItalic()
    }
    StyleToggleChip("U", active.underline, "Underline", BAR_LABEL_STYLE.copy(textDecoration = TextDecoration.Underline), accent, onSurface) {
        state.toggleUnderline()
    }
    StyleToggleChip("S", active.strikethrough, "Strikethrough", BAR_LABEL_STYLE.copy(textDecoration = TextDecoration.LineThrough), accent, onSurface) {
        state.toggleStrikethrough()
    }
}

@Composable
private fun AnchoredBarPopup(
    expanded: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    DialogPresence(expanded) {
        val density = LocalDensity.current
        var origin by remember { mutableStateOf(TransformOrigin(0.5f, 1f)) }
        val provider = remember(density) {
            AboveAnchorPopupPositionProvider(density = density) { origin = it }
        }
        val fill = rememberFloatingSurfaceColor()
        Popup(
            popupPositionProvider = provider,
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = false),
        ) {
            Box(
                modifier = Modifier
                    .liquidGlassSpringAnimation(origin = origin, role = DesignTokens.GlassMotion.SurfaceRole.POPOVER)
                    .clip(POPUP_CORNER_SHAPE)
                    .background(fill)
                    .floatingRim()
                    .blockCanvasPointers(),
            ) {
                content()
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
            .width(176.dp)
            .heightIn(max = 240.dp)
            .verticalScroll(rememberScrollState())
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (family in INLINE_TEXT_FAMILIES) {
            val selected = family.equals(current, ignoreCase = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties { canFocus = false }
                    .clip(BAR_ITEM_SHAPE)
                    .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .then(if (selected) Modifier.glassControlBorder(BAR_ITEM_SHAPE, selected = true) else Modifier)
                    .clickable(role = Role.Button) { onSelect(family) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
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
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HighlightPalettePopupContent(
    activeHighlight: Int?,
    fallbackColor: Int,
    palette: ColorPaletteState,
    onSelect: (Int?) -> Unit,
    onEditCustom: () -> Unit,
) {
    Row(
        modifier = Modifier.padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ColorPaletteRows(
            selected = (activeHighlight ?: fallbackColor) or 0xFF000000.toInt(),
            palette = palette,
            onPick = { c -> onSelect((c and 0x00FFFFFF) or 0x55000000) },
            onEditCustom = onEditCustom,
            compact = true,
        )
        if (activeHighlight != null) {
            Box(
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .size(28.dp)
                    .clip(BAR_ITEM_SHAPE)
                    .glassControlBorder(BAR_ITEM_SHAPE)
                    .clickable(role = Role.Button) { onSelect(null) }
                    .semantics { contentDescription = "Clear highlight" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ChromeGlyph.CLOSE.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp),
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
private fun FontPickerPill(
    family: String,
    expanded: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onSelectFont: (String) -> Unit,
) {
    val label = when (family.trim().lowercase()) {
        "" -> "Arial"
        "monospace", "mono" -> "Mono"
        else -> family.trim()
    }
    Box {
        Row(
            modifier = Modifier
                .focusProperties { canFocus = false }
                .clip(BAR_ITEM_SHAPE)
                .glassControlBorder(BAR_ITEM_SHAPE, selected = expanded)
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
        AnchoredBarPopup(expanded = expanded, onDismiss = onDismiss) {
            FontListPopupContent(current = family, onSelect = onSelectFont)
        }
    }
}

@Composable
private fun SizeStepperPill(sizePt: Double, onDecrease: () -> Unit, onIncrease: () -> Unit) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(BAR_ITEM_SHAPE)
            .glassControlBorder(BAR_ITEM_SHAPE)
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
            Icon(ChromeGlyph.MINUS.imageVector(), null, tint = onSurface, modifier = Modifier.size(14.dp))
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
            Icon(ChromeGlyph.ADD.imageVector(), null, tint = onSurface, modifier = Modifier.size(14.dp))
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
            .then(if (selected) Modifier.glassControlBorder(BAR_ITEM_SHAPE, selected = true) else Modifier)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, style = style, color = if (selected) accent else onSurface)
    }
}

@Composable
private fun InkColorPickerButton(
    colorArgb: Int,
    expanded: Boolean,
    palette: ColorPaletteState,
    onSurface: Color,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onPickColor: (Int) -> Unit,
    onEditCustom: () -> Unit,
) {
    Box {
        Row(
            modifier = Modifier
                .focusProperties { canFocus = false }
                .clip(BAR_ITEM_SHAPE)
                .glassControlBorder(BAR_ITEM_SHAPE, selected = expanded)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 7.dp, vertical = 5.dp)
                .semantics { contentDescription = "Text color" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("A", style = BAR_LABEL_STYLE.copy(fontWeight = FontWeight.Bold), color = onSurface)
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
        AnchoredBarPopup(expanded = expanded, onDismiss = onDismiss) {
            ColorPaletteRows(
                selected = colorArgb,
                palette = palette,
                onPick = onPickColor,
                onEditCustom = onEditCustom,
                compact = true,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}

@Composable
private fun HighlightSplitButton(
    activeColor: Int?,
    fallbackColor: Int,
    expanded: Boolean,
    palette: ColorPaletteState,
    accent: Color,
    onSurface: Color,
    onToggle: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismiss: () -> Unit,
    onSelectHighlight: (Int?) -> Unit,
    onEditCustom: () -> Unit,
) {
    val active = activeColor != null
    val barColor = Color((activeColor ?: fallbackColor)).copy(alpha = 1f)
    Box {
        Row(
            modifier = Modifier
                .clip(BAR_ITEM_SHAPE)
                .background(if (active) accent.copy(alpha = 0.22f) else Color.Transparent)
                .glassControlBorder(BAR_ITEM_SHAPE, selected = active || expanded),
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
        AnchoredBarPopup(expanded = expanded, onDismiss = onDismiss) {
            HighlightPalettePopupContent(activeColor, fallbackColor, palette, onSelectHighlight, onEditCustom)
        }
    }
}

@Composable
private fun ColumnHighlightMark(color: Color, swatchColor: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w * 0.2f, h * 0.62f), Offset(w * 0.72f, h * 0.14f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(swatchColor, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.88f, h * 0.88f), 3.dp.toPx(), StrokeCap.Round)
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
            .then(if (active) Modifier.glassControlBorder(BAR_ITEM_SHAPE, selected = true) else Modifier)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = "Bulleted list" },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (active) accent else onSurface
        Canvas(modifier = Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            for (y in floatArrayOf(h * 0.22f, h * 0.5f, h * 0.78f)) {
                drawCircle(tint, 1.5.dp.toPx(), Offset(w * 0.16f, y))
                drawLine(tint, Offset(w * 0.36f, y), Offset(w * 0.92f, y), 1.6.dp.toPx(), StrokeCap.Round)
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
        Icon(glyph.imageVector(), null, tint = onSurface, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun FloatingBarListAndAlign(state: InlineTextBoxState, accent: Color, onSurface: Color) {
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
}

@Composable
private fun DonePillButton(accent: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .focusProperties { canFocus = false }
            .clip(BAR_ITEM_SHAPE)
            .background(accent.copy(alpha = 0.20f))
            .glassControlBorder(BAR_ITEM_SHAPE, selected = true)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(ChromeGlyph.CHECK.imageVector(), null, tint = accent, modifier = Modifier.size(14.dp))
        Text(text = "Done", style = BAR_LABEL_STYLE, color = accent)
    }
}

@Composable
private fun FloatingBarColorEditors(
    editingInk: Boolean, editingHighlight: Boolean, palette: ColorPaletteState,
    onDismissInk: () -> Unit, onDismissHighlight: () -> Unit,
    onInk: (Int) -> Unit, onHighlight: (Int) -> Unit,
) {
    CustomColorEditor(
        visible = editingInk,
        palette = palette,
        onDismiss = onDismissInk,
        onRedefine = { c ->
            palette.redefineCustom(c)
            onInk(c)
        },
    )
    CustomColorEditor(
        visible = editingHighlight,
        palette = palette,
        onDismiss = onDismissHighlight,
        onRedefine = { c ->
            palette.redefineCustom(c)
            onHighlight((c and 0x00FFFFFF) or 0x55000000)
        },
    )
}
