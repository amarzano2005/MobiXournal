package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.mobixournal.desktop.ink.ColourEditorTarget
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState

/**
 * Hosts the modal **Pick colour** panel over a clickable scrim, keeping its draft alive while the
 * live smooth-loupe eyedropper hides the panel to sample the unobstructed page.
 */
@Composable
internal fun BoxScope.ColourPanelHost(state: DesktopShellState) {
    var lastEdit by remember { mutableStateOf<ColourEditorTarget?>(null) }
    val editing = state.editing
    val swatchIndex = state.inkState.editingSwatchIndex
    var sampleTick by remember(editing, swatchIndex) { mutableIntStateOf(0) }
    var sampled by remember(editing, swatchIndex) { mutableStateOf<Pair<Int, Int>?>(null) }
    var saveToPalette by remember(editing, swatchIndex) { mutableStateOf(true) }
    SideEffect { if (editing != null) lastEdit = editing }
    val sampling = state.eyedropper.active != null
    GlassPresence(visible = editing != null) {
        val target = editing ?: lastEdit ?: return@GlassPresence
        val title = when (target) {
            ColourEditorTarget.CUSTOM -> "Custom colour"
            ColourEditorTarget.EDIT_SWATCH -> "Edit colour"
            ColourEditorTarget.NEW -> "Pick colour"
        }
        val initial = when (target) {
            ColourEditorTarget.CUSTOM -> state.paletteCustom ?: state.ink.colour
            ColourEditorTarget.EDIT_SWATCH -> swatchIndex?.let { state.inkState.activePalette.getOrNull(it) } ?: state.ink.colour
            ColourEditorTarget.NEW -> state.ink.colour
        }
        if (sampling) return@GlassPresence
        Box(
            Modifier
                .fillMaxSize()
                .background(DesktopTheme.scrim)
                .pointerInput(Unit) { detectTapGestures { state.cancelColourEdit() } },
            contentAlignment = Alignment.Center,
        ) {
            ColourPickerPanel(
                title = title,
                initial = initial,
                palette = state.inkState.activePalette,
                showSaveToPalette = target == ColourEditorTarget.NEW,
                initialSaveToPalette = saveToPalette,
                onSaveToPaletteChange = { saveToPalette = it },
                externalSample = sampled,
                onSet = { colour -> state.inkState.commitColour(colour, saveToPalette = true) },
                onSetWithSave = { colour, save -> state.inkState.commitColour(colour, saveToPalette = save) },
                onRemove = if (target == ColourEditorTarget.EDIT_SWATCH && state.inkState.activePalette.size > 1) {
                    { state.inkState.removeEditingSwatch() }
                } else {
                    null
                },
                onPickFromPage = { _ ->
                    state.eyedropper.start(onPicked = { argb ->
                        sampleTick++
                        sampled = sampleTick to argb
                    })
                },
                onCancel = { state.cancelColourEdit() },
            )
        }
    }
}
