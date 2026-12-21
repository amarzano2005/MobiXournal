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
import androidx.compose.material3.Button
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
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
import com.mobixournal.ui.theme.glassControlBorder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Unified **Page setup** dialog opened from the toolbar's Pages popup: open borderless live preview
 * stage beside format, tinted paper patterns, discrete rule spacing chips, and buffered stationery
 * templates (including Cornell as a `+ Layer` toggle committed only on **Apply**).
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
            BackgroundRuling.parse(backgroundConfig).number(BackgroundRuling.KEY_SPACING)?.let(::rulingMmFromPt) ?: DEFAULT_PAGE_RULING_MM
        }
        var widthPt by remember { mutableDoubleStateOf(initialWidthPt) }
        var heightPt by remember { mutableDoubleStateOf(initialHeightPt) }
        var activeUnit by remember { mutableStateOf(unit) }
        var style by remember { mutableStateOf(backgroundStyle ?: DEFAULT_PAGE_STYLE) }
        var rulingMm by remember { mutableDoubleStateOf(parsedRulingMm) }
        var rulingTouched by remember { mutableStateOf(false) }
        var colorArgb by remember { mutableIntStateOf(backgroundColor) }
        var selectedTemplate by remember { mutableStateOf<Stationery?>(null) }
        var addCornellLayer by remember { mutableStateOf(false) }
        var customMode by remember {
            mutableStateOf(PAGE_PRESETS.none { matchesPageSize(initialWidthPt, initialHeightPt, it.widthPt, it.heightPt) })
        }
        val isDefault = !addCornellLayer && isPageSetupDefault(
            widthPt, heightPt, defaultWidthPt, defaultHeightPt,
            backgroundStyle, style, defaultStyle, rulingMm, defaultRulingMm, colorArgb, defaultColor,
        )
        val widthMod = if (!LocalChromeLayoutPolicy.current.isCompact) {
            Modifier.fillMaxWidth(0.86f).widthIn(min = 680.dp, max = 820.dp)
        } else {
            Modifier.widthIn(max = 420.dp).fillMaxWidth()
        }
        InWindowFloatingDialog(onDismissRequest = onDismiss, widthModifier = widthMod, scrollable = false) {
            PageSetupDialogTitle()
            Spacer(Modifier.height(16.dp))
            Box(Modifier.weight(1f, fill = false)) {
                PageSetupDialogBody(
                    widthPt = widthPt, heightPt = heightPt, unit = activeUnit,
                    isSolid = backgroundStyle != null, style = style, rulingMm = rulingMm,
                    colorArgb = colorArgb, customMode = customMode,
                    selectedTemplate = selectedTemplate, addCornellLayer = addCornellLayer,
                    onSizeChange = { w, h, isCustom -> widthPt = w; heightPt = h; customMode = isCustom },
                    onUnitChange = { u -> activeUnit = u; onUnit(u) },
                    onStyleChange = { style = it; selectedTemplate = null },
                    onRulingChange = { mm -> rulingMm = mm; rulingTouched = true; selectedTemplate = null },
                    onColorChange = { colorArgb = it },
                    onTemplateSelect = { kind ->
                        if (kind == Stationery.CORNELL) addCornellLayer = !addCornellLayer
                        else {
                            selectedTemplate = kind
                            resolveTemplateDraft(kind)?.let { (tplStyle, tplMm) -> style = tplStyle; rulingMm = tplMm; rulingTouched = true }
                        }
                    },
                )
            }
            Spacer(Modifier.height(20.dp))
            PageSetupDialogFooter(
                isDefault = isDefault,
                onUseDefaults = {
                    widthPt = defaultWidthPt; heightPt = defaultHeightPt; selectedTemplate = null; addCornellLayer = false
                    customMode = PAGE_PRESETS.none { matchesPageSize(defaultWidthPt, defaultHeightPt, it.widthPt, it.heightPt) }
                    if (backgroundStyle != null) { style = defaultStyle; rulingMm = defaultRulingMm; rulingTouched = true; colorArgb = defaultColor }
                },
                onSaveAsDefault = { onSaveAsDefault(widthPt, heightPt, if (backgroundStyle != null) style else null, rulingMm, colorArgb) },
                onCancel = onDismiss,
                onApply = {
                    val nextConfig = resolvePageSetupBackgroundConfig(backgroundStyle, backgroundConfig, style, rulingMm, rulingTouched)
                    onApply(widthPt, heightPt, if (backgroundStyle != null) style else null, nextConfig, colorArgb)
                    if (addCornellLayer) onStationery(Stationery.CORNELL)
                },
            )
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

@Composable
private fun PageSetupDialogTitle() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Page setup", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f))
                .glassControlBorder(CircleShape)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text("Current page", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageSetupDialogFooter(
    isDefault: Boolean,
    onUseDefaults: () -> Unit,
    onSaveAsDefault: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FooterPillAction(label = "Use defaults", enabled = !isDefault, accent = false, onClick = onUseDefaults)
            FooterPillAction(label = "Save as default", enabled = !isDefault, accent = true, onClick = onSaveAsDefault)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Button(onClick = onApply, shape = CircleShape) { Text("Apply") }
        }
    }
}

@Composable
private fun FooterPillAction(label: String, enabled: Boolean, accent: Boolean, onClick: () -> Unit) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f)
        accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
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
            .padding(horizontal = 11.dp, vertical = 6.dp),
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
    addCornellLayer: Boolean,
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SetupStageColumn(
                        widthPt, heightPt, unit, isSolid, style, rulingMm, colorArgb, addCornellLayer,
                        { onSizeChange(heightPt, widthPt, customMode) }, onUnitChange, onColorChange,
                        Modifier.width(232.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        FormatSection(widthPt, heightPt, unit, customMode, onSizeChange)
                        SetupPaperAndTemplatesColumn(isSolid, style, rulingMm, colorArgb, selectedTemplate, addCornellLayer, onStyleChange, onRulingChange, onTemplateSelect)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SetupStageColumn(
                        widthPt, heightPt, unit, isSolid, style, rulingMm, colorArgb, addCornellLayer,
                        { onSizeChange(heightPt, widthPt, customMode) }, onUnitChange, onColorChange,
                        Modifier.fillMaxWidth(),
                    )
                    FormatSection(widthPt, heightPt, unit, customMode, onSizeChange)
                    SetupPaperAndTemplatesColumn(isSolid, style, rulingMm, colorArgb, selectedTemplate, addCornellLayer, onStyleChange, onRulingChange, onTemplateSelect)
                }
            }
        }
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
    addCornellLayer: Boolean,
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
            boxSize = 188.dp,
            maxSheetSide = 166.dp,
            showCornellOverlay = addCornellLayer,
            onRotate = onRotate,
        )
        Spacer(Modifier.height(10.dp))
        StageDimensionsRow(widthPt, heightPt, unit, onUnitChange)
        if (isSolid) {
            Spacer(Modifier.height(12.dp))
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
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (preset in PAGE_PRESETS) {
                val selected = !customMode && matchesPageSize(widthPt, heightPt, preset.widthPt, preset.heightPt)
                val w = if (isPortrait) min(preset.widthPt, preset.heightPt) else max(preset.widthPt, preset.heightPt)
                val h = if (isPortrait) max(preset.widthPt, preset.heightPt) else min(preset.widthPt, preset.heightPt)
                StudioPill(label = preset.name, selected = selected, dashed = false) { onSizeChange(w, h, false) }
            }
            StudioPill(label = "Custom…", selected = customMode, dashed = true) { onSizeChange(widthPt, heightPt, true) }
        }
        SmoothExpandVisibility(visible = customMode) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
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
    addCornellLayer: Boolean,
    onStyleChange: (String) -> Unit,
    onRulingChange: (Double) -> Unit,
    onTemplateSelect: (Stationery) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column {
            Text("Paper", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!isSolid) {
                Spacer(Modifier.height(4.dp))
                Text("Paper ruling is unavailable on PDF or image backgrounds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Spacer(Modifier.height(8.dp))
                PaperPatternRow(selectedStyle = style, tint = pageTintForColor(colorArgb), enabled = true, tabletColumns = 6, onSelect = onStyleChange)
                Spacer(Modifier.height(14.dp))
                RuleSpacingChips(rulingMm = rulingMm, enabled = style != "plain", onChange = onRulingChange)
            }
        }
        TemplatesGrid(isSolid = isSolid, selectedTemplate = selectedTemplate, addCornellLayer = addCornellLayer, onTemplateSelect = onTemplateSelect)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplatesGrid(
    isSolid: Boolean,
    selectedTemplate: Stationery?,
    addCornellLayer: Boolean,
    onTemplateSelect: (Stationery) -> Unit,
) {
    val rulingItems = if (isSolid) Stationery.entries.filter { it != Stationery.CORNELL } else emptyList()
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Templates", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (kind in rulingItems) {
                TemplateTile(kind = kind, selected = kind == selectedTemplate, badge = null) { onTemplateSelect(kind) }
            }
            if (isSolid) Spacer(Modifier.width(8.dp))
            TemplateTile(kind = Stationery.CORNELL, selected = addCornellLayer, badge = "+ Layer") { onTemplateSelect(Stationery.CORNELL) }
        }
    }
}

@Composable
private fun TemplateTile(kind: Stationery, selected: Boolean, badge: String?, onClick: () -> Unit) {
    val dark = chromeIsDark()
    val tileShape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(tileShape)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark),
                shape = tileShape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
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
        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun TemplateMiniGlyph(kind: Stationery) {
    val ink = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    Canvas(Modifier.size(16.dp)) {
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
                val p = Path().apply { moveTo(w / 2f, 2f); lineTo(w - 2f, h / 2f); lineTo(w / 2f, h - 2f); lineTo(2f, h / 2f); close() }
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
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        UnderlineNumericField("W", widthText, null, { entered ->
            widthText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onSizeChange(unit.toPt(v).coerceIn(72.0, 14400.0), heightPt)
            }
        }, Modifier.weight(1f), onFocusChanged = { widthFocused = it })
        IconButton(onClick = { onSizeChange(heightPt, widthPt) }, modifier = Modifier.size(32.dp)) {
            Icon(ChromeGlyph.SWAP_HORIZ.imageVector(), contentDescription = "Swap width and height", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        UnderlineNumericField("H", heightText, unit.label, { entered ->
            heightText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onSizeChange(widthPt, unit.toPt(v).coerceIn(72.0, 14400.0))
            }
        }, Modifier.weight(1.15f), onFocusChanged = { heightFocused = it })
    }
}
