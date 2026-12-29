package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.LocalKeyboardFocusVisible
import com.mobixournal.desktop.shell.WindowKeys

/** Classic GTK3 desktop button variants. */
internal enum class DesktopButtonVariant {
    /** Primary commit: restrained accent fill, crisp white ink, subtle top bevel. */
    Primary,

    /** Raised standard button: GTK control surface, outer border, subtle top highlight bevel. */
    Secondary,

    /** Toolbar / inline flat button: transparent at rest, hairline border on hover, recessed when picked. */
    Ghost,

    /** Destructive action: subtle refusal red wash + border. */
    Destructive,

    /** Outlined destructive trigger inside Settings. */
    DestructiveOutline,

    /** Filled destructive confirmation button. */
    DestructiveFilled,
}

/** Raised Classic GTK3 button shared by dialogs, inspector, Settings, and toolbars. */
@Composable
internal fun DesktopButton(
    label: String,
    onClick: () -> Unit,
    variant: DesktopButtonVariant = DesktopButtonVariant.Secondary,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    picked: Boolean = false,
    minHeight: Dp = 28.dp,
    style: TextStyle = DesktopTheme.body,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val keyboard = LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }

    val face = buttonFace(variant, enabled, hovered, pressed, picked, focused && keyboard)
    val borderMod = when {
        face.showBevel -> Modifier.gtkBevelBorder(
            border = face.border,
            bevelHighlight = DesktopTheme.bevelHighlight,
            cornerRadius = DesktopTheme.controlRadius,
            borderWidth = face.borderWidth,
        )
        face.borderWidth > 0.dp -> Modifier.border(face.borderWidth, face.border, DesktopTheme.controlShape)
        else -> Modifier
    }

    Row(
        modifier
            .heightIn(min = minHeight)
            .clip(DesktopTheme.controlShape)
            .background(face.fill, DesktopTheme.controlShape)
            .then(borderMod)
            .onFocusChanged { WindowKeys.focusControl(owner, it.isFocused) }
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingIcon?.invoke()
        Text(
            label,
            color = face.ink,
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = if (trailing != null) Modifier.weight(1f) else Modifier,
        )
        trailing?.invoke()
    }
}

/** Left-aligned Classic GTK3 checkbox row with proper `onAccent` checkmark contrast. */
@Composable
internal fun DesktopCheckboxRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
    fillWidth: Boolean = true,
) {
    DialogOptionRow(
        label = label,
        note = note,
        picked = checked,
        enabled = enabled,
        modifier = modifier,
        radio = false,
        fillWidth = fillWidth,
        onAnswer = { onChange(!checked) },
    )
}

/** Left-aligned Classic GTK3 radio button row (classic circular indicator with centered dot). */
@Composable
internal fun DesktopRadioRow(
    label: String,
    picked: Boolean,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
    fillWidth: Boolean = true,
) {
    DialogOptionRow(
        label = label,
        note = note,
        picked = picked,
        enabled = enabled,
        modifier = modifier,
        radio = true,
        fillWidth = fillWidth,
        onAnswer = onPick,
    )
}

@Composable
private fun DialogOptionRow(
    label: String,
    note: String?,
    picked: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    radio: Boolean,
    fillWidth: Boolean,
    onAnswer: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }
    Box(if (fillWidth) modifier.fillMaxWidth() else modifier, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier
                .heightIn(min = 28.dp)
                .clip(DesktopTheme.controlShape)
                .border(
                    1.dp,
                    if (focused && keyboard && enabled) DesktopTheme.accent else Color.Transparent,
                    DesktopTheme.controlShape,
                )
                .onFocusChanged {
                    focused = it.isFocused
                    WindowKeys.focusNavigation(owner, it.isFocused)
                }
                .then(
                    if (radio) {
                        Modifier.selectable(
                            selected = picked,
                            interactionSource = interactions,
                            indication = null,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = onAnswer,
                        )
                    } else {
                        Modifier.toggleable(
                            value = picked,
                            interactionSource = interactions,
                            indication = null,
                            enabled = enabled,
                            role = Role.Checkbox,
                            onValueChange = { onAnswer() },
                        )
                    },
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = if (note == null) label else "$label. $note"
                }
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OptionMark(picked = picked, radio = radio, hovered = enabled && (hovered || pressed))
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, color = DesktopTheme.ink, style = DesktopTheme.body)
                if (note != null) Text(note, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            }
        }
    }
}

@Composable
private fun OptionMark(picked: Boolean, radio: Boolean, hovered: Boolean) {
    val border = if (picked || hovered) DesktopTheme.accent else DesktopTheme.border
    if (radio) {
        Box(
            Modifier
                .size(15.dp)
                .clip(CircleShape)
                .background(DesktopTheme.panelField, CircleShape)
                .border(1.dp, border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (picked) Box(Modifier.size(7.dp).background(DesktopTheme.accent, CircleShape))
        }
    } else {
        Box(
            Modifier
                .size(15.dp)
                .clip(DesktopTheme.controlShape)
                .background(
                    if (picked) DesktopTheme.accent else DesktopTheme.panelField,
                    DesktopTheme.controlShape,
                )
                .border(
                    1.dp,
                    border,
                    DesktopTheme.controlShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (picked) Canvas(Modifier.size(11.dp)) {
                drawDesktopChromeGlyph(DesktopChromeGlyph.CHECK, DesktopTheme.onAccent)
            }
        }
    }
}

/**
 * Toolbar / inline icon button with GTK3 hover/recessed states and a single 350 ms DPI-safe
 * clamped [DesktopTooltip].
 */
@Composable
internal fun DesktopIconButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    enabled: Boolean = true,
    picked: Boolean = false,
    tooltip: String? = description,
    shortcut: String? = null,
    content: @Composable () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val keyboard = LocalKeyboardFocusVisible.current
    val owner = remember { Any() }
    DisposableEffect(owner) { onDispose { WindowKeys.focusControl(owner, false) } }

    val fill = when {
        picked || (pressed && enabled) -> DesktopTheme.recessed
        hovered && enabled -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val borderColor = when {
        focused && keyboard && enabled -> DesktopTheme.accent
        picked || (pressed && enabled) -> DesktopTheme.border
        hovered && enabled -> DesktopTheme.borderSubtle
        else -> Color.Transparent
    }

    Box {
        Box(
            modifier
                .size(size)
                .clip(DesktopTheme.controlShape)
                .background(fill, DesktopTheme.controlShape)
                .then(
                    if (borderColor != Color.Transparent) {
                        Modifier.border(1.dp, borderColor, DesktopTheme.controlShape)
                    } else {
                        Modifier
                    },
                )
                .onFocusChanged { WindowKeys.focusControl(owner, it.isFocused) }
                .semantics { contentDescription = description }
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .alpha(if (enabled) 1f else DISABLED_ALPHA),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
        if (tooltip != null) {
            DesktopTooltip(
                label = tooltip,
                shortcut = shortcut ?: "",
                visible = hovered,
            )
        }
    }
}

private class ButtonFace(
    val fill: Color,
    val ink: Color,
    val border: Color,
    val borderWidth: Dp,
    val showBevel: Boolean,
)

private fun buttonFace(
    variant: DesktopButtonVariant,
    enabled: Boolean,
    hovered: Boolean,
    pressed: Boolean,
    picked: Boolean,
    focused: Boolean,
): ButtonFace {
    var fill: Color
    var ink: Color
    var border: Color = Color.Transparent
    var borderWidth = 0.dp
    var showBevel = false
    when (variant) {
        DesktopButtonVariant.Primary -> {
            fill = when {
                pressed -> lerp(DesktopTheme.accent, DesktopTheme.onAccent, PRESSED_LIFT)
                hovered -> lerp(DesktopTheme.accent, DesktopTheme.onAccent, HOVER_LIFT)
                else -> DesktopTheme.accent
            }
            ink = DesktopTheme.onAccent
            border = DesktopTheme.border
            borderWidth = 1.dp
            showBevel = enabled && !pressed
        }
        DesktopButtonVariant.Secondary -> {
            fill = when {
                pressed || picked -> DesktopTheme.controlPressed
                hovered -> DesktopTheme.controlHover
                else -> DesktopTheme.control
            }
            ink = DesktopTheme.ink
            border = DesktopTheme.border
            borderWidth = 1.dp
            showBevel = enabled && !pressed && !picked
        }
        DesktopButtonVariant.Ghost -> {
            fill = when {
                pressed || picked -> DesktopTheme.recessed
                hovered -> DesktopTheme.hoverSlot
                else -> Color.Transparent
            }
            ink = when {
                picked -> DesktopTheme.accent
                hovered || pressed -> DesktopTheme.ink
                else -> DesktopTheme.inkSecondary
            }
            border = when {
                pressed || picked -> DesktopTheme.border
                hovered -> DesktopTheme.borderSubtle
                else -> Color.Transparent
            }
            borderWidth = if (border != Color.Transparent) 1.dp else 0.dp
        }
        DesktopButtonVariant.DestructiveFilled -> {
            fill = when {
                pressed -> lerp(DesktopTheme.dangerFill, DesktopTheme.onAccent, PRESSED_LIFT)
                hovered -> lerp(DesktopTheme.dangerFill, DesktopTheme.onAccent, HOVER_LIFT)
                else -> DesktopTheme.dangerFill
            }
            ink = DesktopTheme.onAccent
            border = DesktopTheme.border
            borderWidth = 1.dp
            showBevel = enabled && !pressed
        }
        DesktopButtonVariant.Destructive, DesktopButtonVariant.DestructiveOutline -> {
            val active = hovered || pressed
            fill = when {
                pressed -> DesktopTheme.danger.copy(alpha = DESTRUCTIVE_PRESSED)
                hovered -> DesktopTheme.controlHover
                else -> DesktopTheme.control
            }
            ink = if (active || variant == DesktopButtonVariant.DestructiveOutline) {
                DesktopTheme.danger
            } else {
                DesktopTheme.ink
            }
            border = if (active) DesktopTheme.danger else DesktopTheme.border
            borderWidth = 1.dp
            showBevel = enabled && !active
        }
    }
    if (focused && enabled) {
        border = DesktopTheme.accent
        borderWidth = 2.dp
        showBevel = false
    }
    if (!enabled) {
        fill = fill.copy(alpha = fill.alpha * DISABLED_ALPHA)
        ink = ink.copy(alpha = ink.alpha * DISABLED_ALPHA)
        if (border.alpha > 0f) border = border.copy(alpha = border.alpha * DISABLED_ALPHA)
        showBevel = false
    }
    return ButtonFace(fill, ink, border, borderWidth, showBevel)
}

private const val DISABLED_ALPHA = 0.45f
private const val HOVER_LIFT = 0.10f
private const val PRESSED_LIFT = 0.18f
private const val DESTRUCTIVE_PRESSED = 0.30f
