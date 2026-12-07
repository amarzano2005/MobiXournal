package com.mobixournal.desktop.shell

import com.mobixournal.design.ChromeGlyph
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.settings.drawChromeGlyph
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.rememberClosingValue
import com.mobixournal.render.PageManageMode
import com.mobixournal.render.PageManageOutcome
import com.mobixournal.render.PageManagePlans
import com.mobixournal.render.PageManageRequest
import com.mobixournal.render.PageMoveDestination
import com.mobixournal.render.PagePreviewSlot

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * **Manage pages** — bulk page reordering or deletion in one undoable step.
 *
 * Separates Move and Delete into distinct modes so deletion never displays an unrelated destination
 * field, uses the same range syntax as Import PDF (`3-5`, `2, 4-6`), offers unambiguous move anchors
 * (*At start*, *Before page*, *After page*, *At end*), and renders a clickable miniature sheet preview
 * with smooth `DesignTokens.GlassMotion` transitions.
 */
@Composable
internal fun PageRangePanel(
    request: PageManageRequest,
    pageCount: Int,
    currentPage: Int = 0,
    onEdit: ((PageManageRequest) -> PageManageRequest) -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outcome = PageManagePlans.evaluate(request, pageCount)
    val isMove = request.mode == PageManageMode.MOVE
    DesktopDialogFrame(
        title = "Manage pages",
        width = DialogWidth.Standard,
        subtitle = "One undoable step \u00b7 $pageCount ${if (pageCount == 1) "page" else "pages"} in document",
        onDismiss = onClose,
        modifier = modifier,
        footer = {
            ManagePagesFooter(
                isMove = isMove,
                outcome = outcome,
                onClose = onClose,
                onMove = onMove,
                onDelete = onDelete,
            )
        },
    ) {
        Column(Modifier.fillMaxWidth()) {
            ModeSwitcherRow(mode = request.mode) { next -> onEdit { it.copy(mode = next) } }
            Spacer(Modifier.height(12.dp))
            PagesSelectionSection(
                request = request,
                selectedCount = outcome.selected.size,
                pageCount = pageCount,
                currentPage = currentPage,
                onEdit = onEdit,
            )
            Spacer(Modifier.height(12.dp))
            AnimatedContent(
                targetState = request.mode,
                modifier = Modifier.fillMaxWidth().heightIn(min = 108.dp),
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(110)) using null },
            ) { activeMode ->
                if (activeMode == PageManageMode.MOVE) {
                    Column(Modifier.fillMaxWidth()) {
                        MoveDestinationSection(request = request, pageCount = pageCount, onEdit = onEdit)
                    }
                } else {
                    DeleteInfoSection(pageCount = pageCount)
                }
            }
            Spacer(Modifier.height(12.dp))
            LivePreviewBox(
                mode = request.mode,
                pageCount = pageCount,
                outcome = outcome,
                onTogglePage = { index -> onEdit { PageManagePlans.togglePage(it, index, pageCount) } },
            )
        }
    }
}

@Composable
private fun ManagePagesFooter(
    isMove: Boolean,
    outcome: PageManageOutcome,
    onClose: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onClose)
    AnimatedContent(
        targetState = isMove,
        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(110)) using null },
    ) { move ->
        if (move) {
            val ready = outcome as? PageManageOutcome.ReadyMove
            val count = ready?.selected?.size ?: 0
            val label = if (ready != null) "Move $count ${pageWord(count)}" else "Move pages"
            DesktopButton(
                label = label,
                variant = DesktopButtonVariant.Primary,
                enabled = ready != null,
                leadingIcon = { GlyphMark(ChromeGlyph.SWAP_VERT, DesktopTheme.onAccent, 14.dp) },
                onClick = onMove,
            )
        } else {
            val ready = outcome as? PageManageOutcome.ReadyDelete
            val count = ready?.selected?.size ?: 0
            val label = if (ready != null) "Delete $count ${pageWord(count)}" else "Delete pages"
            DesktopButton(
                label = label,
                variant = DesktopButtonVariant.Destructive,
                enabled = ready != null,
                leadingIcon = { GlyphMark(ChromeGlyph.DELETE, DesktopTheme.danger, 14.dp) },
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun ModeSwitcherRow(mode: PageManageMode, onSelect: (PageManageMode) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val moveActive = mode == PageManageMode.MOVE
        DesktopButton(
            label = "Move",
            variant = if (moveActive) DesktopButtonVariant.Primary else DesktopButtonVariant.Secondary,
            modifier = Modifier.weight(1f),
            leadingIcon = {
                GlyphMark(
                    ChromeGlyph.SWAP_VERT,
                    if (moveActive) DesktopTheme.onAccent else DesktopTheme.inkSecondary,
                    14.dp,
                )
            },
            onClick = { onSelect(PageManageMode.MOVE) },
        )
        val deleteActive = mode == PageManageMode.DELETE
        DesktopButton(
            label = "Delete",
            variant = if (deleteActive) DesktopButtonVariant.Destructive else DesktopButtonVariant.Secondary,
            modifier = Modifier.weight(1f),
            leadingIcon = {
                GlyphMark(
                    ChromeGlyph.DELETE,
                    if (deleteActive) DesktopTheme.danger else DesktopTheme.inkSecondary,
                    14.dp,
                )
            },
            onClick = { onSelect(PageManageMode.DELETE) },
        )
    }
}

@Composable
private fun PagesSelectionSection(
    request: PageManageRequest,
    selectedCount: Int,
    pageCount: Int,
    currentPage: Int,
    onEdit: ((PageManageRequest) -> PageManageRequest) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphMark(ChromeGlyph.DESCRIPTION, DesktopTheme.inkSecondary, 14.dp)
        Text("Pages", color = DesktopTheme.ink, style = DesktopTheme.body)
        Box(Modifier.size(4.dp).background(DesktopTheme.inkSecondary, CircleShape))
        Text(
            "$selectedCount of $pageCount ${pageWord(pageCount)}",
            color = DesktopTheme.inkMuted,
            style = DesktopTheme.label,
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopTextField(
            value = request.pages,
            onValueChange = { typed -> onEdit { it.copy(pages = typed) } },
            placeholder = "e.g. 3-5 or 2, 4-6",
            description = "Pages to manage",
            typing = true,
            modifier = Modifier.weight(1f),
            height = 32.dp,
        )
        val currentLabel = "${(currentPage + 1).coerceIn(1, pageCount.coerceAtLeast(1))}"
        DesktopButton(
            label = "Current",
            variant = DesktopButtonVariant.Secondary,
            onClick = { onEdit { it.copy(pages = currentLabel) } },
        )
    }
}

@Composable
private fun MoveDestinationSection(
    request: PageManageRequest,
    pageCount: Int,
    onEdit: ((PageManageRequest) -> PageManageRequest) -> Unit,
) {
    Text("Place them", color = DesktopTheme.ink, style = DesktopTheme.body)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DestinationTile(
            label = "At start",
            glyph = ChromeGlyph.MOVE_TO_START,
            selected = request.destination == PageMoveDestination.AT_START,
            modifier = Modifier.weight(1f),
        ) { onEdit { it.copy(destination = PageMoveDestination.AT_START) } }
        DestinationTile(
            label = "Before page",
            glyph = ChromeGlyph.INSERT_BEFORE,
            selected = request.destination == PageMoveDestination.BEFORE_PAGE,
            modifier = Modifier.weight(1f),
        ) { onEdit { it.copy(destination = PageMoveDestination.BEFORE_PAGE) } }
        DestinationTile(
            label = "After page",
            glyph = ChromeGlyph.INSERT_AFTER,
            selected = request.destination == PageMoveDestination.AFTER_PAGE,
            modifier = Modifier.weight(1f),
        ) { onEdit { it.copy(destination = PageMoveDestination.AFTER_PAGE) } }
        DestinationTile(
            label = "At end",
            glyph = ChromeGlyph.MOVE_TO_END,
            selected = request.destination == PageMoveDestination.AT_END,
            modifier = Modifier.weight(1f),
        ) { onEdit { it.copy(destination = PageMoveDestination.AT_END) } }
    }
    val needsAnchor = request.destination == PageMoveDestination.BEFORE_PAGE ||
        request.destination == PageMoveDestination.AFTER_PAGE
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.CenterStart) {
        AnimatedContent(
            targetState = needsAnchor,
            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(110)) using null },
        ) { showAnchor ->
            if (showAnchor) {
                val prefix = if (request.destination == PageMoveDestination.BEFORE_PAGE) "Before page" else "After page"
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(prefix, color = DesktopTheme.inkSecondary, style = DesktopTheme.body)
                    PageNumberField(
                        value = request.anchorPage,
                        label = "$prefix target",
                        onValue = { typed -> onEdit { it.copy(anchorPage = typed) } },
                    )
                    Text("of $pageCount", color = DesktopTheme.inkMuted, style = DesktopTheme.label)
                }
            } else {
                val hint = if (request.destination == PageMoveDestination.AT_START) {
                    "Placed at the start of the document (before page 1)."
                } else {
                    "Placed at the end of the document (after page $pageCount)."
                }
                Text(hint, color = DesktopTheme.inkMuted, style = DesktopTheme.label)
            }
        }
    }
}

@Composable
private fun DeleteInfoSection(pageCount: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphMark(ChromeGlyph.DELETE, DesktopTheme.danger, 16.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Remove selected pages", color = DesktopTheme.ink, style = DesktopTheme.body)
            Text(
                "Deletes the chosen pages in one undoable step. Any linked PDF file stays untouched ($pageCount pages currently).",
                color = DesktopTheme.inkSecondary,
                style = DesktopTheme.label,
            )
        }
    }
}

@Composable
private fun DestinationTile(
    label: String,
    glyph: ChromeGlyph,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (selected) DesktopTheme.activeSlot else DesktopTheme.control
    val border = if (selected) DesktopTheme.accent else DesktopTheme.borderStrong
    val ink = if (selected) DesktopTheme.ink else DesktopTheme.inkSecondary
    val glyphTint = if (selected) DesktopTheme.accent else DesktopTheme.inkSecondary
    Column(
        modifier
            .clip(DesktopTheme.controlShape)
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        GlyphMark(glyph, glyphTint, 16.dp)
        Text(label, color = ink, style = DesktopTheme.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LivePreviewBox(
    mode: PageManageMode,
    pageCount: Int,
    outcome: PageManageOutcome,
    onTogglePage: (Int) -> Unit,
) {
    val isRefused = outcome is PageManageOutcome.Refused
    val summaryColor = if (isRefused) DesktopTheme.danger else DesktopTheme.ink
    val summaryGlyph = when {
        isRefused -> ChromeGlyph.INFO
        mode == PageManageMode.DELETE -> ChromeGlyph.DELETE
        else -> ChromeGlyph.SWAP_VERT
    }
    val summaryText = when (outcome) {
        is PageManageOutcome.ReadyMove -> outcome.summary
        is PageManageOutcome.ReadyDelete -> outcome.summary
        is PageManageOutcome.Refused -> outcome.message
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(DesktopTheme.controlShape)
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphMark(summaryGlyph, summaryColor, 14.dp)
            Text(summaryText, color = summaryColor, style = DesktopTheme.label, modifier = Modifier.weight(1f))
        }
        val baseOrder = (outcome as? PageManageOutcome.ReadyMove)?.previewOrder ?: (0 until pageCount).toList()
        val selectedSet = outcome.selected.toSet()
        val slots = PageManagePlans.previewWindow(baseOrder, selectedSet, maxVisible = 10)
        val insertionStart = (outcome as? PageManageOutcome.ReadyMove)?.targetIndex
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            slots.forEach { slot ->
                when (slot) {
                    PagePreviewSlot.Ellipsis -> Text(
                        "\u2026",
                        color = DesktopTheme.inkMuted,
                        style = DesktopTheme.label,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp),
                    )
                    is PagePreviewSlot.Sheet -> {
                        val posInOrder = baseOrder.indexOf(slot.pageIndex)
                        if (insertionStart != null && posInOrder == insertionStart) {
                            Box(
                                Modifier
                                    .width(2.dp)
                                    .height(34.dp)
                                    .background(DesktopTheme.accent, DesktopTheme.controlShape),
                            )
                        }
                        DesktopPreviewSheet(
                            pageIndex = slot.pageIndex,
                            selected = slot.pageIndex in selectedSet,
                            deleteMode = mode == PageManageMode.DELETE,
                            dimmed = isRefused && slot.pageIndex !in selectedSet,
                            onClick = { onTogglePage(slot.pageIndex) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopPreviewSheet(
    pageIndex: Int,
    selected: Boolean,
    deleteMode: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        selected && deleteMode -> DesktopTheme.danger.copy(alpha = 0.16f)
        selected -> DesktopTheme.accent.copy(alpha = 0.18f)
        else -> DesktopTheme.control
    }
    val border = when {
        selected && deleteMode -> DesktopTheme.danger
        selected -> DesktopTheme.accent
        else -> DesktopTheme.hairline
    }
    val ink = when {
        selected && deleteMode -> DesktopTheme.danger
        selected -> DesktopTheme.ink
        else -> DesktopTheme.inkSecondary
    }
    val alpha = if (dimmed) 0.55f else 1f
    Box(
        Modifier
            .size(width = 26.dp, height = 34.dp)
            .alpha(alpha)
            .clip(DesktopTheme.controlShape)
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .clickable(role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${pageIndex + 1}",
            color = ink,
            style = DesktopTheme.label.copy(
                textDecoration = if (selected && deleteMode) TextDecoration.LineThrough else TextDecoration.None,
            ),
        )
    }
}

@Composable
private fun GlyphMark(glyph: ChromeGlyph, color: Color, size: Dp) {
    Canvas(Modifier.size(size)) { drawChromeGlyph(glyph, color) }
}

private fun pageWord(count: Int): String = if (count == 1) "page" else "pages"

/**
 * One page number, typed: digits only, four characters at most — so a paste of prose cannot become a
 * page number.
 */
@Composable
internal fun PageNumberField(
    value: String,
    label: String,
    onValue: (String) -> Unit,
    errorText: String? = null,
) {
    Box(
        Modifier.width(64.dp).semantics {
            contentDescription = label
            if (errorText != null) this.error(errorText)
        },
    ) {
        DesktopTextField(
            value = value,
            onValueChange = { typed -> onValue(typed.filter(Char::isDigit).take(4)) },
            modifier = Modifier.fillMaxWidth(),
            error = errorText != null,
            height = 32.dp,
        )
    }
}

/**
 * The shell's overlay for the panel: the card, on the family's spring, held for its exit.
 */
@Composable
internal fun BoxScope.PageRangeHost(state: DesktopShellState) {
    val pages = state.pagesSection
    val request = rememberClosingValue(pages.range)
    GlassPresence(visible = pages.range != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (request != null) {
                PageRangePanel(
                    request = request,
                    pageCount = state.active?.document?.pageCount ?: 0,
                    currentPage = state.active?.page ?: 0,
                    onEdit = pages::editRange,
                    onMove = { pages.moveRange() },
                    onDelete = { pages.deleteRange() },
                    onClose = pages::closeRange,
                )
            }
        }
    }
}
