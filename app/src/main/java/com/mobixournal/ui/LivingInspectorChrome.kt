package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.render.LivingEditSession
import com.mobixournal.ui.theme.glassControlBorder

/**
 * Observable Compose wrapper around [LivingEditSession] so Android living inspectors coalesce all
 * live edits into one undo step and drive the header's Revert action reactively.
 */
@Stable
internal class ComposeLivingEditSession<T : Any>(initial: T) {
    private val session = LivingEditSession(initial)

    val baseline: T get() = session.baseline
    var dirty by mutableStateOf(false)
        private set

    fun apply(next: T, onWrite: (element: T, recordUndo: Boolean) -> Unit) {
        val step = session.apply(next)
        if (step.changed) {
            onWrite(step.element, step.recordUndo)
            dirty = session.dirty
        }
    }

    fun syncExternal(live: T) {
        session.syncExternal(live)
        dirty = session.dirty
    }

    fun revert(onWrite: (baseline: T) -> Unit) {
        val step = session.revert()
        if (step.changed) onWrite(step.element)
        dirty = session.dirty
    }
}

@Composable
internal fun <T : Any> rememberLivingEditSession(sessionKey: Any?, initial: T): ComposeLivingEditSession<T> =
    remember(sessionKey) { ComposeLivingEditSession(initial) }

/**
 * Canonical header-only chrome for Android [LivingInspectorAnchor] panels in both Edit and Create
 * modes (zero bottom footers):
 * - Edit: `[⋮⋮ Drag] [Icon + Title + Meta] … [↶ Revert] [⤢ Expand] [✓ Done]`
 * - Create: `[⋮⋮ Drag] [Icon + Title + Meta] … [✕ Cancel] [✓ Place]`
 */
@Composable
internal fun LivingInspectorHeader(
    title: String,
    dragModifier: Modifier,
    icon: ImageVector? = null,
    meta: String? = null,
    isCreateMode: Boolean = false,
    canRevert: Boolean = false,
    onRevert: (() -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    canConfirm: Boolean = true,
    onCancel: (() -> Unit)? = null,
    onDone: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = dragModifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.DragIndicator,
                contentDescription = "Drag to move",
                tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(16.dp),
            )
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!meta.isNullOrBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (isCreateMode) {
            HeaderIconAction(
                icon = Icons.Outlined.Close,
                description = "Cancel",
                onClick = onCancel ?: onDone,
            )
            HeaderConfirmChip(
                description = "Place",
                enabled = canConfirm,
                onClick = onDone,
            )
        } else {
            if (onRevert != null) {
                HeaderIconAction(
                    icon = Icons.AutoMirrored.Outlined.Undo,
                    description = "Revert changes",
                    enabled = canRevert,
                    onClick = onRevert,
                )
            }
            if (onExpand != null) {
                HeaderIconAction(
                    icon = Icons.Outlined.OpenInFull,
                    description = "Expand studio",
                    onClick = onExpand,
                )
            }
            HeaderConfirmChip(
                description = "Done",
                enabled = canConfirm,
                onClick = onDone,
            )
        }
    }
}

@Composable
private fun HeaderIconAction(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun HeaderConfirmChip(
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val bg = if (enabled) scheme.primaryContainer else scheme.surfaceVariant.copy(alpha = 0.35f)
    val fg = if (enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant.copy(alpha = 0.4f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .background(bg)
            .glassControlBorder(shape, selected = enabled)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp),
        )
    }
}
