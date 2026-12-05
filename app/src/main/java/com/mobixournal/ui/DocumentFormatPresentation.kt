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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobixournal.R
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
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
    // inside both assets cleanly inside the 32 dp slot.
    val uniformScale = if (format == NewDocumentFormat.MOBIX) 1.702f else 0.957f
    Box(modifier = modifier.size(32.dp), contentAlignment = Alignment.Center) {
        Image(
            painterResource(resource),
            contentDescription = null,
            modifier = Modifier.size(32.dp).graphicsLayer {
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
        if (allowSideBySide && maxWidth >= 320.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NewDocumentFormat.entries.forEach { format ->
                    DocumentFormatCard(
                        format = format,
                        selected = selected == format,
                        onClick = { onSelect(format) },
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 168.dp).fillMaxHeight(),
                        fillHeight = true,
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
    val borderColor = if (selected) colors.primary else ModernTheme.hairlineBorder(chromeIsDark())
    val fillColor = if (selected) colors.primary.copy(alpha = 0.12f) else colors.onSurface.copy(alpha = 0.04f)
    val shortSummary = if (format == NewDocumentFormat.MOBIX) "Native · full editing" else "Xournal++ compatible"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(fillColor)
            .border(1.dp, borderColor, SettingsCardShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DocumentFormatMark(format)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = format.extension,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) colors.primary else colors.onSurface,
                )
                Text(
                    text = shortSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (hasInfo) {
            AboutMobixButton(selected = selected, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
internal fun EmbedPdfBackgroundsSubOption(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 6.dp)
            .height(IntrinsicSize.Min),
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(ModernTheme.hairlineBorder(chromeIsDark())),
        )
        Spacer(Modifier.width(12.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(SettingsCardShape)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.PictureAsPdf,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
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
}

@Composable
private fun AboutMobixButton(selected: Boolean, modifier: Modifier = Modifier) {
    var show by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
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
            modifier = Modifier.padding(top = 8.dp, end = 8.dp).size(16.dp),
            tint = if (selected) colors.primary else colors.onSurfaceVariant,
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
