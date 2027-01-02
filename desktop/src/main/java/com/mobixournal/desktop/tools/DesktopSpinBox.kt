package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.WindowKeys
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Classic GTK3 numeric spin box: recessed tabular field on the left, stacked bevel Up/Down stepper
 * buttons on the right. Supports keyboard Up/Down stepping, Enter commit, and global shortcut guard.
 */
@Composable
internal fun DesktopSpinBox(
    value: Double,
    onValueChange: (Double) -> Unit,
    range: ClosedFloatingPointRange<Double>,
    step: Double = 1.0,
    decimals: Int = 0,
    suffix: String? = null,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp,
    enabled: Boolean = true,
    onCommitDone: () -> Unit = {},
) {
    var draft by remember(value, decimals) { mutableStateOf(formatSpinValue(value, decimals)) }
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val owner = remember { Any() }
    DisposableEffect(owner) {
        onDispose {
            WindowKeys.focusControl(owner, false)
            WindowKeys.focusField(owner, false)
        }
    }

    fun commitText() {
        val parsed = draft.trim().replace(',', '.').toDoubleOrNull()
        if (parsed != null) {
            val clamped = parsed.coerceIn(range.start, range.endInclusive)
            if (clamped != value) onValueChange(clamped)
            draft = formatSpinValue(clamped, decimals)
        } else {
            draft = formatSpinValue(value, decimals)
        }
    }

    fun stepBy(delta: Double) {
        val base = draft.trim().replace(',', '.').toDoubleOrNull() ?: value
        val next = (base + delta).coerceIn(range.start, range.endInclusive)
        val rounded = if (decimals == 0) next.roundToInt().toDouble() else next
        onValueChange(rounded)
        draft = formatSpinValue(rounded, decimals)
    }

    val borderColor = if (focused && enabled) DesktopTheme.accent else DesktopTheme.border
    Row(
        modifier
            .height(height)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, borderColor, DesktopTheme.controlShape)
            .onFocusChanged {
                val wasFocused = focused
                focused = it.hasFocus
                WindowKeys.focusControl(owner, it.hasFocus)
                WindowKeys.focusField(owner, it.hasFocus)
                if (wasFocused && !it.hasFocus) commitText()
            }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { stepBy(step); true }
                    Key.DirectionDown -> { stepBy(-step); true }
                    Key.Enter, Key.NumPadEnter -> {
                        commitText()
                        onCommitDone()
                        true
                    }
                    Key.Escape -> {
                        draft = formatSpinValue(value, decimals)
                        focusManager.clearFocus()
                        onCommitDone()
                        true
                    }
                    else -> false
                }
            }
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpinTextInput(
            draft = draft,
            enabled = enabled,
            suffix = suffix,
            onDraftChange = { draft = it },
            onCommit = { commitText(); onCommitDone() },
            modifier = Modifier.weight(1f).padding(horizontal = 7.dp),
        )
        SpinStepperColumn(
            enabled = enabled,
            canIncrement = value < range.endInclusive,
            canDecrement = value > range.start,
            onIncrement = { stepBy(step) },
            onDecrement = { stepBy(-step) },
        )
    }
}

@Composable
private fun SpinTextInput(
    draft: String,
    enabled: Boolean,
    suffix: String?,
    onDraftChange: (String) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = draft,
            onValueChange = onDraftChange,
            singleLine = true,
            enabled = enabled,
            textStyle = DesktopTheme.field.copy(
                color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted,
                textAlign = TextAlign.End,
            ),
            cursorBrush = SolidColor(DesktopTheme.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onCommit() }),
            modifier = Modifier.weight(1f),
        )
        if (!suffix.isNullOrEmpty()) {
            Text(
                text = suffix,
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.field,
                maxLines = 1,
                modifier = Modifier.padding(start = 3.dp),
            )
        }
    }
}

@Composable
private fun SpinStepperColumn(
    enabled: Boolean,
    canIncrement: Boolean,
    canDecrement: Boolean,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
) {
    Box(Modifier.width(1.dp).fillMaxHeight().background(DesktopTheme.border))
    Column(Modifier.width(18.dp).fillMaxHeight()) {
        SpinStepButton(
            glyph = DesktopChromeGlyph.CHEVRON_UP,
            enabled = enabled && canIncrement,
            onClick = onIncrement,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(DesktopTheme.border))
        SpinStepButton(
            glyph = DesktopChromeGlyph.CHEVRON_DOWN,
            enabled = enabled && canDecrement,
            onClick = onDecrement,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

@Composable
private fun SpinStepButton(
    glyph: DesktopChromeGlyph,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val pressed by interactions.collectIsPressedAsState()
    val fill = when {
        pressed && enabled -> DesktopTheme.controlPressed
        hovered && enabled -> DesktopTheme.controlHover
        else -> DesktopTheme.control
    }
    Box(
        modifier
            .background(fill)
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(9.dp)) {
            drawDesktopChromeGlyph(glyph, if (enabled) DesktopTheme.inkSecondary else DesktopTheme.inkMuted)
        }
    }
}

private fun formatSpinValue(value: Double, decimals: Int): String =
    if (decimals <= 0) value.roundToInt().toString()
    else String.format(Locale.ROOT, "%.${decimals}f", value)
