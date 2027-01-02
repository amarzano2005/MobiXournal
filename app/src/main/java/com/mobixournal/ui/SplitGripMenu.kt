package com.mobixournal.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.GlassFilterChip
import com.mobixournal.ui.theme.floatingRim
import com.mobixournal.ui.theme.microFloatSpec
import com.mobixournal.ui.theme.rememberFloatingSurfaceColor
import com.mobixournal.ui.theme.rememberPopupPanelColor
import kotlin.math.abs
import kotlin.math.roundToInt

private val SPLIT_PRESETS = listOf(
    "33 / 67" to (1f / 3f),
    "50 / 50" to 0.5f,
    "67 / 33" to (2f / 3f),
)

/**
 * Quick split-view popover anchored to the floating divider grip: ratio presets, pane swap,
 * and one-tap exit using the shared frosted [ToolbarMenu] material and [GlassFilterChip] border.
 */
@Composable
internal fun SplitGripPopover(
    expanded: Boolean,
    fraction: Float,
    onDismiss: () -> Unit,
    onPreset: (Float) -> Unit,
    onSwapPanes: () -> Unit,
    onExitSplit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ToolbarMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        fill = rememberPopupPanelColor(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SPLIT_PRESETS.forEach { (label, target) ->
                GlassFilterChip(
                    selected = abs(fraction - target) < 0.02f,
                    onClick = { onPreset(target); onDismiss() },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                        )
                    },
                )
            }
        }
        DropdownMenuItem(
            text = { Text("Swap panes") },
            leadingIcon = {
                Icon(
                    ChromeGlyph.SWAP_VERT.imageVector(),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 90f },
                )
            },
            onClick = { onDismiss(); onSwapPanes() },
        )
        DropdownMenuItem(
            text = { Text("Exit split view", color = colors.error) },
            leadingIcon = {
                Icon(
                    ChromeGlyph.CLOSE.imageVector(),
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = { onDismiss(); onExitSplit() },
        )
    }
}

/**
 * Compact floating ratio HUD displayed near the top of the split seam while dragging the divider.
 */
@Composable
internal fun SplitRatioHud(
    fraction: Float,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = microFloatSpec(DesignTokens.FADE_TRANSITION_MS),
        label = "SplitRatioHudAlpha",
    )
    if (alpha <= 0.01f) return
    val pctLeft = (clampSplitFraction(fraction) * 100f).roundToInt()
    val shape = RoundedCornerShape(DesignTokens.CAPSULE_CORNER_RADIUS_DP.dp)
    Text(
        text = "$pctLeft% · ${100 - pctLeft}%",
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(shape)
            .background(rememberFloatingSurfaceColor())
            .floatingRim(DesignTokens.CAPSULE_CORNER_RADIUS_DP.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
