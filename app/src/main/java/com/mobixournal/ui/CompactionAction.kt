package com.mobixournal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import com.mobixournal.format.SaveFormat
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.format.mobix.CompactionOffer

/** Optional callback wired by the host activity to open the Free up space confirmation card. */
val LocalCompactAssetsAction = compositionLocalOf<(() -> Unit)?> { null }

/** Proactive orphan-asset offer for the active tab, or null when hidden. */
val LocalCompactAssetsOffer = compositionLocalOf<CompactionOffer?> { null }

/** Resolved visibility and display state passed implicitly to the overflow menu's Document tab. */
internal data class CompactAssetsBinding(
    val visible: Boolean = false,
    val trailingLabel: String? = null,
    val onClick: () -> Unit = {},
)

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
    val offer = LocalCompactAssetsOffer.current
    val visible = action != null && CompactionAvailability.shouldShowAction(
        isReadOnly = isReadOnly,
        format = format,
        name = title,
        hasBackedFile = offer != null,
        offer = offer,
    )
    val trailing = if (visible && offer != null) {
        if (hasUnsavedChanges) "Save · ${CompactionAvailability.formatBytes(offer.bytesToReclaim)}"
        else CompactionAvailability.formatBytes(offer.bytesToReclaim)
    } else {
        null
    }
    CompositionLocalProvider(
        LocalCompactAssetsBinding provides CompactAssetsBinding(
            visible = visible,
            trailingLabel = trailing,
            onClick = { onDismiss(); action?.invoke() },
        ),
        content = content,
    )
}
