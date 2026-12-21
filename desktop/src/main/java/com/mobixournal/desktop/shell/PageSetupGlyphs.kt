package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.render.PageSetupSpecs
import com.mobixournal.render.Stationery

/** Short label for a [Stationery] tile aligned across desktop and mobile. */
internal fun templateShortLabel(kind: Stationery): String = when (kind) {
    Stationery.MILLIMETRE -> "1 mm"
    Stationery.GRAPH_5MM -> "Graph 5"
    Stationery.RULED_7MM -> "Ruled 7"
    Stationery.ISOMETRIC_10MM -> "Iso 10"
    Stationery.ISOMETRIC_5MM -> "Iso 5"
    Stationery.CORNELL -> "Cornell"
}

/** Visual tile for a paper ruling style painted on the active paper tint. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PaperPatternTile(
    style: String,
    label: String,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tintArgb: Int = PageSetupSpecs.DEFAULT_COLOR,
) {
    var hovered by remember { mutableStateOf(false) }
    val tint = PageSetupSpecs.tintForColor(tintArgb)
    val bg = when {
        picked -> DesktopTheme.accent.copy(alpha = 0.14f)
        hovered -> DesktopTheme.hoverSlot
        else -> Color.Transparent
    }
    val border = if (picked) DesktopTheme.accent else if (hovered) DesktopTheme.borderStrong else Color.Transparent
    val textInk = if (picked) DesktopTheme.accent else DesktopTheme.inkSecondary
    Column(
        modifier = modifier
            .clip(DesktopTheme.controlShape)
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .semantics { contentDescription = label }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(DesktopTheme.controlShape)
                .background(Color(tint.argb))
                .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawPaperPatternGlyph(style, Color(tint.lineArgb), DesktopTheme.danger)
            }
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

/** Visual tile for a [Stationery] template with optional `+ Layer` badge for Cornell. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TemplateMiniTile(
    kind: Stationery,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    var hovered by remember { mutableStateOf(false) }
    val bg = when {
        picked -> DesktopTheme.accent.copy(alpha = 0.14f)
        hovered -> DesktopTheme.hoverSlot
        else -> DesktopTheme.glass
    }
    val border = if (picked) DesktopTheme.accent else DesktopTheme.hairline
    val textInk = if (picked) DesktopTheme.accent else DesktopTheme.inkSecondary
    Row(
        modifier = modifier
            .clip(DesktopTheme.controlShape)
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .semantics { contentDescription = kind.label }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(14.dp)) {
            drawTemplateMiniGlyph(kind, DesktopTheme.accent, DesktopTheme.inkSecondary)
        }
        Text(
            text = templateShortLabel(kind),
            color = textInk,
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (badge != null) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (picked) DesktopTheme.accent else DesktopTheme.accent.copy(alpha = 0.16f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    badge,
                    color = if (picked) DesktopTheme.onAccent else DesktopTheme.accent,
                    style = DesktopTheme.label,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun DrawScope.drawPaperPatternGlyph(style: String, line: Color, marginInk: Color) {
    val w = size.width
    val h = size.height
    val stroke = 0.9.dp.toPx()
    when (style) {
        "lined" -> {
            for (i in 1..4) drawLine(line, Offset(0f, h * i / 5f), Offset(w, h * i / 5f), stroke)
        }
        "ruled" -> {
            for (i in 1..4) drawLine(line, Offset(0f, h * i / 5f), Offset(w, h * i / 5f), stroke)
            drawLine(marginInk.copy(alpha = 0.72f), Offset(w * 0.24f, 0f), Offset(w * 0.24f, h), stroke)
        }
        "graph" -> {
            for (i in 1..4) drawLine(line, Offset(w * i / 5f, 0f), Offset(w * i / 5f, h), stroke * 0.85f)
            for (i in 1..3) drawLine(line, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), stroke * 0.85f)
        }
        "dotted" -> {
            val r = 0.9.dp.toPx()
            for (ix in 1..4) for (iy in 1..3) {
                drawCircle(line, r, Offset(w * ix / 5f, h * iy / 4f))
            }
        }
        "isograph" -> {
            val d = w / 3f
            var x = -h
            while (x < w + h) {
                drawLine(line, Offset(x, 0f), Offset(x + h * 0.58f, h), stroke * 0.8f)
                drawLine(line, Offset(x, 0f), Offset(x - h * 0.58f, h), stroke * 0.8f)
                x += d
            }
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
            val p = Path().apply { moveTo(w / 2f, 2f); lineTo(w - 2f, h / 2f); lineTo(w / 2f, h - 2f); lineTo(2f, h / 2f); close() }
            drawPath(p, line, style = Stroke(s))
            if (kind == Stationery.ISOMETRIC_5MM) drawCircle(accent, 1.4.dp.toPx(), Offset(w / 2f, h / 2f))
        }
        Stationery.CORNELL -> {
            drawLine(accent, Offset(2f, h * 0.24f), Offset(w - 2f, h * 0.24f), s)
            drawLine(accent, Offset(w * 0.34f, h * 0.24f), Offset(w * 0.34f, h * 0.78f), s)
            drawLine(accent, Offset(2f, h * 0.78f), Offset(w - 2f, h * 0.78f), s)
        }
    }
}
