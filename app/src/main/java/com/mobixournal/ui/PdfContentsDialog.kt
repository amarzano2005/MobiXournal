package com.mobixournal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ContentsRowLayout
import com.mobixournal.render.OutlineEdits
import com.mobixournal.render.OutlineRow
import com.mobixournal.render.PdfOutlineView

/** The bookmark navigator's inline body; rows and edits stay in the document's lane. */
@Composable
internal fun PdfContentsPanel(
    rows: List<OutlineRow>,
    currentPage: Int?,
    session: ContentsSession,
    onGoToPage: (Int) -> Unit,
    onAdd: (String, Int?) -> OutlineEdits.Result,
    onRename: (String, String) -> OutlineEdits.Result,
    onDelete: (String) -> OutlineEdits.Result,
    onMove: (String, Int) -> OutlineEdits.Result,
    modifier: Modifier = Modifier,
) {
    // The session belongs to the **document**: an edit that replaces the rows must not clear the filter, open
    // every branch or lose the reader's place (docs/pdf.md).
    val navigation = remember(rows, session.navigation) {
        session.navigation.against(rows, closeNewBranches = true)
    }
    val query = navigation.query
    val editing = session.editing
    LaunchedEffect(navigation) { if (session.navigation != navigation) session.navigation = navigation }
    val shown = remember(rows, navigation.collapsed, query, currentPage) {
        PdfOutlineView.visible(rows, navigation.collapsed, query, currentPage)
    }
    val adding = editing.draft is ContentsEdit.Adding
    ContentsScrollAnchor(session, shown, adding, (editing.draft as? ContentsEdit.Renaming)?.row?.id)
    Column(modifier.fillMaxWidth()) {
        // A delete question sits above the list, not in place of it: the rows the reader was reading
        // stay behind the answer, so cancelling costs them nothing.
        val deleting = editing.deleting
        AnimatedVisibility(
            visible = deleting != null,
            enter = expandVertically(tween(140)) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(140)),
        ) {
            deleting?.let { target ->
                DeleteQuestion(
                    title = target.row.title,
                    error = editing.error,
                    onDelete = { editing.submit(onDelete(target.row.id)) },
                    onCancel = editing::cancel,
                )
            }
        }
        // Renaming is in the row it names and a new bookmark is a draft above its neighbours: the
        // filter and the surrounding rows stay where they were while a name is typed.
        val hasBranches = remember(rows) { PdfOutlineView.branchRows(rows).isNotEmpty() }
        val anyExpanded = remember(rows, navigation.collapsed) { navigation.hasAnyExpandedBranch(rows) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ContentsFilter(
                query = query,
                onQuery = { session.navigation = session.navigation.withQuery(it) },
                onClear = { session.navigation = session.navigation.withQuery("") },
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { session.navigation = session.navigation.toggledAll(rows) },
                enabled = hasBranches,
                modifier = Modifier.size(ContentsRowLayout.ACTION_DP.dp),
            ) {
                Icon(
                    imageVector = (if (anyExpanded) ChromeGlyph.CHEVRON_UP else ChromeGlyph.CHEVRON_DOWN).imageVector(),
                    contentDescription = if (anyExpanded) "Collapse all" else "Expand all",
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = { editing.adding(currentPage) }, enabled = !adding,
                modifier = Modifier.size(ContentsRowLayout.ACTION_DP.dp)) {
                Icon(ChromeGlyph.ADD.imageVector(), "Add bookmark", modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty() && !adding) {
            Text(
                text = if (query.isBlank()) "No bookmarks yet" else "No contents match \"${query.trim()}\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        // The row's own width, not the screen's: in a split-screen pane the card is what the list has.
        ContentsRowsBlock(
            rows = rows,
            shown = shown,
            adding = adding,
            session = session,
            onGoToPage = onGoToPage,
            onAdd = onAdd,
            onRename = onRename,
            onDelete = onDelete,
            onMove = onMove,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Collect offsets off the composition path, restoring only after a filter/fold/edit changes the list. */
@Composable
private fun ContentsScrollAnchor(session: ContentsSession, shown: List<OutlineRow>, adding: Boolean, renaming: String?) {
    // Restore only when the visible tree changes. Scroll itself never projects the tree or drives composition.
    LaunchedEffect(shown, adding, renaming) {
        val at = shown.indexOfFirst { it.id == session.scrollAnchorId }
        val fallback = shown.indexOfFirst { it.row >= session.scrollAnchorRow }.coerceAtLeast(0)
        val reveal = shown.indexOfFirst { it.id == session.revealId }
        if (adding) session.list.scrollToItem(0)
        else if (renaming != null) {
            androidx.compose.runtime.withFrameNanos { }
            val draft = shown.indexOfFirst { it.id == renaming }
            if (draft >= 0) session.list.scrollToItem(draft)
        } else if (reveal >= 0) {
            session.list.scrollToItem(reveal)
            session.revealId = null
        } else if (session.skipNextAnchorRestore) {
            session.skipNextAnchorRestore = false
        } else if (shown.isNotEmpty()) {
            session.list.scrollToItem((if (at >= 0) at else fallback) + if (adding) 1 else 0,
                if (at >= 0) session.scrollAnchorOffset else 0)
        }
        snapshotFlow { session.list.firstVisibleItemIndex to session.list.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                shown.getOrNull(index - if (adding) 1 else 0)?.let { row ->
                    session.scrollAnchorId = row.id
                    session.scrollAnchorRow = row.row
                    session.scrollAnchorOffset = offset
                }
            }
    }
}

/**
 * The list the card draws: an add draft when one is open, then the visible rows — the width being the card's
 * own, so a split-screen pane measures its own indent and its own page column.
 */
@Composable
private fun ContentsRowsBlock(
    rows: List<OutlineRow>,
    shown: List<OutlineRow>,
    adding: Boolean,
    session: ContentsSession,
    onGoToPage: (Int) -> Unit,
    onAdd: (String, Int?) -> OutlineEdits.Result,
    onRename: (String, String) -> OutlineEdits.Result,
    onDelete: (String) -> OutlineEdits.Result,
    @Suppress("UNUSED_PARAMETER") onMove: (String, Int) -> OutlineEdits.Result,
    modifier: Modifier,
) {
    val editing = session.editing
    val widest = remember(rows) { largestPageNumber(rows) }
    BoxWithConstraints(modifier) {
        val widthDp = maxWidth.value
        val pageColumnDp = ContentsRowLayout.pageColumnDp(
            largestPageNumber = widest,
            rowWidthDp = widthDp,
            fontScale = LocalDensity.current.fontScale,
        )
        LazyColumn(state = session.list) {
            item(key = "add-draft") {
                AnimatedVisibility(
                    visible = adding,
                    enter = expandVertically(tween(140)) + fadeIn(tween(140)),
                    exit = shrinkVertically(tween(140)) + fadeOut(tween(140)),
                ) {
                    AddDraftRow(
                        page = editing.addPage,
                        pageColumnDp = pageColumnDp,
                        title = editing.title,
                        error = editing.error,
                        onTitle = editing::typed,
                        onSave = {
                            val result = onAdd(editing.title, editing.addPage)
                            if (result is OutlineEdits.Result.Ok) {
                                session.revealId = result.tree.nodes.last().id
                                session.navigation = session.navigation.withQuery("")
                            }
                            editing.submit(result)
                        },
                        onCancel = editing::cancel,
                    )
                }
            }
            itemsIndexed(shown, key = { _, row -> row.id }, contentType = { _, _ -> "bookmark" }) { index, row ->
                val renaming = (editing.draft as? ContentsEdit.Renaming)?.takeIf { it.row.id == row.id }
                ContentsRow(
                    row = row,
                    rowWidthDp = widthDp,
                    showChapterGap = index > 0 && row.depth <= 0,
                    onToggle = { session.navigation = session.navigation.toggled(row.id) },
                    onClick = { row.page?.let(onGoToPage) },
                    // Only the notebook's own rows can be edited: a row read out of the PDF is the file's
                    // bookmark, and it becomes the notebook's the moment one is added.
                    onRename = if (row.id.startsWith("bkm_")) ({ editing.renaming(row) }) else null,
                    onDelete = if (row.id.startsWith("bkm_")) ({ editing.deleting(row) }) else null,
                    renaming = renaming != null,
                    title = editing.title,
                    error = editing.error,
                    onTitle = editing::typed,
                    onSaveDraft = { editing.submit(onRename(row.id, editing.title)) },
                    onCancelDraft = editing::cancel,
                )
            }
        }
    }
}

/** The widest page number the card will print — the number its column is reserved from. */
private fun largestPageNumber(rows: List<OutlineRow>): Int =
    rows.maxOfOrNull { if (it.hasDestination) it.page!! + 1 else 0 } ?: 0

/**
 * One Contents row: its chevron, its title indented by depth, and the page it leads to in a column of its own.
 *
 * The indentation, the column and the announcement come from [ContentsRowLayout], so this row and the
 * window's say the same thing about the same outline; what is the tablet's own is the type — a chapter
 * heading in the heading face and its sections under it in the body face. The chevron is a target of its own
 * (a chapter's row still jumps to the chapter), and an ancestor kept only for the filter's context is drawn
 * dimmer than the hit, so a search shows its one answer instead of shouting the path to it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContentsRow(
    row: OutlineRow,
    rowWidthDp: Float,
    showChapterGap: Boolean = false,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    renaming: Boolean = false,
    title: String = "",
    error: String? = null,
    onTitle: (String) -> Unit = {},
    onSaveDraft: () -> Unit = {},
    onCancelDraft: () -> Unit = {},
) {
    val heading = ContentsRowLayout.isHeading(row.depth)
    val number = row.page?.plus(1)
    val ink = when {
        row.context || !row.hasDestination -> MaterialTheme.colorScheme.onSurfaceVariant
        heading -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val titleStyle = if (heading) {
        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
    } else {
        MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal)
    }
    val startIndentDp = if (heading) {
        4f
    } else {
        (40f + (row.depth - 1).coerceAtLeast(0) * 12f).coerceAtMost((rowWidthDp - 140f).coerceAtLeast(24f))
    }
    val rowShape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (showChapterGap) 8.dp else 0.dp)
            .heightIn(min = if (heading) ContentsRowLayout.MOBILE_ROW_DP.dp else 40.dp)
            .clip(rowShape)
            .background(
                if (row.current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else androidx.compose.ui.graphics.Color.Transparent,
            )
            // A disabled clickable ancestor also blocks the inline field's focus.
            .then(if (renaming) Modifier else Modifier.clickable(enabled = row.hasDestination, role = Role.Button, onClick = onClick))
            .semantics(mergeDescendants = true) {
                contentDescription = ContentsRowLayout.announcement(row.title, number)
            }
            .padding(
                start = startIndentDp.dp,
                top = 4.dp,
                bottom = 4.dp,
                end = 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (heading) {
            ContentsChevron(branched = row.branch, expanded = row.expanded, title = row.title, onToggle = onToggle)
        }
        if (renaming) {
            ContentsTitleField(
                value = title,
                error = error,
                placeholder = "Title",
                onValue = onTitle,
                onSave = onSaveDraft,
                onCancel = onCancelDraft,
                modifier = Modifier.weight(1f).padding(vertical = 2.dp),
            )
        } else {
            if (number != null) {
                Text(
                    text = "$number.",
                    style = if (heading) {
                        MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        )
                    } else {
                        MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                    },
                    color = if (row.current) MaterialTheme.colorScheme.primary else ink,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            ContentsRowTitle(
                row = row,
                titleStyle = titleStyle,
                ink = ink,
            )
            ContentsRowOverflow(
                row = row,
                onRename = onRename,
                onDelete = onDelete,
            )
        }
    }
}

/** A row's title, kept single-column with up to two lines and ellipsis. */
@Composable
private fun RowScope.ContentsRowTitle(
    row: OutlineRow,
    titleStyle: androidx.compose.ui.text.TextStyle,
    ink: androidx.compose.ui.graphics.Color,
) {
    Text(
        text = row.title,
        style = titleStyle,
        color = if (row.current) MaterialTheme.colorScheme.primary else ink,
        maxLines = ContentsRowLayout.TITLE_MAX_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
}

/** Single overflow menu (`⋯`) for editable notebook bookmarks: Rename and Delete. */
@Composable
private fun ContentsRowOverflow(
    row: OutlineRow,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    if (onRename == null && onDelete == null) return
    var menuOpen by remember(row.id) { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { menuOpen = true },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = ChromeGlyph.MORE_HORIZ.imageVector(),
                contentDescription = "Bookmark actions for ${row.title.ifBlank { "bookmark" }}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (row.current) 0.9f else 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
        ToolbarMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            fill = com.mobixournal.ui.theme.rememberPopupPanelColor(),
        ) {
            if (onRename != null) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Rename") },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
            }
            if (onDelete != null) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/**
 * The draft **Add bookmark** opens: a compact row above its neighbours, holding the name being typed and the
 * page it captured when the command was pressed. A page turned while typing cannot move the bookmark, because
 * the destination was fixed before the first letter.
 */
@Composable
private fun AddDraftRow(
    page: Int?,
    pageColumnDp: Float,
    title: String,
    error: String?,
    onTitle: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Spacer(Modifier.width(ContentsRowLayout.BRANCH_DP.dp))
        ContentsTitleField(
            value = title,
            error = error,
            placeholder = "New bookmark",
            onValue = onTitle,
            onSave = onSave,
            onCancel = onCancel,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.width(pageColumnDp.dp), contentAlignment = Alignment.TopEnd) {
            if (page != null) {
                Text(
                    text = "${page + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

/**
 * The delete question: asked **above** the list, which keeps its rows, its filter and its scroll behind the
 * answer. It says what actually happens — the sections under the row move up and the page stays in the
 * notebook — because the one thing a reader must not fear from a bookmark is losing the page with it.
 */
@Composable
private fun DeleteQuestion(
    title: String,
    error: String?,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text(
            "Delete \"${title.ifBlank { "this bookmark" }}\"? The sections under it move up, and the page stays in the notebook.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            TextButton(onClick = onDelete) { Text("Delete") }
        }
    }
}

/**
 * The branch control, or the room it would take.
 *
 * A leaf keeps the gutter empty rather than pulling its title left: a tree whose titles start at two
 * different edges is a tree nobody can follow. The chevron toggles **only** its branch — the row itself
 * still jumps — and it is announced with the branch it belongs to, since a card of identical arrows says
 * nothing to a screen reader.
 */
@Composable
private fun ContentsChevron(branched: Boolean, expanded: Boolean, title: String, onToggle: () -> Unit) {
    if (!branched) {
        Spacer(Modifier.width(28.dp))
        return
    }
    IconButton(
        onClick = onToggle,
        modifier = Modifier
            .size(28.dp)
            .semantics {
                contentDescription = if (expanded) "Collapse $title" else "Expand $title"
            },
    ) {
        Icon(
            imageVector = (if (expanded) ChromeGlyph.CHEVRON_DOWN else ChromeGlyph.CHEVRON_RIGHT).imageVector(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}
