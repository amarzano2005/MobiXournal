package com.mobixournal.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import com.mobixournal.ui.theme.PillTextInset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.LineWeight
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ToolGlyph
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.glassControlBorder

/**
 * The Select tool's contextual action bar: cut / copy / paste / duplicate / delete, recolour and
 * re-width the selected strokes. Horizontally scrollable so it fits narrow screens. (Resize and
 * rotate are on-canvas handles, not buttons.)
 *
 * With a selection it carries the whole set; with **none** it carries Paste alone — the one action
 * that needs no selection — so the bar is the single home of paste in either state. That matters
 * twice over: paste used to sit in a bar of its own that hid the moment anything was selected, so
 * pasting a second copy meant deselecting first; and as one button floating by itself at the bottom
 * edge it read as unrelated to the actions it belongs with.
 *
 * It carries **no Done button**: the bar floats on the selection itself (see
 * [SelectionActionAnchor]), so tapping off the selection is the way out — and that tap already starts
 * the next stroke, which is what a Done button would have interrupted. Its controls are
 * [SelectionBarButton] wide rather than Material's 48dp, which is what keeps the bar small enough to
 * sit against the element it acts on instead of covering the page.
 */
@Composable
fun SelectionActionBar(
    hasSelection: Boolean,
    canPaste: Boolean,
    onPaste: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onRecolor: (Int) -> Unit,
    palette: ColorPaletteState,
    onReWidth: (Float) -> Unit,
    widthSlots: List<Float>,
    currentColor: Int? = null,
    currentWidthPt: Float? = null,
    onReStyle: ((com.mobixournal.format.model.LineStyle) -> Unit)? = null,
    currentLineStyle: com.mobixournal.format.model.LineStyle? = null,
    canEditShape: Boolean = false,
    onEditShape: () -> Unit = {},
    canEditPlot: Boolean = false,
    onEditPlot: () -> Unit = {},
    canEditTable: Boolean = false,
    onEditTable: () -> Unit = {},
    canEditCircuit: Boolean = false,
    onEditCircuit: () -> Unit = {},
    canEditText: Boolean = false,
    onEditText: () -> Unit = {},
    splineSelected: Boolean = false,
    splineCanRemoveNode: Boolean = false,
    splineCanToggleClosed: Boolean = false,
    splineClosed: Boolean = false,
    onSplineAddNode: () -> Unit = {},
    onSplineToggleSmooth: () -> Unit = {},
    onSplineRemoveNode: () -> Unit = {},
    onSplineToggleClosed: () -> Unit = {},
    canToggleAspectLock: Boolean = false,
    aspectLocked: Boolean = true,
    onToggleAspectLock: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // The one floating surface: the menus' fill and the menus' *edge* ([FloatingSurface]), at the
    // floating corner (20dp) rather than the 50% pill this bar used to cut for itself — a 32dp bar
    // at 20dp is a pill anyway, and it is now the pill the rest of the chrome turns at.
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                // The surface already owns 6 dp of edge air ([FloatingSurface]); the bar adds almost none
                // of its own, so it reads as one strip of 32 dp controls against the ink rather than as a
                // panel with a band of empty glass above and below them.
                .padding(horizontal = 2.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasSelection) {
                LivingEditActionButtons(
                    canEditShape, onEditShape,
                    canEditPlot, onEditPlot,
                    canEditTable, onEditTable,
                    canEditCircuit, onEditCircuit,
                    canEditText, onEditText,
                    splineSelected, splineCanRemoveNode, splineCanToggleClosed, splineClosed,
                    onSplineAddNode, onSplineToggleSmooth, onSplineRemoveNode, onSplineToggleClosed,
                )
                BarIconButton("Cut", ChromeGlyph.CUT.imageVector(), onCut)
                BarIconButton("Copy", ChromeGlyph.COPY.imageVector(), onCopy)
            }
            // Paste rides with Copy: the same idea in the opposite direction, and putting it here is
            // what keeps it usable while something *is* selected.
            if (canPaste) {
                BarIconButton("Paste", ChromeGlyph.PASTE.imageVector(), onPaste)
            }
            if (hasSelection) {
                BarIconButton("Duplicate", ChromeGlyph.DUPLICATE.imageVector(), onDuplicate)
                RecolorMenu(onRecolor, palette, currentColor)
                ReWidthMenu(widthSlots, onReWidth, currentWidthPt, onReStyle, currentLineStyle)
                if (canToggleAspectLock) {
                    BarToggleButton(
                        contentDescription = if (aspectLocked) "Unlock proportions" else "Lock proportions",
                        icon = (if (aspectLocked) ChromeGlyph.ASPECT_LOCK else ChromeGlyph.ASPECT_UNLOCK).imageVector(),
                        selected = aspectLocked,
                        onClick = onToggleAspectLock,
                    )
                }
                BarIconButton("Delete", ChromeGlyph.DELETE.imageVector(), onDelete)
            }
        }
    }
}

/**
 * One button of the compact action bars: a 32dp tap square around an 18dp glyph, over the 48dp
 * [IconButton] that would have set the bar's height.
 *
 * Built as a plain [Box] because [IconButton] enforces Material's 48dp minimum touch target, which no
 * `Modifier.size` can undo — using it is what previously made this bar as tall as a rail button and
 * twice as wide as it needed to be.
 */
@Composable
private fun LivingEditActionButtons(
    canEditShape: Boolean,
    onEditShape: () -> Unit,
    canEditPlot: Boolean,
    onEditPlot: () -> Unit,
    canEditTable: Boolean,
    onEditTable: () -> Unit,
    canEditCircuit: Boolean,
    onEditCircuit: () -> Unit,
    canEditText: Boolean,
    onEditText: () -> Unit,
    splineSelected: Boolean,
    splineCanRemoveNode: Boolean,
    splineCanToggleClosed: Boolean,
    splineClosed: Boolean,
    onSplineAddNode: () -> Unit,
    onSplineToggleSmooth: () -> Unit,
    onSplineRemoveNode: () -> Unit,
    onSplineToggleClosed: () -> Unit,
) {
    if (canEditShape) BarIconButton("Edit shape", ChromeGlyph.EDIT.imageVector(), onEditShape)
    if (canEditPlot) BarIconButton("Edit plot", ChromeGlyph.EDIT.imageVector(), onEditPlot)
    if (canEditTable) BarIconButton("Edit table", ChromeGlyph.EDIT.imageVector(), onEditTable)
    if (canEditCircuit) BarIconButton("Edit circuit", ChromeGlyph.EDIT.imageVector(), onEditCircuit)
    if (canEditText) BarIconButton("Edit text", ChromeGlyph.EDIT.imageVector(), onEditText)
    if (splineSelected) {
        BarIconButton("Add knot", Icons.Outlined.Add, onSplineAddNode)
        BarIconButton("Toggle smooth or sharp corner", Icons.Outlined.Timeline, onSplineToggleSmooth)
        if (splineCanRemoveNode) BarIconButton("Remove selected knot", Icons.Outlined.Remove, onSplineRemoveNode)
        if (splineCanToggleClosed) {
            BarIconButton(
                if (splineClosed) "Open curve" else "Close loop",
                Icons.Outlined.Loop,
                onSplineToggleClosed,
            )
        }
    }
}

@Composable
private fun BarIconButton(
    contentDescription: String,
    icon: ImageVector,
    onClick: () -> Unit,
) = BarToggleButton(contentDescription, icon, selected = false, onClick = onClick)

@Composable
private fun BarToggleButton(
    contentDescription: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(SelectionBarButton)
            // Clip before the click, so the feedback is the button's own rounded slot and not the square
            // tap target it is measured by.
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (selected) Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                else Modifier,
            )
            .semantics { this.contentDescription = contentDescription }
            .clickable(onClick = onClick),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current,
            modifier = Modifier.size(SelectionBarIcon),
        )
    }
}

/** The tap square one [BarIconButton] occupies; the bar's height is this plus its 2dp of padding. */
private val SelectionBarButton = 32.dp

/** The glyph inside a [BarIconButton] — 18dp, so a couple of pixels of the square stay as margin. */
private val SelectionBarIcon = 18.dp

/**
 * A drop-down that recolours the selection, offering the shared [ColorPaletteRows] — the same
 * swatches and the custom slot as the pen's palette. The colour picked is applied to the selection.
 *
 * It is the **compact** palette (one scrolling row of small swatches, no hint line, a width cap) and it
 * carries **no heading**: this menu hangs off the selection bar, so it has to be that small floating bar
 * again — one line of colour — instead of a titled sheet of swatches over the page. The word "Recolour"
 * lived above the swatches and was the tallest part of a menu whose whole job is the row under it.
 */
@Composable
private fun RecolorMenu(onRecolor: (Int) -> Unit, palette: ColorPaletteState, currentColor: Int?) {
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    Box {
        BarIconButton("Recolour", ChromeGlyph.RECOLOUR.imageVector()) { open = true }
        ToolbarMenu(expanded = open, onDismissRequest = { open = false }, tight = true, fill = com.mobixournal.ui.theme.rememberPopupPanelColor()) {
            ColorPaletteRows(
                selected = currentColor,
                palette = palette,
                onPick = { c -> onRecolor(c); open = false },
                onEditCustom = { editing = true; open = false },
                modifier = Modifier.width(RECOLOUR_MENU_WIDTH),
                compact = true,
            )
        }
    }
    CustomColorEditor(visible = editing, palette = palette, onDismiss = { editing = false })
}

/**
 * How wide the recolour strip stands before it scrolls: about seven small swatches — the selection bar's
 * own width — so the menu reads as the bar's twin instead of growing into a sheet of colour.
 */
private val RECOLOUR_MENU_WIDTH = 216.dp

/**
 * Combined width and line-style drop-down for the selection bar: compact S/M/L slots with pt
 * labels above and, when the selection supports line styles, the four [LineStyleGlyphRow] choices
 * below — separated by spacing rather than a divider.
 */
@Composable
private fun ReWidthMenu(
    widthSlots: List<Float>,
    onReWidth: (Float) -> Unit,
    currentWidthPt: Float? = null,
    onReStyle: ((com.mobixournal.format.model.LineStyle) -> Unit)? = null,
    currentLineStyle: com.mobixournal.format.model.LineStyle? = null,
) {
    var open by remember { mutableStateOf(false) }
    val matchedWidth = currentWidthPt?.let { target ->
        widthSlots.firstOrNull { kotlin.math.abs(it - target) <= 0.05f }
    }
    Box {
        BarIconButton("Width and line style", ChromeGlyph.WIDTH.imageVector()) { open = true }
        ToolbarMenu(expanded = open, onDismissRequest = { open = false }, fill = com.mobixournal.ui.theme.rememberPopupPanelColor()) {
            Column(
                modifier = Modifier.width(SELECTION_STYLE_MENU_WIDTH).padding(horizontal = 10.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WidthSlotBar(
                    width = matchedWidth,
                    widthSlots = widthSlots,
                    onWidth = { pt -> onReWidth(pt); open = false },
                    showValues = true,
                )
                if (onReStyle != null) {
                    LineStyleGlyphRow(
                        lineStyle = currentLineStyle,
                        onLineStyle = { style -> onReStyle(style); open = false },
                        equalWidth = true,
                    )
                }
            }
        }
    }
}

private val SELECTION_STYLE_MENU_WIDTH = 276.dp

/**
 * The background-select **region bar**: once a marquee has been dragged, Copy or Cut the flattened
 * region it left behind, or drop the region. Copy re-captures the region (so it can be re-copied
 * after the clipboard has moved on) and Cut also erases the ink it covers. The marquee shape isn't
 * picked here — rectangle and lasso are separate rail tools (see [EditorTool]) — so the bar composes
 * to nothing until a region actually exists.
 *
 * Paste deliberately does **not** live here. It is an action on the document, not on a region, so it
 * belongs to the action bar that also carries Copy and Cut — [SelectionActionBar] — which is where it
 * stays reachable while something is selected.
 */
@Composable
fun SelectModeBar(
    modifier: Modifier = Modifier,
    hasRegion: Boolean = false,
    onCopyRegion: () -> Unit = {},
    onCutRegion: () -> Unit = {},
    onClearRegion: () -> Unit = {},
) {
    if (!hasRegion) return
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasRegion) {
                TextButton(onClick = onCopyRegion) {
                    Icon(ChromeGlyph.COPY.imageVector(), contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                TextButton(onClick = onCutRegion) {
                    Icon(ChromeGlyph.CUT.imageVector(), contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Cut")
                }
            }
            if (hasRegion) {
                IconButton(onClick = onClearRegion) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear region")
                }
            }
        }
    }
}

/**
 * The Table tool's contextual action bar: adjust rows & columns, and insert a table at current viewport centre.
 */
@Composable
fun TableModeBar(
    rows: Int,
    cols: Int,
    hasHeader: Boolean = false,
    onRowsChange: (Int) -> Unit,
    onColsChange: (Int) -> Unit,
    onHasHeaderChange: (Boolean) -> Unit = {},
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingSurface(modifier = modifier.blockCanvasPointers()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                ToolGlyph.TABLE.imageVector(),
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text("Rows:", style = MaterialTheme.typography.labelMedium)
            IconButton(
                onClick = { onRowsChange((rows - 1).coerceAtLeast(1)) },
                enabled = rows > 1,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Outlined.Remove, contentDescription = "Fewer rows", modifier = Modifier.size(16.dp))
            }
            Text("$rows", style = MaterialTheme.typography.bodyMedium)
            IconButton(
                onClick = { onRowsChange((rows + 1).coerceAtMost(50)) },
                enabled = rows < 50,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "More rows", modifier = Modifier.size(16.dp))
            }

            Spacer(Modifier.width(4.dp))

            Text("Cols:", style = MaterialTheme.typography.labelMedium)
            IconButton(
                onClick = { onColsChange((cols - 1).coerceAtLeast(1)) },
                enabled = cols > 1,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Outlined.Remove, contentDescription = "Fewer columns", modifier = Modifier.size(16.dp))
            }
            Text("$cols", style = MaterialTheme.typography.bodyMedium)
            IconButton(
                onClick = { onColsChange((cols + 1).coerceAtMost(50)) },
                enabled = cols < 50,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "More columns", modifier = Modifier.size(16.dp))
            }

            Spacer(Modifier.width(4.dp))

            GlassToggleChip(
                selected = hasHeader,
                label = "Header",
                onClick = { onHasHeaderChange(!hasHeader) },
            )

            Spacer(Modifier.width(4.dp))

            TextButton(onClick = onDone) {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Done")
            }
        }
    }
}

/**
 * A one-option toggle that sits **on** the glass instead of on a plate of its own: a pill with the
 * family's hairline, tinted with the primary container only while it is on.
 *
 * It replaces a Material [androidx.compose.material3.FilterChip] here. A chip is drawn as its own
 * *container* — a tonal fill, its own elevation and M3's own border — so inside this bar it read as
 * an opaque little card lying on a pane of glass, which is exactly what made the table bar look
 * wrong however transparent the bar itself was. This keeps the bar one material edge to edge and
 * states "on" with the same steel grey the rail's live slot uses.
 */
@Composable
private fun GlassToggleChip(selected: Boolean, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(if (selected) scheme.primaryContainer else Color.Transparent)
            .glassControlBorder(CircleShape, selected = selected, accentAlpha = 1f)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = PillTextInset),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        )
    }
}
