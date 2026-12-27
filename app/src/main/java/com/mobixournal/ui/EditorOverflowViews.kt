package com.mobixournal.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.SettingsGlyph
import com.mobixournal.format.mobix.CompactionAvailability
import com.mobixournal.ui.theme.rememberChromeInk
import java.util.Locale


@Composable
internal fun DocumentTabView(
    isReadOnly: Boolean,
    showSearchAction: Boolean = false,
    showCompactNavigation: Boolean = false,
    onNewTab: () -> Unit,
    onOpen: () -> Unit,
    onSaveAs: () -> Unit,
    onImportPdf: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenNavigation: (NavigationTab) -> Unit = {},
) {
    val ink = rememberChromeInk()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompactFileTile(
                icon = ChromeGlyph.NEW.imageVector(),
                label = "New",
                onClick = onNewTab,
                modifier = Modifier.weight(1f),
            )
            CompactFileTile(
                icon = ChromeGlyph.OPEN.imageVector(),
                label = "Open",
                onClick = onOpen,
                modifier = Modifier.weight(1f),
            )
            CompactFileTile(
                icon = ChromeGlyph.SAVE_AS.imageVector(),
                label = "Save As",
                enabled = !isReadOnly,
                onClick = onSaveAs,
                modifier = Modifier.weight(1f),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(rememberSheetSurfaceColor()),
        ) {
            if (showCompactNavigation) {
                SheetActionRow(
                    icon = Icons.Outlined.ViewList,
                    title = "Page list",
                    trailingLabel = null,
                    ink = ink,
                    enabled = true,
                    onClick = { onOpenNavigation(NavigationTab.PAGES) },
                )
                SheetActionRow(
                    icon = ChromeGlyph.BOOKMARK.imageVector(),
                    title = "Bookmarks",
                    trailingLabel = null,
                    ink = ink,
                    enabled = true,
                    onClick = { onOpenNavigation(NavigationTab.BOOKMARKS) },
                )
            }
            if (showSearchAction) {
                SheetActionRow(
                    icon = Icons.Outlined.Search,
                    title = "Search in document",
                    trailingLabel = null,
                    ink = ink,
                    enabled = true,
                    onClick = onOpenSearch,
                )
            }
            SheetActionRow(
                icon = ChromeGlyph.PDF.imageVector(),
                title = "Import PDF",
                trailingLabel = null,
                ink = ink,
                enabled = !isReadOnly,
                onClick = onImportPdf,
            )
            SheetActionRow(
                icon = ChromeGlyph.EXPORT.imageVector(),
                title = "Export",
                trailingLabel = "PDF, PNG, SVG",
                ink = ink,
                enabled = !isReadOnly,
                onClick = onOpenExport,
            )
            val compact = LocalCompactAssetsBinding.current
            if (compact.visible) {
                SheetActionRow(SettingsGlyph.STORAGE.imageVector(), CompactionAvailability.ACTION_LABEL, compact.trailingLabel, ink, enabled = true, onClick = compact.onClick)
            }
        }
    }
}

@Composable
private fun CompactFileTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val ink = rememberChromeInk()
    val contentColor = if (enabled) ink else ink.copy(alpha = 0.38f)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(rememberSheetSurfaceColor())
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor.copy(alpha = 0.78f), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    trailingLabel: String?,
    ink: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val effectiveTint = if (enabled) ink else ink.copy(alpha = 0.35f)
    val textTint = if (enabled) ink else ink.copy(alpha = 0.38f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 28.dp, height = 24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ink.copy(alpha = 0.09f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = effectiveTint, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = textTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingLabel != null) {
            Text(
                text = trailingLabel,
                style = MaterialTheme.typography.labelSmall,
                color = ink.copy(alpha = if (enabled) 0.52f else 0.32f),
                maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = ink.copy(alpha = 0.38f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun StudioTabView(
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    settings: AppSettings?,
    fullPage: Boolean,
    onSelectPenPreset: (PenPreset) -> Unit,
    onOpenPenParameters: () -> Unit,
    onToggleFingerDraws: () -> Unit,
    onToggleFullPage: () -> Unit,
    onToggleHideNavigationBar: () -> Unit,
    onToggleToolbarPosition: () -> Unit,
) {
    val ink = rememberChromeInk()
    val accent = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PenPresetsHeaderRow(
                ink = ink,
                accent = accent,
                onTune = onOpenPenParameters,
            )
            if (settings != null && settings.penPresets.isNotEmpty()) {
                PresetCurveGrid(
                    presets = settings.penPresets,
                    selectedId = settings.selectedPenPresetId,
                    ink = ink,
                    accent = accent,
                    onSelect = onSelectPenPreset,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(rememberSheetSurfaceColor()),
        ) {
            if (settings != null) {
                SheetSwitchRow(
                    icon = Icons.Outlined.TouchApp,
                    label = "Finger drawing",
                    checked = settings.fingerDraws,
                    ink = ink,
                    accent = accent,
                    onClick = onToggleFingerDraws,
                )
            }
            SheetSwitchRow(
                icon = SettingsGlyph.FOCUS_MODE.imageVector(),
                label = "Focus mode",
                checked = fullPage,
                ink = ink,
                accent = accent,
                onClick = onToggleFullPage,
                iconSize = 20.dp,
            )
            if (settings != null) {
                SheetSwitchRow(
                    icon = Icons.Outlined.VisibilityOff,
                    label = "Hide navigation bar",
                    checked = settings.hideNavigationBar,
                    ink = ink,
                    accent = accent,
                    onClick = onToggleHideNavigationBar,
                    iconSize = 20.dp,
                )
            }
            SheetSwitchRow(
                icon = Icons.Outlined.LightMode,
                label = "Keep screen on",
                checked = keepScreenOn,
                ink = ink,
                accent = accent,
                onClick = onToggleKeepScreenOn,
                iconSize = 20.dp,
            )
        }
    }
}

@Composable
private fun PenPresetsHeaderRow(
    ink: Color,
    accent: Color,
    onTune: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Pen presets",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = ink.copy(alpha = 0.68f),
            maxLines = 1,
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onTune)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "Tune",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PresetCurveGrid(
    presets: List<PenPreset>,
    selectedId: String,
    ink: Color,
    accent: Color,
    onSelect: (PenPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { preset ->
                    PresetCurveCard(
                        preset = preset,
                        selected = preset.id == selectedId,
                        ink = ink,
                        accent = accent,
                        onClick = { onSelect(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PresetCurveCard(
    preset: PenPreset,
    selected: Boolean,
    ink: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) accent.copy(alpha = 0.14f) else rememberSheetSurfaceColor()
    val strokeColor = if (selected) accent else ink.copy(alpha = 0.8f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(20.dp)) {
            val minW = (1.4f + preset.minimumPressure * 3.5f).coerceIn(1.2f, 6f)
            val maxW = (minW * preset.pressureMultiplier).coerceIn(1.6f, 8.5f)
            val midX = size.width * 0.5f
            val path1 = Path().apply {
                moveTo(4f, size.height * 0.7f)
                quadraticBezierTo(size.width * 0.26f, size.height * 0.18f, midX, size.height * 0.52f)
            }
            val path2 = Path().apply {
                moveTo(midX, size.height * 0.52f)
                quadraticBezierTo(size.width * 0.74f, size.height * 0.85f, size.width - 4f, size.height * 0.3f)
            }
            drawPath(path1, strokeColor, style = Stroke(width = minW, cap = StrokeCap.Round))
            drawPath(path2, strokeColor, style = Stroke(width = maxW, cap = StrokeCap.Round))
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = preset.name,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) accent else ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = String.format(Locale.US, "%.1fx", preset.pressureMultiplier),
                style = MaterialTheme.typography.labelSmall,
                color = ink.copy(alpha = 0.52f),
            )
        }
    }
}

@Composable
private fun SheetSwitchRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    ink: Color,
    accent: Color,
    onClick: () -> Unit,
    subtitle: String? = null,
    iconSize: Dp = 18.dp,
) {
    val thumbOffset by animateDpAsState(targetValue = if (checked) 16.dp else 0.dp, label = "SwitchThumb")
    val trackColor = if (checked) accent else ink.copy(alpha = 0.16f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = ink.copy(alpha = 0.72f), modifier = Modifier.size(iconSize))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = ink,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ink.copy(alpha = 0.62f),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 20.dp)
                .clip(CircleShape)
                .background(trackColor)
                .padding(2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
internal fun SheetFooterRow(
    splitView: Boolean = false,
    onToggleSplitView: (() -> Unit)? = null,
    onSettings: () -> Unit,
) {
    val ink = rememberChromeInk()
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (onToggleSplitView != null) {
            FooterPillButton(
                icon = Icons.Outlined.VerticalSplit,
                label = "Split view",
                ink = ink,
                accent = accent,
                selected = splitView,
                onClick = onToggleSplitView,
                modifier = Modifier.weight(1f),
            )
        }
        FooterPillButton(
            icon = Icons.Outlined.Settings,
            label = "Settings",
            ink = ink,
            accent = accent,
            selected = false,
            onClick = onSettings,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FooterPillButton(
    icon: ImageVector,
    label: String,
    ink: Color,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (selected) accent.copy(alpha = 0.14f) else rememberSheetSurfaceColor()
    val iconTint = if (selected) accent else ink.copy(alpha = 0.72f)
    val textTint = if (selected) accent else ink
    val borderMod = if (selected) Modifier.border(1.dp, accent.copy(alpha = 0.32f), shape) else Modifier
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(borderMod)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = textTint,
        )
    }
}

@Composable
internal fun SheetModeSwitcher(
    activeTab: SheetTab,
    onSelectTab: (SheetTab) -> Unit,
) {
    val ink = rememberChromeInk()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(rememberSheetSurfaceColor())
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        SheetTabPill(
            label = "Document",
            icon = ChromeGlyph.PDF.imageVector(),
            selected = activeTab == SheetTab.DOCUMENT,
            ink = ink,
            onClick = { onSelectTab(SheetTab.DOCUMENT) },
            modifier = Modifier.weight(1f),
        )
        SheetTabPill(
            label = "Pen & View",
            icon = Icons.Outlined.Draw,
            selected = activeTab == SheetTab.STUDIO,
            ink = ink,
            onClick = { onSelectTab(SheetTab.STUDIO) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SheetTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillBg = if (selected) ink.copy(alpha = 0.14f) else Color.Transparent
    val contentColor = if (selected) ink else ink.copy(alpha = 0.58f)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(pillBg)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
        )
    }
}

/** Removes a known document extension from the overflow hero title when a base name remains. */
internal fun displayDocumentTitle(title: String): String {
    val stripped = title.replace(Regex("\\.(mobix|xopp|xoj|pdf)$", RegexOption.IGNORE_CASE), "")
    return stripped.ifBlank { title }
}

/** Format pill shown in the overflow menu's document hero card, derived from the tab's sticky [format]. */
internal fun documentFormatBadge(
    title: String,
    format: com.mobixournal.format.SaveFormat,
    isReadOnly: Boolean,
    hasPdfBackground: Boolean,
    embedPdf: Boolean,
): String {
    return when {
        isReadOnly -> "Read-only"
        format == com.mobixournal.format.SaveFormat.ORIGINAL ||
            format == com.mobixournal.format.SaveFormat.ZIPPED -> ".xopp"
        title.endsWith(".pdf", ignoreCase = true) -> ".pdf"
        else -> ".mobix"
    }
}
