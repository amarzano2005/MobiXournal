package com.mobixournal.desktop.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.PenPalette
import com.mobixournal.desktop.audio.DesktopAudioSession
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.glyphs.glyph
import com.mobixournal.desktop.ink.DesktopInk
import com.mobixournal.desktop.ink.of
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.sheet.GuideStrip
import com.mobixournal.desktop.shell.DesktopTab
import com.mobixournal.desktop.shell.HeaderAudioPill
import com.mobixournal.desktop.shell.drawMicrophone
import com.mobixournal.format.model.LineStyle
import com.mobixournal.render.GuideKind

internal val PROP_BAR_HEIGHT = 36.dp

/** Primary tool families grouped by the Classic Workstation contextual bar. */
internal val SHAPE_TOOLS = listOf(
    DesktopTool.LINE,
    DesktopTool.SPLINE,
    DesktopTool.ARROW,
    DesktopTool.DOUBLE_ARROW,
    DesktopTool.RECTANGLE,
    DesktopTool.ELLIPSE,
    DesktopTool.TRIANGLE,
    DesktopTool.TRAPEZOID,
    DesktopTool.POLYGON,
)

internal val STEM_TOOLS = listOf(
    DesktopTool.AXES,
    DesktopTool.PLOT,
    DesktopTool.TABLE,
    DesktopTool.CIRCUIT,
    DesktopTool.CIRCUIT_ACTIVE,
    DesktopTool.CIRCUIT_LOGIC,
)

/**
 * The Classic Workstation **contextual properties bar**: one calm 36 dp strip showing only the controls
 * belonging to the active tool, keeping every secondary shape, STEM element, guide, and ink setting
 * one click away without overflowing the left tool rail.
 */
@Composable
internal fun ContextualPropertyBar(
    tool: DesktopTool,
    ink: DesktopInk,
    palette: List<Int>,
    onSelectTool: (DesktopTool) -> Unit,
    inkActions: InkActions,
    guides: GuideStrip,
    onInsertImage: () -> Unit,
    onFitWidth: () -> Unit,
    onFitPage: () -> Unit,
    audio: DesktopAudioSession?,
    tab: DesktopTab?,
    onAudioTap: () -> Unit,
    onRecordingFinalized: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Row(
        modifier
            .fillMaxWidth()
            .height(PROP_BAR_HEIGHT)
            .bandSurface(DesktopTheme.propBar)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (tool) {
                DesktopTool.PEN, DesktopTool.HIGHLIGHTER ->
                    InkContextControls(tool, ink, palette, inkActions)
                DesktopTool.ERASER, DesktopTool.ERASER_WHOLE ->
                    EraserContextControls(tool, onSelectTool)
                DesktopTool.MARQUEE, DesktopTool.LASSO ->
                    SelectContextControls(tool, onSelectTool)
                DesktopTool.HAND ->
                    HandContextControls(onFitWidth, onFitPage)
                DesktopTool.TEXT, DesktopTool.MATH ->
                    TextContextControls(tool, onSelectTool)
                DesktopTool.VERTICAL_SPACE ->
                    ContextHint("Vertical space", "Drag vertically to open or collapse space below.")
                DesktopTool.SETSQUARE, DesktopTool.COMPASS ->
                    GuideContextControls(guides)
                DesktopTool.PDF_TEXT_SELECT ->
                    ContextHint("Select text (PDF)", "Drag over PDF text to copy or highlight.")
                DesktopTool.AUDIO ->
                    ContextHint("Audio tap", "Click a stroke to jump playback to when it was written.")
                DesktopTool.LINE, DesktopTool.SPLINE, DesktopTool.ARROW, DesktopTool.DOUBLE_ARROW,
                DesktopTool.RECTANGLE, DesktopTool.ELLIPSE, DesktopTool.TRIANGLE, DesktopTool.TRAPEZOID,
                DesktopTool.POLYGON ->
                    ShapeContextControls(tool, ink, palette, onSelectTool, inkActions)
                DesktopTool.AXES, DesktopTool.PLOT, DesktopTool.TABLE,
                DesktopTool.CIRCUIT, DesktopTool.CIRCUIT_ACTIVE, DesktopTool.CIRCUIT_LOGIC ->
                    StemContextControls(tool, onSelectTool)
            }
            if (tool == DesktopTool.HIGHLIGHTER) {
                // Keep hint subtle at the end of the row
                Spacer(Modifier.width(4.dp))
                Text("Magnetic PDF snap", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
            }
        }
        Spacer(Modifier.width(10.dp))
        ConditionalAudioTrailing(audio, tab, onAudioTap, onRecordingFinalized, onInsertImage = null)
    }
}

@Composable
private fun InkContextControls(
    tool: DesktopTool,
    ink: DesktopInk,
    palette: List<Int>,
    actions: InkActions,
) {
    val isHighlighter = tool == DesktopTool.HIGHLIGHTER
    ContextLabel(if (isHighlighter) "Highlighter" else "Pen")
    ContextSep()
    ContextSwatches(palette.take(6), ink.colour, actions.onColour, actions.onEyedropper, actions.onAddColour)
    ContextSep()
    val widths = if (isHighlighter) PenPalette.DEFAULT_HIGHLIGHTER_WIDTHS else PenPalette.DEFAULT_WIDTHS
    val labels = listOf("S", "M", "L", "XL")
    widths.forEachIndexed { idx, w ->
        val active = kotlin.math.abs(ink.width - w) < 0.05f
        val dotDp = (4 + idx * 2).dp
        ContextChip(
            label = labels.getOrElse(idx) { "${w.toInt()}" },
            active = active,
            onClick = { actions.onWidth(w) },
            leading = {
                Box(
                    Modifier
                        .size(dotDp)
                        .clip(CircleShape)
                        .background(if (active) DesktopTheme.accent else DesktopTheme.inkSecondary),
                )
            },
        )
    }
    if (!isHighlighter) {
        ContextSep()
        LineStyleCycleButton(ink.lineStyle, actions.onLineStyle)
    }
}

@Composable
private fun EraserContextControls(tool: DesktopTool, onSelectTool: (DesktopTool) -> Unit) {
    ContextLabel("Eraser")
    ContextSep()
    ContextChip("Standard", tool == DesktopTool.ERASER) { onSelectTool(DesktopTool.ERASER) }
    ContextChip("Whole stroke", tool == DesktopTool.ERASER_WHOLE) { onSelectTool(DesktopTool.ERASER_WHOLE) }
    ContextSep()
    Text("Drag over strokes to erase", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
}

@Composable
private fun SelectContextControls(tool: DesktopTool, onSelectTool: (DesktopTool) -> Unit) {
    ContextLabel("Select")
    ContextSep()
    ContextChip("Rectangle", tool == DesktopTool.MARQUEE) { onSelectTool(DesktopTool.MARQUEE) }
    ContextChip("Lasso", tool == DesktopTool.LASSO) { onSelectTool(DesktopTool.LASSO) }
    ContextSep()
    Text("Drag to select strokes, figures, or text", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
}

@Composable
private fun HandContextControls(onFitWidth: () -> Unit, onFitPage: () -> Unit) {
    ContextLabel("Hand")
    ContextSep()
    ContextChip("Fit width", false, onClick = onFitWidth)
    ContextChip("Fit page", false, onClick = onFitPage)
    ContextSep()
    Text("Drag to pan · Ctrl+Wheel to zoom", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
}

@Composable
private fun TextContextControls(tool: DesktopTool, onSelectTool: (DesktopTool) -> Unit) {
    ContextLabel("Text")
    ContextSep()
    ContextChip("Text box", tool == DesktopTool.TEXT) { onSelectTool(DesktopTool.TEXT) }
    ContextChip("Formula", tool == DesktopTool.MATH) { onSelectTool(DesktopTool.MATH) }
    ContextSep()
    Text("Click the sheet to place and edit in place", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
}

@Composable
private fun ShapeContextControls(
    tool: DesktopTool,
    ink: DesktopInk,
    palette: List<Int>,
    onSelectTool: (DesktopTool) -> Unit,
    actions: InkActions,
) {
    ContextLabel("Shapes")
    ContextSep()
    SHAPE_TOOLS.forEach { shape ->
        val active = tool == shape
        Row(
            Modifier
                .height(24.dp)
                .clip(DesktopTheme.controlShape)
                .background(if (active) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.controlShape)
                .hoverFill(DesktopTheme.controlShape, active = active)
                .clickable { onSelectTool(shape) }
                .padding(horizontal = 6.dp)
                .semantics { contentDescription = shape.label },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Canvas(Modifier.size(14.dp)) {
                drawToolGlyph(shape.glyph, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
            }
            if (active) {
                Text(shape.label, color = DesktopTheme.accent, style = DesktopTheme.label, maxLines = 1)
            }
        }
    }
    ContextSep()
    ContextSwatches(palette.take(4), ink.colour, actions.onColour, actions.onEyedropper, actions.onAddColour)
    ContextSep()
    LineStyleCycleButton(ink.lineStyle, actions.onLineStyle)
}

@Composable
private fun StemContextControls(tool: DesktopTool, onSelectTool: (DesktopTool) -> Unit) {
    ContextLabel("STEM")
    ContextSep()
    STEM_TOOLS.forEach { item ->
        val active = tool == item
        ContextChip(
            label = when (item) {
                DesktopTool.CIRCUIT -> "Passive"
                DesktopTool.CIRCUIT_ACTIVE -> "Active"
                DesktopTool.CIRCUIT_LOGIC -> "Logic"
                else -> item.label
            },
            active = active,
            onClick = { onSelectTool(item) },
            leading = {
                Canvas(Modifier.size(14.dp)) {
                    drawToolGlyph(item.glyph, if (active) DesktopTheme.accent else DesktopTheme.chromeInk)
                }
            },
        )
    }
}

@Composable
private fun GuideContextControls(guides: GuideStrip) {
    ContextLabel("Guides")
    ContextSep()
    GuideKind.entries.forEach { kind ->
        ContextChip(
            label = kind.name.lowercase().replaceFirstChar { it.uppercase() },
            active = guides.placed == kind,
            onClick = { guides.onPlace(kind) },
        )
    }
    if (guides.placed != null) {
        ContextChip("Hide guide", false, onClick = guides.onOff)
    }
}

@Composable
private fun ContextSwatches(
    colours: List<Int>,
    activeColour: Int,
    onColour: (Int) -> Unit,
    onEyedropper: () -> Unit,
    onAddColour: () -> Unit,
) {
    colours.forEach { argb ->
        val picked = argb == activeColour
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .then(if (picked) Modifier.border(1.5.dp, DesktopTheme.accent, CircleShape) else Modifier)
                .clickable { onColour(argb) }
                .padding(if (picked) 2.5.dp else 1.5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(0.5.dp, DesktopTheme.borderStrong, CircleShape),
            )
        }
    }
    DesktopIconButton(description = "Pick colour from page", onClick = onEyedropper, size = 24.dp) {
        Canvas(Modifier.size(13.dp)) { drawChromeGlyph(ChromeGlyph.EYEDROPPER, DesktopTheme.inkSecondary) }
    }
    DesktopIconButton(description = "Add colour", onClick = onAddColour, size = 24.dp) {
        Canvas(Modifier.size(12.dp)) { drawChromeGlyph(ChromeGlyph.ADD, DesktopTheme.inkSecondary) }
    }
}

@Composable
private fun LineStyleCycleButton(style: LineStyle, onPick: (LineStyle) -> Unit) {
    val label = when (style) {
        LineStyle.PLAIN -> "Solid"
        LineStyle.DASHED -> "Dashed"
        LineStyle.DASH_DOT -> "Dash-dot"
        LineStyle.DOTTED -> "Dotted"
    }
    val next = LineStyle.entries[(style.ordinal + 1) % LineStyle.entries.size]
    Row(
        Modifier
            .height(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.control, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .clickable { onPick(next) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(Modifier.width(18.dp).height(4.dp)) {
            val effect = when (style) {
                LineStyle.PLAIN -> null
                LineStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(5f, 3f))
                LineStyle.DASH_DOT -> PathEffect.dashPathEffect(floatArrayOf(6f, 2f, 2f, 2f))
                LineStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(2f, 3f))
            }
            drawLine(
                color = DesktopTheme.ink,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1.6f,
                pathEffect = effect,
            )
        }
        Text(label, color = DesktopTheme.ink, style = DesktopTheme.label, maxLines = 1)
    }
}

@Composable
private fun ConditionalAudioTrailing(
    audio: DesktopAudioSession?,
    tab: DesktopTab?,
    onAudioTap: () -> Unit,
    onRecordingFinalized: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onInsertImage: (() -> Unit)?,
) {
    if (audio == null) return
    val sound = audio.of(tab)
    val active = sound.recording || sound.playing || sound.clipName != null || sound.recordingPaused
    if (active) {
        HeaderAudioPill(
            audio = audio,
            tab = { tab },
            onAudioTap = onAudioTap,
            onRecordingFinalized = onRecordingFinalized,
        )
    } else {
        DesktopIconButton(
            description = "Record voice note",
            onClick = {
                if (tab != null && audio.toggleRecord(tab)) onRecordingFinalized()
            },
            size = 24.dp,
            enabled = tab != null,
        ) {
            Canvas(Modifier.size(13.dp)) {
                drawMicrophone(
                    if (tab != null) DesktopTheme.inkSecondary else DesktopTheme.inkMuted,
                    size.minDimension,
                )
            }
        }
    }
}

@Composable
private fun ContextLabel(text: String) {
    Text(text, color = DesktopTheme.ink, style = DesktopTheme.tab, maxLines = 1)
}

@Composable
private fun ContextHint(title: String, hint: String) {
    ContextLabel(title)
    ContextSep()
    Text(hint, color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
}

@Composable
private fun ContextSep() {
    Box(Modifier.width(1.dp).height(14.dp).background(DesktopTheme.hairline))
}

@Composable
private fun ContextChip(
    label: String,
    active: Boolean,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.activeSlot else Color.Transparent, DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape, active = active)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        leading?.invoke()
        Text(
            label,
            color = if (active) DesktopTheme.accent else DesktopTheme.inkSecondary,
            style = DesktopTheme.label,
            maxLines = 1,
        )
    }
}
