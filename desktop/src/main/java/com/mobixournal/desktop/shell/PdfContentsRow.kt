package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ContentsRowLayout
import com.mobixournal.design.ToolGlyph
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.render.OutlineRow

/**
 * One Contents row in the desktop sidebar: chevron + single-line title on the left, muted page number
 * on the right (replaced on hover/focus by rename/delete actions without reflowing the title).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OutlineRowView(
    row: OutlineRow,
    rowWidthDp: Float,
    @Suppress("UNUSED_PARAMETER") largestPageNumber: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showChapterGap: Boolean = false,
    onToggle: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    renaming: Boolean = false,
    title: String = "",
    error: String? = null,
    onTitle: (String) -> Unit = {},
    onSaveDraft: () -> Unit = {},
    onCancelDraft: () -> Unit = {},
) {
    if (renaming) {
        ContentsTitleField(
            value = title, onValue = onTitle, error = error, placeholder = "Bookmark title",
            onSave = onSaveDraft, onCancel = onCancelDraft,
            modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
            page = row.page,
        )
        return
    }
    val target = row.page
    val number = target?.plus(1)
    val heading = ContentsRowLayout.isHeading(row.depth)
    val interactions = remember { MutableInteractionSource() }
    val rowHovered by interactions.collectIsHoveredAsState()
    val rowFocused by interactions.collectIsFocusedAsState()
    val startIndent = if (heading) {
        6f
    } else {
        minOf(26f + ((row.depth - 1).coerceAtLeast(0) * 14f), (rowWidthDp - 96f).coerceAtLeast(16f))
    }
    val showActions = (rowHovered || rowFocused) && (onRename != null || onDelete != null)
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = if (showChapterGap) 6.dp else 0.dp)
            .hoverFill(
                DesktopTheme.controlShape,
                base = if (row.current) DesktopTheme.accent.copy(alpha = 0.13f) else Color.Transparent,
                focused = rowFocused,
            )
            .combinedClickable(
                interactionSource = interactions,
                indication = null,
                enabled = target != null || onRename != null,
                role = Role.Button,
                onClick = { if (target != null) onSelectPage(target) },
                onDoubleClick = { onRename?.invoke() },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = ContentsRowLayout.announcement(row.title, number)
            }
            .padding(
                start = startIndent.dp,
                top = if (heading) 6.dp else 5.dp,
                bottom = if (heading) 6.dp else 5.dp,
                end = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (heading) {
            ContentsChevron(row = row, onToggle = onToggle)
        }
        OutlineRowTitle(row = row, heading = heading, target = target)
        Box(
            modifier = Modifier.width(38.dp).height(18.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (showActions) {
                ContentsRowActions(title = row.title, onRename = onRename, onDelete = onDelete)
            } else if (number != null) {
                Text(
                    text = "$number",
                    color = if (row.current) DesktopTheme.accent else DesktopTheme.inkMuted,
                    style = DesktopTheme.numeric.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Hover/focus inline actions for a notebook bookmark: Rename (pencil) and Delete (close). */
@Composable
private fun ContentsRowActions(
    title: String,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (onRename != null) {
            ContentsGlyphAction(
                description = "Rename ${title.ifBlank { "bookmark" }}",
                onClick = onRename,
            ) { color -> drawToolGlyph(ToolGlyph.PEN, color) }
        }
        if (onDelete != null) {
            ContentsGlyphAction(
                description = "Delete ${title.ifBlank { "bookmark" }}",
                destructive = true,
                onClick = onDelete,
            ) { color -> drawChromeGlyph(ChromeGlyph.CLOSE, color) }
        }
    }
}

@Composable
private fun ContentsGlyphAction(
    description: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
    drawGlyph: androidx.compose.ui.graphics.drawscope.DrawScope.(Color) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val tint = when {
        destructive && (hovered || focused) -> DesktopTheme.danger
        hovered || focused -> DesktopTheme.ink
        else -> DesktopTheme.inkMuted
    }
    Box(
        Modifier
            .size(18.dp)
            .hoverFill(DesktopTheme.controlShape, focused = focused)
            .clickable(
                interactionSource = interactions,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp)) { drawGlyph(tint) }
    }
}

/** A row's title on one clean line, with the full name behind a hover tooltip when truncated. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.OutlineRowTitle(row: OutlineRow, heading: Boolean, target: Int?) {
    TooltipArea(
        modifier = Modifier.weight(1f).padding(end = 6.dp),
        tooltip = {
            Box(Modifier.glassSurface().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(
                    row.title.ifBlank { "Bookmark" },
                    color = DesktopTheme.ink,
                    style = DesktopTheme.label,
                    modifier = Modifier.widthIn(max = 260.dp),
                )
            }
        },
        delayMillis = 500,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 18.dp)),
    ) {
        Text(
            text = row.title,
            color = when {
                row.current -> DesktopTheme.accent
                row.context || target == null -> DesktopTheme.inkMuted
                heading -> DesktopTheme.ink
                else -> DesktopTheme.inkSecondary
            },
            style = DesktopTheme.field.copy(
                fontSize = if (heading) 13.sp else 12.5.sp,
                lineHeight = if (heading) 18.sp else 17.sp,
                fontWeight = if (heading) FontWeight.Medium else FontWeight.Normal,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The branch control, or a matching empty gutter so top-level chapters share one vertical edge. */
@Composable
private fun ContentsChevron(row: OutlineRow, onToggle: (() -> Unit)?) {
    if (!row.branch || onToggle == null) {
        Spacer(Modifier.width(20.dp))
        return
    }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Box(
        Modifier
            .padding(end = 4.dp)
            .size(16.dp)
            .hoverFill(DesktopTheme.controlShape, focused = focused)
            .clickable(
                interactionSource = interactions,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics {
                contentDescription = if (row.expanded) "Collapse ${row.title}" else "Expand ${row.title}"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp)) {
            drawChromeGlyph(
                if (row.expanded) ChromeGlyph.CHEVRON_DOWN else ChromeGlyph.CHEVRON_RIGHT,
                DesktopTheme.inkSecondary,
            )
        }
    }
}
