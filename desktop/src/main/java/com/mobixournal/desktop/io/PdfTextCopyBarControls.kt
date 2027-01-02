package com.mobixournal.desktop.io

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.design.ToolGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.settings.desktopFocusRing
import com.mobixournal.desktop.tools.ClampedPopupPositionProvider
import com.mobixournal.desktop.tools.DESKTOP_POPUP_MARGIN
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.tools.pointerBarrier
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationPalette

internal val PDF_BAR_BUTTON_SIZE = 28.dp
private val PDF_BAR_INNER_SIZE = 26.dp
private val PDF_BAR_DOT_SLOT = 26.dp
private val PDF_BAR_DOT_FACE = 16.dp

/** Active pen and highlighter palettes supplied to PDF selection/annotation popups without altering `PageCanvas`. */
internal data class DesktopPdfPalettes(
    val pen: List<Int> = PenPalette.COLORS,
    val highlighter: List<Int> = PenPalette.HIGHLIGHTER_COLORS,
)

internal val LocalDesktopPdfPalettes = compositionLocalOf { DesktopPdfPalettes() }

@Composable
internal fun DividerBar() {
    Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(18.dp).background(DesktopTheme.hairline))
}

@Composable
internal fun StyleSlot(
    kind: PdfAnnotationKind,
    selected: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val bg = if (selected) DesktopTheme.activeSlot else Color.Transparent
    val tint = when {
        !enabled -> DesktopTheme.ink.copy(alpha = 0.40f)
        selected -> DesktopTheme.accent
        else -> DesktopTheme.ink
    }
    Box {
        Box(
            modifier = Modifier
                .size(PDF_BAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .onFocusChanged { focused = enabled && it.hasFocus }
                .semantics {
                    contentDescription = kind.label
                    this.selected = selected
                    if (!enabled) {
                        disabled()
                        stateDescription = blockedReason ?: "Unavailable"
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(PDF_BAR_INNER_SIZE)
                    .clip(DesktopTheme.controlShape)
                    .background(if (hovered && enabled && !selected) DesktopTheme.hoverSlot else bg)
                    .border(
                        width = 1.dp,
                        color = if (showFocus || selected) DesktopTheme.accent else Color.Transparent,
                        shape = DesktopTheme.controlShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(16.dp)) {
                    if (kind == PdfAnnotationKind.HIGHLIGHT) drawToolGlyph(ToolGlyph.HIGHLIGHTER, tint)
                    else drawChromeGlyph(kind.chromeGlyph(), tint)
                }
            }
        }
        DesktopTooltip(label = kind.label, visible = hovered)
    }
}

@Composable
internal fun ActiveColourDotTrigger(
    argb: Int,
    expanded: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
    popover: @Composable () -> Unit = {},
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val ring = if (expanded || showFocus) DesktopTheme.accent else DesktopTheme.hairline
    val dotColor = Color(argb).copy(alpha = if (enabled) 1f else 0.40f)
    Box {
        Box(
            modifier = Modifier
                .size(PDF_BAR_DOT_SLOT)
                .clip(CircleShape)
                .hoverFill(CircleShape)
                .onFocusChanged { focused = enabled && it.hasFocus }
                .semantics {
                    contentDescription = "Choose colour"
                    this.selected = expanded
                    if (!enabled) {
                        disabled()
                        stateDescription = blockedReason ?: "Unavailable"
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(PDF_BAR_DOT_FACE)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(width = if (expanded || showFocus) 2.dp else 1.5.dp, color = ring, shape = CircleShape),
            )
        }
        if (!expanded) DesktopTooltip(label = "Choose colour", visible = hovered)
        popover()
    }
}

/**
 * Anchored 5-colour quick popover opened from [ActiveColourDotTrigger] so the parent capsule never
 * changes width or shifts horizontally while picking a colour.
 */
@Composable
internal fun QuickColourPopover(
    visible: Boolean,
    kind: PdfAnnotationKind,
    penPalette: List<Int>,
    highlighterPalette: List<Int>,
    selectedRgb: Int?,
    enabled: Boolean,
    blockedReason: String?,
    onPickColour: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val colors = remember(kind, penPalette, highlighterPalette) {
        PdfAnnotationPalette.quickColorsFor(kind, penPalette, highlighterPalette)
    }
    val density = LocalDensity.current
    val provider = remember(density) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { 6.dp.roundToPx() },
            marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() },
        )
    }
    val barrier = pointerBarrier()
    GlassPopup(
        popupPositionProvider = provider,
        visible = visible,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Row(
            modifier = barrier
                .glassSurface(cornerRadius = DesktopTheme.surfaceRadius)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (argb in colors) {
                val isSelected = selectedRgb != null && (argb and 0x00FFFFFF) == selectedRgb
                QuickColourDot(
                    kind = kind,
                    argb = argb,
                    selected = isSelected,
                    enabled = enabled,
                    blockedReason = blockedReason,
                    onClick = { onPickColour(argb) },
                )
            }
        }
    }
}

@Composable
private fun QuickColourDot(
    kind: PdfAnnotationKind,
    argb: Int,
    selected: Boolean,
    enabled: Boolean,
    blockedReason: String?,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val name = quickColourName(argb)
    val ring = if (selected || showFocus) DesktopTheme.accent else DesktopTheme.hairline
    val ink = Color(argb).copy(alpha = if (enabled) 1f else 0.40f)
    Box {
        Box(
            modifier = Modifier
                .size(PDF_BAR_DOT_SLOT)
                .clip(CircleShape)
                .hoverFill(CircleShape)
                .onFocusChanged { focused = enabled && it.hasFocus }
                .semantics {
                    contentDescription = "Colour: $name"
                    this.selected = selected
                    if (!enabled) {
                        disabled()
                        stateDescription = blockedReason ?: "Unavailable"
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(PDF_BAR_DOT_FACE)
                    .clip(CircleShape)
                    .background(if (kind == PdfAnnotationKind.HIGHLIGHT) ink else DesktopTheme.ink.copy(alpha = 0.08f))
                    .border(width = if (selected || showFocus) 2.dp else 1.dp, color = ring, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when (kind) {
                    PdfAnnotationKind.HIGHLIGHT -> Unit
                    PdfAnnotationKind.UNDERLINE -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(Modifier.width(8.dp).height(1.5.dp).clip(CircleShape).background(DesktopTheme.ink.copy(alpha = 0.35f)))
                        Box(Modifier.width(9.dp).height(2.dp).clip(CircleShape).background(ink))
                    }
                    PdfAnnotationKind.STRIKETHROUGH -> Box(
                        Modifier.width(9.dp).height(2.dp).clip(CircleShape).background(ink),
                    )
                }
            }
        }
        DesktopTooltip(label = name, visible = hovered)
    }
}

@Composable
internal fun IconAction(
    description: String,
    glyph: ChromeGlyph,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    Box {
        Box(
            modifier = Modifier
                .size(PDF_BAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .hoverFill(DesktopTheme.controlShape)
                .desktopFocusRing(focused, DesktopTheme.controlShape, enabled = enabled)
                .semantics {
                    contentDescription = description
                    if (!enabled) disabled()
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                drawChromeGlyph(glyph, if (enabled) tint else tint.copy(alpha = 0.4f))
            }
        }
        DesktopTooltip(label = description, visible = hovered)
    }
}

@Composable
internal fun BarWord(
    label: String,
    glyph: ChromeGlyph?,
    onClick: (() -> Unit)?,
    blockedReason: String? = null,
    shortcut: String = "",
    copiedFeedback: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val enabled = onClick != null
    val shownLabel = if (copiedFeedback) "Copied" else label
    val tint = if (copiedFeedback) DesktopTheme.accent else DesktopTheme.inkSecondary
    Box {
        Box(
            modifier = Modifier
                .heightIn(min = PDF_BAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .onFocusChanged { focused = enabled && it.hasFocus }
                .semantics {
                    if (!enabled) {
                        disabled()
                        stateDescription = blockedReason ?: "Unavailable"
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = { onClick?.invoke() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier
                    .heightIn(min = PDF_BAR_INNER_SIZE)
                    .background(if (hovered && enabled) DesktopTheme.hoverSlot else Color.Transparent, DesktopTheme.controlShape)
                    .border(
                        width = 1.dp,
                        color = if (showFocus) DesktopTheme.accent else Color.Transparent,
                        shape = DesktopTheme.controlShape,
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (glyph != null) {
                    Canvas(Modifier.size(14.dp)) { drawChromeGlyph(glyph, tint) }
                }
                Text(
                    text = shownLabel,
                    color = when {
                        !enabled -> DesktopTheme.ink.copy(alpha = 0.45f)
                        copiedFeedback -> DesktopTheme.accent
                        else -> DesktopTheme.ink
                    },
                    style = DesktopTheme.label,
                )
            }
        }
        if (shortcut.isNotEmpty() && !copiedFeedback) {
            DesktopTooltip(label = label, shortcut = shortcut, visible = hovered)
        }
    }
}

private fun PdfAnnotationKind.chromeGlyph(): ChromeGlyph = when (this) {
    PdfAnnotationKind.HIGHLIGHT -> ChromeGlyph.HIGHLIGHT
    PdfAnnotationKind.UNDERLINE -> ChromeGlyph.UNDERLINE
    PdfAnnotationKind.STRIKETHROUGH -> ChromeGlyph.STRIKETHROUGH
}

internal fun quickColourName(argb: Int): String {
    val opaque = PenPalette.opaque(argb)
    return when (opaque) {
        PenPalette.BLACK -> "Black"
        PenPalette.RED -> "Red"
        PenPalette.GREEN -> "Green"
        PenPalette.BLUE -> "Blue"
        PenPalette.ORANGE -> "Orange"
        PenPalette.YELLOW -> "Yellow"
        PenPalette.MAGENTA -> "Magenta"
        PenPalette.WHITE -> "White"
        PenPalette.CYAN -> "Cyan"
        PenPalette.PASTEL_PINK -> "Pink"
        PenPalette.LAVENDER -> "Lavender"
        else -> "#%06X".format(opaque and 0x00FFFFFF)
    }
}
