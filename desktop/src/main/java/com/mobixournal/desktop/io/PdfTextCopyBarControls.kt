package com.mobixournal.desktop.io

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.design.ToolGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.SmoothHorizontalExpandVisibility
import com.mobixournal.desktop.tools.desktopStateTween
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.render.PdfAnnotationKind

internal val PDF_BAR_BUTTON_SIZE = 26.dp
private val PDF_BAR_INNER_SIZE = 24.dp
private val PDF_BAR_DOT_SLOT = 24.dp
private val PDF_BAR_DOT_FACE = 16.dp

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
    val bg by animateColorAsState(
        targetValue = if (selected) DesktopTheme.activeSlot else Color.Transparent,
        animationSpec = desktopStateTween(),
    )
    val tint by animateColorAsState(
        targetValue = when {
            !enabled -> DesktopTheme.ink.copy(alpha = 0.40f)
            selected -> DesktopTheme.accent
            else -> DesktopTheme.ink
        },
        animationSpec = desktopStateTween(),
    )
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
                Canvas(Modifier.size(15.dp)) {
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
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val ring by animateColorAsState(
        targetValue = if (expanded || showFocus) DesktopTheme.accent else DesktopTheme.hairline,
        animationSpec = desktopStateTween(),
    )
    val dotColor by animateColorAsState(
        targetValue = Color(argb).copy(alpha = if (enabled) 1f else 0.40f),
        animationSpec = desktopStateTween(),
    )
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
        DesktopTooltip(label = "Choose colour", visible = hovered)
    }
}

@Composable
internal fun ExpandableQuickColourDrawer(
    visible: Boolean,
    kind: PdfAnnotationKind,
    selectedRgb: Int?,
    enabled: Boolean,
    blockedReason: String?,
    onPickColour: (Int) -> Unit,
) {
    SmoothHorizontalExpandVisibility(visible = visible) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (argb in PenPalette.PDF_QUICK_COLORS) {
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
    val ring by animateColorAsState(
        targetValue = if (selected || showFocus) DesktopTheme.accent else DesktopTheme.hairline,
        animationSpec = desktopStateTween(),
    )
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
    Box {
        Box(
            modifier = Modifier
                .size(PDF_BAR_BUTTON_SIZE)
                .clip(DesktopTheme.controlShape)
                .hoverFill(DesktopTheme.controlShape)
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
            Canvas(Modifier.size(14.dp)) {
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
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val enabled = onClick != null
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
                    Canvas(Modifier.size(13.dp)) { drawChromeGlyph(glyph, DesktopTheme.inkSecondary) }
                }
                Text(
                    text = label,
                    color = if (enabled) DesktopTheme.ink else DesktopTheme.ink.copy(alpha = 0.45f),
                    style = DesktopTheme.label,
                )
            }
        }
        DesktopTooltip(label = label, visible = hovered)
    }
}

private fun PdfAnnotationKind.chromeGlyph(): ChromeGlyph = when (this) {
    PdfAnnotationKind.HIGHLIGHT -> ChromeGlyph.HIGHLIGHT
    PdfAnnotationKind.UNDERLINE -> ChromeGlyph.UNDERLINE
    PdfAnnotationKind.STRIKETHROUGH -> ChromeGlyph.STRIKETHROUGH
}

private fun quickColourName(argb: Int): String = when (argb) {
    PenPalette.YELLOW -> "Yellow"
    PenPalette.GREEN -> "Green"
    PenPalette.BLUE -> "Blue"
    PenPalette.MAGENTA -> "Magenta"
    PenPalette.RED -> "Red"
    else -> "Custom"
}
