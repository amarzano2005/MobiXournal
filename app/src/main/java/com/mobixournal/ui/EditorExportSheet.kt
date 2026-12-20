package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.format.SaveFormat
import com.mobixournal.ui.theme.rememberChromeInk

enum class ShareFormat { PDF, PNG, SVG, PORTABLE }

@Composable
internal fun ExportDrilldownView(
    isReadOnly: Boolean,
    onBack: () -> Unit,
    onExportPdf: () -> Unit,
    onExportPng: () -> Unit,
    onExportSvg: () -> Unit,
    onSavePortable: () -> Unit,
) {
    FormatGridSubView(
        title = "Export",
        isReadOnly = isReadOnly,
        shareMode = false,
        onBack = onBack,
        onPdf = onExportPdf,
        onPng = onExportPng,
        onSvg = onExportSvg,
        onPortable = onSavePortable,
    )
}

@Composable
internal fun ShareDrilldownView(
    isReadOnly: Boolean,
    onBack: () -> Unit,
    onShare: (ShareFormat) -> Unit,
) {
    FormatGridSubView(
        title = "Share",
        isReadOnly = isReadOnly,
        shareMode = true,
        onBack = onBack,
        onPdf = { onShare(ShareFormat.PDF) },
        onPng = { onShare(ShareFormat.PNG) },
        onSvg = { onShare(ShareFormat.SVG) },
        onPortable = { onShare(ShareFormat.PORTABLE) },
    )
}

@Composable
private fun DrilldownHeader(
    title: String,
    ink: Color,
    accent: Color,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onBack)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = "Back",
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text("Back", style = MaterialTheme.typography.labelLarge, color = accent)
        }
        Text(title, style = MaterialTheme.typography.labelLarge, color = ink)
        Spacer(Modifier.width(48.dp))
    }
}

@Composable
private fun FormatGridSubView(
    title: String,
    isReadOnly: Boolean,
    shareMode: Boolean,
    onBack: () -> Unit,
    onPdf: () -> Unit,
    onPng: () -> Unit,
    onSvg: () -> Unit,
    onPortable: () -> Unit,
) {
    val ink = rememberChromeInk()
    val accent = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DrilldownHeader(title = title, ink = ink, accent = accent, onBack = onBack)
        ExportFormatList(
            isReadOnly = isReadOnly,
            shareMode = shareMode,
            ink = ink,
            onPdf = onPdf,
            onPng = onPng,
            onSvg = onSvg,
        )
    }
}

@Composable
private fun ExportFormatList(
    isReadOnly: Boolean,
    shareMode: Boolean,
    ink: Color,
    onPdf: () -> Unit,
    onPng: () -> Unit,
    onSvg: () -> Unit,
) {
    val dividerColor = ink.copy(alpha = 0.08f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rememberSheetSurfaceColor()),
    ) {
        ExportFormatRow(
            badge = "PDF",
            title = "PDF Document",
            scope = "All pages",
            ink = ink,
            shareMode = shareMode,
            enabled = !isReadOnly,
            onClick = onPdf,
        )
        HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
        ExportFormatRow(
            badge = "PNG",
            title = "PNG Image",
            scope = "Current page",
            ink = ink,
            shareMode = shareMode,
            enabled = !isReadOnly,
            onClick = onPng,
        )
        HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
        ExportFormatRow(
            badge = "SVG",
            title = "SVG Vector",
            scope = "Editable strokes",
            ink = ink,
            shareMode = shareMode,
            enabled = !isReadOnly,
            onClick = onSvg,
        )
    }
}

@Composable
private fun ExportFormatRow(
    badge: String,
    title: String,
    scope: String,
    ink: Color,
    shareMode: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val textColor = if (enabled) ink else ink.copy(alpha = 0.38f)
    val mutedColor = ink.copy(alpha = if (enabled) 0.52f else 0.3f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ink.copy(alpha = 0.09f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = scope,
            style = MaterialTheme.typography.labelSmall,
            color = mutedColor,
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            if (shareMode) Icons.AutoMirrored.Outlined.KeyboardArrowRight else Icons.Outlined.FileDownload,
            contentDescription = null,
            tint = mutedColor,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun SaveAsDrilldownView(
    isReadOnly: Boolean,
    hasPdfBackground: Boolean = false,
    currentEmbedPdf: Boolean = true,
    onBack: () -> Unit,
    onPickFormat: (SaveFormat, Boolean) -> Unit,
) {
    val ink = rememberChromeInk()
    val accent = MaterialTheme.colorScheme.primary
    var embedPdf by remember(currentEmbedPdf) {
        mutableStateOf(currentEmbedPdf)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DrilldownHeader(title = "Save As", ink = ink, accent = accent, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(rememberSheetSurfaceColor()),
        ) {
            SaveAsFormatRow(
                format = NewDocumentFormat.MOBIX,
                ink = ink,
                enabled = !isReadOnly,
                onClick = { onPickFormat(SaveFormat.MOBIX, embedPdf) },
            )
            HorizontalDivider(color = ink.copy(alpha = 0.08f), thickness = 0.5.dp)
            SaveAsFormatRow(
                format = NewDocumentFormat.XOPP,
                ink = ink,
                enabled = !isReadOnly,
                onClick = { onPickFormat(if (embedPdf) SaveFormat.ZIPPED else SaveFormat.ORIGINAL, embedPdf) },
            )
        }
        if (hasPdfBackground) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(rememberSheetSurfaceColor())
                    .clickable(enabled = !isReadOnly) { embedPdf = !embedPdf }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 28.dp, height = 24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ink.copy(alpha = 0.09f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        ChromeGlyph.PDF.imageVector(),
                        contentDescription = null,
                        tint = if (isReadOnly) ink.copy(alpha = 0.38f) else ink,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Embed PDF",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isReadOnly) ink.copy(alpha = 0.38f) else ink,
                    modifier = Modifier.weight(1f),
                )
                CompactSwitchPill(
                    checked = embedPdf,
                    enabled = !isReadOnly,
                    ink = ink,
                    accent = accent,
                )
            }
        }
    }
}

@Composable
private fun CompactSwitchPill(
    checked: Boolean,
    enabled: Boolean,
    ink: Color,
    accent: Color,
) {
    val thumbOffset by animateDpAsState(targetValue = if (checked) 18.dp else 2.dp, label = "embedPdfThumb")
    val trackColor = when {
        !enabled -> ink.copy(alpha = 0.14f)
        checked -> accent
        else -> ink.copy(alpha = 0.22f)
    }
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 22.dp)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(18.dp)
                .clip(CircleShape)
                .background(if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
        )
    }
}

@Composable
private fun SaveAsFormatRow(
    format: NewDocumentFormat,
    ink: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocumentFormatMark(format)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = format.extension,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) ink else ink.copy(alpha = 0.38f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = format.userDescription,
                style = MaterialTheme.typography.labelSmall,
                color = ink.copy(alpha = if (enabled) 0.55f else 0.3f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = ink.copy(alpha = 0.38f),
            modifier = Modifier.size(16.dp),
        )
    }
}
