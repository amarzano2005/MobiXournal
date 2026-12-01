package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.render.PageSizeStep
import com.mobixournal.render.PageSizeUnit
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Live sheet summary + orientation and unit segmented controls at the top of the Page card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DefaultSheetHero(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val isPortrait = settings.defaultPageWidthPt <= settings.defaultPageHeightPt
    val tint = pageTintForColor(settings.defaultPageColor)
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LiveSheetPreviewCanvas(
                widthPt = settings.defaultPageWidthPt,
                heightPt = settings.defaultPageHeightPt,
                style = settings.defaultPageStyle,
                rulingMm = settings.defaultPageRulingMm,
                tint = tint,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Default sheet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Text(
                    formatPageDimensionSummary(settings.defaultPageWidthPt, settings.defaultPageHeightPt, settings.pageSizeUnit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatPageBackgroundSummary(settings.defaultPageStyle, settings.defaultPageRulingMm, settings.defaultPageColor),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.align(Alignment.CenterVertically),
        ) {
            SegmentedPillGroup(
                options = listOf(true to "Portrait", false to "Landscape"),
                selected = isPortrait,
                onSelect = { wantPortrait ->
                    if (wantPortrait != isPortrait) {
                        onChange(settings.copy(defaultPageWidthPt = settings.defaultPageHeightPt, defaultPageHeightPt = settings.defaultPageWidthPt))
                    }
                },
            )
            SegmentedPillGroup(
                options = PageSizeUnit.entries.map { it to it.label },
                selected = settings.pageSizeUnit,
                onSelect = { unit -> onChange(settings.copy(pageSizeUnit = unit)) },
            )
        }
    }
}

@Composable
private fun <T> SegmentedPillGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val dark = chromeIsDark()
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, ModernTheme.hairlineBorder(dark), RoundedCornerShape(10.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((value, label) in options) {
            val active = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable(role = Role.Button) { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LiveSheetPreviewCanvas(
    widthPt: Double,
    heightPt: Double,
    style: String,
    rulingMm: Double,
    tint: PageTint,
) {
    val border = ModernTheme.hairlineBorder(chromeIsDark())
    Canvas(Modifier.size(56.dp)) {
        val ratio = (widthPt / heightPt).toFloat().coerceIn(0.45f, 2.2f)
        val maxSide = size.minDimension - 6.dp.toPx()
        val pw = if (ratio >= 1f) maxSide else maxSide * ratio
        val ph = if (ratio >= 1f) maxSide / ratio else maxSide
        val left = (size.width - pw) / 2f
        val top = (size.height - ph) / 2f
        val radius = 4.dp.toPx()
        val rectPath = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + pw, top + ph, CornerRadius(radius, radius)))
        }
        drawRoundRect(Color(tint.argb), Offset(left, top), Size(pw, ph), CornerRadius(radius, radius))
        clipPath(rectPath) {
            drawRulingPattern(style, Color(tint.lineArgb), rulingMm, left, top, pw, ph)
        }
        drawRoundRect(border, Offset(left, top), Size(pw, ph), CornerRadius(radius, radius), style = Stroke(1.2.dp.toPx()))
    }
}

/** Paper size schematic tile picker with proportional silhouettes and a visually distinct Custom tile. */
@Composable
internal fun PaperSizePicker(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val isPortrait = settings.defaultPageWidthPt <= settings.defaultPageHeightPt
    var customMode by remember {
        mutableStateOf(PAGE_PRESETS.none { matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, it.widthPt, it.heightPt) })
    }
    LaunchedEffect(settings.defaultPageWidthPt, settings.defaultPageHeightPt) {
        if (PAGE_PRESETS.any { matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, it.widthPt, it.heightPt) }) {
            customMode = false
        }
    }
    Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ControlHeader("Paper size", "Dimensions for new documents and newly added pages.")
        SettingsAdaptiveGrid(
            itemCount = PAGE_PRESETS.size + 1,
            tabletColumns = 5,
            phoneColumns = 3,
            horizontalSpacing = 8.dp,
            verticalSpacing = 8.dp,
        ) { idx ->
            if (idx < PAGE_PRESETS.size) {
                val preset = PAGE_PRESETS[idx]
                val selected = !customMode && matchesPageSize(settings.defaultPageWidthPt, settings.defaultPageHeightPt, preset.widthPt, preset.heightPt)
                val targetW = if (isPortrait) min(preset.widthPt, preset.heightPt) else max(preset.widthPt, preset.heightPt)
                val targetH = if (isPortrait) max(preset.widthPt, preset.heightPt) else min(preset.widthPt, preset.heightPt)
                SettingsSchematicTile(
                    selected = selected,
                    onClick = {
                        customMode = false
                        onChange(settings.copy(defaultPageWidthPt = targetW, defaultPageHeightPt = targetH))
                    },
                ) {
                    PresetSilhouette(ratio = (targetW / targetH).toFloat(), selected = selected, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text(
                        preset.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Text(
                        "${settings.pageSizeUnit.print(targetW)}×${settings.pageSizeUnit.print(targetH)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            } else {
                CustomSizeTile(selected = customMode, onClick = { customMode = true })
            }
        }
        AnimatedVisibility(visible = customMode) {
            CustomDimensionsDrawer(settings = settings, onChange = onChange)
        }
    }
}

@Composable
private fun PresetSilhouette(ratio: Float, selected: Boolean, modifier: Modifier = Modifier) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.size(26.dp)) {
        val maxSide = size.minDimension - 4.dp.toPx()
        val w = if (ratio >= 1f) maxSide else maxSide * ratio
        val h = if (ratio >= 1f) maxSide / ratio else maxSide
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        val cr = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
        if (selected) drawRoundRect(color.copy(alpha = 0.16f), Offset(left, top), Size(w, h), cr)
        drawRoundRect(color, Offset(left, top), Size(w, h), cr, style = Stroke(1.5.dp.toPx()))
    }
}

/** Visually distinct dashed tile with dimension-arrow glyph for Custom paper dimensions. */
@Composable
private fun CustomSizeTile(selected: Boolean, onClick: () -> Unit) {
    val dark = chromeIsDark()
    val border = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val bg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f).compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    } else Color.Transparent
    val ink = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(bg)
            .drawBehind {
                val stroke = Stroke(
                    width = (if (selected) 1.6.dp else 1.2.dp).toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                )
                val r = 12.dp.toPx()
                drawRoundRect(border, cornerRadius = CornerRadius(r, r), style = stroke)
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(26.dp)) {
            val w = 15.dp.toPx()
            val h = 13.dp.toPx()
            val dash = Stroke(1.3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f))
            drawRoundRect(ink, Offset(2.dp.toPx(), 2.dp.toPx()), Size(w, h), CornerRadius(2.dp.toPx(), 2.dp.toPx()), style = dash)
            val yLine = 20.dp.toPx()
            drawLine(ink, Offset(2.dp.toPx(), yLine), Offset(17.dp.toPx(), yLine), 1.3.dp.toPx(), cap = StrokeCap.Round)
            val xLine = 22.dp.toPx()
            drawLine(ink, Offset(xLine, 3.dp.toPx()), Offset(xLine, 16.dp.toPx()), 1.3.dp.toPx(), cap = StrokeCap.Round)
        }
        Text("Custom…", style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, color = ink, maxLines = 1)
        Text("W × H", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomDimensionsDrawer(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val unit = settings.pageSizeUnit
    var widthText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(settings.defaultPageWidthPt))) }
    var heightText by remember(unit) { mutableStateOf(fmtDim(unit.fromPt(settings.defaultPageHeightPt))) }
    LaunchedEffect(settings.defaultPageWidthPt, settings.defaultPageHeightPt, unit) {
        val parsedW = widthText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
        val parsedH = heightText.replace(',', '.').toDoubleOrNull()?.let { unit.toPt(it) }
        if (parsedW == null || abs(parsedW - settings.defaultPageWidthPt) > 0.5) {
            widthText = fmtDim(unit.fromPt(settings.defaultPageWidthPt))
        }
        if (parsedH == null || abs(parsedH - settings.defaultPageHeightPt) > 0.5) {
            heightText = fmtDim(unit.fromPt(settings.defaultPageHeightPt))
        }
    }
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SettingsCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = widthText,
            onValueChange = { entered ->
                widthText = entered
                entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                    onChange(settings.copy(defaultPageWidthPt = unit.toPt(v).coerceIn(72.0, 14400.0)))
                }
            },
            label = { Text("Width (${unit.label})") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(124.dp),
        )
        IconButton(
            onClick = {
                onChange(settings.copy(defaultPageWidthPt = settings.defaultPageHeightPt, defaultPageHeightPt = settings.defaultPageWidthPt))
            },
            modifier = Modifier.align(Alignment.CenterVertically).size(36.dp),
        ) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap width and height")
        }
        OutlinedTextField(
            value = heightText,
            onValueChange = { entered ->
                heightText = entered
                entered.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }?.let { v ->
                    onChange(settings.copy(defaultPageHeightPt = unit.toPt(v).coerceIn(72.0, 14400.0)))
                }
            },
            label = { Text("Height (${unit.label})") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(124.dp),
        )
    }
}

/** Default page background picker: ruling style tiles, spacing chips, and paper tint swatches. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DefaultBackgroundPicker(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val activeTint = pageTintForColor(settings.defaultPageColor)
    Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ControlHeader("Default page background", "Paper ruling, spacing, and sheet tint for new documents.")
        SettingsAdaptiveGrid(
            itemCount = BACKGROUND_STYLES.size,
            tabletColumns = 6,
            phoneColumns = 3,
            horizontalSpacing = 8.dp,
            verticalSpacing = 8.dp,
        ) { idx ->
            val (styleValue, label) = BACKGROUND_STYLES[idx]
            val selected = settings.defaultPageStyle == styleValue
            SettingsSchematicTile(
                selected = selected,
                onClick = { onChange(settings.copy(defaultPageStyle = styleValue)) },
            ) {
                PaperStyleTilePreview(style = styleValue, tint = activeTint, selected = selected, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
        AnimatedVisibility(visible = settings.defaultPageStyle != "plain") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Rule spacing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (mm in PAGE_RULING_SPACINGS_MM) {
                        val selected = abs(settings.defaultPageRulingMm - mm) < 0.05
                        OptionPill(label = "${mm.toInt()} mm", selected = selected, dashed = false) {
                            onChange(settings.copy(defaultPageRulingMm = mm))
                        }
                    }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Paper tint", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tint in DEFAULT_PAGE_TINTS) {
                    val selected = settings.defaultPageColor == tint.argb
                    TintSwatchPill(tint = tint, selected = selected) {
                        onChange(settings.copy(defaultPageColor = tint.argb))
                    }
                }
            }
        }
    }
}

@Composable
private fun PaperStyleTilePreview(style: String, tint: PageTint, selected: Boolean, modifier: Modifier = Modifier) {
    val border = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(chromeIsDark())
    Canvas(modifier.size(width = 36.dp, height = 28.dp)) {
        val r = 3.dp.toPx()
        val rectPath = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
        }
        drawRoundRect(Color(tint.argb), cornerRadius = CornerRadius(r, r))
        clipPath(rectPath) {
            drawRulingPattern(style, Color(tint.lineArgb), 5.0, 0f, 0f, size.width, size.height)
        }
        drawRoundRect(border, cornerRadius = CornerRadius(r, r), style = Stroke(1.2.dp.toPx()))
    }
}

private fun DrawScope.drawRulingPattern(
    style: String,
    lineColor: Color,
    rulingMm: Double,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
) {
    val step = (rulingMm.toFloat() * 1.4f).coerceIn(4f, 12f).dp.toPx()
    when (style) {
        "lined", "ruled" -> {
            var y = top + step
            while (y < top + height - 1f) {
                drawLine(lineColor, Offset(left + 1f, y), Offset(left + width - 1f, y), 0.9.dp.toPx())
                y += step
            }
            if (style == "ruled") {
                val marginX = left + width * 0.24f
                drawLine(Color(DEFAULT_RULED_MARGIN_ARGB).copy(alpha = 0.7f), Offset(marginX, top), Offset(marginX, top + height), 0.9.dp.toPx())
            }
        }
        "graph" -> {
            var y = top + step
            while (y < top + height) {
                drawLine(lineColor, Offset(left, y), Offset(left + width, y), 0.75.dp.toPx())
                y += step
            }
            var x = left + step
            while (x < left + width) {
                drawLine(lineColor, Offset(x, top), Offset(x, top + height), 0.75.dp.toPx())
                x += step
            }
        }
        "dotted" -> {
            var y = top + step
            while (y < top + height - 1f) {
                var x = left + step
                while (x < left + width - 1f) {
                    drawCircle(lineColor, radius = 0.85.dp.toPx(), center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        "isograph" -> {
            val d = step * 1.3f
            var i = -height
            while (i < width + height) {
                drawLine(lineColor, Offset(left + i, top), Offset(left + i + height * 0.58f, top + height), 0.7.dp.toPx())
                drawLine(lineColor, Offset(left + i, top), Offset(left + i - height * 0.58f, top + height), 0.7.dp.toPx())
                i += d
            }
        }
    }
}

@Composable
private fun TintSwatchPill(tint: PageTint, selected: Boolean, onClick: () -> Unit) {
    val dark = chromeIsDark()
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val bgColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(Color(tint.argb))
                    .border(1.dp, ModernTheme.hairlineBorder(dark), CircleShape),
            )
            Text(
                tint.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Quick resize step preset chips plus a visually distinct dashed Custom… chip. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickResizeStepPicker(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    var customStepMode by remember {
        mutableStateOf(QUICK_RESIZE_STEPS_MM.none { abs(settings.pageSizeStepMm - it) < 0.05 })
    }
    var stepText by remember { mutableStateOf(formatStepMm(settings.pageSizeStepMm)) }
    LaunchedEffect(settings.pageSizeStepMm) {
        if (QUICK_RESIZE_STEPS_MM.any { abs(settings.pageSizeStepMm - it) < 0.05 }) {
            customStepMode = false
        }
        stepText = formatStepMm(settings.pageSizeStepMm)
    }
    Column(modifier = Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ControlHeader(
                "Quick resize step",
                "Increment used by + / − buttons in the Pages menu.",
                modifier = Modifier.padding(end = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                for (mm in QUICK_RESIZE_STEPS_MM) {
                    val selected = !customStepMode && abs(settings.pageSizeStepMm - mm) < 0.05
                    OptionPill(label = "${mm.toInt()} mm", selected = selected, dashed = false) {
                        customStepMode = false
                        onChange(settings.copy(pageSizeStepMm = mm))
                    }
                }
                OptionPill(label = "Custom…", selected = customStepMode, dashed = true) {
                    customStepMode = true
                }
            }
        }
        AnimatedVisibility(visible = customStepMode) {
            OutlinedTextField(
                value = stepText,
                onValueChange = { typed ->
                    stepText = typed.filter { it.isDigit() || it == '.' }.take(6)
                    stepText.toDoubleOrNull()?.let { mm ->
                        onChange(settings.copy(pageSizeStepMm = PageSizeStep.clampMm(mm)))
                    }
                },
                label = { Text("Step (mm)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(140.dp),
            )
        }
    }
}

@Composable
private fun OptionPill(label: String, selected: Boolean, dashed: Boolean, onClick: () -> Unit) {
    val dark = chromeIsDark()
    val border = if (selected) MaterialTheme.colorScheme.primary else ModernTheme.hairlineBorder(dark)
    val bg = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (dashed && !selected) Color.Transparent else bg)
            .then(
                if (dashed) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = border,
                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                            style = Stroke(width = (if (selected) 1.5.dp else 1.1.dp).toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)),
                        )
                    }
                } else {
                    Modifier.border(if (selected) 1.5.dp else 1.dp, border, shape)
                },
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatStepMm(mm: Double): String =
    if (mm == mm.toLong().toDouble()) mm.toLong().toString() else mm.toString()
