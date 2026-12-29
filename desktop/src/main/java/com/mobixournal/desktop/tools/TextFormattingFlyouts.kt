package com.mobixournal.desktop.tools

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.settings.DesktopTheme
import kotlin.math.abs

private val RIBBON_SIZES = listOf(9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 36, 48)

@Composable
private fun rememberFlyoutProvider(): ClampedPopupPositionProvider {
    val density = LocalDensity.current
    return remember(density) {
        ClampedPopupPositionProvider(
            gapPx = with(density) { 4.dp.roundToPx() },
            marginPx = with(density) { DESKTOP_POPUP_MARGIN.roundToPx() },
        )
    }
}

@Composable
internal fun FontPickerFlyout(selectedFont: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val provider = rememberFlyoutProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = MenuSurface) {
        LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
        Column(
            Modifier
                .width(220.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.focusRequester(searchFocus),
                textStyle = DesktopTheme.label.copy(color = DesktopTheme.ink),
                cursorBrush = SolidColor(DesktopTheme.accent),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .clip(DesktopTheme.controlShape)
                            .background(DesktopTheme.panelField)
                            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) Text("Search fonts…", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                        inner()
                    }
                },
            )
            Box(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                    ALL_TEXT_FAMILIES.filter { it.contains(query, ignoreCase = true) }.forEach { fam ->
                        val active = fam.equals(selectedFont, ignoreCase = true)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(DesktopTheme.popupRowShape)
                                .hoverFill(DesktopTheme.popupRowShape)
                                .clickable { onPick(fam) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = fam,
                                color = if (active) DesktopTheme.accent else DesktopTheme.ink,
                                style = DesktopTheme.label.copy(fontFamily = textFontFamily(fam)),
                            )
                        }
                    }
                }
                if (scroll.maxValue > 0) {
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(scroll),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SizePickerFlyout(selectedSize: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val provider = rememberFlyoutProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(80.dp)
                .heightIn(max = 220.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .verticalScroll(rememberScrollState())
                .padding(DesktopTheme.popupInset),
        ) {
            RIBBON_SIZES.forEach { sz ->
                val active = sz == selectedSize
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(DesktopTheme.popupRowShape)
                        .hoverFill(DesktopTheme.popupRowShape)
                        .clickable { onPick(sz) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(sz.toString(), color = if (active) DesktopTheme.accent else DesktopTheme.ink, style = DesktopTheme.numeric)
                    Text("pt", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                }
            }
        }
    }
}

@Composable
internal fun InkColorFlyout(
    selectedColor: Int,
    palette: List<Int>,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    InspectorPalettePopover(
        current = selectedColor,
        showNone = false,
        onClear = null,
        palette = palette,
        spec = com.mobixournal.design.ColorSlotSpec.PEN_INK,
        onPick = onPick,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun HighlightFlyout(
    selected: Int?,
    palette: List<Int>,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    InspectorPalettePopover(
        current = selected,
        showNone = true,
        onClear = { onPick(null) },
        palette = palette,
        spec = com.mobixournal.design.ColorSlotSpec.TEXT_HIGHLIGHT,
        onPick = { onPick(it) },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun LineSpacingFlyout(current: Double, onPick: (Double) -> Unit, onDismiss: () -> Unit) {
    val options = listOf("Compact" to 1.15, "Normal" to 1.4, "Relaxed" to 1.75, "Double" to 2.0)
    val provider = rememberFlyoutProvider()
    GlassPopup(popupPositionProvider = provider, onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(136.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(DesktopTheme.popupInset),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("Line spacing", color = DesktopTheme.inkMuted, style = DesktopTheme.label, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
            options.forEach { (label, value) ->
                val active = abs(current - value) < 0.05
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(DesktopTheme.popupRowShape)
                        .hoverFill(DesktopTheme.popupRowShape)
                        .clickable { onPick(value) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(label, color = if (active) DesktopTheme.accent else DesktopTheme.ink, style = DesktopTheme.label)
                    Text(value.toString(), color = DesktopTheme.inkMuted, style = DesktopTheme.numeric)
                }
            }
        }
    }
}
