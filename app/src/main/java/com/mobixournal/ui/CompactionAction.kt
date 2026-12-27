package com.mobixournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.mobix.CompactionAvailability

/** Optional callback wired by the host activity to compact unused assets in the active `.mobix` tab. */
val LocalCompactAssetsAction = compositionLocalOf<(() -> Unit)?> { null }

/** Resolved gating state passed implicitly to the overflow menu's Document tab. */
internal data class CompactAssetsBinding(val enabled: Boolean = false, val onClick: () -> Unit = {})

internal val LocalCompactAssetsBinding = compositionLocalOf { CompactAssetsBinding() }

@Composable
internal fun ProvideCompactAssetsBinding(
    isReadOnly: Boolean,
    hasUnsavedChanges: Boolean,
    format: SaveFormat,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val action = LocalCompactAssetsAction.current
    val enabled = action != null &&
        CompactionAvailability.canCompact(isReadOnly, hasUnsavedChanges, format, title)
    CompositionLocalProvider(
        LocalCompactAssetsBinding provides CompactAssetsBinding(
            enabled = enabled,
            onClick = { onDismiss(); action?.invoke() },
        ),
        content = content,
    )
}
