package com.mobixournal.desktop.tools
import com.mobixournal.desktop.settings.DesktopSpacing
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.settings.PropertyCheckmark
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.shell.HEADER_CONTROL

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.shell.WindowKeys

/** Default width of the right-hand desktop Inspector dock. */
internal val INSPECTOR_WIDTH = 340.dp

/** Header height (`56 dp`), aligned on the strict 4 dp scale. */
internal val LANE_HEADER_HEIGHT = 56.dp

/** Sticky footer height (`48 dp`). */
internal val LANE_FOOTER_HEIGHT = 48.dp

internal val LANE_GROUP_GAP = DesktopSpacing.space4
internal val LANE_HEADING_GAP = DesktopSpacing.space2
internal val LANE_ROW_GAP = DesktopSpacing.space2
internal val LANE_LABEL_GAP = DesktopSpacing.space1
internal val LANE_NAME_GAP = DesktopSpacing.space2
internal val LANE_CHECK_GAP = DesktopSpacing.space2
internal val LANE_ROW_MIN_WIDTH = 120.dp
internal val LANE_NUMBER_FIELD_WIDTH = 72.dp
internal val LANE_BODY_INSET = DesktopSpacing.space4

/**
 * The lane's **header**: compact 16 sp title and 12 sp tabular summary on a single left edge (`16 dp`),
 * closed by a 1 dp hairline.
 */
@Composable
internal fun LaneHeader(
    title: String,
    summary: String?,
    onClose: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(LANE_HEADER_HEIGHT)
                .padding(start = LANE_BODY_INSET, end = DesktopSpacing.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = DesktopTheme.ink,
                    style = DesktopTheme.inspectorTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.numeric,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onClose != null) {
                Spacer(Modifier.width(DesktopSpacing.space2))
                LaneClose(onClose)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
    }
}

/** Sticky inspector footer separated by a 1 dp top hairline, keeping actions right-aligned. */
@Composable
internal fun LaneFooter(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = LANE_FOOTER_HEIGHT)
                .padding(horizontal = LANE_BODY_INSET),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2, Alignment.End),
        ) {
            content()
        }
    }
}

/**
 * Classic GTK3 inspector property group: framed [DesktopGroupBox] when titled (never folds), or a
 * plain padded column when untitled.
 */
@Composable
internal fun SectionCard(
    title: String? = null,
    @Suppress("UNUSED_PARAMETER") first: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (title != null) {
        DesktopGroupBox(
            title = title,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            itemSpacing = LANE_ROW_GAP,
            trailing = trailing,
            content = content,
        )
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LANE_BODY_INSET, vertical = DesktopSpacing.space2),
            verticalArrangement = Arrangement.spacedBy(LANE_ROW_GAP),
            content = content,
        )
    }
}

/** Strict 2-column 50%/50% inspector grid row for paired numeric inputs or checkboxes. */
@Composable
internal fun InspectorPair(
    left: @Composable () -> Unit,
    right: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { left() }
        Box(Modifier.weight(1f)) { right?.invoke() }
    }
}

/** A value the panel only reports (e.g. a component's symbol or composed font face). */
@Composable
internal fun Readout(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
        Spacer(Modifier.width(LANE_NAME_GAP))
        Text(
            value,
            color = DesktopTheme.ink,
            style = DesktopTheme.numeric,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Named control row: label on left, control filling remaining width (stacks below [LANE_ROW_MIN_WIDTH]). */
@Composable
private fun LaneRow(
    label: String,
    nameGap: Dp = LANE_NAME_GAP,
    control: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < LANE_ROW_MIN_WIDTH) {
            Column(Modifier.fillMaxWidth()) {
                Text(label, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                Spacer(Modifier.height(LANE_LABEL_GAP))
                control()
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
                Spacer(Modifier.width(nameGap))
                Box(Modifier.weight(1f)) { control() }
            }
        }
    }
}

/** Full-width compact numeric input with internal prefix and optional unit suffix. */
@Composable
internal fun CompactNumberField(
    prefix: String,
    value: Double,
    suffix: String? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onCommit: (Double) -> Unit,
) {
    var text by remember(value) { mutableStateOf(formatNumber(value)) }
    ValueField(
        initial = text,
        numeric = true,
        prefix = prefix,
        suffix = suffix,
        textAlign = TextAlign.End,
        modifier = modifier,
        onCommit = { entered ->
            parseNumber(entered)?.let { parsed ->
                text = formatNumber(parsed)
                onCommit(parsed)
            }
        },
    )
}

/** Compact draft numeric input for pending placements (writes live as typed for preview). */
@Composable
internal fun CompactDraftField(
    prefix: String,
    value: String,
    suffix: String? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onDraft: (String) -> Unit,
) {
    ValueField(
        initial = value,
        numeric = true,
        prefix = prefix,
        suffix = suffix,
        textAlign = TextAlign.End,
        modifier = modifier,
        onDraft = onDraft,
        onCommit = {},
    )
}

/** Numeric field that commits on `Enter` or focus loss. */
@Composable
internal fun NumberField(label: String, value: Double, onCommit: (Double) -> Unit) {
    CompactNumberField(prefix = label, value = value, onCommit = onCommit)
}

/** Draft numeric field for pending placements. */
@Composable
internal fun NumberDraftField(label: String, value: String, onDraft: (String) -> Unit) {
    CompactDraftField(prefix = label, value = value, onDraft = onDraft)
}

/** [entered] as a number, accepting both decimal comma and full stop. */
internal fun parseNumber(entered: String): Double? =
    entered.trim().replace(',', '.').toDoubleOrNull()

/** A labelled control row. */
@Composable
internal fun Field(
    label: String,
    nameGap: Dp = LANE_NAME_GAP,
    field: @Composable () -> Unit,
) = LaneRow(label, nameGap, field)

/** Text input that commits on `Enter` or focus loss and restores [initial] on `Esc`. */
@Composable
internal fun ValueField(
    initial: String,
    numeric: Boolean = false,
    multiline: Boolean = false,
    prefix: String? = null,
    suffix: String? = null,
    textAlign: TextAlign = TextAlign.Start,
    modifier: Modifier? = null,
    onDraft: (String) -> Unit = {},
    width: Dp? = null,
    onFocused: () -> Unit = {},
    onCommit: (String) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    var focused by remember { mutableStateOf(false) }
    val sizeModifier = modifier ?: if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()
    DesktopTextField(
        value = text,
        onValueChange = { entered ->
            if (!numeric || entered.isEmpty() || entered == "-" || entered == "." || parseNumber(entered) != null) {
                text = entered
                onDraft(entered)
            }
        },
        singleLine = !multiline,
        height = if (multiline) 56.dp else 28.dp,
        prefix = prefix,
        suffix = suffix,
        textAlign = textAlign,
        modifier = sizeModifier
            .onFocusChanged { focus ->
                val had = focused
                focused = focus.isFocused
                if (focus.isFocused && !had) onFocused()
                if (had && !focus.isFocused) onCommit(text)
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        text = initial
                        onDraft(initial)
                        true
                    }
                    else -> false
                }
            },
        typing = true,
        onSubmit = { onCommit(text) },
    )
}

/**
 * Desktop property checkbox row: 16 dp square checkbox **on the left** followed by an 8 dp gap and
 * label, highlighting only the checkbox border on hover/press (never a row-wide mobile wash).
 */
@OptIn(ExperimentalComposeUiApi::class)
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
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier
                .heightIn(min = 28.dp)
                .border(
                    1.dp,
                    if (showFocus) DesktopTheme.accent else Color.Transparent,
                    DesktopTheme.controlShape,
                )
                .onFocusChanged { focused = it.isFocused }
                .toggleable(
                    value = on,
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Checkbox,
                    onValueChange = onToggle,
                )
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PropertyCheckmark(on, hovered = hovered || pressed)
            Spacer(Modifier.width(LANE_CHECK_GAP))
            Text(
                text = label,
                color = DesktopTheme.ink,
                style = DesktopTheme.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A choice in the lane: the window's select capsule and popup menu. */
@Composable
internal fun <T> ChoiceField(
    label: String,
    options: List<T>,
    picked: T,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit,
) {
    Field(label) {
        com.mobixournal.desktop.settings.SettingsChoiceChip(
            options = options,
            picked = picked,
            optionLabel = optionLabel,
            onPick = onPick,
        )
    }
}

/** The lane's close glyph. */
@Composable
internal fun LaneClose(onClick: () -> Unit) = CrossGlyph(
    ink = DesktopTheme.chromeInk,
    description = "Close inspector",
    onClick = onClick,
)

/** A row's remove control (e.g. removing an equation). */
@Composable
internal fun RemoveGlyph(onClick: () -> Unit) = CrossGlyph(
    ink = DesktopTheme.inkSecondary,
    description = "Remove",
    onClick = onClick,
)

@Composable
private fun CrossGlyph(ink: Color, description: String, onClick: () -> Unit) = DesktopIconButton(
    description = description,
    onClick = onClick,
    size = HEADER_CONTROL,
    tooltip = null,
) {
    Canvas(Modifier.size(14.dp)) { drawChromeGlyph(ChromeGlyph.CLOSE, ink) }
}

internal fun formatNumber(value: Double): String = com.mobixournal.render.decimalText(value)

internal fun Double.roundToTenth(): String = String.format(java.util.Locale.ROOT, "%.1f", this)

/**
 * Equation row: `28 dp` bordered swatch selector + compact `f(x)` input with integrated prefix +
 * optional remove control, plus expandable inline swatch palette.
 */
@Composable
internal fun EquationRow(
    label: String,
    source: String,
    colour: Int,
    removable: Boolean,
    selected: Boolean = false,
    onSelect: () -> Unit = {},
    onDraft: (String) -> Unit,
    onCommit: (String) -> Unit = {},
    onColour: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var paletteOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesktopSpacing.space2),
    ) {
        if (selected) {
            Box(Modifier.width(2.dp).height(24.dp).background(DesktopTheme.accent))
        }
        ColourDot(colour = colour, open = paletteOpen) {
            onSelect()
            paletteOpen = !paletteOpen
        }
        ValueField(
            initial = source,
            prefix = label,
            modifier = Modifier.weight(1f),
            onFocused = onSelect,
            onDraft = onDraft,
            onCommit = onCommit,
        )
        if (removable) {
            RemoveGlyph(onRemove)
        }
    }
    if (paletteOpen) {
        ColourRow(current = colour) { picked ->
            onColour(picked)
            paletteOpen = false
        }
    }
}

/** High-contrast 28 dp swatch button housing a 14 dp colour chip with adaptive border contrast. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ColourDot(colour: Int, open: Boolean, onClick: () -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val showFocus = focused && LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box(
        Modifier
            .size(28.dp)
            .background(DesktopTheme.control, DesktopTheme.controlShape)
            .border(
                width = if (open || showFocus) 1.5.dp else 1.dp,
                color = when {
                    showFocus || open -> DesktopTheme.accent
                    hovered -> DesktopTheme.inkMuted
                    else -> DesktopTheme.borderStrong
                },
                shape = DesktopTheme.controlShape,
            )
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .onFocusChanged {
                focused = it.isFocused
                WindowKeys.focusControl(owner, it.isFocused)
            }
            .clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = "Curve colour" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(14.dp)
                .background(Color(colour), DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape),
        )
    }
}
