package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.desktop.settings.DesktopTheme
import kotlin.math.abs

private val RIBBON_SIZES = listOf(9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 36, 48)

private val INK_MATRIX: List<List<Int>> = listOf(
    listOf(0xFF18181B.toInt(), 0xFF3F3F46.toInt(), 0xFF71717A.toInt(), 0xFFA1A1AA.toInt(), 0xFFD4D4D8.toInt()),
    listOf(0xFF1E3A8A.toInt(), 0xFF1D4ED8.toInt(), 0xFF2563EB.toInt(), 0xFF60A5FA.toInt(), 0xFFBFDBFE.toInt()),
    listOf(0xFF7F1D1D.toInt(), 0xFFB91C1C.toInt(), 0xFFDC2626.toInt(), 0xFFF87171.toInt(), 0xFFFECACA.toInt()),
    listOf(0xFF14532D.toInt(), 0xFF15803D.toInt(), 0xFF16A34A.toInt(), 0xFF4ADE80.toInt(), 0xFFBBF7D0.toInt()),
    listOf(0xFF78350F.toInt(), 0xFFB45309.toInt(), 0xFFD97706.toInt(), 0xFFFBBF24.toInt(), 0xFFFDE68A.toInt()),
    listOf(0xFF4C1D95.toInt(), 0xFF6D28D9.toInt(), 0xFF7C3AED.toInt(), 0xFFA78BFA.toInt(), 0xFFDDD6FE.toInt()),
    listOf(0xFF164E63.toInt(), 0xFF0E7490.toInt(), 0xFF0891B2.toInt(), 0xFF22D3EE.toInt(), 0xFFA5F3FC.toInt()),
    listOf(0xFF831843.toInt(), 0xFFBE185D.toInt(), 0xFFDB2777.toInt(), 0xFFF472B6.toInt(), 0xFFFBCFE8.toInt()),
)

private val HIGHLIGHT_COLORS: List<Pair<String, Int>> = listOf(
    "Yellow" to 0xFFFEF08A.toInt(),
    "Mint" to 0xFFBBF7D0.toInt(),
    "Sky" to 0xFFBAE6FD.toInt(),
    "Rose" to 0xFFFBCFE8.toInt(),
    "Lavender" to 0xFFE9D5FF.toInt(),
    "Peach" to 0xFFFED7AA.toInt(),
)

@Composable
internal fun FontPickerFlyout(selectedFont: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    GlassPopup(offset = IntOffset(0, 34), onDismissRequest = onDismiss, properties = MenuSurface) {
        LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
        Column(
            Modifier
                .width(220.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.focusRequester(searchFocus),
                textStyle = TextStyle(color = DesktopTheme.ink, fontSize = 12.sp),
                cursorBrush = SolidColor(DesktopTheme.accent),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .clip(DesktopTheme.controlShape)
                            .background(DesktopTheme.control)
                            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) Text("Search fonts…", color = DesktopTheme.inkMuted, fontSize = 12.sp)
                        inner()
                    }
                },
            )
            Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                ALL_TEXT_FAMILIES.filter { it.contains(query, ignoreCase = true) }.forEach { fam ->
                    val active = fam.equals(selectedFont, ignoreCase = true)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(DesktopTheme.popupRowShape)
                            .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
                            .clickable { onPick(fam) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = fam,
                            color = if (active) DesktopTheme.accent else DesktopTheme.ink,
                            fontSize = 12.sp,
                            fontFamily = textFontFamily(fam),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SizePickerFlyout(selectedSize: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    GlassPopup(offset = IntOffset(0, 34), onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(80.dp)
                .heightIn(max = 220.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .verticalScroll(rememberScrollState())
                .padding(4.dp),
        ) {
            RIBBON_SIZES.forEach { sz ->
                val active = sz == selectedSize
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(DesktopTheme.popupRowShape)
                        .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
                        .clickable { onPick(sz) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(sz.toString(), color = if (active) DesktopTheme.accent else DesktopTheme.ink, fontSize = 12.sp)
                    Text("pt", color = DesktopTheme.inkMuted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
internal fun InkColorFlyout(
    selectedColor: Int,
    recentColors: List<Int>,
    showCustomHsv: Boolean,
    onToggleCustomHsv: () -> Unit,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassPopup(offset = IntOffset(0, 34), onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(if (showCustomHsv) 336.dp else 232.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(DesktopTheme.popupRowShape)
                    .border(1.dp, DesktopTheme.hairline, DesktopTheme.popupRowShape)
                    .clickable { onPick(0xFF18181B.toInt()) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(14.dp).clip(DesktopTheme.controlShape).background(Color(0xFF18181B)))
                Text("Automatic (Paper Ink)", color = DesktopTheme.ink, fontSize = 12.sp)
            }

            Text("INK PALETTE", color = DesktopTheme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            InkMatrixGrid(selectedColor = selectedColor, onPick = onPick)

            if (recentColors.isNotEmpty()) {
                Text("RECENT COLORS", color = DesktopTheme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    recentColors.take(8).forEach { argb ->
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(1.dp, DesktopTheme.borderStrong, CircleShape)
                                .clickable { onPick(argb) },
                        )
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.hairline))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(DesktopTheme.popupRowShape)
                    .clickable(onClick = onToggleCustomHsv)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Custom color…", color = DesktopTheme.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                RibbonChevron(up = showCustomHsv)
            }

            if (showCustomHsv) {
                ColourPickerPanel(
                    title = "Custom Text Color",
                    initial = selectedColor,
                    onSet = onPick,
                    onCancel = onToggleCustomHsv,
                )
            }
        }
    }
}

@Composable
private fun InkMatrixGrid(selectedColor: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0 until 5) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 8) {
                    val argb = INK_MATRIX[col][row]
                    val sel = argb == selectedColor
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(DesktopTheme.controlShape)
                            .background(Color(argb))
                            .border(
                                if (sel) 2.dp else 1.dp,
                                if (sel) DesktopTheme.accent else DesktopTheme.hairline,
                                DesktopTheme.controlShape,
                            )
                            .clickable { onPick(argb) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun HighlightFlyout(selected: Int, onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    GlassPopup(offset = IntOffset(0, 34), onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(184.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("HIGHLIGHT MARKER", color = DesktopTheme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                HIGHLIGHT_COLORS.forEach { (name, argb) ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(DesktopTheme.controlShape)
                            .background(Color(argb))
                            .border(
                                if (argb == selected) 2.dp else 1.dp,
                                if (argb == selected) DesktopTheme.accent else DesktopTheme.hairline,
                                DesktopTheme.controlShape,
                            )
                            .clickable(onClickLabel = name) { onPick(argb) },
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(DesktopTheme.popupRowShape)
                    .border(1.dp, DesktopTheme.hairline, DesktopTheme.popupRowShape)
                    .clickable { onPick(null) }
                    .padding(vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("No highlight", color = DesktopTheme.ink, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun LineSpacingFlyout(current: Double, onPick: (Double) -> Unit, onDismiss: () -> Unit) {
    val options = listOf("Compact" to 1.15, "Normal" to 1.4, "Relaxed" to 1.75, "Double" to 2.0)
    GlassPopup(offset = IntOffset(0, 34), onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(136.dp)
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("LINE SPACING", color = DesktopTheme.inkMuted, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
            options.forEach { (label, value) ->
                val active = abs(current - value) < 0.05
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(DesktopTheme.popupRowShape)
                        .background(if (active) DesktopTheme.activeSlot else Color.Transparent)
                        .clickable { onPick(value) }
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(label, color = if (active) DesktopTheme.accent else DesktopTheme.ink, fontSize = 12.sp)
                    Text(value.toString(), color = DesktopTheme.inkMuted, fontSize = 11.sp)
                }
            }
        }
    }
}
