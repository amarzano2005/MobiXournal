package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import kotlinx.coroutines.delay

/** Official desktop chevron (`ChromeGlyph.CHEVRON_DOWN` / `CHEVRON_UP` at 12 dp). */
@Composable
internal fun RibbonChevron(up: Boolean = false, tint: Color = DesktopTheme.inkSecondary) {
    Canvas(Modifier.size(12.dp)) {
        drawChromeGlyph(if (up) ChromeGlyph.CHEVRON_UP else ChromeGlyph.CHEVRON_DOWN, tint)
    }
}

/** Hover tooltip wrapper reusing [StripPill] with 350 ms dwell delay. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun RibbonTooltipBox(
    tooltip: String,
    shortcut: String = "",
    content: @Composable () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) {
        if (hovered) {
            delay(350)
            show = true
        } else {
            show = false
        }
    }
    Box(
        Modifier
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false },
    ) {
        content()
        if (show) {
            StripPill(label = tooltip, accent = shortcut, offset = IntOffset(0, 36))
        }
    }
}

@Composable
internal fun MinusGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(11.dp)) {
        val y = size.height / 2f
        val pad = size.width * 0.16f
        drawLine(tint, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    }
}

@Composable
internal fun PlusGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(11.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val pad = size.width * 0.16f
        val stroke = 1.5.dp.toPx()
        drawLine(tint, Offset(pad, cy), Offset(size.width - pad, cy), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(cx, pad), Offset(cx, size.height - pad), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
internal fun HighlightPenGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(13.dp)) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.62f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.38f)
            lineTo(w * 0.42f, h * 0.82f)
            lineTo(w * 0.14f, h * 0.88f)
            lineTo(w * 0.20f, h * 0.60f)
            close()
        }
        drawPath(p, tint, style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun BulletedListGlyph(tint: Color) {
    Canvas(Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.4.dp.toPx()
        val r = 1.2.dp.toPx()
        listOf(0.22f, 0.5f, 0.78f).forEach { frac ->
            val y = h * frac
            drawCircle(tint, radius = r, center = Offset(w * 0.16f, y))
            drawLine(tint, Offset(w * 0.36f, y), Offset(w * 0.90f, y), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun NumberedListGlyph(tint: Color) {
    Canvas(Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val numStroke = 1.2.dp.toPx()
        val lineStroke = 1.4.dp.toPx()
        // "1"
        drawLine(tint, Offset(w * 0.14f, h * 0.18f), Offset(w * 0.14f, h * 0.38f), strokeWidth = numStroke, cap = StrokeCap.Round)
        // "2"
        drawLine(tint, Offset(w * 0.09f, h * 0.62f), Offset(w * 0.21f, h * 0.62f), strokeWidth = numStroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.21f, h * 0.62f), Offset(w * 0.09f, h * 0.82f), strokeWidth = numStroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.09f, h * 0.82f), Offset(w * 0.21f, h * 0.82f), strokeWidth = numStroke, cap = StrokeCap.Round)
        listOf(0.24f, 0.50f, 0.76f).forEach { frac ->
            val y = h * frac
            drawLine(tint, Offset(w * 0.38f, y), Offset(w * 0.90f, y), strokeWidth = lineStroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun LineSpacingGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.3.dp.toPx()
        // Left double arrow
        drawLine(tint, Offset(w * 0.20f, h * 0.18f), Offset(w * 0.20f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.10f, h * 0.30f), Offset(w * 0.20f, h * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.30f, h * 0.30f), Offset(w * 0.20f, h * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.10f, h * 0.70f), Offset(w * 0.20f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.30f, h * 0.70f), Offset(w * 0.20f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
        // Lines
        listOf(0.24f, 0.50f, 0.76f).forEach { frac ->
            val y = h * frac
            drawLine(tint, Offset(w * 0.44f, y), Offset(w * 0.92f, y), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun ClearFormattingGlyph(tint: Color = DesktopTheme.ink) {
    Canvas(Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.35.dp.toPx()
        // Crisp "A" on the left
        drawLine(tint, Offset(w * 0.12f, h * 0.78f), Offset(w * 0.34f, h * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.34f, h * 0.18f), Offset(w * 0.56f, h * 0.78f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.20f, h * 0.56f), Offset(w * 0.48f, h * 0.56f), strokeWidth = stroke, cap = StrokeCap.Round)
        // Tilted eraser at bottom-right
        val eraser = Path().apply {
            moveTo(w * 0.56f, h * 0.68f)
            lineTo(w * 0.76f, h * 0.46f)
            lineTo(w * 0.92f, h * 0.62f)
            lineTo(w * 0.72f, h * 0.84f)
            close()
        }
        drawPath(eraser, tint, style = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.64f, h * 0.58f), Offset(w * 0.80f, h * 0.74f), strokeWidth = 1.1.dp.toPx(), cap = StrokeCap.Round)
    }
}
