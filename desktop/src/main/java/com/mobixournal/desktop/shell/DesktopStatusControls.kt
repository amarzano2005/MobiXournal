package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.zoomPercentOfWidthFit
import com.mobixournal.desktop.tools.DesktopComboBox
import com.mobixournal.desktop.tools.DesktopSlider
import com.mobixournal.desktop.tools.DesktopSpinBox
import com.mobixournal.desktop.tools.DesktopTooltip
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Logarithmic mapping between zoom percentage (`25%`..`400%`) and slider fraction (`0f`..`1f`),
 * placing `100%` cleanly at `0.5f`.
 */
internal fun zoomPercentToSliderFraction(percent: Int): Float =
    (ln(percent.coerceIn(STATUS_ZOOM_MIN_PCT, STATUS_ZOOM_MAX_PCT) / STATUS_ZOOM_MIN_PCT.toDouble()) / ln(16.0))
        .toFloat()
        .coerceIn(0f, 1f)

/** Inverse of [zoomPercentToSliderFraction]: `0f` -> `25%`, `0.5f` -> `100%`, `1f` -> `400%`. */
internal fun sliderFractionToZoomPercent(fraction: Float): Int =
    (STATUS_ZOOM_MIN_PCT.toDouble() * 16.0.pow(fraction.coerceIn(0f, 1f).toDouble()))
        .roundToInt()
        .coerceIn(STATUS_ZOOM_MIN_PCT, STATUS_ZOOM_MAX_PCT)

private const val STATUS_ZOOM_MIN_PCT = 25
private const val STATUS_ZOOM_MAX_PCT = 400

@Composable
internal fun StatusDivider() {
    Box(
        Modifier
            .padding(horizontal = 6.dp)
            .width(1.dp)
            .height(14.dp)
            .background(DesktopTheme.borderSubtle),
    )
}

@Composable
internal fun StatusPageCluster(
    page: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit,
) {
    val safeCount = pageCount.coerceAtLeast(1)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("Page", color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1)
        DesktopSpinBox(
            value = (page + 1).toDouble(),
            onValueChange = { next ->
                val target = (next.roundToInt() - 1).coerceIn(0, safeCount - 1)
                if (target != page) onSelectPage(target)
            },
            range = 1.0..safeCount.toDouble(),
            step = 1.0,
            decimals = 0,
            height = 20.dp,
            modifier = Modifier.width(50.dp),
        )
        Text("of $safeCount", color = DesktopTheme.inkMuted, style = DesktopTheme.numeric, maxLines = 1)
    }
}

@Composable
internal fun StatusLayerCluster(
    layers: LayerMenuActions,
    readOnly: Boolean,
) {
    if (!layers.canManage || layers.layers.isEmpty()) return
    val active = layers.layers.firstOrNull { it.active } ?: layers.layers.last()
    val ordered = remember(layers.layers) { layers.layers.reversed() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Layer", color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1)
        DesktopComboBox(
            options = ordered,
            selected = active,
            optionLabel = { it.label },
            onSelect = { layers.activate(it.index) },
            height = 20.dp,
            minMenuWidth = 120.dp,
            maxMenuWidth = 200.dp,
            modifier = Modifier.widthIn(max = 128.dp),
        )
        StatusIconButton(
            glyph = if (active.visible) DesktopChromeGlyph.EYE else DesktopChromeGlyph.EYE_OFF,
            tooltip = if (active.visible) "Hide layer" else "Show layer",
            active = !active.visible,
            onClick = { layers.toggleHidden(active.index, active.visible) },
        )
        StatusIconButton(
            glyph = DesktopChromeGlyph.PLUS,
            tooltip = "Add layer",
            enabled = !readOnly,
            onClick = layers.addLayer,
        )
    }
}

@Composable
internal fun StatusZoomCluster(
    zoom: Float,
    widthFitZoom: Float,
    fit: FitMode,
    onCommand: (ShellCommand) -> Unit,
    onSetZoomPercent: (Int) -> Unit,
    zoomReadout: @Composable () -> Unit,
) {
    val currentPct = zoomPercentOfWidthFit(zoom, widthFitZoom)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        StatusIconButton(
            glyph = DesktopChromeGlyph.FIT_WIDTH,
            tooltip = "Fit width",
            shortcut = "Ctrl+1",
            active = fit == FitMode.WIDTH,
            onClick = { onCommand(ShellCommand.FIT_WIDTH) },
        )
        StatusIconButton(
            glyph = DesktopChromeGlyph.FIT_PAGE,
            tooltip = "Fit page",
            shortcut = "Ctrl+0",
            active = fit == FitMode.PAGE,
            onClick = { onCommand(ShellCommand.FIT_PAGE) },
        )
        StatusDivider()
        StatusIconButton(
            glyph = DesktopChromeGlyph.MINUS,
            tooltip = "Zoom out",
            shortcut = "Ctrl+-",
            onClick = { onCommand(ShellCommand.ZOOM_OUT) },
        )
        DesktopSlider(
            value = zoomPercentToSliderFraction(currentPct),
            range = 0f..1f,
            onValueChange = { fraction -> onSetZoomPercent(sliderFractionToZoomPercent(fraction)) },
            modifier = Modifier.width(84.dp).height(20.dp),
        )
        StatusIconButton(
            glyph = DesktopChromeGlyph.PLUS,
            tooltip = "Zoom in",
            shortcut = "Ctrl+=",
            onClick = { onCommand(ShellCommand.ZOOM_IN) },
        )
        zoomReadout()
    }
}

@Composable
private fun StatusIconButton(
    glyph: DesktopChromeGlyph,
    tooltip: String,
    shortcut: String = "",
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val fill = when {
        active -> DesktopTheme.activeSlot
        hovered && enabled -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val border = if (active) DesktopTheme.accent else Color.Transparent
    val tint = when {
        !enabled -> DesktopTheme.inkMuted
        active -> DesktopTheme.accent
        hovered -> DesktopTheme.ink
        else -> DesktopTheme.chromeInk
    }
    Box {
        Box(
            Modifier
                .size(20.dp)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .border(1.dp, border, DesktopTheme.controlShape)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = tooltip }
                .alpha(if (enabled) 1f else 0.45f),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(12.dp)) { drawDesktopChromeGlyph(glyph, tint) }
        }
        DesktopTooltip(label = tooltip, shortcut = shortcut, visible = hovered)
    }
}
