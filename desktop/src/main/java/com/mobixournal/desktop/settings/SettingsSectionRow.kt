package com.mobixournal.desktop.settings
import com.mobixournal.desktop.glyphs.drawDesktopSettingsGlyph
import com.mobixournal.desktop.tools.desktopStateTween
import com.mobixournal.desktop.tools.hoverFill

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Settings navigation keeps its catalogue glyph and marks selection with `activeSlot` and a 2 dp accent bar. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsSectionRow(
    section: DesktopSettingSection,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var hovered by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val rowFill by animateColorAsState(
        if (selected) DesktopTheme.activeSlot else Color.Transparent,
        desktopStateTween(),
    )
    val glyphInk by animateColorAsState(
        when {
            selected -> DesktopTheme.accent
            hovered -> DesktopTheme.ink
            else -> DesktopTheme.inkSecondary
        },
        desktopStateTween(),
    )
    val labelInk by animateColorAsState(
        if (selected || hovered) DesktopTheme.ink else DesktopTheme.inkSecondary,
        desktopStateTween(),
    )
    val accentColor = DesktopTheme.accent
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsMetrics.INDEX_ROW_HEIGHT)
            .hoverFill(DesktopTheme.controlShape, active = selected, base = rowFill)
            .drawBehind {
                if (selected) {
                    val barW = 2.dp.toPx()
                    val insetY = 5.dp.toPx()
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(0f, insetY),
                        size = Size(barW, (size.height - insetY * 2f).coerceAtLeast(0f)),
                    )
                }
            }
            .border(
                width = 1.dp,
                color = if (focused && keyboard && !selected) DesktopTheme.accent else Color.Transparent,
                shape = DesktopTheme.controlShape,
            )
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .onFocusChanged { focused = it.isFocused }
            .reportHelp(section.summary)
            .semantics { this.selectedSemantics = selected }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = DesktopSpacing.space3, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawDesktopSettingsGlyph(section.glyph, glyphInk)
        }
        Spacer(Modifier.width(DesktopSpacing.space2))
        Text(
            section.title,
            color = labelInk,
            style = DesktopTheme.body,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
