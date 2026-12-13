package com.mobixournal.desktop.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.platform.Font as PlatformFont
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign as ComposeTextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.format.FontDescription
import com.mobixournal.format.model.TextAlign
import com.mobixournal.format.model.TextListKind
import java.awt.Cursor
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The Text tool as the canvas receives it: the box being typed, the press that opens one, and what the
 * field hands back.
 */
data class TextBoxUi(
    val box: TextBoxDraft? = null,
    val onPress: ((x: Double, y: Double, pageW: Double, pageH: Double) -> Unit)? = null,
    val onChange: (TextFieldValue) -> Unit = {},
    val onMoveBy: (dxPt: Double, dyPt: Double) -> Unit = { _, _ -> },
    val onResizeWidth: (widthPt: Double) -> Unit = {},
    val onBold: () -> Unit = {},
    val onItalic: () -> Unit = {},
    val onUnderline: () -> Unit = {},
    val onInkColor: (Int) -> Unit = {},
    val onHighlight: (Int?) -> Unit = {},
    val onAlign: (TextAlign) -> Unit = {},
    val onCommit: () -> Unit = {},
)

/**
 * The Text tool's **field, drawn on the page**: a real text box where the press landed, in the ink's own
 * colour and size, with no fill slab over the sheet (`DesktopTextPaintTest`).
 */
@Composable
internal fun TextBoxHost(
    box: TextBoxDraft?,
    zoom: Float,
    density: Float,
    offsetX: Float,
    offsetY: Float,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    textUi: TextBoxUi = TextBoxUi(),
) {
    if (box == null) return
    val focus = remember { FocusRequester() }
    val leftPx = ((box.x.toFloat() * zoom + offsetX) * density).roundToInt()
    val topPx = ((box.y.toFloat() * zoom + offsetY) * density).roundToInt()
    val face = textFace(box.font)
    val measurer = rememberTextMeasurer()
    val composeAlign = when (box.align) {
        TextAlign.LEFT -> ComposeTextAlign.Start
        TextAlign.CENTER -> ComposeTextAlign.Center
        TextAlign.RIGHT -> ComposeTextAlign.End
        TextAlign.JUSTIFY -> ComposeTextAlign.Justify
    }
    val style = TextStyle(
        color = Color(box.colour),
        fontSize = (box.size.toFloat() * zoom).sp,
        fontFamily = face.family,
        fontWeight = face.weight,
        fontStyle = face.style,
        textAlign = composeAlign,
        lineHeight = (box.size.toFloat() * zoom * 1.3f * box.lineSpacing.toFloat()).sp,
    )

    LaunchedEffect(box.tabKey, box.page, box.editing, box.pressX, box.pressY) {
        runCatching { focus.requestFocus() }
        val editing = box.editing ?: return@LaunchedEffect
        val anchor = box.caretAnchorPx(zoom, density)
        val layout = runCatching {
            measurer.measure(AnnotatedString(editing.plainText), style = style)
        }.getOrNull() ?: return@LaunchedEffect
        val offset = layout.getOffsetForPosition(anchor)
        if (box.typing.selection.start != offset || box.typing.selection.end != offset) {
            onChange(box.typing.copy(selection = TextRange(offset)))
        }
    }

    val visual = rememberRichVisualTransformation(box, zoom)
    val scalePx = (zoom * density).coerceAtLeast(0.1f)
    val hasFrame = box.widthPt != null
    val padHPx = if (hasFrame) with(LocalDensity.current) { 5.dp.roundToPx() } else 0
    val padVPx = if (hasFrame) with(LocalDensity.current) { 3.dp.roundToPx() } else 0
    val widthMod = if (box.widthPt != null) Modifier.width((box.widthPt.toFloat() * zoom).dp) else Modifier.wrapContentWidth(unbounded = true)
    val frameBorderMod = if (hasFrame) {
        Modifier
            .border(1.dp, DesktopTheme.accent.copy(alpha = 0.7f), DesktopTheme.controlShape)
            .padding(horizontal = 5.dp, vertical = 3.dp)
    } else {
        Modifier
    }

    Box(modifier.offset { IntOffset(leftPx - padHPx, topPx - padVPx) }) {
        Box(frameBorderMod) {
            BasicTextField(
                value = box.typing,
                onValueChange = onChange,
                textStyle = style,
                cursorBrush = SolidColor(DesktopTheme.accent),
                visualTransformation = visual,
                modifier = Modifier.focusRequester(focus).then(widthMod).onPreviewKeyEvent { handleTextShortcut(it, textUi) },
            )
            TextBoxHandles(box, box.widthPt ?: box.width, scalePx, textUi.onMoveBy, textUi.onResizeWidth)
        }
        if (!box.typing.selection.collapsed) SelectionMiniToolbar(box, textUi)
    }
}

@Composable
private fun rememberRichVisualTransformation(box: TextBoxDraft, zoom: Float): VisualTransformation =
    remember(box.runs, box.text, box.listKind, box.font, box.size, box.colour, zoom) {
        val runs = box.runs
        if (runs == null && box.listKind == TextListKind.NONE) {
            VisualTransformation.None
        } else {
            val baseAnnotated = if (runs != null) {
                DesktopRichText.toAnnotatedString(
                    runs = runs,
                    fallbackText = box.text,
                    defaultFont = box.font,
                    defaultSize = box.size,
                    defaultColor = box.colour,
                    scaleForToSp = zoom,
                )
            } else {
                AnnotatedString(box.text)
            }
            val (finalAnnotated, mapping) = DesktopRichText.toListVisualAnnotatedString(
                annotated = baseAnnotated,
                rawText = box.text,
                listKind = box.listKind,
                defaultSize = box.size,
                defaultColor = box.colour,
                scaleForToSp = zoom,
            )
            VisualTransformation { TransformedText(finalAnnotated, mapping) }
        }
    }

@Composable
private fun androidx.compose.foundation.layout.BoxScope.TextBoxHandles(
    box: TextBoxDraft,
    widthPt: Double,
    scalePx: Float,
    onMoveBy: (Double, Double) -> Unit,
    onResizeWidth: (Double) -> Unit,
) {
    val latestOnMoveBy by rememberUpdatedState(onMoveBy)
    val latestOnResizeWidth by rememberUpdatedState(onResizeWidth)
    val latestWidthPt by rememberUpdatedState(widthPt)
    val latestScalePx by rememberUpdatedState(scalePx)
    val latestMaxW by rememberUpdatedState((box.pageW - box.x).coerceAtLeast(60.0))
    var moveCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // Top drag-to-move pill handle (window-coordinate delta avoids offset feedback loop)
    Box(
        Modifier
            .align(Alignment.TopStart)
            .offset(x = 2.dp, y = (-12).dp)
            .width(28.dp)
            .height(10.dp)
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.accent)
            .border(1.dp, Color.White, DesktopTheme.controlShape)
            .onGloballyPositioned { moveCoords = it }
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.MOVE_CURSOR)))
            .pointerInput(box.tabKey, box.page) {
                var lastWindowPos = androidx.compose.ui.geometry.Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        lastWindowPos = moveCoords?.localToWindow(start) ?: start
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val cur = moveCoords?.localToWindow(change.position) ?: change.position
                        val dx = cur.x - lastWindowPos.x
                        val dy = cur.y - lastWindowPos.y
                        lastWindowPos = cur
                        val s = latestScalePx
                        latestOnMoveBy((dx / s).toDouble(), (dy / s).toDouble())
                    },
                )
            },
    )

    // Right-edge word-wrap resize pill handle
    Box(
        Modifier
            .align(Alignment.CenterEnd)
            .offset(x = 8.dp)
            .width(8.dp)
            .height(22.dp)
            .clip(DesktopTheme.controlShape)
            .background(Color.White)
            .border(1.5.dp, DesktopTheme.accent, DesktopTheme.controlShape)
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR)))
            .pointerInput(box.tabKey, box.page) {
                var liveW = latestWidthPt
                detectDragGestures(
                    onDragStart = { liveW = latestWidthPt },
                    onDrag = { change, drag ->
                        change.consume()
                        liveW = (liveW + drag.x / latestScalePx).coerceIn(60.0, latestMaxW)
                        latestOnResizeWidth(liveW)
                    },
                )
            },
    )
}

private fun handleTextShortcut(ev: androidx.compose.ui.input.key.KeyEvent, textUi: TextBoxUi): Boolean {
    if (ev.type != KeyEventType.KeyDown || !ev.isCtrlPressed) return false
    return when (ev.key) {
        Key.B -> { textUi.onBold(); true }
        Key.I -> { textUi.onItalic(); true }
        Key.U -> { textUi.onUnderline(); true }
        Key.L -> { textUi.onAlign(TextAlign.LEFT); true }
        Key.E -> { textUi.onAlign(TextAlign.CENTER); true }
        Key.R -> { textUi.onAlign(TextAlign.RIGHT); true }
        Key.J -> { textUi.onAlign(TextAlign.JUSTIFY); true }
        else -> false
    }
}

@Composable
private fun SelectionMiniToolbar(box: TextBoxDraft, textUi: TextBoxUi) {
    val active = remember(box) { DesktopRichText.activeRunStyle(box) }
    GlassPopup(onDismissRequest = {}, offset = IntOffset(0, -42)) {
        Row(
            Modifier
                .clip(DesktopTheme.surfaceShape)
                .background(DesktopTheme.popupSurface)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.surfaceShape)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniBtn("B", active.bold, FontWeight.Bold, FontStyle.Normal, TextDecoration.None, textUi.onBold)
            MiniBtn("I", active.italic, FontWeight.Normal, FontStyle.Italic, TextDecoration.None, textUi.onItalic)
            MiniBtn("U", active.underline, FontWeight.Normal, FontStyle.Normal, TextDecoration.Underline, textUi.onUnderline)
            Box(Modifier.width(1.dp).height(16.dp).background(DesktopTheme.hairline))
            MiniDot(0xFF18181B.toInt()) { textUi.onInkColor(0xFF18181B.toInt()) }
            MiniDot(0xFF2563EB.toInt()) { textUi.onInkColor(0xFF2563EB.toInt()) }
            MiniDot(0xFFDC2626.toInt()) { textUi.onInkColor(0xFFDC2626.toInt()) }
            Box(Modifier.width(1.dp).height(16.dp).background(DesktopTheme.hairline))
            Box(
                Modifier
                    .size(16.dp)
                    .clip(DesktopTheme.controlShape)
                    .background(Color(0xFFFEF08A))
                    .border(1.dp, Color(0xFFFACC15), DesktopTheme.controlShape)
                    .focusProperties { canFocus = false }
                    .clickable { textUi.onHighlight(0xFFFEF08A.toInt()) },
            )
        }
    }
}

@Composable
private fun MiniBtn(
    label: String,
    active: Boolean,
    weight: FontWeight,
    style: FontStyle,
    decoration: TextDecoration,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(24.dp)
            .clip(DesktopTheme.controlShape)
            .background(if (active) DesktopTheme.accent.copy(alpha = 0.22f) else Color.Transparent)
            .then(
                if (active) Modifier.border(1.dp, DesktopTheme.accent.copy(alpha = 0.7f), DesktopTheme.controlShape)
                else Modifier,
            )
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ribbonLabelStyle(
                color = if (active) DesktopTheme.accent else DesktopTheme.ink,
                sizeSp = 12,
                weight = weight,
                style = style,
                decoration = decoration,
            ),
        )
    }
}

@Composable
private fun MiniDot(argb: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size(15.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(1.dp, DesktopTheme.borderStrong, CircleShape)
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick),
    )
}

internal data class TextFace(
    val family: FontFamily,
    val weight: FontWeight,
    val style: FontStyle,
)

internal fun textFace(font: String): TextFace {
    val description = FontDescription.parse(font)
    return TextFace(
        family = textFontFamily(description.family),
        weight = if (description.bold) FontWeight.Bold else FontWeight.Normal,
        style = if (description.italic) FontStyle.Italic else FontStyle.Normal,
    )
}

private val loadedSystemFonts = ConcurrentHashMap<String, FontFamily>()

internal fun textFontFamily(family: String): FontFamily = loadedSystemFonts.getOrPut(family.lowercase()) {
    val key = family.trim().lowercase()
    when {
        key == "inter" -> DesktopTheme.inter
        key == "georgia" -> systemFontFamily("georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf") ?: FontFamily.Serif
        key == "times new roman" -> systemFontFamily("times.ttf", "timesbd.ttf", "timesi.ttf", "timesbi.ttf") ?: FontFamily.Serif
        key == "cambria" -> systemFontFamily("cambria.ttc", "cambriab.ttf", "cambriai.ttf", "cambriaz.ttf") ?: FontFamily.Serif
        key == "segoe ui" -> systemFontFamily("segoeui.ttf", "segoeuib.ttf", "segoeuii.ttf", "segoeuiz.ttf") ?: FontFamily.SansSerif
        key == "jetbrains mono" -> systemFontFamily("JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf", null, null)
            ?: systemFontFamily("consola.ttf", "consolab.ttf", "consolai.ttf", "consolaz.ttf")
            ?: FontFamily.Monospace
        key.contains("mono") -> FontFamily.Monospace
        key.contains("serif") && !key.contains("sans") -> FontFamily.Serif
        else -> FontFamily.SansSerif
    }
}

private fun systemFontFamily(regular: String, bold: String?, italic: String?, boldItalic: String?): FontFamily? {
    val winDir = System.getenv("WINDIR") ?: "C:\\Windows"
    val fontDir = File(winDir, "Fonts")
    val regFile = File(fontDir, regular).takeIf { it.isFile } ?: return null
    val fonts = mutableListOf(PlatformFont(regFile, FontWeight.Normal, FontStyle.Normal))
    bold?.let { File(fontDir, it).takeIf(File::isFile) }?.let { fonts += PlatformFont(it, FontWeight.Bold, FontStyle.Normal) }
    italic?.let { File(fontDir, it).takeIf(File::isFile) }?.let { fonts += PlatformFont(it, FontWeight.Normal, FontStyle.Italic) }
    boldItalic?.let { File(fontDir, it).takeIf(File::isFile) }?.let { fonts += PlatformFont(it, FontWeight.Bold, FontStyle.Italic) }
    return FontFamily(fonts)
}
