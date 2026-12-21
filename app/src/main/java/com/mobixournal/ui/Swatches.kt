package com.mobixournal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.render.PlotPreviewPalette
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.rememberPopupPanelColor

private val DEFAULT_DOT_BOX = 28.dp
private val DEFAULT_DOT_MAX = 22.dp
private val DEFAULT_DOT_MIN = 5.dp
private val DOT_MIN_FRACTION = DEFAULT_DOT_MIN / DEFAULT_DOT_MAX

/** Filled dot standing for a pen tip of [pt], scaled relative to [maxPt]. */
@Composable
internal fun WidthDot(
    pt: Float,
    maxPt: Float,
    tint: Color,
    boxSize: Dp = DEFAULT_DOT_BOX,
    bordered: Boolean = false,
) {
    val maxDotSize = boxSize - 6.dp
    val minDotSize = maxDotSize * DOT_MIN_FRACTION
    val diameter = if (maxPt <= 0f) minDotSize
    else (maxDotSize * (pt / maxPt)).coerceIn(minDotSize, maxDotSize)
    Box(modifier = Modifier.size(boxSize), contentAlignment = Alignment.Center) {
        val dotModifier = Modifier
            .size(diameter)
            .clip(CircleShape)
            .background(tint)
        val finalModifier = if (bordered) {
            dotModifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
        } else {
            dotModifier
        }
        Box(modifier = finalModifier)
    }
}

/**
 * A colour swatch circle with optional [onLongClick] (edit/remove swatch), [editable] pencil mark,
 * [eyedropper] pipette affordance, or [add] plus affordance.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ColorSwatch(
    color: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    editable: Boolean = false,
    add: Boolean = false,
    eyedropper: Boolean = false,
    compact: Boolean = false,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactions,
            indication = androidx.compose.foundation.LocalIndication.current,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        Modifier.clickable(
            interactionSource = interactions,
            indication = androidx.compose.foundation.LocalIndication.current,
            onClick = onClick,
        )
    }
    val label = when {
        eyedropper -> "Pick colour from page"
        add -> "Add colour"
        color == null -> "Custom colour (not set)"
        else -> colorDisplayName(color)
    }
    val isDark = chromeIsDark()
    val swatchBorder = swatchBorderColor(color = color, action = add || eyedropper, isDark = isDark)
    val outerRingColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .size(if (compact) 28.dp else 34.dp)
            // Keep .clip(DotCellShape) before clickModifier so press feedback stays circular.
            .clip(DotCellShape)
            .semantics { contentDescription = label }
            .then(clickModifier),
        contentAlignment = Alignment.Center,
    ) {
        if (selected || hovered) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        2.dp,
                        if (selected) outerRingColor else outerRingColor.copy(alpha = 0.55f),
                        CircleShape,
                    ),
            )
        }
        Box(
            modifier = Modifier
                .size(
                    when {
                        compact && (selected || hovered) -> 20.dp
                        compact -> 24.dp
                        selected || hovered -> 24.dp
                        else -> 28.dp
                    },
                )
                .clip(CircleShape)
                .background(if (color == null) Color.Transparent else Color(color))
                .border(1.dp, swatchBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                eyedropper -> Icon(
                    ChromeGlyph.EYEDROPPER.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 13.dp else 16.dp),
                )
                add -> Icon(
                    ChromeGlyph.ADD.imageVector(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 13.dp else 16.dp),
                )
                editable -> Icon(
                    ChromeGlyph.EDIT.imageVector(),
                    contentDescription = "Edit colour",
                    tint = when {
                        color == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        Color(color).luminance() < 0.5f -> Color.White
                        else -> Color.Black
                    },
                    modifier = Modifier.size(if (compact) 11.dp else 14.dp),
                )
            }
        }
    }
}

@Composable
private fun swatchBorderColor(color: Int?, action: Boolean, isDark: Boolean): Color {
    if (action || color == null) return MaterialTheme.colorScheme.outlineVariant
    val popupBg = rememberPopupPanelColor()
    val lowContrast = PlotPreviewPalette.contrast(
        Color(color).compositeOver(popupBg).toArgb(),
        popupBg.toArgb(),
    ) < 2.2
    return if (lowContrast) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f)
    } else {
        ModernTheme.hairlineBorder(isDark)
    }
}
