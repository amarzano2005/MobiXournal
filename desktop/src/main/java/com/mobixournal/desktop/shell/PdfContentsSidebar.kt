package com.mobixournal.desktop.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mobixournal.desktop.glyphs.DesktopChromeGlyph
import com.mobixournal.desktop.glyphs.drawDesktopChromeGlyph
import com.mobixournal.desktop.io.contentsResolved
import com.mobixournal.desktop.io.visibleContentsRows
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.tools.DesktopIconButton
import com.mobixournal.desktop.tools.DesktopTextAction
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar
import com.mobixournal.desktop.tools.InspectorTextWell
import com.mobixournal.render.OutlineEdits
import com.mobixournal.render.OutlineRow
import com.mobixournal.render.PdfOutlineView

/** Which navigation view the left sidebar displays (`Layers` lives in the bottom status bar popover). */
enum class DesktopSidebarView {
    PAGES,
    CONTENTS,
}

/**
 * Approved **Option B** borderless `28 dp` sidebar header (`Title` left, quiet icons right):
 * aligned pixel-for-pixel with the center `TabStrip` and right Inspector header.
 */
@Composable
internal fun SidebarViewSwitch(
    view: DesktopSidebarView,
    pageGridView: Boolean = true,
    onTogglePageLayout: () -> Unit = {},
    onAdd: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") canManage: Boolean = false,
    @Suppress("UNUSED_PARAMETER") onManagePages: () -> Unit = {},
    onView: (DesktopSidebarView) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(TAB_BAR_HEIGHT)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (view == DesktopSidebarView.PAGES) "Pages" else "Bookmarks",
            color = DesktopTheme.ink,
            style = DesktopTheme.tab,
            maxLines = 1,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            DesktopIconButton(
                description = if (view == DesktopSidebarView.PAGES) "Add page" else "Add bookmark",
                onClick = onAdd,
                size = 20.dp,
                tooltip = if (view == DesktopSidebarView.PAGES) "Add page" else "Add bookmark",
            ) {
                Canvas(Modifier.size(11.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.PLUS, DesktopTheme.inkMuted) }
            }
            if (view == DesktopSidebarView.PAGES) {
                PageLayoutSegmentedToggle(
                    gridView = pageGridView,
                    onPickGrid = { if (!pageGridView) onTogglePageLayout() },
                    onPickList = { if (pageGridView) onTogglePageLayout() },
                )
            }
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .width(1.dp)
                    .height(13.dp)
                    .background(DesktopTheme.borderSubtle),
            )
            SidebarViewIconButton(
                glyph = DesktopChromeGlyph.PAGE_RANGE,
                label = "Pages",
                picked = view == DesktopSidebarView.PAGES,
                onClick = { onView(DesktopSidebarView.PAGES) },
            )
            SidebarViewIconButton(
                glyph = DesktopChromeGlyph.BOOKMARK,
                label = "Bookmarks",
                picked = view == DesktopSidebarView.CONTENTS,
                onClick = { onView(DesktopSidebarView.CONTENTS) },
            )
        }
    }
}

@Composable
private fun PageLayoutSegmentedToggle(
    gridView: Boolean,
    onPickGrid: () -> Unit,
    onPickList: () -> Unit,
) {
    Row(
        modifier = Modifier
            .background(DesktopTheme.panelField, DesktopTheme.controlShape)
            .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.controlShape)
            .padding(1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        DesktopIconButton(
            description = "Grid view",
            onClick = onPickGrid,
            size = 18.dp,
            picked = gridView,
            tooltip = "Grid view",
            modifier = Modifier.semantics { selected = gridView },
        ) {
            Canvas(Modifier.size(10.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.GRID_VIEW,
                    if (gridView) DesktopTheme.ink else DesktopTheme.inkMuted,
                )
            }
        }
        DesktopIconButton(
            description = "List view",
            onClick = onPickList,
            size = 18.dp,
            picked = !gridView,
            tooltip = "List view",
            modifier = Modifier.semantics { selected = !gridView },
        ) {
            Canvas(Modifier.size(10.dp)) {
                drawDesktopChromeGlyph(
                    DesktopChromeGlyph.LIST_VIEW,
                    if (!gridView) DesktopTheme.ink else DesktopTheme.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun SidebarViewIconButton(
    glyph: DesktopChromeGlyph,
    label: String,
    picked: Boolean,
    onClick: () -> Unit,
) {
    DesktopIconButton(
        description = label,
        onClick = onClick,
        size = 20.dp,
        picked = picked,
        tooltip = label,
        modifier = Modifier.semantics { selected = picked },
    ) {
        Canvas(Modifier.size(11.dp)) {
            drawDesktopChromeGlyph(glyph, if (picked) DesktopTheme.ink else DesktopTheme.inkMuted)
        }
    }
}

/**
 * Gridless Bookmarks / PDF Outline view: quiet borderless filter input, nested expandable rows at
 * all depths, and zero bottom footer rail.
 */
@Composable
internal fun ContentsPanel(
    tab: DesktopTab,
    onSelectPage: (Int) -> Unit,
    contentsEdits: ContentsEdits,
    modifier: Modifier = Modifier,
    addSignal: Int = 0,
    showInlineAddButton: Boolean = true,
) {
    val navigation = tab.contentsNavigation
    val query = navigation.query
    val resolved = remember(tab, tab.pdfIndex, tab.document.edits) { contentsResolved(tab) }
    LaunchedEffect(resolved) { tab.contentsNavigation = tab.contentsNavigation.against(resolved, closeNewBranches = true) }
    val rows = remember(resolved, navigation.collapsed, query, tab.page) {
        visibleContentsRows(resolved, navigation.collapsed, query, tab.page)
    }
    val editing = remember(tab) { ContentsEditHost() }
    LaunchedEffect(addSignal) {
        if (addSignal > 0) editing.adding(tab.page)
    }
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

    Column(modifier.padding(horizontal = 8.dp)) {
        ContentsFilterBar(
            query = query,
            showInlineAddButton = showInlineAddButton,
            hasBranches = hasBranches,
            anyExpanded = anyExpanded,
            onQuery = { tab.contentsNavigation = tab.contentsNavigation.withQuery(it) },
            onAdd = { editing.adding(tab.page) },
            onToggleAll = {
                editing.skipAnchorRestore = true
                tab.contentsNavigation = tab.contentsNavigation.toggledAll(resolved)
            },
        )
        editing.deleting?.let { target ->
            ContentsDeleteQuestion(
                row = target.row,
                error = editing.error,
                onDelete = { editing.submit(contentsEdits.remove(target.row.id)) },
                onCancel = editing::cancel,
            )
            Spacer(Modifier.height(6.dp))
        }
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
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            return@Column
        }
        ContentsListBlock(tab, rows, editing, contentsEdits, onSelectPage)
    }
}

@Composable
private fun ContentsFilterBar(
    query: String,
    showInlineAddButton: Boolean,
    hasBranches: Boolean,
    anyExpanded: Boolean,
    onQuery: (String) -> Unit,
    onAdd: () -> Unit,
    onToggleAll: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InspectorTextWell(
            value = query,
            placeholder = "Filter…",
            leading = {
                Canvas(Modifier.size(11.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.SEARCH, DesktopTheme.inkMuted) }
            },
            trailing = if (query.isNotEmpty()) {
                {
                    DesktopIconButton("Clear filter", onClick = { onQuery("") }, size = 18.dp, tooltip = null) {
                        Canvas(Modifier.size(9.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.CLOSE, DesktopTheme.inkMuted) }
                    }
                }
            } else null,
            onDraft = onQuery,
            modifier = Modifier.weight(1f),
        )
        if (showInlineAddButton) {
            DesktopIconButton(description = "Add bookmark", size = 22.dp, tooltip = "Add bookmark", onClick = onAdd) {
                Canvas(Modifier.size(10.dp)) { drawDesktopChromeGlyph(DesktopChromeGlyph.PLUS, DesktopTheme.inkMuted) }
            }
        }
        if (hasBranches) {
            DesktopIconButton(
                description = if (anyExpanded) "Collapse all" else "Expand all",
                size = 22.dp,
                tooltip = if (anyExpanded) "Collapse all" else "Expand all",
                onClick = onToggleAll,
            ) {
                Canvas(Modifier.size(10.dp)) {
                    drawDesktopChromeGlyph(
                        if (anyExpanded) DesktopChromeGlyph.CHEVRON_UP else DesktopChromeGlyph.CHEVRON_DOWN,
                        DesktopTheme.inkMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContentsAddSection(
    tab: DesktopTab,
    editing: ContentsEditHost,
    adding: Boolean,
    contentsEdits: ContentsEdits,
) {
    if (adding) {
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
    editing: ContentsEditHost,
    contentsEdits: ContentsEdits,
    onSelectPage: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val widthDp = maxWidth.value
        val widest = (rows.maxOfOrNull { it.page ?: 0 } ?: 0) + 1
        LazyColumn(
            state = tab.contentsList,
            contentPadding = PaddingValues(end = 6.dp, bottom = 8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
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
        DesktopVerticalScrollbar(
            listState = tab.contentsList,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        )
    }
}

@Composable
internal fun ContentsHeaderAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    DesktopTextAction(label = label, enabled = enabled, onClick = onClick)
}

@Composable
internal fun ContentsRowAction(label: String, title: String, enabled: Boolean = true, onClick: () -> Unit) {
    DesktopTextAction(
        label = label,
        description = "$label ${title.ifBlank { "bookmark" }}",
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
internal fun Modifier.quietSidebarClick(
    enabled: Boolean = true,
    role: Role = Role.Button,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: () -> Unit,
): Modifier {
    val focused by interactions.collectIsFocusedAsState()
    val keyboard = com.mobixournal.desktop.settings.LocalKeyboardFocusVisible.current
    return drawBehind {
        if (enabled && focused && keyboard) {
            drawLine(
                DesktopTheme.accent,
                Offset(4.dp.toPx(), size.height - 1.dp.toPx()),
                Offset(size.width - 4.dp.toPx(), size.height - 1.dp.toPx()),
                1.dp.toPx(),
            )
        }
    }.clickable(interactionSource = interactions, indication = null, enabled = enabled, role = role, onClick = onClick)
}
