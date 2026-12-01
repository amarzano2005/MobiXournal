package com.mobixournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.DesignTokens
import com.mobixournal.design.PenPalette
import com.mobixournal.render.PdfAnnotationKind
import com.mobixournal.render.PdfAnnotationOverlay
import com.mobixournal.render.PdfAnnotationPalette
import com.mobixournal.render.PdfBarBox
import com.mobixournal.render.PdfTextBarPlacement
import com.mobixournal.render.convertActivePdfAnnotation
import com.mobixournal.render.deleteActivePdfAnnotation
import com.mobixournal.render.recolorActivePdfAnnotation
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.liquidGlassSpringAnimation
import com.mobixournal.ui.theme.rememberClosingArgument
import kotlin.math.roundToInt

private const val DESELECT_ACTION = "Deselect"
private const val READ_ONLY_REASON = "Read-only document"
private val BarTarget = DesignTokens.COMPACT_BUTTON_SIZE_DP.dp
private val BarFaceHeight = DesignTokens.COMPACT_ACTION_HEIGHT_DP.dp

/**
 * Compact v2 two-row floating bar for selected PDF text:
 * - Row 1: `Copy`, style tabs (`Highlight`, `Underline`, `Strike`), and optional `Find`.
 * - Row 2: 5 centered quick-colour swatches tailored to the active style; swatches stay unselected until the
 *   text is actually marked via Tap-to-Edit.
 */
@Composable
fun TextSelectionBar(
    palette: PdfAnnotationPalette,
    onCopy: () -> Unit,
    onSelectStyle: (PdfAnnotationKind) -> Unit,
    onApplyStyleColor: (PdfAnnotationKind, Int) -> Unit,
    onFind: (() -> Unit)? = null,
    onDeselect: () -> Unit,
    canEdit: Boolean = true,
    modifier: Modifier = Modifier,
) {
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Column(
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .semantics {
                    customActions = listOf(CustomAccessibilityAction(DESELECT_ACTION) { onDeselect(); true })
                }
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PdfBarWord(label = "Copy", glyph = ChromeGlyph.COPY, onClick = onCopy)
                PdfHairlineDivider()
                for (kind in PdfAnnotationKind.entries) {
                    val active = palette.active == kind
                    PdfStyleWord(
                        kind = kind,
                        selected = active,
                        enabled = canEdit,
                        onClick = {
                            if (active) onApplyStyleColor(kind, palette.colorFor(kind))
                            else onSelectStyle(kind)
                        },
                    )
                }
                if (onFind != null) {
                    PdfHairlineDivider()
                    PdfBarIcon(contentDescription = "Find in PDF", glyph = ChromeGlyph.SEARCH, onClick = onFind)
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                for (argb in PenPalette.PDF_QUICK_COLORS) {
                    AdaptiveQuickSwatch(
                        kind = palette.active,
                        argb = argb,
                        isSelected = false,
                        enabled = canEdit,
                        onClick = { onApplyStyleColor(palette.active, argb) },
                    )
                }
            }
        }
    }
}

/**
 * Floating inline editor shown when tapping an existing highlight, underline, or strikethrough on a PDF page.
 */
@Composable
internal fun PdfAnnotationEditAnchor(
    pane: PaneState,
    canvasSizePx: IntSize,
    safeInsets: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val measured = barSize.width > 0 && barSize.height > 0
    val closing = LocalFloatingSurfaceClosing.current
    val live = if (!closing) pane.activePdfAnnotation else null
    val overlay = rememberClosingArgument(live) ?: return
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val gapPx = with(density) { 10.dp.roundToPx() }
    val marginPx = with(density) { 8.dp.roundToPx() }
    val safeLeftPx = with(density) { safeInsets.calculateStartPadding(layoutDirection).roundToPx() }.toFloat()
    val safeRightPx = with(density) { safeInsets.calculateEndPadding(layoutDirection).roundToPx() }.toFloat()
    val safeTopPx = with(density) { safeInsets.calculateTopPadding().roundToPx() }.toFloat()
    val safeBottomPx = with(density) { safeInsets.calculateBottomPadding().roundToPx() }.toFloat()
    val maxBarWidthDp = with(density) {
        (canvasSizePx.width - safeLeftPx - safeRightPx - 2 * marginPx).coerceAtLeast(0f).toDp()
    }
    val box = PdfBarBox(
        overlay.screenRect.left,
        overlay.screenRect.top,
        overlay.screenRect.right,
        overlay.screenRect.bottom,
    )
    val placed = PdfTextBarPlacement.offset(
        spans = listOf(box),
        active = box,
        barWidth = barSize.width.toFloat(),
        barHeight = barSize.height.toFloat(),
        canvasWidth = canvasSizePx.width.toFloat(),
        canvasHeight = canvasSizePx.height.toFloat(),
        gapPx = gapPx.toFloat(),
        marginPx = marginPx.toFloat(),
        safeLeftPx = safeLeftPx,
        safeTopPx = safeTopPx,
        safeRightPx = safeRightPx,
        safeBottomPx = safeBottomPx,
    ) ?: return
    PdfAnnotationEditBar(
        overlay = overlay,
        canEdit = !pane.isReadOnly,
        onRecolor = { argb ->
            pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withColor(overlay.kind, argb)
            pane.surface?.recolorActivePdfAnnotation(argb)
        },
        onConvertKind = { targetKind ->
            pane.pdfAnnotationPalette = pane.pdfAnnotationPalette.withActive(targetKind)
            pane.surface?.convertActivePdfAnnotation(targetKind, overlay.colorArgb)
        },
        onDelete = { pane.surface?.deleteActivePdfAnnotation() },
        modifier = modifier
            .offset { IntOffset(placed.x.roundToInt(), placed.y.roundToInt()) }
            .widthIn(max = maxBarWidthDp)
            .graphicsLayer { if (!measured) alpha = 0f }
            .liquidGlassSpringAnimation(origin = TransformOrigin(0.5f, 0f))
            .onSizeChanged { barSize = it },
    )
}

@Composable
internal fun PdfAnnotationEditBar(
    overlay: PdfAnnotationOverlay,
    canEdit: Boolean,
    onRecolor: (Int) -> Unit,
    onConvertKind: (PdfAnnotationKind) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeRgb = overlay.colorArgb and 0x00FFFFFF
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Column(
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (kind in PdfAnnotationKind.entries) {
                    PdfStyleWord(
                        kind = kind,
                        selected = overlay.kind == kind,
                        enabled = canEdit,
                        onClick = { onConvertKind(kind) },
                    )
                }
                PdfHairlineDivider()
                PdfBarIcon(
                    contentDescription = "Delete annotation",
                    glyph = ChromeGlyph.DELETE,
                    tint = MaterialTheme.colorScheme.error,
                    enabled = canEdit,
                    onClick = onDelete,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                for (argb in PenPalette.PDF_QUICK_COLORS) {
                    AdaptiveQuickSwatch(
                        kind = overlay.kind,
                        argb = argb,
                        isSelected = (argb and 0x00FFFFFF) == activeRgb,
                        enabled = canEdit,
                        onClick = { onRecolor(argb) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfHairlineDivider() {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(18.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    )
}

@Composable
private fun PdfStyleWord(
    kind: PdfAnnotationKind,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .heightIn(min = BarTarget)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                this.selected = selected
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = BarFaceHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    when {
                        selected -> scheme.primaryContainer
                        focused -> scheme.primary.copy(alpha = 0.14f)
                        else -> Color.Transparent
                    },
                )
                .border(
                    width = if (focused) 1.5.dp else 0.dp,
                    color = if (focused) scheme.primary else Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = kind.label,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    !enabled -> scheme.onSurface.copy(alpha = 0.45f)
                    selected -> scheme.onPrimaryContainer
                    else -> scheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun PdfBarWord(
    label: String,
    glyph: ChromeGlyph,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .heightIn(min = BarTarget)
            .onFocusChanged { focused = it.hasFocus }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = BarFaceHeight)
                .clip(RoundedCornerShape(8.dp))
                .background(if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(glyph.imageVector(), contentDescription = null, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun PdfBarIcon(
    contentDescription: String,
    glyph: ChromeGlyph,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(BarTarget)
            .clip(RoundedCornerShape(8.dp))
            .semantics {
                this.contentDescription = contentDescription
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            glyph.imageVector(),
            contentDescription = null,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun AdaptiveQuickSwatch(
    kind: PdfAnnotationKind,
    argb: Int,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val name = quickTextColorName(argb)
    var focused by remember { mutableStateOf(false) }
    val ring = when {
        focused -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    Box(
        modifier = Modifier
            .size(width = 30.dp, height = 32.dp)
            .onFocusChanged { focused = enabled && it.hasFocus }
            .semantics {
                contentDescription = "Colour: $name"
                this.selected = isSelected
                if (!enabled) {
                    disabled()
                    stateDescription = READ_ONLY_REASON
                }
            }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(25.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                .border(width = if (isSelected || focused) 2.dp else 1.dp, color = ring, shape = RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val ink = Color(argb).copy(alpha = if (enabled) 1f else 0.4f)
            when (kind) {
                PdfAnnotationKind.HIGHLIGHT -> Box(
                    Modifier.size(width = 16.dp, height = 12.dp).clip(RoundedCornerShape(3.dp)).background(ink),
                )
                PdfAnnotationKind.UNDERLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("A", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Box(Modifier.width(14.dp).height(2.5.dp).background(ink))
                }
                PdfAnnotationKind.STRIKETHROUGH -> Box(contentAlignment = Alignment.Center) {
                    Text("S", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Box(Modifier.width(14.dp).height(2.dp).background(ink))
                }
            }
        }
    }
}

private fun quickTextColorName(argb: Int): String = when (argb) {
    PenPalette.YELLOW -> "Yellow"
    PenPalette.GREEN -> "Green"
    PenPalette.BLUE -> "Blue"
    PenPalette.MAGENTA -> "Magenta"
    PenPalette.RED -> "Red"
    else -> "Custom"
}
