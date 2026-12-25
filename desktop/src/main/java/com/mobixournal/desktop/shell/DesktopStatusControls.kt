package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.zoomPercentOfWidthFit
import com.mobixournal.desktop.tools.DesktopComboBox
import com.mobixournal.desktop.tools.DesktopSlider
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.gtkBevelBorder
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

/** Shared Classic GTK3 `GtkBox.linked` container: one outer border with internal vertical rules. */
@Composable
internal fun GtkLinkedGroup(
    height: Dp = 22.dp,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .height(height)
            .clip(DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.border, DesktopTheme.controlShape),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Internal vertical `1 dp` separator inside a [GtkLinkedGroup]. */
@Composable
internal fun GtkLinkedDivider() {
    Box(Modifier.width(1.dp).fillMaxHeight().background(DesktopTheme.border))
}

/** One joined button inside a [GtkLinkedGroup], wearing subtle top bevel at rest and recessed fill when active. */
@Composable
internal fun GtkLinkedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    glyph: DesktopChromeGlyph? = null,
    glyphSize: Dp = 11.dp,
    label: String? = null,
    tooltip: String? = null,
    shortcut: String = "",
    active: Boolean = false,
    enabled: Boolean = true,
    horizontalPadding: Dp = 7.dp,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val fill = when {
        active || (pressed && enabled) -> DesktopTheme.recessed
        hovered && enabled -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    val tint = when {
        !enabled -> DesktopTheme.inkMuted
        active || hovered -> DesktopTheme.ink
        glyph != null -> DesktopTheme.chromeInk
        else -> DesktopTheme.inkSecondary
    }
    val showBevel = enabled && !active && !pressed
    val bevelColor = DesktopTheme.bevelHighlight
    Box {
        Box(
            modifier
                .fillMaxHeight()
                .then(if (width != null) Modifier.width(width) else Modifier)
                .background(fill)
                .drawBehind {
                    if (showBevel) {
                        val stroke = 1.dp.toPx()
                        drawLine(
                            color = bevelColor,
                            start = Offset(0f, stroke / 2f),
                            end = Offset(size.width, stroke / 2f),
                            strokeWidth = stroke,
                        )
                    }
                }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { if (tooltip != null) contentDescription = tooltip }
                .alpha(if (enabled) 1f else 0.45f)
                .padding(horizontal = if (width != null) 0.dp else horizontalPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (glyph != null) {
                Canvas(Modifier.size(glyphSize)) { drawDesktopChromeGlyph(glyph, tint) }
            } else if (label != null) {
                Text(
                    text = label,
                    color = tint,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (tooltip != null) {
            DesktopTooltip(label = tooltip, shortcut = shortcut, visible = hovered)
        }
    }
}

/** Approved Variant A linked page control: `Page [ prev | 1 / N | next ]`. */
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
        Text("Page", color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1, softWrap = false)
        GtkLinkedGroup(height = 22.dp) {
            GtkLinkedButton(
                width = 22.dp,
                glyph = DesktopChromeGlyph.CHEVRON_LEFT,
                tooltip = "Previous page",
                enabled = page > 0,
                onClick = { onSelectPage((page - 1).coerceAtLeast(0)) },
            )
            GtkLinkedDivider()
            StatusLinkedPageField(page = page, pageCount = safeCount, onSelectPage = onSelectPage)
            GtkLinkedDivider()
            GtkLinkedButton(
                width = 22.dp,
                glyph = DesktopChromeGlyph.CHEVRON_RIGHT,
                tooltip = "Next page",
                enabled = page + 1 < safeCount,
                onClick = { onSelectPage((page + 1).coerceAtMost(safeCount - 1)) },
            )
        }
    }
}

@Composable
private fun StatusLinkedPageField(
    page: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit,
) {
    val current = page + 1
    var draft by remember(current) { mutableStateOf(current.toString()) }
    var focused by remember { mutableStateOf(false) }
    val owner = remember { Any() }
    DisposableEffect(owner) {
        onDispose {
            WindowKeys.focusControl(owner, false)
            WindowKeys.focusField(owner, false)
        }
    }

    fun commit() {
        val parsed = draft.trim().toIntOrNull()
        if (parsed != null) {
            val target = (parsed - 1).coerceIn(0, pageCount - 1)
            if (target != page) onSelectPage(target)
            draft = (target + 1).toString()
        } else {
            draft = current.toString()
        }
    }

    val digitWidth = when {
        pageCount >= 1000 -> 34.dp
        pageCount >= 100 -> 26.dp
        pageCount >= 10 -> 20.dp
        else -> 16.dp
    }
    Row(
        Modifier
            .fillMaxHeight()
            .background(DesktopTheme.panelField)
            .then(if (focused) Modifier.border(1.dp, DesktopTheme.accent) else Modifier)
            .onFocusChanged {
                val wasFocused = focused
                focused = it.hasFocus
                WindowKeys.focusControl(owner, it.hasFocus)
                WindowKeys.focusField(owner, it.hasFocus)
                if (wasFocused && !it.hasFocus) commit()
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> {
                        val next = (page + 1).coerceAtMost(pageCount - 1)
                        if (next != page) onSelectPage(next)
                        true
                    }
                    Key.DirectionDown -> {
                        val next = (page - 1).coerceAtLeast(0)
                        if (next != page) onSelectPage(next)
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = draft,
            onValueChange = { raw -> draft = raw.filter { it.isDigit() }.take(4) },
            singleLine = true,
            textStyle = DesktopTheme.numeric.copy(
                color = DesktopTheme.ink,
                textAlign = TextAlign.End,
            ),
            cursorBrush = SolidColor(DesktopTheme.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier
                .width(digitWidth)
                .semantics { contentDescription = "Current page" },
        )
        Text(
            text = " / $pageCount",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.numeric,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Linked layer cluster: `Layer [ Layer 1 | eye | + ]`. */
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
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("Layer", color = DesktopTheme.inkSecondary, style = DesktopTheme.label, maxLines = 1, softWrap = false)
        GtkLinkedGroup(height = 22.dp) {
            DesktopComboBox(
                options = ordered,
                selected = active,
                optionLabel = { it.label },
                onSelect = { layers.activate(it.index) },
                height = 22.dp,
                linked = true,
                minMenuWidth = 120.dp,
                maxMenuWidth = 200.dp,
                modifier = Modifier.widthIn(min = 72.dp, max = 128.dp),
            )
            GtkLinkedDivider()
            GtkLinkedButton(
                width = 24.dp,
                glyph = if (active.visible) DesktopChromeGlyph.EYE else DesktopChromeGlyph.EYE_OFF,
                tooltip = if (active.visible) "Hide layer" else "Show layer",
                active = !active.visible,
                onClick = { layers.toggleHidden(active.index, active.visible) },
            )
            GtkLinkedDivider()
            GtkLinkedButton(
                width = 24.dp,
                glyph = DesktopChromeGlyph.PLUS,
                tooltip = "Add layer",
                enabled = !readOnly,
                onClick = layers.addLayer,
            )
        }
    }
}

/** Linked zoom cluster: `[ Fit Width | Fit Page ] | [-] ---o--- [+] 100%`. */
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
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        GtkLinkedGroup(height = 22.dp) {
            GtkLinkedButton(
                label = "Fit Width",
                tooltip = "Fit width",
                shortcut = "Ctrl+1",
                active = fit == FitMode.WIDTH,
                onClick = { onCommand(ShellCommand.FIT_WIDTH) },
            )
            GtkLinkedDivider()
            GtkLinkedButton(
                label = "Fit Page",
                tooltip = "Fit page",
                shortcut = "Ctrl+0",
                active = fit == FitMode.PAGE,
                onClick = { onCommand(ShellCommand.FIT_PAGE) },
            )
        }
        StatusDivider()
        StatusZoomStepButton(
            glyph = DesktopChromeGlyph.MINUS,
            tooltip = "Zoom out",
            shortcut = "Ctrl+-",
            onClick = { onCommand(ShellCommand.ZOOM_OUT) },
        )
        DesktopSlider(
            value = zoomPercentToSliderFraction(currentPct),
            range = 0f..1f,
            onValueChange = { fraction -> onSetZoomPercent(sliderFractionToZoomPercent(fraction)) },
            modifier = Modifier.width(84.dp).height(22.dp),
        )
        StatusZoomStepButton(
            glyph = DesktopChromeGlyph.PLUS,
            tooltip = "Zoom in",
            shortcut = "Ctrl+=",
            onClick = { onCommand(ShellCommand.ZOOM_IN) },
        )
        zoomReadout()
    }
}

@Composable
private fun StatusZoomStepButton(
    glyph: DesktopChromeGlyph,
    tooltip: String,
    shortcut: String,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val fill = when {
        pressed -> DesktopTheme.controlPressed
        hovered -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    val tint = if (hovered) DesktopTheme.ink else DesktopTheme.chromeInk
    Box {
        Box(
            Modifier
                .size(22.dp)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .then(
                    if (!pressed) {
                        Modifier.gtkBevelBorder(DesktopTheme.border, DesktopTheme.bevelHighlight, DesktopTheme.controlRadius)
                    } else {
                        Modifier.border(1.dp, DesktopTheme.border, DesktopTheme.controlShape)
                    },
                )
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = tooltip },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(11.dp)) { drawDesktopChromeGlyph(glyph, tint) }
        }
        DesktopTooltip(label = tooltip, shortcut = shortcut, visible = hovered)
    }
}
