package com.mobixournal.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobixournal.R
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.liquidGlassSpringAnimation

internal val NewDocumentFormat.extension: String
    get() = when (this) {
        NewDocumentFormat.MOBIX -> ".mobix"
        NewDocumentFormat.XOPP -> ".xopp"
    }

internal val NewDocumentFormat.userDescription: String
    get() = when (this) {
        NewDocumentFormat.MOBIX -> "Native format with full editing support."
        NewDocumentFormat.XOPP -> "Compatible with Xournal++."
    }

@Composable
internal fun DocumentFormatMark(format: NewDocumentFormat, modifier: Modifier = Modifier) {
    val resource = when (format) {
        NewDocumentFormat.MOBIX -> R.drawable.ic_splash_logo
        NewDocumentFormat.XOPP -> R.drawable.ic_document_format_xournalpp
    }
    val isNative = format == NewDocumentFormat.MOBIX
    Image(
        painterResource(resource),
        contentDescription = null,
        modifier = modifier.size(36.dp).graphicsLayer {
            // Fit and center the visible artwork in a 30 dp square using measured alpha bounds.
            scaleX = if (isNative) 1.622f else 0.992f
            scaleY = if (isNative) 1.570f else 1.026f
            translationX = (if (isNative) -1.68.dp else -0.49.dp).toPx()
            translationY = if (isNative) 2.06.dp.toPx() else 0f
        },
    )
}

@Composable
internal fun DocumentFormatChoices(
    selected: NewDocumentFormat,
    onSelect: (NewDocumentFormat) -> Unit,
    allowSideBySide: Boolean = false,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        if (allowSideBySide && maxWidth >= 500.dp) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NewDocumentFormat.entries.forEach { format ->
                    DocumentFormatCard(
                        format, selected == format, { onSelect(format) }, Modifier.weight(1f).fillMaxHeight(), fillHeight = true,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NewDocumentFormat.entries.forEach { format ->
                    DocumentFormatCard(format, selected == format, { onSelect(format) })
                }
            }
        }
    }
}

@Composable
private fun DocumentFormatCard(
    format: NewDocumentFormat,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val hasInfo = format == NewDocumentFormat.MOBIX
    Box(
        modifier = modifier.fillMaxWidth().clip(SettingsCardShape)
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.surfaceContainerLow)
            .border(1.dp, if (selected) colors.primary else colors.outlineVariant, SettingsCardShape),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .selectable(selected, role = Role.RadioButton, onClick = onClick)
                .then(if (hasInfo) Modifier.padding(end = 48.dp) else Modifier)
                .padding(start = 12.dp, end = if (hasInfo) 0.dp else 12.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DocumentFormatMark(format)
            Column(Modifier.weight(1f)) {
                Text(
                    format.extension,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) colors.primary else colors.onSurface,
                )
                Text(format.userDescription, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(
                ChromeGlyph.CHECK.imageVector(),
                contentDescription = null,
                modifier = Modifier.size(20.dp).alpha(if (selected) 1f else 0f),
                tint = colors.primary,
            )
        }
        if (hasInfo) AboutMobixButton(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun AboutMobixButton(modifier: Modifier = Modifier) {
    var show by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { show = true }, modifier = modifier.size(48.dp)) {
        Icon(
            ChromeGlyph.INFO.imageVector(),
            contentDescription = "About .mobix",
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
    DialogPresence(show) {
        AboutMobixDialog(onDismiss = { show = false })
    }
}

@Composable
private fun AboutMobixDialog(onDismiss: () -> Unit) {
    val closing = LocalFloatingSurfaceClosing.current
    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        FloatingSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .liquidGlassSpringAnimation(
                    expanded = !closing,
                    origin = TransformOrigin(0.5f, 0.5f),
                    role = DesignTokens.GlassMotion.SurfaceRole.DIALOG,
                ),
        ) {
            Column(
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "About .mobix",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (benefit in MobixBenefit.entries) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                benefit.title,
                                modifier = Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                benefit.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Done")
                }
            }
        }
    }
}

/** User-facing native format benefits, checked against the format's coverage guard. */
internal enum class MobixBenefit(val title: String, val description: String) {
    EDITABLE_OBJECTS("Editable objects", "Reopen and edit plots, tables, figures, circuits, and formulas."),
    AUDIO_AND_REPLAY("Audio and ink replay", "Keep audio recordings and timed pen strokes together in the notebook."),
    PEN_DATA("Pen data", "Keep pen tilt and direction when your device reports them."),
    LARGE_NOTEBOOKS("Large notebooks", "Load pages as you need them, even in a large notebook."),
}
