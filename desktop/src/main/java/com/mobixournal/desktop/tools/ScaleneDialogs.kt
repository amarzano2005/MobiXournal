package com.mobixournal.desktop.tools

import com.mobixournal.desktop.settings.DesktopTheme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.mobixournal.render.ShapeBuilder
import com.mobixournal.render.TrapezoidKind
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dialog to customize the interior angles of a **scalene triangle**, mirroring the mobile editor.
 * The three angles must sum to 180°, and each angle must be at least 5°.
 */
@Composable
internal fun ScaleneTriangleDialog(
    angleA: Double,
    angleB: Double,
    angleC: Double,
    onConfirm: (Double, Double, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var a by remember { mutableStateOf(angleA.roundToInt().toFloat()) }
    var b by remember { mutableStateOf(angleB.roundToInt().toFloat()) }
    var c by remember { mutableStateOf(angleC.roundToInt().toFloat()) }

    val sum = a.roundToInt() + b.roundToInt() + c.roundToInt()
    val isValid = sum == 180 && a >= 5f && b >= 5f && c >= 5f

    ScaleneDialogFrame(
        title = "Scalene triangle angles",
        subtitle = "Set the three interior angles (sum must equal 180°).",
        isValid = isValid,
        onDismiss = onDismiss,
        onSave = { onConfirm(a.toDouble(), b.toDouble(), c.toDouble()) },
    ) {
        TrianglePreviewCanvas(a, b, c)
        Spacer(Modifier.height(10.dp))
        DesktopGroupBox("Angles") {
            ScaleneAngleSliderRow("Angle A", a) { a = it }
            ScaleneAngleSliderRow("Angle B", b) { b = it }
            ScaleneAngleSliderRow("Angle C", c) { c = it }
            TriangleSumRow(sum, isValid, a, b) { c = it }
        }

        Spacer(Modifier.height(8.dp))
        Text("Presets", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
        Spacer(Modifier.height(4.dp))
        TrianglePresetsRow { pa, pb, pc -> a = pa; b = pb; c = pc }
    }
}

/**
 * Dialog to customize base angles of a **scalene trapezoid**, mirroring the mobile editor.
 */
@Composable
internal fun ScaleneTrapezoidDialog(
    angleA: Double,
    angleB: Double,
    onConfirm: (Double, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var a by remember { mutableStateOf(angleA.roundToInt().toFloat()) }
    var b by remember { mutableStateOf(angleB.roundToInt().toFloat()) }

    ScaleneDialogFrame(
        title = "Scalene trapezoid angles",
        subtitle = "Set the two angles the legs make with the longer base (left and right).",
        isValid = true,
        onDismiss = onDismiss,
        onSave = { onConfirm(a.toDouble(), b.toDouble()) },
    ) {
        TrapezoidPreviewCanvas(a.toDouble(), b.toDouble())
        Spacer(Modifier.height(10.dp))
        val trapRange = ShapeBuilder.MIN_TRAPEZOID_ANGLE_DEG.toFloat()..ShapeBuilder.MAX_TRAPEZOID_ANGLE_DEG.toFloat()
        DesktopGroupBox("Angles") {
            ScaleneAngleSliderRow("Left angle", a, trapRange) { a = it }
            ScaleneAngleSliderRow("Right angle", b, trapRange) { b = it }
        }

        Spacer(Modifier.height(8.dp))
        Text("Presets", color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
        Spacer(Modifier.height(4.dp))
        TrapezoidPresetsRow { pa, pb -> a = pa; b = pb }
    }
}

/**
 * The two angle dialogs' shared card: the window's modal ([DesktopDialogFrame]) with the triangle's own
 * preview and sliders inside it.
 *
 * It used to draw its own scrim — `Color.Black` at 45 %, which is neither the desk nor the paper and made
 * a figure dialog a different material from the Save question — around a second copy of the card and its
 * footer. A tap outside dismisses here, because these dialogs change a preview as the reader drags and
 * walking away costs nothing.
 */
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
        content = content,
    )
}

@Composable
private fun TrianglePreviewCanvas(a: Float, b: Float, c: Float) {
    val arcColor = DesktopTheme.inkMuted
    val strokeColor = DesktopTheme.accent
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(108.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val total = a + b + c
            if (total <= 0f) return@Canvas
            val radA = Math.toRadians((a * 180.0 / total))
            val radB = Math.toRadians((b * 180.0 / total))
            val radC = Math.PI - radA - radB
            val sideC = sin(radC)
            val sideB = sin(radB)
            val vx0 = 0.0
            val vy0 = 0.0
            val vx1 = sideC
            val vy1 = 0.0
            val vx2 = sideB * cos(radA)
            val vy2 = sideB * sin(radA)

            val minX = minOf(vx0, vx1, vx2)
            val maxX = maxOf(vx0, vx1, vx2)
            val minY = minOf(vy0, vy1, vy2)
            val maxY = maxOf(vy0, vy1, vy2)
            val triW = (maxX - minX).coerceAtLeast(0.001)
            val triH = (maxY - minY).coerceAtLeast(0.001)

            val scale = minOf((size.width * 0.8) / triW, (size.height * 0.8) / triH)
            val offsetX = (size.width - triW * scale) / 2.0 - minX * scale
            val offsetY = (size.height - triH * scale) / 2.0 + maxY * scale

            fun pt(x: Double, y: Double) = Offset((x * scale + offsetX).toFloat(), (offsetY - y * scale).toFloat())
            val v0 = pt(vx0, vy0)
            val v1 = pt(vx1, vy1)
            val v2 = pt(vx2, vy2)

            val p = Path().apply {
                moveTo(v0.x, v0.y)
                lineTo(v1.x, v1.y)
                lineTo(v2.x, v2.y)
                close()
            }
            drawPath(p, color = strokeColor.copy(alpha = 0.14f))
            val arcRadius = 14.dp.toPx()
            val arcStroke = 1.dp.toPx()
            drawVertexAngleArc(v0, v1, v2, arcRadius, arcColor, arcStroke)
            drawVertexAngleArc(v1, v0, v2, arcRadius, arcColor, arcStroke)
            drawVertexAngleArc(v2, v0, v1, arcRadius, arcColor, arcStroke)
            drawPath(p, color = strokeColor, style = Stroke(width = 1.75.dp.toPx()))
        }
    }
}

@Composable
private fun TrapezoidPreviewCanvas(a: Double, b: Double) {
    val arcColor = DesktopTheme.inkMuted
    val strokeColor = DesktopTheme.accent
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(108.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pts = ShapeBuilder.trapezoidOutline(TrapezoidKind.SCALENE, 100.0, 100.0, a, b)
            if (pts.size < 3) return@Canvas
            val minX = pts.minOf { it.first }
            val maxX = pts.maxOf { it.first }
            val minY = pts.minOf { it.second }
            val maxY = pts.maxOf { it.second }
            val figW = (maxX - minX).coerceAtLeast(1e-6)
            val figH = (maxY - minY).coerceAtLeast(1e-6)
            val scale = minOf((size.width * 0.8) / figW, (size.height * 0.8) / figH)
            val offsetX = (size.width - figW * scale) / 2.0 - minX * scale
            val offsetY = (size.height - figH * scale) / 2.0 - minY * scale
            val screenPts = pts.map { Offset((it.first * scale + offsetX).toFloat(), (it.second * scale + offsetY).toFloat()) }
            val p = Path().apply {
                moveTo(screenPts[0].x, screenPts[0].y)
                for (i in 1 until screenPts.size) lineTo(screenPts[i].x, screenPts[i].y)
                close()
            }
            drawPath(p, color = strokeColor.copy(alpha = 0.14f))
            val arcRadius = 14.dp.toPx()
            val arcStroke = 1.dp.toPx()
            for (i in screenPts.indices) {
                val prev = screenPts[(i - 1 + screenPts.size) % screenPts.size]
                val next = screenPts[(i + 1) % screenPts.size]
                drawVertexAngleArc(screenPts[i], prev, next, arcRadius, arcColor, arcStroke)
            }
            drawPath(p, color = strokeColor, style = Stroke(width = 1.75.dp.toPx()))
        }
    }
}

private fun DrawScope.drawVertexAngleArc(
    vertex: Offset,
    p1: Offset,
    p2: Offset,
    radius: Float,
    color: androidx.compose.ui.graphics.Color,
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

@Composable
private fun TriangleSumRow(sum: Int, isValid: Boolean, a: Float, b: Float, onBalanceC: (Float) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = if (isValid) "Sum: $sum° ✓" else "Sum: $sum° (must be 180°)",
            color = if (isValid) DesktopTheme.accent else DesktopTheme.danger,
            style = DesktopTheme.body,
        )
        if (!isValid) {
            val neededC = (180 - a.roundToInt() - b.roundToInt()).toFloat()
            if (neededC in 5f..170f) {
                DesktopTextAction("Auto-balance C (${neededC.roundToInt()}°)",
                    { onBalanceC(neededC) }, tone = DesktopTheme.accent)
            }
        }
    }
}

@Composable
private fun TrianglePresetsRow(onPick: (Float, Float, Float) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        val presets = listOf(
            Triple(40f, 60f, 80f),
            Triple(30f, 60f, 90f),
            Triple(45f, 60f, 75f),
            Triple(35f, 55f, 90f),
            Triple(25f, 45f, 110f),
        )
        for ((pa, pb, pc) in presets) {
            PresetChip("${pa.roundToInt()}°-${pb.roundToInt()}°-${pc.roundToInt()}°") {
                onPick(pa, pb, pc)
            }
        }
    }
}

@Composable
private fun TrapezoidPresetsRow(onPick: (Float, Float) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val presets = listOf(75f to 60f, 60f to 60f, 120f to 60f)
        for ((pa, pb) in presets) {
            PresetChip("${pa.roundToInt()}°-${pb.roundToInt()}°") {
                onPick(pa, pb)
            }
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
        modifier = Modifier.fillMaxWidth().height(32.dp),
    ) {
        Text(label, color = DesktopTheme.ink, style = DesktopTheme.body, modifier = Modifier.width(76.dp))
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
            suffix = "°",
            modifier = Modifier.width(74.dp),
            height = 26.dp,
        )
    }
}

@Composable
private fun PresetChip(text: String, onClick: () -> Unit) {
    DesktopTextAction(text, onClick)

}
