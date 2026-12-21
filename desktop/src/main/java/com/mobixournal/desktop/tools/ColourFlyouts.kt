package com.mobixournal.desktop.tools
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.PaletteCodec
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.format.model.LineStyle

/**
 * The two ink slots at the tail of each strip — the colour in use and the width it draws at — and the
 * glass flyouts they open.
 *
 * They are **slots, not extra bands**: each is a 40 dp capsule in the strip, exactly like a tool slot, and
 * the flyout is the floating material ([DesktopTheme.floating], the 20 dp panel corner) opening beside the
 * slot, so nothing is ever laid over the page. A rail opens its flyouts to the right and a ribbon below,
 * for the reason the tooltips do: the strip has no room on the other side.
 *
 * The palette comes from [PenPalette] through the shell's settings, and picking a swatch only sets the
 * ink ([DesktopInk]) — what a pen does with it arrives with the desktop editing phase. The editable
 * custom slot and the add-colour swatch are the picker's own task
 * (`desktop-custom-colour-picker`); this file offers the stored palette and the three width slots.
 */
internal object InkSlotMetrics {

    /** One swatch inside a flyout, and the size of the colour capsule in the strip. */
    val swatchSize = 22.dp

    /** The gap between swatches, and the padding that turns the picked one into a ring. */
    val swatchGap = 6.dp

    /** The ring the picked swatch wears: the slot's padding, in dp. */
    val swatchRing = 2.dp

    /**
     * The dot the strip's stroke slot draws, in dp: **one size for every width**, so the colour is what
     * the circle says and the letter under it is what the size says. 15 dp plus a hair and the label fits
     * the slot's 40 dp without widening it.
     */
    val previewSize = 15.dp
}

/**
 * The diameter a width is drawn at in the panel's **three choices**: scaled against the row's widest
 * slot so S, M and L are read at a glance for both pen (`0.85..2.6 pt`) and highlighter (`2.83..19.84 pt`).
 */
internal fun dotSize(width: Float, widths: List<Float> = PenPalette.DEFAULT_WIDTHS): Dp {
    val maxWidth = widths.maxOrNull()?.takeIf { it > 0f } ?: return (width * 6f).coerceIn(4f, 20f).dp
    return ((width / maxWidth) * 16f).coerceIn(5f, 18f).dp
}

/** The letter a width goes by, in the slot and in the panel's three choices: `S`, `M` or `L`. */
internal fun widthLetter(width: Float, widths: List<Float> = PenPalette.DEFAULT_WIDTHS): String {
    val slot = if (widths == PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS) {
        PenPalette.highlighterWidthSlot(width, widths)
    } else {
        PenPalette.widthSlot(width, widths)
    }
    return PenPalette.WIDTH_LABELS.getOrElse(slot) { "${slot + 1}" }
}

/**
 * The key that picks [colour]: its favourite's digit, or all three digits when the colour is not one.
 *
 * The pill reads the same [PenPalette] values the keyboard handler does, so "what the strip says" and
 * "what the key does" cannot disagree.
 */
internal fun colourKeyLabel(favourites: List<Int>, colour: Int): String {
    val index = favourites.indexOf(colour)
    return if (index in 0 until PaletteCodec.FAVOURITES) "${index + 1}" else "1 2 3"
}

/**
 * The **stroke's own settings**, as one slot: the ink at **one fixed size**, with the width's letter under
 * it, because a dot drawn at the width itself made `M` a smudge and left the three sizes incomparable.
 *
 * It used to be two slots — a colour and a width — parked at the tail of the strip, away from the tool
 * that spends them. It stands now **under the highlighter whose ink it answers for**, and its panel asks
 * the three questions the tablet's pop-up asks together: the colour, the line style and the width
 * (`docs/colours.md`). Picking a swatch, a pattern or a width leaves the panel up, because the three are
 * one decision; the reader closes it on the slot again, or on the page.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun StrokeSlot(
    ink: DesktopInk,
    palette: List<Int>,
    /** The palette's editable custom slot — shared by both tools, hence not part of [ink]. */
    custom: Int? = null,
    favourites: List<Int> = emptyList(),
    onPick: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onLineStyle: (LineStyle) -> Unit = {},
    onEditCustom: () -> Unit = {},
    onEditSwatch: (Int) -> Unit = {},
    onEyedropper: () -> Unit = {},
    onAddColour: () -> Unit = {},
    side: StripSide,
    widthSlots: List<Float> = PenPalette.DEFAULT_WIDTHS,
) {
    var open by remember { mutableStateOf(false) }
    var hovered by remember { mutableStateOf(false) }
    // A second click on the slot closes its panel instead of reopening it (see [DismissGuard]).
    val guard = remember { DismissGuard() }
    val anchor = flyoutOffset(side)
    Box {
        Box(
            Modifier
                .size(ToolStripMetrics.slotSize)
                .background(
                    if (open) DesktopTheme.activeSlot else Color.Transparent,
                    DesktopTheme.controlShape,
                )
                // The same five states as a tool slot, at the same 4 dp corner: this is a button of the
                // strip, and a resting pointer must be answered here too (`docs/interface-contract.md` §6).
                .hoverFill(DesktopTheme.controlShape, active = open)
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .pointerInput(Unit) { detectTapGestures { open = !open && guard.mayOpen(Unit) } },
            contentAlignment = Alignment.Center,
        ) {
            // The ink at one fixed size, with the width's letter beneath it: one picture for the colour
            // and one word for the size. A black or white ink would read as a hole in the glass, so the
            // dot keeps the ring the palette's swatches wear.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(InkSlotMetrics.previewSize)
                        .background(Color(ink.colour), CircleShape)
                        .border(1.dp, DesktopTheme.inkMuted, CircleShape),
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = widthLetter(ink.width, widthSlots),
                    color = DesktopTheme.inkSecondary,
                    style = DesktopTheme.numeric,
                )
            }
        }
        if (hovered && !open) {
            StripPill(label = "Stroke", accent = colourKeyLabel(favourites, ink.colour), offset = anchor)
        }
        GlassPresence(open) {
            GlassPopup(
                offset = anchor,
                onDismissRequest = {
                    guard.closed(Unit)
                    open = false
                },
                properties = FloatingSurface,
            ) {
                StrokeFlyout(
                    ink = ink,
                    palette = palette,
                    custom = custom,
                    onPick = onPick,
                    onWidth = onWidth,
                    onLineStyle = onLineStyle,
                    widthSlots = widthSlots,
                    // The two panels a swatch opens are the window's own surfaces, so they dismiss this
                    // one: a second floating panel over the first would ask which one a key belongs to.
                    onEditCustom = {
                        onEditCustom()
                        open = false
                    },
                    onEditSwatch = { idx ->
                        onEditSwatch(idx)
                        open = false
                    },
                    onEyedropper = {
                        onEyedropper()
                        open = false
                    },
                    onAddColour = {
                        onAddColour()
                        open = false
                    },
                )
            }
        }
    }
}

/** The panel behind that slot: swatches above, horizontal S/M/L and glyph-only line styles below. */
@Composable
internal fun StrokeFlyout(
    ink: DesktopInk,
    palette: List<Int>,
    custom: Int?,
    onPick: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onLineStyle: (LineStyle) -> Unit,
    onEditCustom: () -> Unit,
    onAddColour: () -> Unit,
    onEditSwatch: (Int) -> Unit = {},
    onEyedropper: () -> Unit = {},
    widthSlots: List<Float> = PenPalette.DEFAULT_WIDTHS,
) {
    Column(
        Modifier.glassSurface().padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SwatchRow(
            palette = palette,
            current = ink.colour,
            onPick = onPick,
            onEditSwatch = onEditSwatch,
            onEyedropper = onEyedropper,
            onAddColour = onAddColour,
        )
        Text(
            text = "Right-click swatch to edit or remove",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidthRow(ink = ink, widths = widthSlots, onPick = onWidth)
            LineStylePicker(lineStyle = ink.lineStyle, onPick = onLineStyle)
        }
    }
}

/**
 * The palette as one scrolling row: stored swatches, breathing gap, live **Eyedropper**, and **`+`**.
 * Right-click any swatch to edit or remove it.
 */
@Composable
internal fun PaletteFlyout(
    palette: List<Int>,
    current: Int,
    custom: Int? = null,
    lineStyle: LineStyle = LineStyle.PLAIN,
    onPick: (Int) -> Unit,
    onLineStyle: (LineStyle) -> Unit = {},
    onEditCustom: () -> Unit = {},
    onEditSwatch: (Int) -> Unit = {},
    onEyedropper: () -> Unit = {},
    onAddColour: () -> Unit,
) {
    Column(Modifier.glassSurface().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SwatchRow(
            palette = palette,
            current = current,
            onPick = onPick,
            onEditSwatch = onEditSwatch,
            onEyedropper = onEyedropper,
            onAddColour = onAddColour,
        )
        Text(
            text = "Right-click swatch to edit or remove",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        LineStylePicker(lineStyle = lineStyle, onPick = onLineStyle)
    }
}

@Composable
private fun SwatchRow(
    palette: List<Int>,
    current: Int,
    onPick: (Int) -> Unit,
    onEditSwatch: (Int) -> Unit,
    onEyedropper: () -> Unit,
    onAddColour: () -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkSlotMetrics.swatchGap),
    ) {
        palette.forEachIndexed { index, colour ->
            ColourSwatch(
                colour = colour,
                current = current,
                onPick = onPick,
                onRightClick = { onEditSwatch(index) },
            )
        }
        Spacer(Modifier.width(2.dp))
        EyedropperSwatch(onEyedropper = onEyedropper)
        AddSwatch(onAdd = onAddColour)
    }
}

/**
 * The palette's stored colours as one scrolling row — what the selection bar's **Recolour** strip hangs
 * under the bar, and the swatches the pen's flyout draws.
 *
 * Shared rather than re-cut: the window must not end up with two palettes that drift apart in size or
 * mark, and a strip under a 32 dp bar is exactly the size the flyout already uses.
 */
@Composable
internal fun PaletteStrip(
    colours: List<Int>,
    current: Int?,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkSlotMetrics.swatchGap),
    ) {
        for (colour in colours) ColourSwatch(colour = colour, current = current, onPick = onPick)
    }
}

/** One colour: the capsule slot, its ring, and the ink itself. Right-click opens edit/remove. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ColourSwatch(colour: Int, current: Int?, onPick: (Int) -> Unit, onRightClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(InkSlotMetrics.swatchSize + InkSlotMetrics.swatchRing * 2)
            .background(
                if (colour == current) DesktopTheme.activeSlot else Color.Transparent,
                CircleShape,
            )
            .hoverFill(CircleShape, active = colour == current)
            .padding(InkSlotMetrics.swatchRing)
            .background(Color(colour), CircleShape)
            .border(1.dp, DesktopTheme.inkMuted, CircleShape)
            .onPointerEvent(PointerEventType.Press) { event ->
                val change = event.changes.firstOrNull() ?: return@onPointerEvent
                if (onRightClick != null && event.buttons.isSecondaryPressed) {
                    change.consume()
                    onRightClick()
                }
            }
            .pointerInput(colour) { detectTapGestures { onPick(colour) } },
    )
}

/**
 * The pen's **line style** as four compact glyph-only controls with hairline borders and hover
 * tooltips — shared by [StrokeFlyout], [PaletteFlyout], and the selection bar's style strip.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun LineStylePicker(lineStyle: LineStyle?, onPick: (LineStyle) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((style, label) in LINE_STYLE_LABELS) {
            var hovered by remember { mutableStateOf(false) }
            val picked = style == lineStyle
            val ink = if (picked) DesktopTheme.ink else DesktopTheme.inkSecondary
            val border = if (picked) DesktopTheme.accent.copy(alpha = 0.55f) else DesktopTheme.hairline
            Box {
                Box(
                    Modifier
                        .size(width = 34.dp, height = 28.dp)
                        .background(
                            if (picked) DesktopTheme.activeSlot else DesktopTheme.panel.copy(alpha = 0.45f),
                            DesktopTheme.controlShape,
                        )
                        .border(1.dp, border, DesktopTheme.controlShape)
                        .hoverFill(DesktopTheme.controlShape, active = picked)
                        .onPointerEvent(PointerEventType.Enter) { hovered = true }
                        .onPointerEvent(PointerEventType.Exit) { hovered = false }
                        .pointerInput(style) { detectTapGestures { onPick(style) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(width = 20.dp, height = 8.dp)) {
                        val y = size.height / 2f
                        val stroke = 1.8.dp.toPx()
                        val effect = when (style) {
                            LineStyle.PLAIN -> null
                            LineStyle.DASHED -> androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                floatArrayOf(5.dp.toPx(), 2.5.dp.toPx()), 0f,
                            )
                            LineStyle.DASH_DOT -> androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                floatArrayOf(6.dp.toPx(), 2.dp.toPx(), 1.2.dp.toPx(), 2.dp.toPx()), 0f,
                            )
                            LineStyle.DOTTED -> androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                floatArrayOf(1.dp.toPx(), 2.5.dp.toPx()), 0f,
                            )
                        }
                        drawLine(
                            color = ink,
                            start = Offset(stroke / 2f, y),
                            end = Offset(size.width - stroke / 2f, y),
                            strokeWidth = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            pathEffect = effect,
                        )
                    }
                }
                if (hovered) {
                    StripPill(label = label, accent = "", offset = IntOffset(0, 34))
                }
            }
        }
    }
}

/** The four patterns the pen can write, and the words the chip row prints. */
private val LINE_STYLE_LABELS: List<Pair<LineStyle, String>> = listOf(
    LineStyle.PLAIN to "Solid",
    LineStyle.DASHED to "Dashed",
    LineStyle.DASH_DOT to "Dash-dot",
    LineStyle.DOTTED to "Dotted",
)

/**
 * The editable custom slot: filled with the colour the user defined, or an empty ring carrying the pencil
 * when it holds nothing. A tap on a set slot picks it, a tap on the empty one opens the panel — and a
 * long press redefines it either way, the same gesture the tablet's palette teaches.
 */
@Composable
private fun CustomSwatch(custom: Int?, onPick: (Int) -> Unit, onEdit: () -> Unit) {
    val side = InkSlotMetrics.swatchSize + InkSlotMetrics.swatchRing * 2
    Box(
        Modifier
            .size(side)
            // The same 22 dp disc inside the same 2 dp ring a stored swatch wears, so the custom slot is
            // one of the row rather than a bigger circle beside it.
            .hoverFill(CircleShape)
            .padding(InkSlotMetrics.swatchRing)
            .background(custom?.let(::Color) ?: Color.Transparent, CircleShape)
            .border(
                1.dp,
                if (custom == null) DesktopTheme.hairline else DesktopTheme.inkMuted,
                CircleShape,
            )
            .pointerInput(custom) {
                detectTapGestures(
                    onTap = { if (custom == null) onEdit() else onPick(custom) },
                    onLongPress = { onEdit() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (custom == null) {
            Canvas(Modifier.size(12.dp)) {
                drawToolGlyph(DesktopTool.PEN, DesktopTheme.inkSecondary)
            }
        }
    }
}

/** Live on-canvas eyedropper trigger swatch. */
@Composable
private fun EyedropperSwatch(onEyedropper: () -> Unit) {
    val side = InkSlotMetrics.swatchSize + InkSlotMetrics.swatchRing * 2
    Box(
        Modifier
            .size(side)
            .hoverFill(CircleShape)
            .padding(InkSlotMetrics.swatchRing)
            .border(1.dp, DesktopTheme.hairline, CircleShape)
            .pointerInput(Unit) { detectTapGestures { onEyedropper() } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(13.dp)) { drawChromeGlyph(ChromeGlyph.EYEDROPPER, DesktopTheme.inkSecondary) }
    }
}

/** The add-colour swatch: a plus in a hairline ring, opening the panel on a colour to append. */
@Composable
private fun AddSwatch(onAdd: () -> Unit) {
    val side = InkSlotMetrics.swatchSize + InkSlotMetrics.swatchRing * 2
    Box(
        Modifier
            .size(side)
            .hoverFill(CircleShape)
            .padding(InkSlotMetrics.swatchRing)
            .border(1.dp, DesktopTheme.hairline, CircleShape)
            .pointerInput(Unit) { detectTapGestures { onAdd() } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp)) { drawChromeGlyph(ChromeGlyph.ADD, DesktopTheme.accent) }
    }
}

/** The three width slots as one compact horizontal row beside the line-style glyphs. */
@Composable
private fun WidthRow(
    ink: DesktopInk,
    widths: List<Float> = PenPalette.DEFAULT_WIDTHS,
    onPick: (Float) -> Unit,
) {
    val picked = if (widths == PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS) {
        PenPalette.highlighterWidthSlot(ink.width, widths)
    } else {
        PenPalette.widthSlot(ink.width, widths)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        widths.forEachIndexed { index, width ->
            val active = index == picked
            val border = if (active) DesktopTheme.accent.copy(alpha = 0.55f) else DesktopTheme.hairline
            Row(
                Modifier
                    .height(28.dp)
                    .background(
                        if (active) DesktopTheme.activeSlot else DesktopTheme.panel.copy(alpha = 0.45f),
                        DesktopTheme.controlShape,
                    )
                    .border(1.dp, border, DesktopTheme.controlShape)
                    .hoverFill(DesktopTheme.controlShape, active = active)
                    .pointerInput(width) { detectTapGestures { onPick(width) } }
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    Modifier
                        .size(dotSize(width, widths).coerceAtMost(12.dp))
                        .background(Color(ink.colour), CircleShape)
                        .border(1.dp, DesktopTheme.inkMuted, CircleShape),
                )
                Text(
                    text = PenPalette.WIDTH_LABELS.getOrElse(index) { "${index + 1}" },
                    color = if (active) DesktopTheme.ink else DesktopTheme.inkSecondary,
                    style = DesktopTheme.numeric,
                )
            }
        }
    }
}

/** Where a flyout opens: past the slot on the strip's free side, in pixels from the slot's origin. */
@Composable
private fun flyoutOffset(side: StripSide): IntOffset {
    val density = LocalDensity.current
    val slotPx = with(density) { ToolStripMetrics.slotSize.roundToPx() }
    val gapPx = with(density) { ToolStripMetrics.tooltipGap.roundToPx() }
    return when (side) {
        StripSide.RIGHT -> IntOffset(slotPx + gapPx, 0)
        StripSide.BELOW -> IntOffset(0, slotPx + gapPx)
    }
}
