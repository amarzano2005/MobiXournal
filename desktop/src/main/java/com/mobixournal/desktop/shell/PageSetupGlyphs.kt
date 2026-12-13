package com.mobixournal.desktop.shell

import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.render.Stationery
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Short label for a [Stationery] tile so all six fit on one row cleanly. */
internal fun templateShortLabel(kind: Stationery): String = when (kind) {
    Stationery.MILLIMETRE -> "Millim."
    Stationery.GRAPH_5MM -> "5 mm"
    Stationery.RULED_7MM -> "7 mm"
    Stationery.ISOMETRIC_10MM -> "Iso 10"
    Stationery.ISOMETRIC_5MM -> "Iso 5"
    Stationery.CORNELL -> "Cornell"
}

/** Visual tile for a paper ruling style (`plain`, `lined`, `ruled`, `graph`, `dotted`, `isograph`). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PaperPatternTile(
    style: String,
    label: String,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hovered by remember { mutableStateOf(false) }
    val bg = when {
        picked -> DesktopTheme.accent.copy(alpha = 0.14f)
        hovered -> DesktopTheme.hoverSlot
        else -> DesktopTheme.glass
    }
    val border = if (picked) DesktopTheme.accent else DesktopTheme.hairline
    val textInk = if (picked) DesktopTheme.accent else DesktopTheme.inkSecondary
    Column(
        modifier = modifier
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .semantics { contentDescription = label }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(18.dp)) {
            drawPaperPatternGlyph(style, DesktopTheme.inkSecondary, DesktopTheme.danger)
        }
        Text(
            text = if (style == "isograph") "Iso" else label,
            color = textInk,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Visual tile for a [Stationery] template with its mini-glyph and short label. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TemplateMiniTile(
    kind: Stationery,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hovered by remember { mutableStateOf(false) }
    val bg = when {
        picked -> DesktopTheme.accent.copy(alpha = 0.14f)
        hovered -> DesktopTheme.hoverSlot
        else -> DesktopTheme.glass
    }
    val border = if (picked) DesktopTheme.accent else DesktopTheme.hairline
    val textInk = if (picked) DesktopTheme.accent else DesktopTheme.inkSecondary
    Column(
        modifier = modifier
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .semantics { contentDescription = kind.label }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawTemplateMiniGlyph(kind, DesktopTheme.accent, DesktopTheme.inkSecondary)
        }
        Text(
            text = templateShortLabel(kind),
            color = textInk,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun DrawScope.drawPaperPatternGlyph(style: String, ink: Color, marginInk: Color) {
    val w = size.width
    val h = size.height
    val stroke = 1.dp.toPx()
    val line = ink.copy(alpha = 0.6f)
    when (style) {
        "plain" -> drawRoundRect(
            color = ink.copy(alpha = 0.35f),
            topLeft = Offset(2f, 2f),
            size = Size(w - 4f, h - 4f),
            cornerRadius = CornerRadius(2f, 2f),
            style = Stroke(stroke),
        )
        "lined" -> {
            drawLine(marginInk.copy(alpha = 0.7f), Offset(w * 0.28f, 2f), Offset(w * 0.28f, h - 2f), stroke)
            for (i in 1..3) drawLine(line, Offset(2f, h * i / 4f), Offset(w - 2f, h * i / 4f), stroke)
        }
        "ruled" -> {
            for (i in 1..3) drawLine(line, Offset(2f, h * i / 4f), Offset(w - 2f, h * i / 4f), stroke)
        }
        "graph" -> {
            for (i in 1..2) {
                val p = i / 3f
                drawLine(line, Offset(w * p, 2f), Offset(w * p, h - 2f), stroke)
                drawLine(line, Offset(2f, h * p), Offset(w - 2f, h * p), stroke)
            }
        }
        "dotted" -> {
            val r = 1.1.dp.toPx()
            for (ix in 1..3) for (iy in 1..3) {
                drawCircle(line, r, Offset(w * ix / 4f, h * iy / 4f))
            }
        }
        "isograph" -> {
            val p = Path().apply {
                moveTo(w / 2f, 2f); lineTo(w - 2f, h / 2f); lineTo(w / 2f, h - 2f); lineTo(2f, h / 2f); close()
            }
            drawPath(p, line, style = Stroke(stroke))
            drawLine(ink.copy(alpha = 0.35f), Offset(w * 0.28f, h * 0.28f), Offset(w * 0.72f, h * 0.72f), stroke)
        }
    }
}

private fun DrawScope.drawTemplateMiniGlyph(kind: Stationery, accent: Color, muted: Color) {
    val w = size.width
    val h = size.height
    val s = 1.dp.toPx()
    val line = muted.copy(alpha = 0.65f)
    when (kind) {
        Stationery.MILLIMETRE, Stationery.GRAPH_5MM -> {
            val div = if (kind == Stationery.MILLIMETRE) 4 else 3
            for (i in 1 until div) {
                val p = i.toFloat() / div
                drawLine(line, Offset(w * p, 2f), Offset(w * p, h - 2f), s)
                drawLine(line, Offset(2f, h * p), Offset(w - 2f, h * p), s)
            }
        }
        Stationery.RULED_7MM -> {
            drawLine(accent, Offset(w * 0.28f, 2f), Offset(w * 0.28f, h - 2f), s)
            for (i in 1..3) drawLine(line, Offset(2f, h * i / 4f), Offset(w - 2f, h * i / 4f), s)
        }
        Stationery.ISOMETRIC_5MM, Stationery.ISOMETRIC_10MM -> {
            val p = Path().apply {
                moveTo(w / 2f, 2f); lineTo(w - 2f, h / 2f); lineTo(w / 2f, h - 2f); lineTo(2f, h / 2f); close()
            }
            drawPath(p, line, style = Stroke(s))
            if (kind == Stationery.ISOMETRIC_5MM) {
                drawLine(muted.copy(alpha = 0.4f), Offset(w * 0.28f, h * 0.28f), Offset(w * 0.72f, h * 0.72f), s)
            }
        }
        Stationery.CORNELL -> {
            drawLine(accent, Offset(2f, h * 0.28f), Offset(w - 2f, h * 0.28f), s)
            drawLine(accent, Offset(w * 0.34f, h * 0.28f), Offset(w * 0.34f, h * 0.78f), s)
            drawLine(accent, Offset(2f, h * 0.78f), Offset(w - 2f, h * 0.78f), s)
        }
    }
}
