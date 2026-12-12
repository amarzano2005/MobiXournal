package com.mobixournal.desktop.settings
import com.mobixournal.desktop.glyphs.drawSettingsGlyph

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The steel under the selected index row: quiet enough that the accent stripe is the indicator. */
private const val SELECTED_ROW_ALPHA = 0.50f

/** Settings navigation keeps its catalogue glyph, marks selection, and shows a live value readout. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsSectionRow(
    section: DesktopSettingSection,
    selected: Boolean,
    liveValue: String? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val rowFill by animateColorAsState(
        if (selected) DesktopTheme.activeSlot.copy(alpha = SELECTED_ROW_ALPHA) else Color.Transparent,
        tween(120),
    )
    val glyphInk by animateColorAsState(
        if (selected) DesktopTheme.accent else DesktopTheme.inkSecondary,
        tween(120),
    )
    val labelInk by animateColorAsState(
        if (selected) DesktopTheme.accent else DesktopTheme.ink,
        tween(120),
    )
    val valueInk by animateColorAsState(
        if (selected) DesktopTheme.accent else DesktopTheme.inkMuted,
        tween(120),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsMetrics.INDEX_ROW_HEIGHT)
            .background(rowFill, PropertyControlShape)
            .drawBehind {
                if (selected) drawLine(
                    DesktopTheme.accent,
                    Offset(2.dp.toPx(), 8.dp.toPx()),
                    Offset(2.dp.toPx(), size.height - 8.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
            }
            .border(
                width = 1.dp,
                color = if (focused && !selected) DesktopTheme.accent else Color.Transparent,
                shape = PropertyControlShape,
            )
            .onFocusChanged { focused = it.isFocused }
            .reportHelp(section.summary)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawSettingsGlyph(section.glyph, glyphInk)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            section.title,
            color = labelInk,
            style = DesktopTheme.body,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!liveValue.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                liveValue,
                color = valueInk,
                style = DesktopTheme.label,
                maxLines = 1,
            )
        }
    }
}
