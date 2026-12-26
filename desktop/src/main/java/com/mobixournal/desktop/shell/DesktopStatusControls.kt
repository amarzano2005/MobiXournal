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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.sheet.FitMode
import com.mobixournal.desktop.sheet.zoomPercentOfWidthFit
import com.mobixournal.desktop.tools.DesktopSlider
import com.mobixournal.desktop.tools.DesktopTooltip
import com.mobixournal.desktop.tools.FloatingSurface
import com.mobixournal.desktop.tools.GlassPopup
import com.mobixournal.desktop.tools.glassSurface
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
private val STATUS_FLAT_SHAPE get() = DesktopTheme.controlShape

@Composable
internal fun StatusDivider() {
    Box(
        Modifier
            .padding(horizontal = 6.dp)
            .width(1.dp)
            .height(12.dp)
            .background(DesktopTheme.borderSubtle.copy(alpha = 0.65f)),
    )
}

/** Flat status bar control: no border or background at rest, subtle hover wash on pointer entry. */
@Composable
private fun StatusFlatButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    leadingGlyph: DesktopChromeGlyph? = null,
    leadingGlyphSize: Dp = 11.dp,
    label: String? = null,
    trailingGlyph: DesktopChromeGlyph? = null,
    tooltip: String? = null,
    shortcut: String = "",
    active: Boolean = false,
    enabled: Boolean = true,
    horizontalPadding: Dp = 6.dp,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val fill = when {
        pressed && enabled -> DesktopTheme.controlPressed
        (hovered || active) && enabled -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> DesktopTheme.inkMuted
        hovered || active -> DesktopTheme.ink
        else -> DesktopTheme.inkSecondary
    }
    Box {
        Row(
            modifier
                .height(20.dp)
                .then(if (width != null) Modifier.width(width) else Modifier)
                .clip(STATUS_FLAT_SHAPE)
                .background(fill, STATUS_FLAT_SHAPE)
                .border(1.dp, if (showFocus) DesktopTheme.accent else Color.Transparent, STATUS_FLAT_SHAPE)
                .onFocusChanged { focused = it.isFocused }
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            if (leadingGlyph != null) {
                Canvas(Modifier.size(leadingGlyphSize)) { drawDesktopChromeGlyph(leadingGlyph, tint) }
            }
            if (label != null) {
                Text(
                    text = label,
                    color = tint,
                    style = DesktopTheme.label,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailingGlyph != null) {
                Canvas(Modifier.size(9.dp)) { drawDesktopChromeGlyph(trailingGlyph, tint.copy(alpha = 0.7f)) }
            }
        }
        if (tooltip != null) {
            DesktopTooltip(label = tooltip, shortcut = shortcut, visible = hovered)
        }
    }
}

/** Flat Proposal B page readout: `Page [1] / N` with inline editing (arrows live in the top toolbar). */
@Composable
internal fun StatusPageCluster(
    page: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit,
) {
    val safeCount = pageCount.coerceAtLeast(1)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.padding(horizontal = 2.dp),
    ) {
        Text("Page", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1, softWrap = false)
        StatusFlatPageField(page = page, pageCount = safeCount, onSelectPage = onSelectPage)
        Text(
            text = "/ $safeCount",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.numeric,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun StatusFlatPageField(
    page: Int,
    pageCount: Int,
    onSelectPage: (Int) -> Unit,
) {
    val current = page + 1
    var draft by remember(current) { mutableStateOf(current.toString()) }
    var focused by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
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

    val fieldWidth = when {
        pageCount >= 1000 -> 34.dp
        pageCount >= 100 -> 28.dp
        else -> 22.dp
    }
    val fill = when {
        focused -> DesktopTheme.panelField
        hovered -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    Box(
        Modifier
            .width(fieldWidth)
            .height(18.dp)
            .clip(STATUS_FLAT_SHAPE)
            .background(fill, STATUS_FLAT_SHAPE)
            .border(1.dp, if (focused) DesktopTheme.accent else Color.Transparent, STATUS_FLAT_SHAPE)
            .pointerHoverIcon(PointerIcon.Text)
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
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = draft,
            onValueChange = { raw -> draft = raw.filter { it.isDigit() }.take(4) },
            singleLine = true,
            interactionSource = interactions,
            textStyle = DesktopTheme.numeric.copy(
                color = DesktopTheme.ink,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(DesktopTheme.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Current page" },
        )
    }
}

/** Flat Proposal B layer selector with upward popup (`+ New layer`) and flat visibility eye toggle. */
@Composable
internal fun StatusLayerCluster(
    layers: LayerMenuActions,
    readOnly: Boolean,
) {
    if (!layers.canManage || layers.layers.isEmpty()) return
    val active = layers.layers.firstOrNull { it.active } ?: layers.layers.last()
    val ordered = remember(layers.layers) { layers.layers.reversed() }
    var menuOpen by remember { mutableStateOf(false) }
    val gapPx = with(LocalDensity.current) { 6.dp.roundToPx() }
    val positionProvider = remember(gapPx) { AboveAnchorPopupProvider(gapPx) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box {
            StatusFlatButton(
                leadingGlyph = DesktopChromeGlyph.LAYERS,
                leadingGlyphSize = 11.dp,
                label = active.label,
                trailingGlyph = DesktopChromeGlyph.CHEVRON_DOWN,
                tooltip = "Active layer",
                active = menuOpen,
                onClick = { menuOpen = !menuOpen },
                modifier = Modifier.widthIn(max = 156.dp),
            )
            GlassPopup(
                popupPositionProvider = positionProvider,
                visible = menuOpen,
                onDismissRequest = { menuOpen = false },
                properties = FloatingSurface,
            ) {
                StatusLayerPopupContent(
                    ordered = ordered,
                    readOnly = readOnly,
                    onActivate = { index ->
                        menuOpen = false
                        layers.activate(index)
                    },
                    onAddLayer = {
                        menuOpen = false
                        layers.addLayer()
                    },
                )
            }
        }
        StatusFlatButton(
            width = 20.dp,
            leadingGlyph = if (active.visible) DesktopChromeGlyph.EYE else DesktopChromeGlyph.EYE_OFF,
            leadingGlyphSize = 12.dp,
            tooltip = if (active.visible) "Hide layer" else "Show layer",
            onClick = { layers.toggleHidden(active.index, active.visible) },
            modifier = Modifier.alpha(if (active.visible) 1f else 0.5f),
        )
    }
}

@Composable
private fun StatusLayerPopupContent(
    ordered: List<LayerRowInfo>,
    readOnly: Boolean,
    onActivate: (Int) -> Unit,
    onAddLayer: () -> Unit,
) {
    Column(
        Modifier
            .glassSurface()
            .widthIn(min = 148.dp, max = 220.dp)
            .padding(4.dp),
    ) {
        ordered.forEach { layer ->
            StatusLayerPopupRow(
                label = layer.label,
                picked = layer.active,
                onClick = { onActivate(layer.index) },
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 4.dp)
                .height(1.dp)
                .background(DesktopTheme.borderSubtle),
        )
        StatusLayerPopupRow(
            label = "+ New layer",
            picked = false,
            enabled = !readOnly,
            onClick = onAddLayer,
        )
    }
}

@Composable
private fun StatusLayerPopupRow(
    label: String,
    picked: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val tint = when {
        !enabled -> DesktopTheme.inkMuted
        picked -> DesktopTheme.accent
        else -> DesktopTheme.ink
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clip(STATUS_FLAT_SHAPE)
            .background(if (hovered && enabled) DesktopTheme.hoverSlot else Color.Transparent, STATUS_FLAT_SHAPE)
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = tint,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (picked) {
            Canvas(Modifier.size(10.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.accent) }
        } else {
            Spacer(Modifier.size(10.dp))
        }
    }
}

private class AboveAnchorPopupProvider(private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = (anchorBounds.top - popupContentSize.height - gapPx).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}

/** Flat Proposal B zoom cluster: 1-click `Fit width`/`Fit page` toggle | `-` slim slider `+` `100%`. */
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
    val showingFitPage = fit == FitMode.PAGE || fit == FitMode.AUTO
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StatusFlatButton(
            leadingGlyph = if (showingFitPage) DesktopChromeGlyph.FIT_PAGE else DesktopChromeGlyph.FIT_WIDTH,
            leadingGlyphSize = 11.dp,
            label = if (showingFitPage) "Fit page" else "Fit width",
            tooltip = if (fit == FitMode.WIDTH) "Switch to fit page" else "Switch to fit width",
            shortcut = if (fit == FitMode.WIDTH) "Ctrl+0" else "Ctrl+1",
            onClick = {
                onCommand(if (fit == FitMode.WIDTH) ShellCommand.FIT_PAGE else ShellCommand.FIT_WIDTH)
            },
        )
        StatusDivider()
        StatusFlatButton(
            width = 20.dp,
            leadingGlyph = DesktopChromeGlyph.MINUS,
            leadingGlyphSize = 10.dp,
            tooltip = "Zoom out",
            shortcut = "Ctrl+-",
            onClick = { onCommand(ShellCommand.ZOOM_OUT) },
        )
        DesktopSlider(
            value = zoomPercentToSliderFraction(currentPct),
            range = 0f..1f,
            onValueChange = { fraction -> onSetZoomPercent(sliderFractionToZoomPercent(fraction)) },
            slim = true,
            modifier = Modifier.width(72.dp).height(20.dp),
        )
        StatusFlatButton(
            width = 20.dp,
            leadingGlyph = DesktopChromeGlyph.PLUS,
            leadingGlyphSize = 10.dp,
            tooltip = "Zoom in",
            shortcut = "Ctrl+=",
            onClick = { onCommand(ShellCommand.ZOOM_IN) },
        )
        zoomReadout()
    }
}
