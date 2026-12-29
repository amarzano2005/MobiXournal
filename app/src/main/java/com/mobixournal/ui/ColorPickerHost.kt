package com.mobixournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.mobixournal.design.ColorPaletteSource
import com.mobixournal.design.ColorPickerRules
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.design.PenPalette
import com.mobixournal.render.elementsOnPage
import com.mobixournal.ui.theme.DialogPresence

/** One request shown by the root-mounted [AndroidColorPickerHost]. */
class AndroidColorPickerRequest(
    val title: String,
    val initialArgb: Int,
    val spec: ColorSlotSpec = ColorSlotSpec.PEN_INK,
    val editSwatchIndex: Int? = null,
    val onApply: (argb: Int, saveToPalette: Boolean) -> Unit,
    val onRemove: (() -> Unit)? = null,
)

/**
 * Single root-level controller for the Android Color Studio (`Pick colour` / `Edit colour`).
 *
 * Replaces ad-hoc per-inspector colour dialogs so toolbars, SelectionBar recolour, text
 * formatting, and every living inspector share one modal with `Your palette`, dynamic
 * `On this page` swatches, optional opacity slider, `Save to palette`, and live eyedropper.
 */
class AndroidColorPickerState(
    private val settingsProvider: () -> AppSettings,
    private val onSettingsChange: (AppSettings) -> Unit,
) {
    var request by mutableStateOf<AndroidColorPickerRequest?>(null)
        private set

    fun paletteFor(source: ColorPaletteSource): List<Int> {
        val s = settingsProvider()
        return if (source == ColorPaletteSource.HIGHLIGHTER) s.highlighterColors else s.penColors
    }

    fun open(request: AndroidColorPickerRequest) {
        this.request = request
    }

    fun openEditSwatch(
        index: Int,
        source: ColorPaletteSource = ColorPaletteSource.PEN,
        onApplied: ((Int) -> Unit)? = null,
    ) {
        val s = settingsProvider()
        val isHighlighter = source == ColorPaletteSource.HIGHLIGHTER
        val list = if (isHighlighter) s.highlighterColors else s.penColors
        val existing = list.getOrNull(index) ?: return
        open(
            AndroidColorPickerRequest(
                title = "Edit colour",
                initialArgb = existing,
                spec = if (isHighlighter) ColorSlotSpec.HIGHLIGHTER_INK else ColorSlotSpec.PEN_INK,
                editSwatchIndex = index,
                onApply = { argb, _ ->
                    onSettingsChange(editAndSelectPaletteSwatchSettings(settingsProvider(), isHighlighter, index, argb))
                    onApplied?.invoke(argb)
                },
                onRemove = if (list.size > 1) {
                    { onSettingsChange(removePaletteSwatchSettings(settingsProvider(), isHighlighter, index)) }
                } else null,
            ),
        )
    }

    fun applyPaletteAdd(argb: Int, source: ColorPaletteSource) {
        val s = settingsProvider()
        val opaque = PenPalette.opaque(argb)
        val updated = if (source == ColorPaletteSource.HIGHLIGHTER) {
            s.copy(highlighterColors = PenPalette.add(s.highlighterColors, opaque))
        } else {
            s.copy(penColors = PenPalette.add(s.penColors, opaque))
        }
        onSettingsChange(updated)
    }

    fun dismiss() {
        request = null
    }
}

val LocalColorPickerHost = staticCompositionLocalOf<AndroidColorPickerState?> { null }

val LocalPageColors = staticCompositionLocalOf<List<Int>> { emptyList() }

/**
 * Provides [LocalColorPickerHost] and [LocalPageColors] and mounts [AndroidColorPickerHost]
 * cleanly outside the editor canvas hierarchy.
 */
@Composable
internal fun ProvideColorPickerHost(
    pane: PaneState,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    content: @Composable () -> Unit,
) {
    val latestSettings = androidx.compose.runtime.rememberUpdatedState(settings)
    val latestOnChange = androidx.compose.runtime.rememberUpdatedState(onSettingsChange)
    val pickerState = remember {
        AndroidColorPickerState(
            settingsProvider = { latestSettings.value },
            onSettingsChange = { latestOnChange.value(it) },
        )
    }
    val req = pickerState.request
    val pageColors = remember(req, pane.surface, pane.selectionLiveTick) {
        if (req == null) emptyList()
        else {
            val surface = pane.surface
            val idx = surface?.currentPageIndex() ?: 0
            surface?.elementsOnPage(idx)?.let { ColorPickerRules.extractPageColors(it) }.orEmpty()
        }
    }
    CompositionLocalProvider(
        LocalColorPickerHost provides pickerState,
        LocalPageColors provides pageColors,
    ) {
        content()
        AndroidColorPickerHost(pickerState = pickerState, pageColors = pageColors)
    }
}

@Composable
internal fun AndroidColorPickerHost(
    pickerState: AndroidColorPickerState,
    pageColors: List<Int>,
) {
    val req = pickerState.request
    DialogPresence(req != null) {
        val active = com.mobixournal.ui.theme.rememberClosingArgument(req) ?: return@DialogPresence
        val palette = pickerState.paletteFor(active.spec.paletteSource)
        val initialAlpha = if (active.spec.allowOpacity) {
            val a = (active.initialArgb ushr 24) and 0xFF
            if (a in 1..255) a else active.spec.defaultAlpha
        } else 0xFF
        CustomColorPickerDialog(
            initial = active.initialArgb,
            palette = palette,
            pageColors = pageColors,
            allowOpacity = active.spec.allowOpacity,
            initialAlpha = initialAlpha,
            title = active.title,
            showSaveToPalette = active.editSwatchIndex == null,
            initialSaveToPalette = active.editSwatchIndex == null,
            onConfirm = { picked ->
                if (active.editSwatchIndex == null) {
                    pickerState.applyPaletteAdd(picked, active.spec.paletteSource)
                }
                active.onApply(picked, active.editSwatchIndex == null)
                pickerState.dismiss()
            },
            onConfirmWithSave = { picked, saveToPalette ->
                if (active.editSwatchIndex == null && saveToPalette) {
                    pickerState.applyPaletteAdd(picked, active.spec.paletteSource)
                }
                active.onApply(picked, saveToPalette)
                pickerState.dismiss()
            },
            onDelete = active.onRemove?.let { remove ->
                {
                    remove()
                    pickerState.dismiss()
                }
            },
            canDelete = active.onRemove != null,
            onDismiss = { pickerState.dismiss() },
        )
    }
}
