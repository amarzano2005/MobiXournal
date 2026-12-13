package com.mobixournal.desktop.shell
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DesktopTextField
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.mobixournal.desktop.tools.glassSurface
import com.mobixournal.desktop.tools.hoverFill
import com.mobixournal.desktop.io.contentsResolved
import com.mobixournal.desktop.io.visibleContentsRows
import com.mobixournal.render.OutlineEdits
import com.mobixournal.render.OutlineRow
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.glyphs.drawChromeGlyph
import com.mobixournal.desktop.glyphs.drawToolGlyph
import com.mobixournal.design.ToolGlyph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ContentsRowLayout
import com.mobixournal.render.PdfOutlineView

/** Which view a tab's navigation sidebar shows: the page thumbnails, or the document's Contents. */
enum class DesktopSidebarView {
    PAGES,
    CONTENTS,
}

/**
 * The sidebar's **Pages / Bookmarks** switch: one persistent control above either list, so the two navigation
 * views are a choice rather than a section folded under three others. The choice belongs to the tab
 * ([DesktopTab.contentsView]), so switching tabs and coming back finds the view where it was left.
 */
@Composable
internal fun SidebarViewSwitch(
    view: DesktopSidebarView,
    canManage: Boolean = false,
    onManagePages: () -> Unit = {},
    onView: (DesktopSidebarView) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .height(28.dp)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.panel, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopSidebarView.entries.forEachIndexed { idx, option ->
                if (idx > 0) {
                    Box(Modifier.width(1.dp).fillMaxHeight().background(DesktopTheme.hairline))
                }
                val picked = option == view
                val label = if (option == DesktopSidebarView.PAGES) "Pages" else "Bookmarks"
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(if (picked) DesktopTheme.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .then(if (picked) Modifier else Modifier.hoverFill(androidx.compose.ui.graphics.RectangleShape))
                        .clickable(role = Role.Tab) { onView(option) }
                        .semantics {
                            contentDescription = label
                            selected = picked
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (picked) DesktopTheme.accent else DesktopTheme.inkSecondary,
                        style = DesktopTheme.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (view == DesktopSidebarView.PAGES && canManage) {
            DesktopIconAction(
                glyph = ChromeGlyph.SWAP_VERT,
                label = "Manage pages",
                onClick = onManagePages,
            )
        }
    }
}

@Composable
private fun DesktopIconAction(
    glyph: ChromeGlyph,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(28.dp)
            .background(DesktopTheme.control, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.hairline, DesktopTheme.controlShape)
            .hoverFill(DesktopTheme.controlShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(14.dp)) { drawChromeGlyph(glyph, DesktopTheme.inkSecondary) }
    }
}

/**
 * The document's **Contents** as the sidebar's own view: its header and **Add bookmark**, a compact filter, and
 * the outline using the height the sidebar has left — no 260 dp cap, and no second panel over the page the
 * reader is annotating.
 *
 * A document with no bookmarks still shows the view, because this is also where a bookmark is made: the empty
 * state says so and the header's command stays reachable. Each row prints the page it leads to; an entry that
 * names no page is dimmed and cannot be clicked, exactly as `docs/pdf.md` says for the tablet.
 *
 * A long book gets the same two controls the tablet's card has, from the same rules (`PdfOutlineView`): a
 * chapter's chevron closes its branch, and the filter finds a section by name while keeping the chapters
 * above it for context. Rows are addressed by **position**, so two chapters called "Introduction" fold
 * separately, and the filter never writes the collapse state — clearing the box restores the tree.
 *
 * Nothing here writes the file: the outline is navigation, so a click selects a page and leaves the
 * document byte-identical.
 */
@Composable
internal fun ContentsPanel(
    tab: DesktopTab,
    onSelectPage: (Int) -> Unit,
    contentsEdits: ContentsEdits,
    modifier: Modifier = Modifier,
) {
    // The filter, the folds and the place in the list belong to the **tab**, not to the rows: an edit replaces
    // the rows on every keystroke of a rename, and none of those may clear a filter or move the reader
    // (docs/pdf.md).
    val navigation = tab.contentsNavigation
    val query = navigation.query
    // Resolving an outline costs a walk over every page's background; marking "you are here" costs nothing.
    // So the rows are resolved once per document edit and the view is decorated per page — scrolling a long
    // index must not re-resolve it, and turning a page must not load a notebook page to move one accent.
    val resolved = remember(tab, tab.pdfIndex, tab.document.edits) { contentsResolved(tab) }
    LaunchedEffect(resolved) { tab.contentsNavigation = tab.contentsNavigation.against(resolved, closeNewBranches = true) }
    val rows = remember(resolved, navigation.collapsed, query, tab.page) {
        visibleContentsRows(resolved, navigation.collapsed, query, tab.page)
    }
    // One Contents edit at a time: naming a row for the page in view, retitling one, or asking about a removal.
    val editing = remember(tab) { ContentsEditHost() }
    // A new bookmark is a draft row in the list; retitling is in the row it names. Either way the filter and
    // the neighbouring rows stay where they were.
    val naming = editing.draft as? ContentsEditState.Naming
    val adding = naming != null && naming.row == null
    LaunchedEffect(naming?.row?.id) {
        val at = rows.indexOfFirst { it.id == naming?.row?.id }
        if (at >= 0) {
            androidx.compose.runtime.withFrameNanos { }
            tab.contentsList.scrollToItem(at)
        }
    }
    val hasBranches = remember(resolved) { PdfOutlineView.branchRows(resolved).isNotEmpty() }
    val anyExpanded = remember(resolved, navigation.collapsed) { navigation.hasAnyExpandedBranch(resolved) }
    Column(modifier.padding(horizontal = 12.dp)) {
        ContentsToolbarRow(
            query = query,
            adding = adding,
            hasBranches = hasBranches,
            anyExpanded = anyExpanded,
            onQuery = { tab.contentsNavigation = tab.contentsNavigation.withQuery(it) },
            onToggleAll = { editing.skipAnchorRestore = true; tab.contentsNavigation = tab.contentsNavigation.toggledAll(resolved) },
            onAdd = { editing.adding(tab.page) },
        )
        val deleting = editing.deleting
        AnimatedVisibility(
            visible = deleting != null,
            enter = expandVertically(tween(140)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(140)),
        ) {
            deleting?.let { target ->
                ContentsDeleteQuestion(
                    row = target.row,
                    error = editing.error,
                    onDelete = { editing.submit(contentsEdits.remove(target.row.id)) },
                    onCancel = editing::cancel,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        ContentsAddSection(tab, editing, adding, contentsEdits)
        LaunchedEffect(rows, adding) {
            val at = rows.indexOfFirst { it.id == tab.contentsNavigation.anchorId }
            val reveal = rows.indexOfFirst { it.id == editing.revealId }
            if (adding) tab.contentsList.scrollToItem(0)
            else if (reveal >= 0) {
                tab.contentsList.scrollToItem(reveal)
                editing.revealId = null
            } else if (editing.skipAnchorRestore) {
                editing.skipAnchorRestore = false
            } else if (rows.isNotEmpty() && at >= 0 && at != tab.contentsList.firstVisibleItemIndex) {
                tab.contentsList.scrollToItem(at)
            }
        }
        LaunchedEffect(tab.contentsList.firstVisibleItemIndex, rows) {
            val row = rows.getOrNull(tab.contentsList.firstVisibleItemIndex - if (adding) 1 else 0) ?: return@LaunchedEffect
            tab.contentsNavigation = tab.contentsNavigation.scrolledTo(row.id, row.row)
        }
        if (rows.isEmpty() && !adding) {
            Text(
                text = if (query.isBlank()) "No bookmarks yet" else "No bookmarks match \"${query.trim()}\"",
                color = DesktopTheme.inkMuted,
                style = DesktopTheme.label,
            )
            return@Column
        }
        ContentsListBlock(
            tab = tab,
            rows = rows,
            allRows = resolved,
            editing = editing,
            adding = adding,
            contentsEdits = contentsEdits,
            onSelectPage = onSelectPage,
        )
    }
}

/**
 * The outline itself: the add draft when one is open, then every visible row — drawn by the **sidebar's** own
 * width, so the indent gives way to the title rather than the other way round, at every dp the sidebar has left.
 */
@Composable
private fun ContentsAddSection(
    tab: DesktopTab,
    editing: ContentsEditHost,
    adding: Boolean,
    contentsEdits: ContentsEdits,
) {
    AnimatedVisibility(
        visible = adding,
        enter = expandVertically(tween(140)) + fadeIn(tween(140)),
        exit = shrinkVertically(tween(140)) + fadeOut(tween(140)),
    ) {
        ContentsAddDraft(
            page = editing.addPage,
            title = editing.title,
            error = editing.error,
            onTitle = editing::typed,
            onSave = {
                val result = contentsEdits.add(editing.title, editing.addPage)
                if (result is OutlineEdits.Result.Ok) {
                    editing.revealId = result.tree.nodes.last().id
                    tab.contentsNavigation = tab.contentsNavigation.withQuery("")
                }
                editing.submit(result)
            },
            onCancel = editing::cancel,
        )
    }
}

@Composable
private fun ColumnScope.ContentsListBlock(
    tab: DesktopTab,
    rows: List<OutlineRow>,
    @Suppress("UNUSED_PARAMETER") allRows: List<OutlineRow>,
    editing: ContentsEditHost,
    adding: Boolean,
    contentsEdits: ContentsEdits,
    onSelectPage: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val widthDp = maxWidth.value
        val widest = largestPageNumber(rows)
        LazyColumn(state = tab.contentsList, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                val renaming = (editing.draft as? ContentsEditState.Naming)?.takeIf { it.row?.id == row.id }
                OutlineRowView(
                    row = row,
                    rowWidthDp = widthDp,
                    largestPageNumber = widest,
                    onSelectPage = onSelectPage,
                    showChapterGap = index > 0 && row.depth <= 0 && rows[index - 1].depth > 0,
                    onToggle = {
                        editing.skipAnchorRestore = true
                        tab.contentsNavigation = tab.contentsNavigation.toggled(row.id)
                    },
                    // Only the notebook's own rows can be edited: the PDF's rows are the file's, and a first
                    // bookmark seeds the tree from them so they stay in the list.
                    onRename = if (row.id.startsWith("bkm_")) ({ editing.renaming(row) }) else null,
                    onDelete = if (row.id.startsWith("bkm_")) ({ editing.deleting(row) }) else null,
                    renaming = renaming != null,
                    title = editing.title,
                    error = editing.error,
                    onTitle = editing::typed,
                    onSaveDraft = { editing.submit(contentsEdits.rename(row.id, editing.title)) },
                    onCancelDraft = editing::cancel,
                )
            }
        }
    }
}

/** The Contents header's own command: a word on a full-height slot, so the action is reachable by thumb and pen. */
@Composable
internal fun ContentsHeaderAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    DesktopTextAction(label = label, enabled = enabled, onClick = onClick)
}

/**
 * The window's bookmark filter: the one field (`DesktopTextField`) with the placeholder that says what it
 * filters, the `×` that clears it, and `typing = true` so a chapter search is not eaten by the page
 * commands' single-letter keys.
 */
@Composable
private fun ContentsToolbarRow(
    query: String,
    adding: Boolean,
    hasBranches: Boolean,
    anyExpanded: Boolean,
    onQuery: (String) -> Unit,
    onToggleAll: () -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContentsFilterField(query = query, onQuery = onQuery, modifier = Modifier.weight(1f))
        ContentsToolbarIcon(
            description = if (anyExpanded) "Collapse all" else "Expand all",
            enabled = hasBranches,
            onClick = onToggleAll,
        ) { color ->
            drawChromeGlyph(if (anyExpanded) ChromeGlyph.CHEVRON_UP else ChromeGlyph.CHEVRON_DOWN, color)
        }
        ContentsToolbarIcon(
            description = "Add bookmark",
            enabled = !adding,
            onClick = onAdd,
        ) { color -> drawChromeGlyph(ChromeGlyph.ADD, color) }
    }
}

@Composable
private fun ContentsFilterField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    DesktopTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = "Filter bookmarks",
        modifier = modifier,
        leadingIcon = {
            Canvas(Modifier.size(13.dp)) { drawChromeGlyph(ChromeGlyph.SEARCH, DesktopTheme.inkMuted) }
        },
        onClear = { onQuery("") },
        clearDescription = "Clear filter",
        typing = true,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContentsToolbarIcon(
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    drawGlyph: androidx.compose.ui.graphics.drawscope.DrawScope.(Color) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val tint = if (enabled) DesktopTheme.inkSecondary else DesktopTheme.inkMuted.copy(alpha = 0.45f)
    TooltipArea(
        tooltip = {
            Box(Modifier.glassSurface().padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(description, color = DesktopTheme.ink, style = DesktopTheme.label)
            }
        },
        delayMillis = 450,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(DesktopTheme.controlShape)
                .background(DesktopTheme.control, DesktopTheme.controlShape)
                .border(1.dp, DesktopTheme.borderStrong, DesktopTheme.controlShape)
                .then(if (enabled) Modifier.hoverFill(DesktopTheme.controlShape, focused = focused) else Modifier)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(14.dp)) { drawGlyph(tint) }
        }
    }
}

/** The widest page number the list will print — the number its column is reserved from. */
private fun largestPageNumber(rows: List<OutlineRow>): Int = (rows.maxOfOrNull { it.page ?: 0 } ?: 0) + 1

/**
 * One Contents row: see [OutlineRowView] in `PdfContentsRow.kt`.
 */

/** One answer of a row's menu: its word, on a hoverable slot, announced with the row it belongs to. */
@Composable
internal fun ContentsMenuRow(label: String, title: String, enabled: Boolean = true, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    Text(
        label,
        color = if (enabled) DesktopTheme.ink else DesktopTheme.inkMuted,
        style = DesktopTheme.label,
        modifier = Modifier
            .fillMaxWidth()
            .hoverFill(DesktopTheme.popupRowShape,
                base = if (enabled && (focused || pressed)) DesktopTheme.hoverSlot else Color.Transparent)
            .clickable(interactionSource = interactions, indication = null, enabled = enabled,
                role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label ${title.ifBlank { "bookmark" }}" }
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 12.dp),
    )
}

/** One word of a row's own actions, named together with its row so two chapters stay distinguishable. */
@Composable
internal fun ContentsRowAction(label: String, title: String, enabled: Boolean = true, onClick: () -> Unit) {
    DesktopTextAction(
        label = label,
        description = "$label ${title.ifBlank { "bookmark" }}",
        enabled = enabled,
        onClick = onClick,
    )
}

/** A narrow keyboard-focus edge replaces the default filled indication. */
@Composable
internal fun Modifier.quietSidebarClick(
    enabled: Boolean = true,
    role: Role = Role.Button,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: () -> Unit,
): Modifier {
    val focused by interactions.collectIsFocusedAsState()
    return drawBehind {
        if (enabled && focused) drawLine(DesktopTheme.accent,
            Offset(4.dp.toPx(), size.height - 1.dp.toPx()),
            Offset(size.width - 4.dp.toPx(), size.height - 1.dp.toPx()), 1.dp.toPx())
    }.clickable(interactionSource = interactions, indication = null, enabled = enabled,
        role = role, onClick = onClick)
}

