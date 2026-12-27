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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ContentsRowLayout
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.render.OutlineRow

/**
 * Compact desktop bookmark tree row: working branch chevrons at **all depths**, subtle tree guide
 * lines, single-line title, and right-aligned tabular page number (swapping to rename/delete on
 * hover/focus for editable notebook bookmarks).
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
    val depth = row.depth.coerceAtLeast(0)
    val startIndent = minOf(depth * 13f, (rowWidthDp - 96f).coerceAtLeast(0f))
    val guideColor = DesktopTheme.treeGuide
    val showActions = (rowHovered || rowFocused) && (onRename != null || onDelete != null)

    Row(
        modifier
            .fillMaxWidth()
            .padding(top = if (showChapterGap) 4.dp else 0.dp)
            .drawBehind {
                for (level in 1..depth) {
                    val x = (level * 13f - 5f).dp.toPx()
                    if (x < size.width) {
                        drawLine(guideColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                    }
                }
            }
            .hoverFill(
                DesktopTheme.controlShape,
                base = if (row.current) DesktopTheme.activeSlot else Color.Transparent,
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
                start = (4f + startIndent).dp,
                top = 3.dp,
                bottom = 3.dp,
                end = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContentsChevron(row = row, onToggle = onToggle)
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
                    style = DesktopTheme.numeric,
                    maxLines = 1,
                )
            }
        }
    }
}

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
            ) { color -> drawDesktopChromeGlyph(DesktopChromeGlyph.EDIT, color) }
        }
        if (onDelete != null) {
            ContentsGlyphAction(
                description = "Delete ${title.ifBlank { "bookmark" }}",
                destructive = true,
                onClick = onDelete,
            ) { color -> drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, color) }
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
        Canvas(Modifier.size(10.dp)) { drawGlyph(tint) }
    }
}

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
            style = DesktopTheme.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Branch chevron rendered at every depth (`0, 1, 2, ...`), or empty spacer for leaf rows. */
@Composable
private fun ContentsChevron(row: OutlineRow, onToggle: (() -> Unit)?) {
    if (!row.branch || onToggle == null) {
        Spacer(Modifier.width(16.dp))
        return
    }
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Box(
        Modifier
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
        Canvas(Modifier.size(10.dp)) {
            drawDesktopChromeGlyph(
                if (row.expanded) DesktopChromeGlyph.CHEVRON_DOWN else DesktopChromeGlyph.CHEVRON_RIGHT,
                DesktopTheme.inkSecondary,
            )
        }
    }
}
