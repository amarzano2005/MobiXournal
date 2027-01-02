package com.mobixournal.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.microColorSpec
import com.mobixournal.ui.theme.switchThumbSpec

/**
 * Shared Material 3 toggle with explicit unchecked thumb/border contrast in dark mode.
 *
 * `OutlineDark` (`#383838`) is intentionally subtle for hairline borders, which made the stock
 * Material 3 unchecked `Switch` thumb and border blend into `surfaceContainerHighest` (`#38383E`).
 */
@Composable
internal fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = chromeIsDark()
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.onPrimary,
            checkedTrackColor = scheme.primary,
            checkedBorderColor = scheme.primary,
            uncheckedThumbColor = if (isDark) scheme.onSurfaceVariant else scheme.outline,
            uncheckedTrackColor = scheme.surfaceContainerHighest,
            uncheckedBorderColor = if (isDark) scheme.onSurfaceVariant.copy(alpha = 0.65f) else scheme.outline,
        ),
    )
}

/**
 * Compact pill indicator switch shared by dense sheet rows (`EditorExportSheet`, `EditorOverflowViews`).
 * Uses [switchThumbSpec] and [microColorSpec] so both track colour and thumb glide smoothly.
 */
@Composable
internal fun CompactAppSwitch(
    checked: Boolean,
    ink: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    width: Dp = 38.dp,
    height: Dp = 22.dp,
    thumbColor: Color = MaterialTheme.colorScheme.surface,
    uncheckedAlpha: Float = 0.22f,
) {
    val padding = 2.dp
    val thumbSize = height - padding * 2
    val travel = (width - thumbSize - padding * 2).coerceAtLeast(0.dp)
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) travel else 0.dp,
        animationSpec = switchThumbSpec(),
        label = "compactSwitchThumb",
    )
    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> ink.copy(alpha = 0.14f)
            checked -> accent
            else -> ink.copy(alpha = uncheckedAlpha)
        },
        animationSpec = microColorSpec(),
        label = "compactSwitchTrack",
    )
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(CircleShape)
            .background(trackColor)
            .padding(padding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(if (enabled) thumbColor else thumbColor.copy(alpha = 0.7f)),
        )
    }
}
