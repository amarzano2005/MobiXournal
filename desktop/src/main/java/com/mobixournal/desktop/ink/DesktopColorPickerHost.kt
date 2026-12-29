package com.mobixournal.desktop.ink

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.mobixournal.design.ColorPaletteSource
import com.mobixournal.design.ColorPickerRules
import com.mobixournal.design.ColorSlotSpec
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.ColourPickerPanel
import com.mobixournal.desktop.tools.PointerOwnership
import androidx.compose.runtime.DisposableEffect

/** One request shown by the root-mounted [DesktopColorPickerHost]. */
internal class DesktopColorPickerRequest(
    val title: String,
    val initialArgb: Int,
    val spec: ColorSlotSpec = ColorSlotSpec.PEN_INK,
    val editSwatchIndex: Int? = null,
    val onApply: (argb: Int, saveToPalette: Boolean) -> Unit,
    val onRemove: (() -> Unit)? = null,
)

/**
 * Single root-level controller for the Desktop Color Studio (`Pick colour` / `Edit colour`).
 *
 * Replaces ad-hoc per-inspector colour overlays so every toolbar button, SelectionBar recolour
 * popup, text formatting flyout, and living inspector shares one modal with `Your palette`,
 * `On this page` dynamic colours, optional opacity slider, `Save to palette`, and live eyedropper.
 */
internal class DesktopColorPickerState(
    private val inkState: DesktopInkState,
    private val eyedropper: DesktopEyedropperState,
) {
    var request by mutableStateOf<DesktopColorPickerRequest?>(null)
        private set

    var sampledColor by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private var samplingReturnRequest: DesktopColorPickerRequest? = null
    private var sampleSeq = 0

    fun paletteFor(source: ColorPaletteSource): List<Int> =
        if (source == ColorPaletteSource.HIGHLIGHTER) inkState.highlighterPalette else inkState.palette

    fun addToPalette(argb: Int, source: ColorPaletteSource) {
        inkState.addPaletteColour(argb, isHighlighter = source == ColorPaletteSource.HIGHLIGHTER)
    }

    fun open(request: DesktopColorPickerRequest) {
        sampledColor = null
        this.request = request
    }

    /** Open the studio in Edit Swatch mode for [index] in [source]'s live user palette. */
    fun openEditSwatch(
        index: Int,
        source: ColorPaletteSource = ColorPaletteSource.PEN,
        onApplied: ((Int) -> Unit)? = null,
    ) {
        val list = paletteFor(source)
        val existing = list.getOrNull(index) ?: return
        val isHighlighter = source == ColorPaletteSource.HIGHLIGHTER
        open(
            DesktopColorPickerRequest(
                title = "Edit colour",
                initialArgb = existing,
                spec = if (isHighlighter) ColorSlotSpec.HIGHLIGHTER_INK else ColorSlotSpec.PEN_INK,
                editSwatchIndex = index,
                onApply = { argb, _ ->
                    inkState.definePaletteColour(index, argb, isHighlighter = isHighlighter)
                    onApplied?.invoke(argb)
                },
                onRemove = if (list.size > 1) {
                    { inkState.removePaletteColour(index, isHighlighter = isHighlighter) }
                } else null,
            ),
        )
    }

    fun dismiss() {
        request = null
        samplingReturnRequest = null
        sampledColor = null
    }

    fun startEyedropperForActiveRequest() {
        val active = request ?: return
        samplingReturnRequest = active
        request = null
        eyedropper.start(
            onPicked = { sampled ->
                val resume = samplingReturnRequest ?: return@start
                samplingReturnRequest = null
                sampleSeq++
                sampledColor = sampleSeq to sampled
                request = resume
            },
            onCancelled = {
                val resume = samplingReturnRequest ?: return@start
                samplingReturnRequest = null
                request = resume
            },
        )
    }
}

internal val LocalDesktopColorPicker = staticCompositionLocalOf<DesktopColorPickerState?> { null }

/** Root-mounted modal host rendering the unified Desktop Color Studio above all window chrome. */
@Composable
internal fun DesktopColorPickerHost(
    state: DesktopShellState,
    pickerState: DesktopColorPickerState,
) {
    val req = pickerState.request ?: return
    val isHighlighter = req.spec.paletteSource == ColorPaletteSource.HIGHLIGHTER
    val palette = pickerState.paletteFor(req.spec.paletteSource)
    val pageColors = state.active?.let { tab ->
        runCatching {
            val page = tab.document.page(tab.page)
            ColorPickerRules.extractPageColors(page.layers.flatMap { it.elements })
        }.getOrDefault(emptyList())
    }.orEmpty()
    val initialAlpha = if (req.spec.allowOpacity) {
        val a = (req.initialArgb ushr 24) and 0xFF
        if (a in 1..255) a else req.spec.defaultAlpha
    } else 0xFF

    DisposableEffect(Unit) {
        PointerOwnership.take()
        onDispose { PointerOwnership.release() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(DesktopTheme.scrim)
            .pointerInput(Unit) { detectTapGestures { pickerState.dismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        ColourPickerPanel(
            title = req.title,
            initial = req.initialArgb,
            palette = palette,
            pageColors = pageColors,
            allowOpacity = req.spec.allowOpacity,
            initialAlpha = initialAlpha,
            showSaveToPalette = req.editSwatchIndex == null,
            initialSaveToPalette = req.editSwatchIndex == null,
            externalSample = pickerState.sampledColor,
            onPickFromPage = { _ -> pickerState.startEyedropperForActiveRequest() },
            onRemove = req.onRemove?.let { remove ->
                {
                    remove()
                    pickerState.dismiss()
                }
            },
            onSet = { picked ->
                if (req.editSwatchIndex == null) {
                    state.inkState.addPaletteColour(picked, isHighlighter = isHighlighter)
                }
                req.onApply(picked, req.editSwatchIndex == null)
                pickerState.dismiss()
            },
            onSetWithSave = { picked, saveToPalette ->
                if (req.editSwatchIndex == null && saveToPalette) {
                    state.inkState.addPaletteColour(picked, isHighlighter = isHighlighter)
                }
                req.onApply(picked, saveToPalette)
                pickerState.dismiss()
            },
            onCancel = { pickerState.dismiss() },
        )
    }
}
