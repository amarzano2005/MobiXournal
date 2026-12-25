package com.mobixournal.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.PenPalette
import com.mobixournal.ui.theme.DialogPresence

/**
 * Shared colour state for pickers across the editor: active palette, legacy custom slot (kept for
 * backup/radial-HUD compatibility), and atomic palette mutation helpers.
 */
@Stable
class ColorPaletteState(
    private val settings: AppSettings,
    private val onSettingsChange: (AppSettings) -> Unit,
    private val isHighlighter: Boolean = false,
) {
    /** Legacy user-defined colour slot (kept intact for backups and radial HUD). */
    val custom: Int? get() = settings.customColor

    /** The active tool's palette — [AppSettings.highlighterColors] or [AppSettings.penColors]. */
    val colors: List<Int>
        get() = if (isHighlighter) settings.highlighterColors else settings.penColors

    /** Persist a new colour for the legacy custom slot. */
    fun redefineCustom(color: Int?) = onSettingsChange(settings.copy(customColor = color))

    /** Append [color] to the active palette using shared [PenPalette] rules. */
    fun addColor(color: Int) = onSettingsChange(
        if (isHighlighter) {
            settings.copy(highlighterColors = PenPalette.add(settings.highlighterColors, color))
        } else {
            settings.copy(penColors = PenPalette.add(settings.penColors, color))
        },
    )
}

@Composable
fun rememberColorPaletteState(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    isHighlighter: Boolean = false,
): ColorPaletteState = remember(settings, onSettingsChange, isHighlighter) {
    ColorPaletteState(settings, onSettingsChange, isHighlighter)
}

/**
 * Pure palette update: replace swatch at [index] with opaque [newColor], preserving list order and
 * distinctness, and rekeying any matching pen shortcut in [colorShortcutKeys].
 */
fun editPaletteSwatchSettings(
    settings: AppSettings,
    isHighlighter: Boolean,
    index: Int,
    newColor: Int,
): AppSettings {
    val opaque = PenPalette.opaque(newColor)
    val current = if (isHighlighter) settings.highlighterColors else settings.penColors
    if (index !in current.indices) return settings
    val old = current[index]
    val updated = current.toMutableList().also { it[index] = opaque }.distinct()
    return if (isHighlighter) {
        settings.copy(highlighterColors = updated)
    } else {
        settings.copy(
            penColors = updated,
            colorShortcutKeys = rekeyColorShortcut(settings.colorShortcutKeys, old, opaque),
        )
    }
}

/**
 * Pure atomic swatch edit + selection: replaces swatch [index] with opaque [newColor] and
 * selects it on the active tool's colour slot in one [AppSettings] transform.
 */
fun editAndSelectPaletteSwatchSettings(
    settings: AppSettings,
    isHighlighter: Boolean,
    index: Int,
    newColor: Int,
): AppSettings {
    val opaque = PenPalette.opaque(newColor)
    val withPalette = editPaletteSwatchSettings(settings, isHighlighter, index, opaque)
    return if (isHighlighter) {
        withPalette.copy(highlighterColor = opaque)
    } else {
        withPalette.withColorUsed(opaque)
    }
}

/** Pure palette update: remove swatch at [index], refusing to delete the last remaining colour. */
fun removePaletteSwatchSettings(
    settings: AppSettings,
    isHighlighter: Boolean,
    index: Int,
): AppSettings {
    val current = if (isHighlighter) settings.highlighterColors else settings.penColors
    if (current.size <= 1 || index !in current.indices) return settings
    val updated = current.filterIndexed { i, _ -> i != index }
    return if (isHighlighter) settings.copy(highlighterColors = updated) else settings.copy(penColors = updated)
}

/**
 * Shared colour swatch strip: `[swatches…]` followed by an `8.dp` breathing gap (no divider),
 * optional live **Eyedropper**, and optional **`+`** add-colour button.
 */
@Composable
fun ColorPaletteRows(
    selected: Int?,
    palette: ColorPaletteState,
    onPick: (Int) -> Unit,
    onEditCustom: () -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onAdd: (() -> Unit)? = null,
    onEyedropper: (() -> Unit)? = null,
    onLongClickSwatch: ((Int) -> Unit)? = null,
) {
    val actionCount = (if (onEyedropper != null) 1 else 0) + (if (onAdd != null) 1 else 0)
    val totalCount = palette.colors.size + actionCount
    val extraGap = if (actionCount > 0) 8.dp else 0.dp
    Column(modifier = modifier) {
        if (!compact && onLongClickSwatch != null) {
            PaletteHint("Long-press swatch to edit or remove")
        }
        SwatchRow(compact, totalCount, extraGap) {
            palette.colors.forEachIndexed { index, c ->
                ColorSwatch(
                    color = c,
                    selected = c == selected,
                    onClick = { onPick(c) },
                    onLongClick = onLongClickSwatch?.let { cb -> { cb(index) } },
                    compact = compact,
                )
            }
            if (actionCount > 0) {
                Spacer(Modifier.width(8.dp))
            }
            if (onEyedropper != null) {
                ColorSwatch(
                    color = null,
                    selected = false,
                    onClick = onEyedropper,
                    eyedropper = true,
                    compact = compact,
                )
            }
            if (onAdd != null) {
                ColorSwatch(
                    color = null,
                    selected = false,
                    onClick = onAdd,
                    add = true,
                    compact = compact,
                )
            }
        }
    }
}

/** Legacy HSV dialog helper kept for callers editing the stored custom slot. */
@Composable
fun CustomColorEditor(
    visible: Boolean,
    palette: ColorPaletteState,
    onDismiss: () -> Unit,
    onRedefine: (Int) -> Unit = { palette.redefineCustom(it) },
) {
    DialogPresence(visible) {
        CustomColorPickerDialog(
            initial = palette.custom ?: AppSettings.DEFAULT_CUSTOM_COLOR,
            palette = palette.colors,
            onConfirm = { newColor -> onRedefine(newColor); onDismiss() },
            onDismiss = onDismiss,
        )
    }
}

private val COMPACT_SWATCH = 28.dp
private val COMPACT_SWATCH_GAP = 4.dp
private val COMPACT_STRIP_AIR = 4.dp
private val COMPACT_STRIP_MAX = 360.dp

private fun compactStripWidth(swatches: Int, extraGap: Dp): Dp =
    (COMPACT_STRIP_AIR * 2 + COMPACT_SWATCH * swatches + COMPACT_SWATCH_GAP * (swatches - 1).coerceAtLeast(0) + extraGap)
        .coerceIn(COMPACT_SWATCH, COMPACT_STRIP_MAX)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwatchRow(compact: Boolean = false, swatches: Int = 0, extraGap: Dp = 0.dp, content: @Composable () -> Unit) {
    if (compact) {
        Row(
            modifier = Modifier
                .width(compactStripWidth(swatches, extraGap))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = COMPACT_STRIP_AIR, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(COMPACT_SWATCH_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
        return
    }
    FlowRow(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun PaletteHint(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Move [from]'s shortcut key onto [to] when redefining a palette swatch. */
fun rekeyColorShortcut(keys: Map<Int, String>, from: Int, to: Int): Map<Int, String> {
    if (from == to) return keys
    val key = keys[from] ?: return keys
    return (keys - from) + ((to or 0xFF000000.toInt()) to key)
}
