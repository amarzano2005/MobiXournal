package com.mobixournal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.ui.theme.glassControlBorder
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.TabularFiguresStyle
import com.mobixournal.ui.theme.chromeIsDark
import kotlin.math.abs

/**
 * The page navigator and sheet manager: a prominent flush-aligned **Page setup** hero at the top,
 * compact page navigation + add/remove controls right beneath it, and compact quick-size steppers
 * along the bottom.
 */
@Composable
internal fun PagesPopupButton(callbacks: ToolbarPagesCallbacks) {
    var setupOpen by remember { mutableStateOf(false) }
    ToolbarPopupButton(
        icon = ChromeGlyph.DESCRIPTION.imageVector(),
        contentDescription = "Pages",
    ) { dismiss ->
        Column(modifier = Modifier.width(316.dp).padding(horizontal = 14.dp, vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Pages", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Page " + pageLabel(callbacks.currentPage, callbacks.pageCount),
                    style = MaterialTheme.typography.labelSmall.merge(TabularFiguresStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PageSetupHeroRow(callbacks) {
                setupOpen = true
            }
            HorizontalDivider(
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            CompactPageNavActions(callbacks)
            QuickSizeFooterStrip(callbacks)
        }
    }
    PageSetupDialog(
        open = setupOpen,
        initialWidthPt = callbacks.pageSize?.first ?: callbacks.defaultPageSize.first,
        initialHeightPt = callbacks.pageSize?.second ?: callbacks.defaultPageSize.second,
        defaultWidthPt = callbacks.defaultPageSize.first,
        defaultHeightPt = callbacks.defaultPageSize.second,
        defaultStyle = callbacks.defaultBackgroundStyle,
        defaultRulingMm = callbacks.defaultBackgroundRulingMm,
        defaultColor = callbacks.defaultBackgroundColor,
        unit = callbacks.sizeUnit,
        backgroundStyle = callbacks.backgroundStyle,
        backgroundConfig = callbacks.backgroundConfig,
        backgroundColor = callbacks.backgroundColor,
        onUnit = callbacks.onPageSizeUnit,
        onApply = { w, h, style, config, color ->
            setupOpen = false
            if (callbacks.pageSize != null) callbacks.onPageSize(w, h)
            if (style != null) {
                callbacks.onBackgroundStyle(style)
                callbacks.onBackgroundConfig(config)
                callbacks.onBackgroundColor(color)
            }
        },
        onSaveAsDefault = { w, h, style, rulingMm, color ->
            callbacks.onSaveAsDefault(w, h)
            if (style != null) callbacks.onSaveBackgroundAsDefault(style, rulingMm, color)
        },
        onStationery = { kind ->
            callbacks.onStationery(kind)
        },
        onDismiss = { setupOpen = false },
    )
}

@Composable
private fun PageSetupHeroRow(callbacks: ToolbarPagesCallbacks, onOpenSetup: () -> Unit) {
    val pageSize = callbacks.pageSize ?: callbacks.defaultPageSize
    val unit = callbacks.sizeUnit
    val tint = pageTintForColor(callbacks.backgroundColor)
    val dark = chromeIsDark()
    val rulingPt = BackgroundRuling.parse(callbacks.backgroundConfig).number(BackgroundRuling.KEY_SPACING)
    val rulingMm = if (rulingPt != null) rulingMmFromPt(rulingPt) else DEFAULT_PAGE_RULING_MM
    val bgText = callbacks.backgroundStyle?.let {
        formatPageBackgroundSummary(it, rulingMm, callbacks.backgroundColor)
    } ?: "PDF / image sheet"
    val ratio = (pageSize.first / pageSize.second).toFloat().coerceIn(0.45f, 2.2f)
    val sheetW = if (ratio >= 1f) 52.dp else (60.dp * ratio).coerceAtLeast(36.dp)
    val sheetH = if (ratio >= 1f) (52.dp / ratio).coerceAtLeast(36.dp) else 60.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onOpenSetup)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(modifier = Modifier.width(sheetW).height(60.dp), contentAlignment = Alignment.CenterStart) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (callbacks.backgroundStyle != null) Color(tint.argb) else MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 3.dp,
                border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
                modifier = Modifier.size(sheetW, sheetH),
            ) {
                callbacks.backgroundStyle?.let { style ->
                    Canvas(Modifier.fillMaxSize()) {
                        drawRulingPattern(style, Color(tint.lineArgb), rulingMm, size.width, size.height)
                    }
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Page setup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Edit ›", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(
                formatPageDimensionSummary(pageSize.first, pageSize.second, unit),
                style = MaterialTheme.typography.bodySmall.merge(TabularFiguresStyle),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                bgText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactPageNavActions(callbacks: ToolbarPagesCallbacks) {
    val bg = MaterialTheme.colorScheme.surfaceContainerLow
    val prevEnabled = callbacks.currentPage > 0
    val nextEnabled = callbacks.currentPage < callbacks.pageCount - 1
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .width(22.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = prevEnabled, role = Role.Button) {
                        callbacks.onGoToPage(callbacks.currentPage - 1)
                    },
            ) {
                Icon(
                    Icons.Outlined.ChevronLeft,
                    contentDescription = "Previous page",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (prevEnabled) 1f else 0.38f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                pageLabel(callbacks.currentPage, callbacks.pageCount),
                style = MaterialTheme.typography.labelMedium.merge(TabularFiguresStyle),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            IconButton(
                onClick = { callbacks.onGoToPage(callbacks.currentPage + 1) },
                enabled = nextEnabled,
                modifier = Modifier.size(28.dp),
            ) { Icon(Icons.Outlined.ChevronRight, contentDescription = "Next page", modifier = Modifier.size(18.dp)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .glassControlBorder(CircleShape)
                    .clickable(role = Role.Button) { callbacks.onAddPage() }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                Text("Add", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
            }
            IconButton(
                onClick = { callbacks.onRemovePage() },
                enabled = callbacks.pageCount > 1,
                modifier = Modifier.size(28.dp),
            ) { Icon(Icons.Outlined.Delete, contentDescription = "Remove page", modifier = Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun QuickSizeFooterStrip(callbacks: ToolbarPagesCallbacks) {
    val size = callbacks.pageSize ?: return
    val stepPt = callbacks.sizeStepPt
    if (stepPt <= 0.0) return
    val unit = callbacks.sizeUnit
    val stepLabel = PageSizeStep.label(PageSizeStep.mmOf(stepPt), unit)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompactAxisStepper("W", size.first, unit, stepLabel) { steps ->
            val (w, h) = PageSizeStep.step(size.first, size.second, steps, 0, stepPt)
            callbacks.onPageSize(w, h)
        }
        Text("±$stepLabel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CompactAxisStepper("H", size.second, unit, stepLabel) { steps ->
            val (w, h) = PageSizeStep.step(size.first, size.second, 0, steps, stepPt)
            callbacks.onPageSize(w, h)
        }
    }
}

@Composable
private fun CompactAxisStepper(
    axis: String,
    sizePt: Double,
    unit: PageSizeUnit,
    stepLabel: String,
    onStep: (Int) -> Unit,
) {
    val dark = chromeIsDark()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(axis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            unit.print(sizePt),
            style = MaterialTheme.typography.labelSmall.merge(TabularFiguresStyle),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(22.dp).clip(CircleShape).clickable(enabled = sizePt > PageSizeStep.MIN_PAGE_PT, role = Role.Button) { onStep(-1) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Remove, contentDescription = "$axis − $stepLabel", modifier = Modifier.size(13.dp)) }
                Box(
                    modifier = Modifier.size(22.dp).clip(CircleShape).clickable(role = Role.Button) { onStep(1) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Add, contentDescription = "$axis + $stepLabel", modifier = Modifier.size(13.dp)) }
            }
        }
    }
}

/** A named page-size preset in points (1/72 in), portrait orientation. */
internal data class PagePreset(val name: String, val widthPt: Double, val heightPt: Double)

/** The presets offered in the page-setup dialog — desktop Xournal++'s common sizes. */
internal val PAGE_PRESETS: List<PagePreset> = listOf(
    PagePreset("A4", 595.276, 841.89),
    PagePreset("A5", 419.528, 595.276),
    PagePreset("Letter", 612.0, 792.0),
    PagePreset("Legal", 612.0, 1008.0),
)

/** The label of the extra entry in the preset row that restores the app's default page size. */
internal const val DEFAULT_PAGE_PRESET = "Default"

/** Whether a size equals a preset's dimensions, in either orientation, within 1 pt. */
internal fun matchesPageSize(widthPt: Double, heightPt: Double, presetWidthPt: Double, presetHeightPt: Double): Boolean {
    fun near(a: Double, b: Double) = abs(a - b) <= 1.0
    return (near(widthPt, presetWidthPt) && near(heightPt, presetHeightPt)) ||
        (near(widthPt, presetHeightPt) && near(heightPt, presetWidthPt))
}
