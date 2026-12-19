package com.mobixournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.mobixournal.ui.theme.glassControlBorder
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.render.BackgroundRuling
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.render.PageTemplates
import com.mobixournal.render.Stationery
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.InWindowFloatingDialog
import com.mobixournal.ui.theme.LocalChromeLayoutPolicy
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.SmoothExpandVisibility
import com.mobixournal.ui.theme.chromeIsDark
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Unified **Page setup** dialog opened from the toolbar's Pages popup: edits format, orientation,
 * unit, paper ruling, rule spacing, tint, and visual templates in the shared Open Sheet Studio
 * grammar.
 */
@Composable
internal fun PageSetupDialog(
    open: Boolean,
    initialWidthPt: Double,
    initialHeightPt: Double,
    defaultWidthPt: Double,
    defaultHeightPt: Double,
    defaultStyle: String,
    defaultRulingMm: Double,
    defaultColor: Int,
    unit: PageSizeUnit,
    backgroundStyle: String?,
    backgroundConfig: String?,
    backgroundColor: Int,
    onUnit: (PageSizeUnit) -> Unit,
    onApply: (widthPt: Double, heightPt: Double, style: String?, config: String?, color: Int) -> Unit,
    onSaveAsDefault: (widthPt: Double, heightPt: Double, style: String?, rulingMm: Double, color: Int) -> Unit,
    onStationery: (Stationery) -> Unit,
    onDismiss: () -> Unit,
) {
    DialogPresence(open) {
        val parsedRulingMm = remember(backgroundConfig) {
            val pt = BackgroundRuling.parse(backgroundConfig).number(BackgroundRuling.KEY_SPACING)
            if (pt != null) rulingMmFromPt(pt) else DEFAULT_PAGE_RULING_MM
        }
        var widthPt by remember { mutableDoubleStateOf(initialWidthPt) }
        var heightPt by remember { mutableDoubleStateOf(initialHeightPt) }
        var activeUnit by remember { mutableStateOf(unit) }
        var style by remember { mutableStateOf(backgroundStyle ?: DEFAULT_PAGE_STYLE) }
        var rulingMm by remember { mutableDoubleStateOf(parsedRulingMm) }
        var rulingTouched by remember { mutableStateOf(false) }
        var colorArgb by remember { mutableIntStateOf(backgroundColor) }
        var selectedTemplate by remember { mutableStateOf<Stationery?>(null) }
        var customMode by remember {
            mutableStateOf(PAGE_PRESETS.none { matchesPageSize(initialWidthPt, initialHeightPt, it.widthPt, it.heightPt) })
        }

        val isDefault = isPageSetupDefault(
            widthPt, heightPt, defaultWidthPt, defaultHeightPt,
            backgroundStyle, style, defaultStyle, rulingMm, defaultRulingMm, colorArgb, defaultColor,
        )

        val wideHorizontal = !LocalChromeLayoutPolicy.current.isCompact
        val widthMod = if (wideHorizontal) {
            Modifier.fillMaxWidth(0.84f).widthIn(min = 660.dp, max = 780.dp)
        } else {
            Modifier.widthIn(max = 420.dp).fillMaxWidth()
        }
        InWindowFloatingDialog(
            onDismissRequest = onDismiss,
            widthModifier = widthMod,
            scrollable = false,
        ) {
            PageSetupDialogTitle(
                isDefault = isDefault,
                onUseDefaults = {
                    widthPt = defaultWidthPt; heightPt = defaultHeightPt; selectedTemplate = null
                    customMode = PAGE_PRESETS.none { matchesPageSize(defaultWidthPt, defaultHeightPt, it.widthPt, it.heightPt) }
                    if (backgroundStyle != null) {
                        style = defaultStyle; rulingMm = defaultRulingMm; rulingTouched = true; colorArgb = defaultColor
                    }
                },
                onSaveAsDefault = {
                    onSaveAsDefault(widthPt, heightPt, if (backgroundStyle != null) style else null, rulingMm, colorArgb)
                },
            )
            Spacer(Modifier.height(14.dp))
            Box(Modifier.weight(1f, fill = false)) {
                PageSetupDialogBody(
                    widthPt = widthPt, heightPt = heightPt, unit = activeUnit,
                    isSolid = backgroundStyle != null, style = style, rulingMm = rulingMm,
                    colorArgb = colorArgb, customMode = customMode, selectedTemplate = selectedTemplate,
                    onSizeChange = { w, h, isCustom -> widthPt = w; heightPt = h; customMode = isCustom },
                    onUnitChange = { u -> activeUnit = u; onUnit(u) },
                    onStyleChange = { style = it; selectedTemplate = null },
                    onRulingChange = { mm -> rulingMm = mm; rulingTouched = true; selectedTemplate = null },
                    onColorChange = { colorArgb = it },
                    onTemplateSelect = { kind ->
                        selectedTemplate = kind
                        val resolved = resolveTemplateDraft(kind)
                        if (resolved != null) { style = resolved.first; rulingMm = resolved.second; rulingTouched = true }
                        else onStationery(kind)
                    },
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    val nextConfig = resolvePageSetupBackgroundConfig(backgroundStyle, backgroundConfig, style, rulingMm, rulingTouched)
                    onApply(widthPt, heightPt, if (backgroundStyle != null) style else null, nextConfig, colorArgb)
                }) { Text("Apply") }
            }
        }
    }
}

private fun resolveTemplateDraft(kind: Stationery): Pair<String, Double>? {
    val tplStyle = PageTemplates.styleOf(kind) ?: return null
    val pt = BackgroundRuling.parse(PageTemplates.configOf(kind)).number(BackgroundRuling.KEY_SPACING)
    val mm = if (pt != null) rulingMmFromPt(pt) else DEFAULT_PAGE_RULING_MM
    return tplStyle to mm
}

private fun isPageSetupDefault(
    widthPt: Double,
    heightPt: Double,
    defaultWidthPt: Double,
    defaultHeightPt: Double,
    backgroundStyle: String?,
    style: String,
    defaultStyle: String,
    rulingMm: Double,
    defaultRulingMm: Double,
    colorArgb: Int,
    defaultColor: Int,
): Boolean = abs(widthPt - defaultWidthPt) <= 1.0 &&
    abs(heightPt - defaultHeightPt) <= 1.0 &&
    (backgroundStyle == null || (style == defaultStyle && (style == "plain" || abs(rulingMm - defaultRulingMm) < 0.05) && colorArgb == defaultColor))

private fun resolvePageSetupBackgroundConfig(
    backgroundStyle: String?,
    backgroundConfig: String?,
    style: String,
    rulingMm: Double,
    rulingTouched: Boolean,
): String? = when {
    backgroundStyle == null -> backgroundConfig
    style == "plain" -> null
    rulingTouched || backgroundConfig != null -> {
        BackgroundRuling.parse(backgroundConfig)
            .withPt(BackgroundRuling.KEY_SPACING, rulingMm * 72.0 / 25.4)
            .text()
    }
    else -> backgroundConfig
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageSetupDialogTitle(
    isDefault: Boolean,
    onUseDefaults: () -> Unit,
    onSaveAsDefault: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Page setup")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HeaderPillAction(label = "Use defaults", enabled = !isDefault, accent = false, onClick = onUseDefaults)
            HeaderPillAction(label = "Save as default", enabled = !isDefault, accent = true, onClick = onSaveAsDefault)
        }
    }
}

@Composable
private fun HeaderPillAction(label: String, enabled: Boolean, accent: Boolean, onClick: () -> Unit) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
        accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val ink = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .glassControlBorder(CircleShape, selected = accent && enabled)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = ink)
    }
}

@Composable
private fun PageSetupDialogBody(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    customMode: Boolean,
    selectedTemplate: Stationery?,
    onSizeChange: (Double, Double, Boolean) -> Unit,
    onUnitChange: (PageSizeUnit) -> Unit,
    onStyleChange: (String) -> Unit,
    onRulingChange: (Double) -> Unit,
    onColorChange: (Int) -> Unit,
    onTemplateSelect: (Stationery) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 560.dp) {
                val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val x = 248.dp.toPx() + 18.dp.toPx()
                            drawLine(dividerColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                        },
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SetupLeftColumn(widthPt, heightPt, unit, isSolid, style, rulingMm, colorArgb, customMode, onSizeChange, onUnitChange, onColorChange, Modifier.width(248.dp))
                    SetupPaperAndTemplatesColumn(isSolid, style, rulingMm, colorArgb, selectedTemplate, onStyleChange, onRulingChange, onTemplateSelect, Modifier.weight(1f))
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    SetupStageColumn(widthPt, heightPt, unit, isSolid, style, rulingMm, colorArgb, { onSizeChange(heightPt, widthPt, customMode) }, onUnitChange, onColorChange, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    FormatSection(widthPt, heightPt, unit, customMode, onSizeChange)
                    Spacer(Modifier.height(14.dp))
                    SetupPaperAndTemplatesColumn(isSolid, style, rulingMm, colorArgb, selectedTemplate, onStyleChange, onRulingChange, onTemplateSelect, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SetupLeftColumn(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    customMode: Boolean,
    onSizeChange: (Double, Double, Boolean) -> Unit,
    onUnitChange: (PageSizeUnit) -> Unit,
    onColorChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = chromeIsDark()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingSheetPreview(
                widthPt = widthPt,
                heightPt = heightPt,
                style = if (isSolid) style else null,
                rulingMm = rulingMm,
                colorArgb = colorArgb,
                dark = dark,
                boxSize = 104.dp,
                maxSheetSide = 96.dp,
                onRotate = { onSizeChange(heightPt, widthPt, customMode) },
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StageDimensionsRow(widthPt, heightPt, unit, dark, onUnitChange)
                if (isSolid) StageTintDots(colorArgb, dark, onColorChange)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        FormatSection(widthPt, heightPt, unit, customMode, onSizeChange)
    }
}

@Composable
private fun SetupStageColumn(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    onRotate: () -> Unit,
    onUnitChange: (PageSizeUnit) -> Unit,
    onColorChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = chromeIsDark()
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FloatingSheetPreview(
            widthPt = widthPt,
            heightPt = heightPt,
            style = if (isSolid) style else null,
            rulingMm = rulingMm,
            colorArgb = colorArgb,
            dark = dark,
            boxSize = 132.dp,
            maxSheetSide = 116.dp,
            onRotate = onRotate,
        )
        Spacer(Modifier.height(8.dp))
        StageDimensionsRow(widthPt, heightPt, unit, dark, onUnitChange)
        if (isSolid) {
            Spacer(Modifier.height(10.dp))
            StageTintDots(colorArgb, dark, onColorChange)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatSection(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    customMode: Boolean,
    onSizeChange: (Double, Double, Boolean) -> Unit,
) {
    val isPortrait = widthPt <= heightPt
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Format", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (preset in PAGE_PRESETS) {
                val selected = !customMode && matchesPageSize(widthPt, heightPt, preset.widthPt, preset.heightPt)
                val w = if (isPortrait) min(preset.widthPt, preset.heightPt) else max(preset.widthPt, preset.heightPt)
                val h = if (isPortrait) max(preset.widthPt, preset.heightPt) else min(preset.widthPt, preset.heightPt)
                StudioPill(label = preset.name, selected = selected, dashed = false) { onSizeChange(w, h, false) }
            }
            StudioPill(label = "Custom…", selected = customMode, dashed = true) { onSizeChange(widthPt, heightPt, true) }
        }
        SmoothExpandVisibility(visible = customMode) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Spacer(Modifier.height(12.dp))
                DialogCustomFormatInputs(widthPt, heightPt, unit, onSizeChange = { w, h -> onSizeChange(w, h, true) })
            }
        }
    }
}

@Composable
private fun SetupPaperAndTemplatesColumn(
    isSolid: Boolean,
    style: String,
    rulingMm: Double,
    colorArgb: Int,
    selectedTemplate: Stationery?,
    onStyleChange: (String) -> Unit,
    onRulingChange: (Double) -> Unit,
    onTemplateSelect: (Stationery) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text("Paper", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!isSolid) {
                Spacer(Modifier.height(4.dp))
                Text("Paper ruling is unavailable on PDF or image backgrounds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Spacer(Modifier.height(6.dp))
                PaperPatternRow(selectedStyle = style, tint = pageTintForColor(colorArgb), enabled = true, tabletColumns = 6, onSelect = onStyleChange)
                SmoothExpandVisibility(visible = style != "plain") {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Spacer(Modifier.height(10.dp))
                        RuleSpacingSlider(rulingMm, onChange = onRulingChange)
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        TemplatesGrid(isSolid = isSolid, selectedTemplate = selectedTemplate, onTemplateSelect = onTemplateSelect)
    }
}

@Composable
private fun TemplatesGrid(
    isSolid: Boolean,
    selectedTemplate: Stationery?,
    onTemplateSelect: (Stationery) -> Unit,
) {
    val dark = chromeIsDark()
    val items = Stationery.entries.filter { isSolid || it == Stationery.CORNELL }
    Column {
        Text("Templates", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        SettingsAdaptiveGrid(
            itemCount = items.size,
            tabletColumns = 6,
            phoneColumns = 3,
            horizontalSpacing = 6.dp,
            verticalSpacing = 6.dp,
        ) { idx ->
            val kind = items[idx]
            val selected = kind == selectedTemplate
            val tileShape = RoundedCornerShape(10.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(tileShape)
                    .then(
                        if (selected) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        else Modifier,
                    )
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark),
                        shape = tileShape,
                    )
                    .clickable(role = Role.Button) { onTemplateSelect(kind) }
                    .padding(horizontal = 4.dp, vertical = 7.dp),
            ) {
                TemplateMiniGlyph(kind = kind)
                Text(
                    templateShortLabel(kind),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TemplateMiniGlyph(kind: Stationery) {
    val ink = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val s = 1.1.dp.toPx()
        when (kind) {
            Stationery.MILLIMETRE, Stationery.GRAPH_5MM -> {
                val div = if (kind == Stationery.MILLIMETRE) 4 else 3
                for (i in 1 until div) {
                    val p = i.toFloat() / div
                    drawLine(muted, Offset(w * p, 2f), Offset(w * p, h - 2f), s)
                    drawLine(muted, Offset(2f, h * p), Offset(w - 2f, h * p), s)
                }
            }
            Stationery.RULED_7MM -> {
                drawLine(ink, Offset(w * 0.28f, 2f), Offset(w * 0.28f, h - 2f), s)
                for (i in 1..3) drawLine(muted, Offset(2f, h * i / 4f), Offset(w - 2f, h * i / 4f), s)
            }
            Stationery.ISOMETRIC_5MM, Stationery.ISOMETRIC_10MM -> {
                val p = Path().apply {
                    moveTo(w / 2f, 2f); lineTo(w - 2f, h / 2f); lineTo(w / 2f, h - 2f); lineTo(2f, h / 2f); close()
                }
                drawPath(p, muted, style = Stroke(s))
                if (kind == Stationery.ISOMETRIC_5MM) drawCircle(ink, 2.dp.toPx(), Offset(w / 2f, h / 2f))
            }
            Stationery.CORNELL -> {
                drawLine(ink, Offset(w * 0.34f, 2f), Offset(w * 0.34f, h * 0.74f), s)
                drawLine(ink, Offset(2f, h * 0.74f), Offset(w - 2f, h * 0.74f), s)
                drawLine(muted, Offset(w * 0.45f, h * 0.35f), Offset(w - 3f, h * 0.35f), s)
                drawLine(muted, Offset(w * 0.45f, h * 0.55f), Offset(w - 3f, h * 0.55f), s)
            }
        }
    }
}

private fun templateShortLabel(kind: Stationery): String = when (kind) {
    Stationery.MILLIMETRE -> "1 mm"
    Stationery.GRAPH_5MM -> "Graph 5"
    Stationery.RULED_7MM -> "Ruled 7"
    Stationery.ISOMETRIC_5MM -> "Iso 5"
    Stationery.ISOMETRIC_10MM -> "Iso 10"
    Stationery.CORNELL -> "Cornell"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogCustomFormatInputs(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    onSizeChange: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(widthPt))) }
    var heightText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(heightPt))) }
    var widthFocused by remember { mutableStateOf(false) }
    var heightFocused by remember { mutableStateOf(false) }
    LaunchedEffect(widthPt, heightPt, unit, widthFocused, heightFocused) {
        if (!widthFocused) {
            val pw = widthText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
            if (pw == null || abs(pw - widthPt) > 0.5) widthText = fmtDim(unit.fromPt(widthPt))
        }
        if (!heightFocused) {
            val ph = heightText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
            if (ph == null || abs(ph - heightPt) > 0.5) heightText = fmtDim(unit.fromPt(heightPt))
        }
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnderlineNumericField("W", widthText, null, { entered ->
            widthText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onSizeChange(unit.toPt(v).coerceIn(72.0, 14400.0), heightPt)
            }
        }, Modifier.weight(1f), onFocusChanged = { widthFocused = it })
        IconButton(onClick = { onSizeChange(heightPt, widthPt) }, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap width and height", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        UnderlineNumericField("H", heightText, unit.label, { entered ->
            heightText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onSizeChange(widthPt, unit.toPt(v).coerceIn(72.0, 14400.0))
            }
        }, Modifier.weight(1.15f), onFocusChanged = { heightFocused = it })
    }
}
