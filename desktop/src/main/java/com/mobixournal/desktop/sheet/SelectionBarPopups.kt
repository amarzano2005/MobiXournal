package com.mobixournal.desktop.sheet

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.desktopFocusRing
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.LineStylePicker
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.format.model.LineStyle
import java.util.Locale

/** The bar's compact desktop square, in dp (matches header controls). */
internal val BAR_BUTTON = 28.dp

/** The glyph inside it, in dp. */
internal val BAR_GLYPH = 16.dp

/** One square control: 28 dp, Classic GTK3 hover/active state, keyboard focusable, accessible tooltip. */
@Composable
internal fun BarButton(
    glyph: ChromeGlyph,
    enabled: Boolean,
    tooltip: String,
    shortcut: String,
    active: Boolean = false,
    accented: Boolean = false,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    val currentOnClick by rememberUpdatedState(onClick)
    val fill = when {
        active -> DesktopTheme.activeSlot
        hovered && enabled -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val borderColor = if (active) DesktopTheme.accent else Color.Transparent
    val tint = when {
        !enabled -> DesktopTheme.chromeInk.copy(alpha = 0.32f)
        accented || active -> DesktopTheme.accent
        else -> DesktopTheme.chromeInk
    }
    Box {
        Box(
            Modifier
                .size(BAR_BUTTON)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .border(1.dp, borderColor, DesktopTheme.controlShape)
                .desktopFocusRing(focused, DesktopTheme.controlShape, enabled = enabled)
                .onFocusChanged { WindowKeys.focusControl(owner, it.isFocused) }
                .semantics {
                    contentDescription = tooltip
                    if (!enabled) disabled()
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = { currentOnClick() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(BAR_GLYPH)) {
                drawChromeGlyph(glyph, tint)
            }
        }
        DesktopTooltip(label = tooltip, shortcut = shortcut, visible = hovered)
    }
}

@Composable
internal fun WidthAndStyleStrip(
    widths: List<Float>,
    currentWidthPt: Float?,
    onPickWidth: (Float) -> Unit,
    supportsLineStyle: Boolean,
    currentLineStyle: LineStyle?,
    onPickLineStyle: (LineStyle) -> Unit,
) {
    val maxWidth = widths.maxOrNull()?.takeIf { it > 0f } ?: 2.6f
    Column(
        Modifier.glassSurface(cornerRadius = DesktopTheme.surfaceRadius).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            widths.forEachIndexed { index, width ->
                val interactions = remember { MutableInteractionSource() }
                val hovered by interactions.collectIsHoveredAsState()
                val active = currentWidthPt != null && kotlin.math.abs(width - currentWidthPt) <= 0.05f
                val border = if (active) DesktopTheme.accent else DesktopTheme.border
                val label = PenPalette.WIDTH_LABELS.getOrElse(index) { "${index + 1}" }
                val barHeight = if (maxWidth > 6f) ((width / maxWidth) * 6f).coerceIn(1.5f, 6f).dp else width.coerceIn(1f, 6f).dp
                Row(
                    Modifier
                        .height(28.dp)
                        .clip(DesktopTheme.controlShape)
                        .background(
                            when {
                                active -> DesktopTheme.activeSlot
                                hovered -> DesktopTheme.controlHover
                                else -> DesktopTheme.control
                            },
                            DesktopTheme.controlShape,
                        )
                        .border(1.dp, border, DesktopTheme.controlShape)
                        .semantics { contentDescription = "$label ${formatWidthPt(width)} pt" }
                        .clickable(
                            interactionSource = interactions,
                            indication = null,
                            role = Role.Button,
                            onClick = { onPickWidth(width) },
                        )
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .width(14.dp)
                            .height(barHeight)
                            .background(DesktopTheme.chromeInk, DesktopTheme.controlShape),
                    )
                    Text(
                        text = "$label · ${formatWidthPt(width)} pt",
                        color = DesktopTheme.ink,
                        style = DesktopTheme.numeric,
                    )
                }
            }
        }
        if (supportsLineStyle) {
            LineStylePicker(
                lineStyle = currentLineStyle,
                onPick = onPickLineStyle,
            )
        }
    }
}

/** Popup offering the 6 alignments and 2 distributions for multi-element selections. */
@Composable
internal fun AlignDistributeStrip(
    canAlign: Boolean,
    canDistribute: Boolean,
    onAction: (SelectionAction) -> Unit,
) {
    Column(
        Modifier.glassSurface(cornerRadius = DesktopTheme.surfaceRadius).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Align", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ALIGNMENTS.forEach { action ->
                BarButton(
                    glyph = action.alignGlyph(),
                    enabled = canAlign,
                    tooltip = action.alignLabel(),
                    shortcut = "",
                    onClick = { onAction(action) },
                )
            }
        }
        Box(Modifier.width(176.dp).height(1.dp).background(DesktopTheme.hairline))
        Text("Distribute", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DISTRIBUTIONS.forEach { action ->
                BarButton(
                    glyph = action.alignGlyph(),
                    enabled = canDistribute,
                    tooltip = action.alignLabel(),
                    shortcut = "",
                    onClick = { onAction(action) },
                )
            }
        }
    }
}

private fun SelectionAction.alignGlyph(): ChromeGlyph = when (this) {
    SelectionAction.ALIGN_LEFT -> ChromeGlyph.ALIGN_LEFT
    SelectionAction.ALIGN_H_CENTRE -> ChromeGlyph.ALIGN_H_CENTRE
    SelectionAction.ALIGN_RIGHT -> ChromeGlyph.ALIGN_RIGHT
    SelectionAction.ALIGN_TOP -> ChromeGlyph.ALIGN_TOP
    SelectionAction.ALIGN_V_MIDDLE -> ChromeGlyph.ALIGN_V_MIDDLE
    SelectionAction.ALIGN_BOTTOM -> ChromeGlyph.ALIGN_BOTTOM
    SelectionAction.DISTRIBUTE_H -> ChromeGlyph.DISTRIBUTE_H
    SelectionAction.DISTRIBUTE_V -> ChromeGlyph.DISTRIBUTE_V
    else -> ChromeGlyph.ALIGN_LEFT
}

private fun SelectionAction.alignLabel(): String = when (this) {
    SelectionAction.ALIGN_LEFT -> "Align left"
    SelectionAction.ALIGN_H_CENTRE -> "Center horizontally"
    SelectionAction.ALIGN_RIGHT -> "Align right"
    SelectionAction.ALIGN_TOP -> "Align top"
    SelectionAction.ALIGN_V_MIDDLE -> "Center vertically"
    SelectionAction.ALIGN_BOTTOM -> "Align bottom"
    SelectionAction.DISTRIBUTE_H -> "Distribute horizontally"
    SelectionAction.DISTRIBUTE_V -> "Distribute vertically"
    else -> "Align"
}

private fun formatWidthPt(pt: Float): String {
    val s = "%.2f".format(Locale.US, pt)
    return if ('.' in s) s.trimEnd('0').trimEnd('.') else s
}
