package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.settings.PropertyCheckmark
import com.mobixournal.desktop.shell.WindowKeys
import com.mobixournal.format.model.LineStyle

/** Default width of the right-hand calm desktop Inspector dock. */
internal val INSPECTOR_WIDTH = 276.dp

/** Compact `28 dp` header height aligned pixel-for-pixel with `TabStrip` and Left Sidebar header. */
internal val LANE_HEADER_HEIGHT = 28.dp

/** Unified bottom footer height (`38 dp`) for both Create and Edit modes. */
internal val LANE_FOOTER_HEIGHT = 38.dp

/** Quiet borderless tonal input well height (`26 dp`). */
internal val INSPECTOR_WELL_HEIGHT = 26.dp

internal val LANE_ROW_GAP = 6.dp
internal val LANE_SECTION_GAP = 14.dp
internal val LANE_BODY_INSET = DesktopSpacing.space3

/** Borderless `28 dp` inspector header (`Title  meta ... ×`), aligned with `TabStrip`. */
@Composable
internal fun LaneHeader(
    title: String,
    summary: String?,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClose: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(LANE_HEADER_HEIGHT)
            .padding(start = LANE_BODY_INSET, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                color = DesktopTheme.ink,
                style = DesktopTheme.tab,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    color = DesktopTheme.inkMuted,
                    style = DesktopTheme.numeric,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
        trailing?.invoke(this)
        if (onClose != null) {
            LaneClose(onClose)
        }
    }
}

/** Borderless `38 dp` inspector footer (`Cancel`/`Place` in Create, `Revert`/`Done` in Edit). */
@Composable
internal fun LaneFooter(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(LANE_FOOTER_HEIGHT)
            .padding(horizontal = LANE_BODY_INSET),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        content = content,
    )
}

/** Flat gridless inspector section: calm heading + content grouped purely by vertical spacing. */
@Composable
internal fun SectionCard(
    title: String? = null,
    @Suppress("UNUSED_PARAMETER") first: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = LANE_BODY_INSET),
        verticalArrangement = Arrangement.spacedBy(LANE_ROW_GAP),
    ) {
        if (title != null) {
            GroupHeading(
                title = title,
                ink = DesktopTheme.inkSecondary,
                trailing = trailing,
            )
        }
        content()
    }
}

/** Strict 2-column 50%/50% inspector grid row (`gap = 6 dp`). */
@Composable
internal fun InspectorPair(
    left: @Composable () -> Unit,
    right: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LANE_ROW_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { left() }
        Box(Modifier.weight(1f)) { right?.invoke() }
    }
}

/** Tight-bounds checkbox row with `WindowKeys.focusControl` so Spacebar never leaks to shell pan. */
@Composable
internal fun SwitchRow(
    label: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onToggle: (Boolean) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier
                .heightIn(min = 22.dp)
                .border(
                    1.dp,
                    if (showFocus) DesktopTheme.accent else Color.Transparent,
                    DesktopTheme.controlShape,
                )
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, it.isFocused)
                }
                .toggleable(
                    value = on,
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Checkbox,
                    onValueChange = onToggle,
                )
                .padding(horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PropertyCheckmark(on, hovered = hovered || pressed)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (on || hovered) DesktopTheme.ink else DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Equation row inside the calm `Plot` inspector: round colour/style dot + prefix + formula + remove. */
@Composable
internal fun EquationRow(
    label: String,
    source: String,
    colour: Int,
    removable: Boolean,
    lineStyle: LineStyle? = null,
    selected: Boolean = false,
    onSelect: () -> Unit = {},
    onDraft: (String) -> Unit,
    onCommit: (String) -> Unit = {},
    onColour: (Int) -> Unit,
    onLineStyle: ((LineStyle) -> Unit)? = null,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        InspectorTextWell(
            value = source,
            prefix = label,
            monospace = true,
            leading = {
                InspectorEquationDot(
                    colour = colour,
                    lineStyle = lineStyle,
                    onPickLineStyle = onLineStyle,
                    onPickColour = onColour,
                    onOpen = onSelect,
                )
            },
            modifier = Modifier.weight(1f),
            onFocused = onSelect,
            onDraft = onDraft,
            onCommit = onCommit,
        )
        if (removable) {
            RemoveGlyph(onRemove)
        }
    }
}

@Composable
internal fun Readout(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Text(value, color = DesktopTheme.ink, style = DesktopTheme.numeric, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun Field(label: String, field: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) { field() }
    }
}

@Composable
internal fun CompactNumberField(
    prefix: String,
    value: Double,
    suffix: String? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onCommit: (Double) -> Unit,
) = InspectorNumericWell(prefix, value, modifier, suffix, onCommit = onCommit)

@Composable
internal fun CompactDraftField(
    prefix: String,
    value: String,
    suffix: String? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onDraft: (String) -> Unit,
) = InspectorDraftNumericWell(prefix, value, modifier, suffix, onDraft = onDraft)

@Composable
internal fun <T> ChoiceField(
    label: String,
    options: List<T>,
    picked: T,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit,
) = InspectorSelectWell(label, options, picked, optionLabel, onPick = onPick)

@Composable
internal fun LaneClose(onClick: () -> Unit) = CrossGlyph(
    ink = DesktopTheme.inkSecondary,
    description = "Close inspector",
    size = 20.dp,
    glyphSize = 11.dp,
    onClick = onClick,
)

@Composable
internal fun RemoveGlyph(onClick: () -> Unit) = CrossGlyph(
    ink = DesktopTheme.inkMuted,
    description = "Remove",
    size = 20.dp,
    glyphSize = 10.dp,
    onClick = onClick,
)

@Composable
private fun CrossGlyph(
    ink: Color,
    description: String,
    size: Dp,
    glyphSize: Dp,
    onClick: () -> Unit,
) = DesktopIconButton(
    description = description,
    onClick = onClick,
    size = size,
    tooltip = null,
) {
    Canvas(Modifier.size(glyphSize)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, ink) }
}

internal fun parseNumber(entered: String): Double? = entered.trim().replace(',', '.').toDoubleOrNull()
internal fun formatNumber(value: Double): String = com.mobixournal.render.decimalText(value)
internal fun Double.roundToTenth(): String = String.format(java.util.Locale.ROOT, "%.1f", this)

internal class ClampedDropdownBelowProvider(private val dropPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val belowY = anchorBounds.top + dropPx
        val y = if (belowY + popupContentSize.height <= windowSize.height) belowY
        else (anchorBounds.top - popupContentSize.height - 4).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}
