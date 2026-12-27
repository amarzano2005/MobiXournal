package com.mobixournal.desktop.settings

import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.shell.WindowKeys

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Restricted to desktop property panels; toolbar and floating-dialog shapes stay unchanged. */
internal val PropertyControlShape get() = DesktopTheme.controlShape

/** Indicator only: its owning row supplies the accessible hit target and checked semantics. */
@Composable
internal fun PropertyCheckmark(checked: Boolean, hovered: Boolean = false) {
    Box(
        Modifier
            .size(16.dp)
            .background(if (checked) DesktopTheme.accent else DesktopTheme.panelField, PropertyControlShape)
            .border(1.dp, if (checked || hovered) DesktopTheme.accent else DesktopTheme.border, PropertyControlShape),
    ) {
        if (checked) Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.onAccent)
        }
    }
}

@Composable
internal fun PropertyCheckboxRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier
                .heightIn(min = 28.dp)
                .border(
                    1.dp,
                    if (focused && keyboard) DesktopTheme.accent else Color.Transparent,
                    PropertyControlShape,
                )
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusControl(owner, focused)
                }
                .toggleable(
                    checked,
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Checkbox,
                    onValueChange = onChange,
                )
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PropertyCheckmark(checked, hovered = hovered || pressed)
            Spacer(Modifier.width(10.dp))
            Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
        }
    }
}
