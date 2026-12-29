package com.mobixournal.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.DesignTokens
import com.mobixournal.format.model.MathFlavor
import com.mobixournal.render.MathAuthoring
import com.mobixournal.render.MathCompletion
import com.mobixournal.render.insertMathTemplate
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberGlassControlBorder

private data class DeckKey(val label: String, val template: String)

/** Horizontal scrollable contextual autocomplete strip shared by MathDeckBar and Tier 3 Studio. */
@Composable
internal fun MathAutocompleteStrip(
    source: String,
    cursor: Int,
    flavor: MathFlavor,
    onApply: (MathCompletion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = remember(source, cursor, flavor) { MathAuthoring.completions(source, cursor, flavor, limit = 8) }
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val border = rememberGlassControlBorder()
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (item in items) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = scheme.primaryContainer.copy(alpha = 0.45f),
                border = border,
                modifier = Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).clickable { onApply(item) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.glyph, style = MaterialTheme.typography.labelMedium, color = scheme.primary, fontFamily = FontFamily.Serif)
                    Text(item.label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurface, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Docked touch-first **Math Deck** for Android's anchored formula inspector:
 * horizontal autocomplete strip, `[Math Deck | ABC]` switcher, flavor-aware big math keys,
 * cursor arrows, backspace, and **`⇥ Next`** Tab-stop slot jumping.
 */
@Composable
internal fun MathDeckBar(
    value: TextFieldValue,
    flavor: MathFlavor,
    useSystemIme: Boolean,
    onToggleIme: (Boolean) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(flavor) { mathDeckRows(flavor) }
    FloatingSurface(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .liquidGlassSpringAnimation(
                expanded = !LocalFloatingSurfaceClosing.current,
                origin = TransformOrigin(0.5f, 1f),
                role = DesignTokens.GlassMotion.SurfaceRole.SHEET,
            ),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InspectorChip("Math Deck", selected = !useSystemIme, onClick = { onToggleIme(false) }, modifier = Modifier.weight(1f))
                InspectorChip("ABC", selected = useSystemIme, onClick = { onToggleIme(true) }, modifier = Modifier.weight(1f))
            }
            MathAutocompleteStrip(
                source = value.text,
                cursor = value.selection.end,
                flavor = flavor,
                onApply = { c ->
                    val next = MathAuthoring.applyCompletion(value.text, value.selection.end, c, flavor)
                    onValueChange(TextFieldValue(next.text, TextRange(next.cursorStart, next.cursorEnd)))
                },
            )
            for (row in rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (key in row) {
                        MathDeckKeyButton(key.label, Modifier.weight(1f)) {
                            val res = insertMathTemplate(value.text, value.selection.min, value.selection.max, key.template)
                            onValueChange(TextFieldValue(res.text, TextRange(res.cursorStart, res.cursorEnd)))
                        }
                    }
                }
            }
            MathDeckActionRow(
                onLeft = { onValueChange(moveSelection(value, -1)) },
                onRight = { onValueChange(moveSelection(value, 1)) },
                onNextSlot = {
                    val target = MathAuthoring.jumpToNextSlot(value.text, value.selection.end)
                    if (target != null) onValueChange(value.copy(selection = TextRange(target)))
                },
                onBackspace = { onValueChange(deleteBackward(value)) },
                onDone = onDone,
            )
        }
    }
}

@Composable
private fun MathDeckKeyButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Surface(
        shape = shape,
        color = scheme.surfaceVariant.copy(alpha = 0.45f),
        border = rememberGlassControlBorder(),
        modifier = modifier.height(36.dp).clip(shape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Serif, color = scheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun MathDeckActionRow(
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onNextSlot: () -> Unit,
    onBackspace: () -> Unit,
    onDone: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val border = rememberGlassControlBorder()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = shape, color = scheme.surfaceVariant.copy(alpha = 0.55f), border = border, modifier = Modifier.weight(1f).height(36.dp).clip(shape).clickable(onClick = onLeft)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Cursor left", modifier = Modifier.size(18.dp)) }
        }
        Surface(shape = shape, color = scheme.surfaceVariant.copy(alpha = 0.55f), border = border, modifier = Modifier.weight(1f).height(36.dp).clip(shape).clickable(onClick = onRight)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Cursor right", modifier = Modifier.size(18.dp)) }
        }
        Surface(shape = shape, color = scheme.primaryContainer.copy(alpha = 0.55f), border = border, modifier = Modifier.weight(1.4f).height(36.dp).clip(shape).clickable(onClick = onNextSlot)) {
            Box(contentAlignment = Alignment.Center) { Text("⇥ Next", style = MaterialTheme.typography.labelMedium, color = scheme.primary) }
        }
        Surface(shape = shape, color = scheme.secondaryContainer.copy(alpha = 0.65f), border = border, modifier = Modifier.weight(1f).height(36.dp).clip(shape).clickable(onClick = onBackspace)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Outlined.Backspace, "Backspace", modifier = Modifier.size(16.dp)) }
        }
        Surface(shape = shape, color = scheme.primary, modifier = Modifier.weight(1.3f).height(36.dp).clip(shape).clickable(onClick = onDone)) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Check, null, tint = scheme.onPrimary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("Done", style = MaterialTheme.typography.labelMedium, color = scheme.onPrimary)
            }
        }
    }
}

private fun mathDeckRows(flavor: MathFlavor): List<List<DeckKey>> = if (flavor == MathFlavor.TYPST) {
    listOf(
        listOf(DeckKey("a/b", "frac(|, )"), DeckKey("√", "sqrt(|)"), DeckKey("x²", "^(|)"), DeckKey("xₙ", "_(|)"), DeckKey("∫", "integral_a^b | dif x"), DeckKey("∑", "sum_(i=1)^n |")),
        listOf(DeckKey("α", "alpha"), DeckKey("β", "beta"), DeckKey("π", "pi"), DeckKey("θ", "theta"), DeckKey("→", "->"), DeckKey("∞", "oo")),
        listOf(DeckKey("()", "(|)"), DeckKey("[]", "[|]"), DeckKey("=", " = "), DeckKey("+", " + "), DeckKey("-", " - "), DeckKey("·", " dot ")),
    )
} else {
    listOf(
        listOf(DeckKey("a/b", "\\frac{|}{}"), DeckKey("√", "\\sqrt{|}"), DeckKey("x²", "^{|}"), DeckKey("xₙ", "_{|}"), DeckKey("∫", "\\int_{a}^{b} | \\, dx"), DeckKey("∑", "\\sum_{i=1}^{n} |")),
        listOf(DeckKey("α", "\\alpha"), DeckKey("β", "\\beta"), DeckKey("π", "\\pi"), DeckKey("θ", "\\theta"), DeckKey("→", "\\to"), DeckKey("∞", "\\infty")),
        listOf(DeckKey("()", "\\left( | \\right)"), DeckKey("{}", "{|}"), DeckKey("=", " = "), DeckKey("+", " + "), DeckKey("-", " - "), DeckKey("·", "\\cdot ")),
    )
}

private fun moveSelection(value: TextFieldValue, delta: Int): TextFieldValue {
    val next = (value.selection.end + delta).coerceIn(0, value.text.length)
    return value.copy(selection = TextRange(next))
}

private fun deleteBackward(value: TextFieldValue): TextFieldValue {
    val min = value.selection.min
    val max = value.selection.max
    if (min != max) return TextFieldValue(value.text.removeRange(min, max), TextRange(min))
    if (min <= 0) return value
    return TextFieldValue(value.text.removeRange(min - 1, min), TextRange(min - 1))
}
