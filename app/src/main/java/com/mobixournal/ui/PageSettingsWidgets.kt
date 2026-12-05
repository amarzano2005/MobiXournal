package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.unit.dp
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun smoothReveal(): EnterTransition = expandVertically(tween(200)) + fadeIn(tween(180))

internal fun smoothHide(): ExitTransition = shrinkVertically(tween(180)) + fadeOut(tween(140))

/**
 * Open, borderless Sheet Studio: a floating live sheet preview alongside direct format,
 * paper pattern, ruling spacing, and quick-resize controls without nested sub-cards.
 */
@Composable
internal fun PageSheetStudio(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    canReset: Boolean = false,
    onReset: () -> Unit = {},
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        if (maxWidth >= 520.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                OpenSheetStage(settings, onChange, Modifier.width(184.dp))
                OpenSheetControls(settings, onChange, canReset, onReset, Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                OpenSheetStage(settings, onChange, Modifier.fillMaxWidth())
                Spacer(Modifier.height(18.dp))
                OpenSheetControls(settings, onChange, canReset, onReset, Modifier.fillMaxWidth())
            }
        }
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
        ) {
            onChange(settings.copy(defaultPageWidthPt = settings.defaultPageHeightPt, defaultPageHeightPt = settings.defaultPageWidthPt))
        }
        Spacer(Modifier.height(10.dp))
        StageDimensionsRow(settings.defaultPageWidthPt, settings.defaultPageHeightPt, unit, dark) { nextUnit ->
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
    boxSize: androidx.compose.ui.unit.Dp = 168.dp,
    maxSheetSide: androidx.compose.ui.unit.Dp = 148.dp,
    onRotate: () -> Unit,
) {
    val tint = pageTintForColor(colorArgb)
    val ratio = (widthPt / heightPt).toFloat().coerceIn(0.45f, 2.2f)
    val targetW = if (ratio >= 1f) maxSheetSide else (maxSheetSide * ratio).coerceAtLeast(64.dp)
    val targetH = if (ratio >= 1f) (maxSheetSide / ratio).coerceAtLeast(64.dp) else maxSheetSide
    val animW by animateDpAsState(targetW, tween(200), label = "sheetWidth")
    val animH by animateDpAsState(targetH, tween(200), label = "sheetHeight")
    Box(modifier = Modifier.size(boxSize), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (style != null) Color(tint.argb) else MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
            modifier = Modifier.size(animW, animH),
        ) {
            if (style != null) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRulingPattern(style, Color(tint.lineArgb), rulingMm, size.width, size.height)
                }
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 2.dp,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
            modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRotate),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Rotate orientation", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun StageDimensionsRow(
    widthPt: Double,
    heightPt: Double,
    unit: PageSizeUnit,
    dark: Boolean,
    onUnit: (PageSizeUnit) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "${unit.print(widthPt)} × ${unit.print(heightPt)}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val units = PageSizeUnit.entries
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, ModernTheme.hairlineBorder(dark)),
            modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) {
                onUnit(units[(units.indexOf(unit) + 1) % units.size])
            },
        ) {
            Text(unit.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
        }
    }
}

@Composable
internal fun StageTintDots(selectedColor: Int, dark: Boolean, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (t in DEFAULT_PAGE_TINTS) {
            val active = selectedColor == t.argb
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Paper tint ${t.label}" }
                    .clickable(role = Role.Button) { onSelect(t.argb) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (active) 24.dp else 22.dp)
                        .clip(CircleShape)
                        .background(Color(t.argb))
                        .border(if (active) 2.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark), CircleShape),
                )
            }
        }
    }
}

@Composable
private fun OpenSheetControls(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    canReset: Boolean,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        FormatControl(settings, onChange, canReset, onReset)
        PaperPatternControl(settings, onChange, Modifier.padding(top = 18.dp))
        QuickResizeControl(settings, onChange, Modifier.padding(top = 18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatControl(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    canReset: Boolean,
    onReset: () -> Unit,
) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Format", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Reset",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (canReset) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = canReset, role = Role.Button, onClick = onReset)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (preset in PAGE_PRESETS) {
                val selected = !customMode && matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, preset.widthPt, preset.heightPt)
                val w = if (isPortrait) min(preset.widthPt, preset.heightPt) else max(preset.widthPt, preset.heightPt)
                val h = if (isPortrait) max(preset.widthPt, preset.heightPt) else min(preset.widthPt, preset.heightPt)
                StudioPill(label = preset.name, selected = selected, dashed = false) {
                    customMode = false
                    onChange(settings.copy(defaultPageWidthPt = w, defaultPageHeightPt = h))
                }
            }
            StudioPill(label = "Custom…", selected = customMode, dashed = true) {
                customMode = true
            }
        }
        AnimatedVisibility(visible = customMode, enter = smoothReveal(), exit = smoothHide()) {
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
        UnderlineNumericField(
            prefix = "W",
            value = widthText,
            suffix = null,
            onFocusChanged = { widthFocused = it },
            onValueChange = { entered ->
                widthText = entered
                entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                    onChange(settings.copy(defaultPageWidthPt = unit.toPt(v).coerceIn(72.0, 14400.0)))
                }
            },
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        IconButton(
            onClick = {
                onChange(settings.copy(defaultPageWidthPt = settings.defaultPageHeightPt, defaultPageHeightPt = settings.defaultPageWidthPt))
            },
            modifier = Modifier.align(Alignment.CenterVertically).size(40.dp),
        ) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap width and height", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        UnderlineNumericField(
            prefix = "H",
            value = heightText,
            suffix = unit.label,
            onFocusChanged = { heightFocused = it },
            onValueChange = { entered ->
                heightText = entered
                entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                    onChange(settings.copy(defaultPageHeightPt = unit.toPt(v).coerceIn(72.0, 14400.0)))
                }
            },
            modifier = Modifier.align(Alignment.CenterVertically),
        )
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
                if (styleValue == "isograph") "Iso" else label,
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
        AnimatedVisibility(visible = settings.defaultPageStyle != "plain", enter = smoothReveal(), exit = smoothHide()) {
            RuleSpacingSlider(settings.defaultPageRulingMm, Modifier.padding(top = 14.dp)) { mm ->
                onChange(settings.copy(defaultPageRulingMm = mm))
            }
        }
    }
}

@Composable
internal fun RuleSpacingSlider(
    rulingMm: Double,
    modifier: Modifier = Modifier,
    onChange: (Double) -> Unit,
) {
    val activeIdx = PAGE_RULING_SPACINGS_MM.indices.minByOrNull { abs(PAGE_RULING_SPACINGS_MM[it] - rulingMm) } ?: 2
    val spacingLabel = "${PAGE_RULING_SPACINGS_MM[activeIdx].toInt()} mm"
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Rule spacing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(spacingLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = activeIdx.toFloat(),
            onValueChange = { raw ->
                val snapped = raw.roundToInt().coerceIn(0, PAGE_RULING_SPACINGS_MM.lastIndex)
                val target = PAGE_RULING_SPACINGS_MM[snapped]
                if (abs(rulingMm - target) > 0.05) onChange(target)
            },
            valueRange = 0f..PAGE_RULING_SPACINGS_MM.lastIndex.toFloat(),
            steps = PAGE_RULING_SPACINGS_MM.size - 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PAGE_RULING_SPACINGS_MM.forEachIndexed { index, mm ->
                Text(
                    if (index == PAGE_RULING_SPACINGS_MM.lastIndex) "${mm.toInt()} mm" else "${mm.toInt()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                StudioPill(label = "Custom…", selected = customStepMode, dashed = true) {
                    customStepMode = true
                }
            }
        }
        AnimatedVisibility(visible = customStepMode, enter = smoothReveal(), exit = smoothHide()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                UnderlineNumericField(
                    prefix = "Step",
                    value = stepText,
                    suffix = "mm",
                    onValueChange = { typed ->
                        stepText = typed.filter { it.isDigit() || it == '.' }.take(6)
                        stepText.toDoubleOrNull()?.let { mm ->
                            onChange(settings.copy(pageSizeStepMm = PageSizeStep.clampMm(mm)))
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun StudioPill(label: String, selected: Boolean, dashed: Boolean, onClick: () -> Unit) {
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
                } else Modifier,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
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
    val lineColor = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(modifier = modifier.width(if (suffix != null) 112.dp else 86.dp)) {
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
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                ),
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

internal fun DrawScope.drawRulingPattern(
    style: String,
    lineColor: Color,
    rulingMm: Double,
    width: Float,
    height: Float,
) {
    val step = (rulingMm.toFloat() * 1.6f).coerceIn(5f, 16f).dp.toPx()
    when (style) {
        "lined", "ruled" -> {
            var y = step
            while (y < height - 2f) {
                drawLine(lineColor, Offset(2f, y), Offset(width - 2f, y), 0.9.dp.toPx())
                y += step
            }
            if (style == "ruled") {
                val marginX = width * 0.22f
                drawLine(Color(DEFAULT_RULED_MARGIN_ARGB).copy(alpha = 0.7f), Offset(marginX, 0f), Offset(marginX, height), 0.9.dp.toPx())
            }
        }
        "graph" -> {
            var y = step
            while (y < height) {
                drawLine(lineColor, Offset(0f, y), Offset(width, y), 0.75.dp.toPx())
                y += step
            }
            var x = step
            while (x < width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, height), 0.75.dp.toPx())
                x += step
            }
        }
        "dotted" -> {
            var y = step
            while (y < height - 2f) {
                var x = step
                while (x < width - 2f) {
                    drawCircle(lineColor, radius = 0.9.dp.toPx(), center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        "isograph" -> {
            val d = step * 1.3f
            var i = -height
            while (i < width + height) {
                drawLine(lineColor, Offset(i, 0f), Offset(i + height * 0.58f, height), 0.7.dp.toPx())
                drawLine(lineColor, Offset(i, 0f), Offset(i - height * 0.58f, height), 0.7.dp.toPx())
                i += d
            }
        }
    }
}

private fun formatStepMm(mm: Double): String =
    if (mm == mm.toLong().toDouble()) mm.toLong().toString() else mm.toString()
