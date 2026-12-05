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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    // Uniform scale (scaleX == scaleY) so neither mark is stretched, matching the white sheet
    // inside both assets to 28 dp at the center of the 36 dp slot.
    val uniformScale = if (format == NewDocumentFormat.MOBIX) 1.702f else 0.957f
    Box(modifier = modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Image(
            painterResource(resource),
            contentDescription = null,
            modifier = Modifier.size(36.dp).graphicsLayer {
                scaleX = uniformScale
                scaleY = uniformScale
            },
        )
    }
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
        modifier = modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.surfaceContainerLow)
            .border(1.dp, if (selected) colors.primary else colors.outlineVariant, SettingsCardShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(start = 12.dp, end = 40.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
        }
        if (hasInfo) {
            AboutMobixButton(Modifier.align(Alignment.TopEnd))
        }
        FormatSelectionBadge(
            selected = selected,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun FormatSelectionBadge(selected: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primary else Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) colors.primary else colors.outlineVariant,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                ChromeGlyph.CHECK.imageVector(),
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = colors.onPrimary,
            )
        }
    }
}

@Composable
internal fun EmbedPdfBackgroundsCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(colors.surfaceContainerLow)
            .border(1.dp, colors.outlineVariant, SettingsCardShape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.PictureAsPdf,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "Embed PDF backgrounds",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Text(
                text = "Store imported PDFs inside .mobix and .xopp files so notebooks keep their background when moved or shared.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun AboutMobixButton(modifier: Modifier = Modifier) {
    var show by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = { show = true }),
        contentAlignment = Alignment.TopEnd,
    ) {
        Icon(
            ChromeGlyph.INFO.imageVector(),
            contentDescription = "About .mobix",
            modifier = Modifier.padding(top = 10.dp, end = 10.dp).size(18.dp),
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
