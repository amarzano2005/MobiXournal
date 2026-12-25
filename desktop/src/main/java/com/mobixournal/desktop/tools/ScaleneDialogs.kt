package com.mobixournal.desktop.tools

import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.TrapezoidKind
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dialog to customize the interior angles of a **scalene triangle**.
 * The user controls two angles and the third is computed automatically so the sum stays 180°.
 */
@Composable
internal fun ScaleneTriangleDialog(
    angleA: Double,
    angleB: Double,
    angleC: Double,
    onConfirm: (Double, Double, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val initA = angleA.roundToInt().toFloat().coerceIn(5f, 170f)
    val initB = angleB.roundToInt().toFloat().coerceIn(5f, (175f - initA).coerceAtLeast(5f))
    var a by remember(angleA, angleB, angleC) { mutableStateOf(initA) }
    var b by remember(angleA, angleB, angleC) { mutableStateOf(initB) }
    val c = (180 - a.roundToInt() - b.roundToInt()).toFloat()

    ScaleneDialogFrame(
        title = "Scalene triangle angles",
        subtitle = "Set two interior angles; the third angle (\u03B3) updates automatically so the sum stays 180\u00B0.",
        isValid = true,
        onDismiss = onDismiss,
        onSave = { onConfirm(a.toDouble(), b.toDouble(), c.toDouble()) },
    ) {
        TrianglePreviewCanvas(a, b, c)
        Spacer(Modifier.height(8.dp))
        DesktopGroupBox("Interior angles", itemSpacing = 6.dp) {
            ScaleneAngleSliderRow("Angle \u03B1", a, 5f..170f) { next ->
                a = next
                if (a + b > 175f) b = (175f - a).coerceAtLeast(5f)
            }
            ScaleneAngleSliderRow("Angle \u03B2", b, 5f..170f) { next ->
                b = next
                if (a + b > 175f) a = (175f - b).coerceAtLeast(5f)
            }
            TriangleGammaReadoutRow(c)
        }
        Spacer(Modifier.height(8.dp))
        DesktopGroupBox("Presets", itemSpacing = 6.dp) {
            TrianglePresetsRow(a, b) { pa, pb ->
                a = pa
                b = pb
            }
        }
    }
}

/**
 * Dialog to customize the two base angles of a **scalene trapezoid**.
 */
@Composable
internal fun ScaleneTrapezoidDialog(
    angleA: Double,
    angleB: Double,
    onConfirm: (Double, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var a by remember(angleA, angleB) { mutableStateOf(angleA.roundToInt().toFloat()) }
    var b by remember(angleA, angleB) { mutableStateOf(angleB.roundToInt().toFloat()) }
    val trapRange = ShapeBuilder.MIN_TRAPEZOID_ANGLE_DEG.toFloat()..ShapeBuilder.MAX_TRAPEZOID_ANGLE_DEG.toFloat()

    ScaleneDialogFrame(
        title = "Scalene trapezoid angles",
        subtitle = "Set the two angles the legs make with the longer base (left and right).",
        isValid = true,
        onDismiss = onDismiss,
        onSave = { onConfirm(a.toDouble(), b.toDouble()) },
    ) {
        TrapezoidPreviewCanvas(a.toDouble(), b.toDouble())
        Spacer(Modifier.height(8.dp))
        DesktopGroupBox("Base angles", itemSpacing = 6.dp) {
            ScaleneAngleSliderRow("Left angle (\u03B1)", a, trapRange) { a = it }
            ScaleneAngleSliderRow("Right angle (\u03B2)", b, trapRange) { b = it }
        }
        Spacer(Modifier.height(8.dp))
        DesktopGroupBox("Presets", itemSpacing = 6.dp) {
            TrapezoidPresetsRow(a, b) { pa, pb -> a = pa; b = pb }
        }
    }
}

@Composable
private fun ScaleneDialogFrame(
    title: String,
    subtitle: String,
    isValid: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    DesktopDialogFrame(
        title = title,
        width = DialogWidth.Standard,
        subtitle = subtitle,
        dismissOnOutside = true,
        onDismiss = onDismiss,
        footer = {
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onDismiss)
            DesktopButton(label = "Save", variant = DesktopButtonVariant.Primary, enabled = isValid, onClick = onSave)
        },
    ) {
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .padding(end = if (scroll.maxValue > 0) 10.dp else 0.dp),
                content = content,
            )
            if (scroll.maxValue > 0) {
                DesktopVerticalScrollbar(
                    scroll = scroll,
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun TrianglePreviewCanvas(a: Float, b: Float, c: Float) {
    val arcColor = DesktopTheme.inkMuted
    val labelColor = DesktopTheme.inkSecondary
    val strokeColor = DesktopTheme.accent
    val labelStyle = DesktopTheme.label
    val measurer = rememberTextMeasurer()
    PreviewBox {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val total = a + b + c
            if (total <= 0f) return@Canvas
            val radA = Math.toRadians(a * 180.0 / total)
            val radB = Math.toRadians(b * 180.0 / total)
            val radC = Math.PI - radA - radB
            val sideC = sin(radC)
            val sideB = sin(radB)
            val xs = doubleArrayOf(0.0, sideC, sideB * cos(radA))
            val ys = doubleArrayOf(0.0, 0.0, sideB * sin(radA))
            val minX = xs.min()
            val maxX = xs.max()
            val minY = ys.min()
            val maxY = ys.max()
            val triW = (maxX - minX).coerceAtLeast(0.001)
            val triH = (maxY - minY).coerceAtLeast(0.001)
            val scale = minOf((size.width * 0.72) / triW, (size.height * 0.72) / triH)
            val offsetX = (size.width - triW * scale) / 2.0 - minX * scale
            val offsetY = (size.height - triH * scale) / 2.0 + maxY * scale
            val pts = List(3) { i ->
                Offset((xs[i] * scale + offsetX).toFloat(), (offsetY - ys[i] * scale).toFloat())
            }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                close()
            }
            drawPath(path, color = strokeColor.copy(alpha = 0.14f))
            val maxArc = 14.dp.toPx()
            val arcStroke = 1.dp.toPx()
            val labels = listOf("\u03B1", "\u03B2", "\u03B3")
            for (i in 0..2) {
                val p1 = pts[(i + 1) % 3]
                val p2 = pts[(i + 2) % 3]
                val r = clampedArcRadius(pts[i], p1, p2, maxArc, 0.30f)
                drawVertexAngleArc(pts[i], p1, p2, r, arcColor, arcStroke)
                drawAngleLabel(measurer, labels[i], pts[i], p1, p2, r + 9.dp.toPx(), labelColor, labelStyle)
            }
            drawPath(path, color = strokeColor, style = Stroke(width = 1.75.dp.toPx()))
        }
    }
}

@Composable
private fun TrapezoidPreviewCanvas(a: Double, b: Double) {
    val arcColor = DesktopTheme.inkMuted
    val labelColor = DesktopTheme.inkSecondary
    val baselineColor = DesktopTheme.borderSubtle
    val strokeColor = DesktopTheme.accent
    val labelStyle = DesktopTheme.label
    val measurer = rememberTextMeasurer()
    PreviewBox {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pts = ShapeBuilder.trapezoidOutline(TrapezoidKind.SCALENE, 100.0, 100.0, a, b)
            if (pts.size < 4) return@Canvas
            val minX = pts.minOf { it.first }
            val maxX = pts.maxOf { it.first }
            val minY = pts.minOf { it.second }
            val maxY = pts.maxOf { it.second }
            val figW = (maxX - minX).coerceAtLeast(1e-6)
            val figH = (maxY - minY).coerceAtLeast(1e-6)
            val scale = minOf((size.width * 0.72) / figW, (size.height * 0.72) / figH)
            val offsetX = (size.width - figW * scale) / 2.0 - minX * scale
            val offsetY = (size.height - figH * scale) / 2.0 - minY * scale
            val sp = pts.map { Offset((it.first * scale + offsetX).toFloat(), (it.second * scale + offsetY).toFloat()) }
            val baseExt = 14.dp.toPx()
            drawLine(
                color = baselineColor,
                start = Offset((sp[0].x - baseExt).coerceAtLeast(4f), sp[0].y),
                end = Offset((sp[1].x + baseExt).coerceAtMost(size.width - 4f), sp[1].y),
                strokeWidth = 1.dp.toPx(),
            )
            val path = Path().apply {
                moveTo(sp[0].x, sp[0].y)
                for (i in 1 until sp.size) lineTo(sp[i].x, sp[i].y)
                close()
            }
            drawPath(path, color = strokeColor.copy(alpha = 0.14f))
            val maxArc = 15.dp.toPx()
            val arcStroke = 1.dp.toPx()
            val rLeft = clampedArcRadius(sp[0], sp[1], sp[3], maxArc, 0.34f)
            val rRight = clampedArcRadius(sp[1], sp[0], sp[2], maxArc, 0.34f)
            drawVertexAngleArc(sp[0], sp[1], sp[3], rLeft, arcColor, arcStroke)
            drawVertexAngleArc(sp[1], sp[0], sp[2], rRight, arcColor, arcStroke)
            drawAngleLabel(measurer, "\u03B1", sp[0], sp[1], sp[3], rLeft + 10.dp.toPx(), labelColor, labelStyle)
            drawAngleLabel(measurer, "\u03B2", sp[1], sp[0], sp[2], rRight + 10.dp.toPx(), labelColor, labelStyle)
            drawPath(path, color = strokeColor, style = Stroke(width = 1.75.dp.toPx()))
        }
    }
}

@Composable
private fun PreviewBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(100.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private fun clampedArcRadius(
    vertex: Offset,
    p1: Offset,
    p2: Offset,
    maxRadius: Float,
    edgeFraction: Float,
): Float {
    val d1 = hypot(p1.x - vertex.x, p1.y - vertex.y)
    val d2 = hypot(p2.x - vertex.x, p2.y - vertex.y)
    return minOf(maxRadius, minOf(d1, d2) * edgeFraction).coerceAtLeast(4f)
}

private fun DrawScope.drawVertexAngleArc(
    vertex: Offset,
    p1: Offset,
    p2: Offset,
    radius: Float,
    color: Color,
    strokeWidth: Float,
) {
    val a1 = Math.toDegrees(atan2((p1.y - vertex.y).toDouble(), (p1.x - vertex.x).toDouble())).toFloat()
    val a2 = Math.toDegrees(atan2((p2.y - vertex.y).toDouble(), (p2.x - vertex.x).toDouble())).toFloat()
    var sweep = a2 - a1
    while (sweep <= -180f) sweep += 360f
    while (sweep > 180f) sweep -= 360f
    drawArc(
        color = color,
        startAngle = a1,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(vertex.x - radius, vertex.y - radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(width = strokeWidth),
    )
}

private fun DrawScope.drawAngleLabel(
    measurer: TextMeasurer,
    text: String,
    vertex: Offset,
    p1: Offset,
    p2: Offset,
    distance: Float,
    color: Color,
    style: TextStyle,
) {
    val a1 = Math.toDegrees(atan2((p1.y - vertex.y).toDouble(), (p1.x - vertex.x).toDouble()))
    val a2 = Math.toDegrees(atan2((p2.y - vertex.y).toDouble(), (p2.x - vertex.x).toDouble()))
    var sweep = a2 - a1
    while (sweep <= -180.0) sweep += 360.0
    while (sweep > 180.0) sweep -= 360.0
    val midRad = Math.toRadians(a1 + sweep / 2.0)
    val measured = measurer.measure(text, style)
    val cx = vertex.x + (cos(midRad) * distance).toFloat()
    val cy = vertex.y + (sin(midRad) * distance).toFloat()
    val x = (cx - measured.size.width / 2f).coerceIn(2f, (size.width - measured.size.width - 2f).coerceAtLeast(2f))
    val y = (cy - measured.size.height / 2f).coerceIn(2f, (size.height - measured.size.height - 2f).coerceAtLeast(2f))
    drawText(measured, color = color, topLeft = Offset(x, y))
}

@Composable
private fun TriangleGammaReadoutRow(c: Float) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(30.dp),
    ) {
        Text("Angle \u03B3", color = DesktopTheme.inkSecondary, style = DesktopTheme.body, modifier = Modifier.width(104.dp))
        Text(
            text = "180\u00B0 \u2212 \u03B1 \u2212 \u03B2 (auto)",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .width(74.dp)
                .height(26.dp)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.panelField, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = "${c.roundToInt()}\u00B0",
                color = DesktopTheme.ink,
                style = DesktopTheme.numeric,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TrianglePresetsRow(a: Float, b: Float, onPick: (Float, Float) -> Unit) {
    val presets = listOf(
        Triple(30f, 60f, 90f),
        Triple(45f, 60f, 75f),
        Triple(35f, 55f, 90f),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        for ((pa, pb, pc) in presets) {
            val active = a.roundToInt() == pa.roundToInt() && b.roundToInt() == pb.roundToInt()
            DesktopButton(
                label = "${pa.roundToInt()}\u00B0 / ${pb.roundToInt()}\u00B0 / ${pc.roundToInt()}\u00B0",
                variant = DesktopButtonVariant.Secondary,
                picked = active,
                minHeight = 26.dp,
                style = DesktopTheme.numeric,
                modifier = Modifier.weight(1f),
                onClick = { onPick(pa, pb) },
            )
        }
    }
}

@Composable
private fun TrapezoidPresetsRow(a: Float, b: Float, onPick: (Float, Float) -> Unit) {
    val presets = listOf(75f to 60f, 60f to 60f, 120f to 60f)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        for ((pa, pb) in presets) {
            val active = a.roundToInt() == pa.roundToInt() && b.roundToInt() == pb.roundToInt()
            DesktopButton(
                label = "${pa.roundToInt()}\u00B0 / ${pb.roundToInt()}\u00B0",
                variant = DesktopButtonVariant.Secondary,
                picked = active,
                minHeight = 26.dp,
                style = DesktopTheme.numeric,
                modifier = Modifier.weight(1f),
                onClick = { onPick(pa, pb) },
            )
        }
    }
}

@Composable
private fun ScaleneAngleSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float> = 5f..170f,
    onValueChange: (Float) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(30.dp),
    ) {
        Text(label, color = DesktopTheme.ink, style = DesktopTheme.body, modifier = Modifier.width(104.dp))
        DesktopSlider(
            value = value.coerceIn(range),
            range = range,
            step = 1f,
            snapToStep = true,
            onValueChange = { onValueChange(it.roundToInt().toFloat()) },
            modifier = Modifier.weight(1f),
        )
        DesktopSpinBox(
            value = value.coerceIn(range).roundToInt().toDouble(),
            onValueChange = { onValueChange(it.roundToInt().toFloat().coerceIn(range)) },
            range = range.start.toDouble()..range.endInclusive.toDouble(),
            step = 1.0,
            decimals = 0,
            suffix = "\u00B0",
            modifier = Modifier.width(74.dp),
            height = 26.dp,
        )
    }
}
