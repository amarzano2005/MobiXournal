package com.mobixournal.ui

import androidx.compose.animation.core.animateDpAsState
import com.mobixournal.ui.theme.pagePreviewSpec
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.ui.theme.DialogPresence
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.SmoothExpandVisibility
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.glassControlBorder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Open, borderless Sheet Studio: a floating live sheet preview alongside direct format,
 * paper pattern, ruling spacing, and quick-resize controls without nested sub-cards or rules.
 */
@Composable
internal fun PageSheetStudio(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    canReset: Boolean = false,
    onReset: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 540.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    OpenSheetStage(settings, onChange, Modifier.width(232.dp))
                    OpenSheetControls(settings, onChange, Modifier.weight(1f))
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OpenSheetStage(settings, onChange, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(18.dp))
                    OpenSheetControls(settings, onChange, Modifier.fillMaxWidth())
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsResetFooter(enabled = canReset, onReset = onReset)
    }
}

@Composable
private fun OpenSheetStage(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unit = settings.pageSizeUnit
    val dark = chromeIsDark()
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FloatingSheetPreview(
            widthPt = settings.defaultPageWidthPt,
            heightPt = settings.defaultPageHeightPt,
            style = settings.defaultPageStyle,
            rulingMm = settings.defaultPageRulingMm,
            colorArgb = settings.defaultPageColor,
            dark = dark,
            boxSize = 180.dp,
            maxSheetSide = 158.dp,
        ) {
            onChange(settings.copy(defaultPageWidthPt = settings.defaultPageHeightPt, defaultPageHeightPt = settings.defaultPageWidthPt))
        }
        Spacer(Modifier.height(10.dp))
        StageDimensionsRow(settings.defaultPageWidthPt, settings.defaultPageHeightPt, unit) { nextUnit ->
            onChange(settings.copy(pageSizeUnit = nextUnit))
        }
        Spacer(Modifier.height(10.dp))
        StageTintDots(settings.defaultPageColor, dark) { argb ->
            onChange(settings.copy(defaultPageColor = argb))
        }
    }
}

@Composable
internal fun FloatingSheetPreview(
    widthPt: Double,
    heightPt: Double,
    style: String?,
    rulingMm: Double,
    colorArgb: Int,
    dark: Boolean,
    boxSize: Dp = 168.dp,
    maxSheetSide: Dp = 148.dp,
    showCornellOverlay: Boolean = false,
    onRotate: () -> Unit,
) {
    val tint = pageTintForColor(colorArgb)
    val ratio = (widthPt / heightPt).toFloat().coerceIn(0.45f, 2.2f)
    val targetW = if (ratio >= 1f) maxSheetSide else (maxSheetSide * ratio).coerceAtLeast(64.dp)
    val targetH = if (ratio >= 1f) (maxSheetSide / ratio).coerceAtLeast(64.dp) else maxSheetSide
    val animW by animateDpAsState(targetW, pagePreviewSpec(), label = "sheetWidth")
    val animH by animateDpAsState(targetH, pagePreviewSpec(), label = "sheetHeight")
    Box(modifier = Modifier.size(boxSize), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (style != null) Color(tint.argb) else MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
            modifier = Modifier.size(animW, animH),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (style != null) drawRulingPattern(style, Color(tint.lineArgb), rulingMm, size.width, size.height)
                if (showCornellOverlay) drawCornellPreviewOverlay(Color(tint.lineArgb).copy(alpha = 0.9f), size.width, size.height)
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRotate),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    ChromeGlyph.LOOP.imageVector(),
                    contentDescription = "Rotate orientation",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun StageDimensionsRow(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    onUnit: (PageSizeUnit) -> Unit,
) {
    val preset = PageSetupSpecs.presetFor(widthPt, heightPt)?.name ?: "Custom"
    val orientation = if (widthPt <= heightPt) "Portrait" else "Landscape"
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "${unit.print(widthPt)} × ${unit.print(heightPt)} ${unit.label}",
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            "$preset · $orientation",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f))
                .glassControlBorder(CircleShape)
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (candidate in PageSizeUnit.entries) {
                val active = candidate == unit
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onUnit(candidate) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        candidate.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun StageTintDots(selectedColor: Int, dark: Boolean, onSelect: (Int) -> Unit) {
    var pickingCustom by remember { mutableStateOf(false) }
    val opaqueSelected = selectedColor or 0xFF000000.toInt()
    val isCustom = DEFAULT_PAGE_TINTS.none { it.argb == opaqueSelected }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (t in DEFAULT_PAGE_TINTS) {
            val active = opaqueSelected == t.argb
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Paper tint ${t.label}" }
                    .clickable(role = Role.RadioButton) { onSelect(t.argb) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (active) 24.dp else 20.dp)
                        .clip(CircleShape)
                        .background(Color(t.argb))
                        .border(
                            if (active) 2.dp else 1.dp,
                            if (active) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark),
                            CircleShape,
                        ),
                )
            }
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .semantics { contentDescription = "Custom paper tint" }
                .clickable(role = Role.Button) { pickingCustom = true },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(if (isCustom) 24.dp else 22.dp)
                    .clip(CircleShape)
                    .background(if (isCustom) Color(opaqueSelected) else MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        if (isCustom) 2.dp else 1.dp,
                        if (isCustom) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    ChromeGlyph.ADD.imageVector(),
                    contentDescription = null,
                    tint = if (isCustom) Color(PageSetupSpecs.contrastingLineArgb(opaqueSelected)) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
    DialogPresence(pickingCustom) {
        CustomColorPickerDialog(
            initial = opaqueSelected,
            title = "Paper tint",
            onConfirm = { picked -> pickingCustom = false; onSelect(picked) },
            onDismiss = { pickingCustom = false },
        )
    }
}

@Composable
private fun OpenSheetControls(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        FormatControl(settings, onChange)
        PaperPatternControl(settings, onChange, Modifier.padding(top = 18.dp))
        QuickResizeControl(settings, onChange, Modifier.padding(top = 18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatControl(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val isPortrait = settings.defaultPageWidthPt <= settings.defaultPageHeightPt
    var customMode by remember {
        mutableStateOf(PAGE_PRESETS.none { matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, it.widthPt, it.heightPt) })
    }
    LaunchedEffect(settings.defaultPageWidthPt, settings.defaultPageHeightPt) {
        if (PAGE_PRESETS.any { matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, it.widthPt, it.heightPt) }) {
            customMode = false
        }
    }
    Column {
        Text("Format", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (preset in PAGE_PRESETS) {
                val selected = !customMode && matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, preset.widthPt, preset.heightPt)
                val w = if (isPortrait) min(preset.widthPt, preset.heightPt) else max(preset.widthPt, preset.heightPt)
                val h = if (isPortrait) max(preset.widthPt, preset.heightPt) else min(preset.widthPt, preset.heightPt)
                StudioPill(label = preset.name, selected = selected, dashed = false) {
                    customMode = false
                    onChange(settings.copy(defaultPageWidthPt = w, defaultPageHeightPt = h))
                }
            }
            StudioPill(label = "Custom…", selected = customMode, dashed = true) { customMode = true }
        }
        SmoothExpandVisibility(visible = customMode) {
            CustomFormatInputs(settings, onChange, Modifier.padding(top = 12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomFormatInputs(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unit = settings.pageSizeUnit
    var widthText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(settings.defaultPageWidthPt))) }
    var heightText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(settings.defaultPageHeightPt))) }
    var widthFocused by remember { mutableStateOf(false) }
    var heightFocused by remember { mutableStateOf(false) }
    LaunchedEffect(settings.defaultPageWidthPt, settings.defaultPageHeightPt, unit, widthFocused, heightFocused) {
        if (!widthFocused) {
            val pw = widthText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
            if (pw == null || abs(pw - settings.defaultPageWidthPt) > 0.5) widthText = fmtDim(unit.fromPt(settings.defaultPageWidthPt))
        }
        if (!heightFocused) {
            val ph = heightText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
            if (ph == null || abs(ph - settings.defaultPageHeightPt) > 0.5) heightText = fmtDim(unit.fromPt(settings.defaultPageHeightPt))
        }
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UnderlineNumericField("Width", widthText, null, { entered ->
            widthText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onChange(settings.copy(defaultPageWidthPt = unit.toPt(v).coerceIn(72.0, 14400.0)))
            }
        }, Modifier.align(Alignment.CenterVertically), onFocusChanged = { widthFocused = it })
        IconButton(
            onClick = { onChange(settings.copy(defaultPageWidthPt = settings.defaultPageHeightPt, defaultPageHeightPt = settings.defaultPageWidthPt)) },
            modifier = Modifier.align(Alignment.CenterVertically).size(44.dp),
        ) {
            Icon(ChromeGlyph.SWAP_HORIZ.imageVector(), contentDescription = "Swap width and height", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        UnderlineNumericField("Height", heightText, unit.label, { entered ->
            heightText = entered
            entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                onChange(settings.copy(defaultPageHeightPt = unit.toPt(v).coerceIn(72.0, 14400.0)))
            }
        }, Modifier.align(Alignment.CenterVertically), onFocusChanged = { heightFocused = it })
    }
}

@Composable
internal fun PaperPatternRow(
    selectedStyle: String?,
    tint: PageTint,
    enabled: Boolean,
    tabletColumns: Int = 6,
    onSelect: (String) -> Unit,
) {
    val dark = chromeIsDark()
    SettingsAdaptiveGrid(
        itemCount = BACKGROUND_STYLES.size,
        tabletColumns = tabletColumns,
        phoneColumns = 3,
        horizontalSpacing = 10.dp,
        verticalSpacing = 10.dp,
        modifier = Modifier.selectableGroup(),
    ) { idx ->
        val (styleValue, label) = BACKGROUND_STYLES[idx]
        val selected = enabled && selectedStyle == styleValue
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(SettingsActionShape)
                .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, SettingsActionShape) else Modifier)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) { onSelect(styleValue) }
                .padding(SettingsCellAir),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(SettingsActionShape)
                    .background(Color(tint.argb).copy(alpha = if (enabled) 1f else 0.45f))
                    .border(1.dp, ModernTheme.hairlineBorder(dark), SettingsActionShape),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRulingPattern(styleValue, Color(tint.lineArgb).copy(alpha = if (enabled) 1f else 0.45f), 4.0, size.width, size.height)
                }
            }
            Text(
                if (styleValue == "isograph") "Isometric" else label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PaperPatternControl(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTint = pageTintForColor(settings.defaultPageColor)
    Column(modifier = modifier) {
        Text("Paper", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        PaperPatternRow(selectedStyle = settings.defaultPageStyle, tint = activeTint, enabled = true) { style ->
            onChange(settings.copy(defaultPageStyle = style))
        }
        Spacer(Modifier.height(14.dp))
        RuleSpacingChips(
            rulingMm = settings.defaultPageRulingMm,
            enabled = settings.defaultPageStyle != "plain",
            onChange = { mm -> onChange(settings.copy(defaultPageRulingMm = mm)) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RuleSpacingChips(
    rulingMm: Double,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onChange: (Double) -> Unit,
) {
    val isPreset = PAGE_RULING_SPACINGS_MM.any { abs(rulingMm - it) < 0.05 }
    var customMode by remember { mutableStateOf(!isPreset) }
    var customText by remember { mutableStateOf(formatStepMm(rulingMm)) }
    LaunchedEffect(rulingMm) {
        if (PAGE_RULING_SPACINGS_MM.any { abs(rulingMm - it) < 0.05 }) customMode = false
        customText = formatStepMm(rulingMm)
    }
    Column(modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.42f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Rule spacing", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${formatStepMm(rulingMm)} mm",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (mm in PAGE_RULING_SPACINGS_MM) {
                val selected = !customMode && abs(rulingMm - mm) < 0.05
                StudioPill(label = "${mm.toInt()} mm", selected = selected, dashed = false, enabled = enabled) {
                    customMode = false
                    onChange(mm)
                }
            }
            StudioPill(label = "Custom…", selected = customMode, dashed = true, enabled = enabled) { customMode = true }
        }
        SmoothExpandVisibility(visible = enabled && customMode) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                UnderlineNumericField("Spacing", customText, "mm", { typed ->
                    customText = typed.filter { it.isDigit() || it == '.' || it == ',' }.take(5)
                    customText.replace(',', '.').toDoubleOrNull()?.let { mm ->
                        onChange(PageSetupSpecs.sanitizeRulingMm(mm))
                    }
                })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickResizeControl(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var customStepMode by remember { mutableStateOf(QUICK_RESIZE_STEPS_MM.none { abs(settings.pageSizeStepMm - it) < 0.05 }) }
    var stepText by remember { mutableStateOf(formatStepMm(settings.pageSizeStepMm)) }
    LaunchedEffect(settings.pageSizeStepMm) {
        if (QUICK_RESIZE_STEPS_MM.any { abs(settings.pageSizeStepMm - it) < 0.05 }) customStepMode = false
        stepText = formatStepMm(settings.pageSizeStepMm)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Quick resize step",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                for (mm in QUICK_RESIZE_STEPS_MM) {
                    val selected = !customStepMode && abs(settings.pageSizeStepMm - mm) < 0.05
                    StudioPill(label = "${mm.toInt()} mm", selected = selected, dashed = false) {
                        customStepMode = false
                        onChange(settings.copy(pageSizeStepMm = mm))
                    }
                }
                StudioPill(label = "Custom…", selected = customStepMode, dashed = true) { customStepMode = true }
            }
        }
        SmoothExpandVisibility(visible = customStepMode) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                UnderlineNumericField("Step", stepText, "mm", { typed ->
                    stepText = typed.filter { it.isDigit() || it == '.' || it == ',' }.take(6)
                    stepText.replace(',', '.').toDoubleOrNull()?.let { mm ->
                        onChange(settings.copy(pageSizeStepMm = PageSizeStep.clampMm(mm)))
                    }
                })
            }
        }
    }
}

@Composable
internal fun StudioPill(
    label: String,
    selected: Boolean,
    dashed: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val dark = chromeIsDark()
    val border = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val bg = when {
        selected && dashed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        selected -> MaterialTheme.colorScheme.primary
        dashed -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val textColor = when {
        selected && dashed -> MaterialTheme.colorScheme.primary
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .then(
                if (dashed) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = border,
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                            style = Stroke(width = (if (selected) 1.5.dp else 1.1.dp).toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)),
                        )
                    }
                } else {
                    Modifier.border(1.dp, border, CircleShape)
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontStyle = if (dashed) FontStyle.Italic else FontStyle.Normal,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = textColor,
        )
    }
}

@Composable
internal fun UnderlineNumericField(
    prefix: String,
    value: String,
    suffix: String?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lineColor = if (focused) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(chromeIsDark())
    Column(modifier = modifier.width(if (suffix != null) 128.dp else 104.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 3.dp),
        ) {
            Text(prefix, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus(); keyboard?.hide() }),
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused; onFocusChanged(it.isFocused) },
            )
            if (suffix != null) Text(suffix, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(thickness = if (focused) 1.5.dp else 1.dp, color = lineColor)
    }
}

private fun formatStepMm(mm: Double): String =
    if (mm == mm.toLong().toDouble()) mm.toLong().toString() else mm.toString()
