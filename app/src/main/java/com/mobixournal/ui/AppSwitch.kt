package com.mobixournal.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mobixournal.ui.theme.chromeIsDark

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
