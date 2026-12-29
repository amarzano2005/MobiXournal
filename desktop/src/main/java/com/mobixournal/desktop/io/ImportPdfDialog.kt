package com.mobixournal.desktop.io

import com.mobixournal.desktop.previews.ImportPdfPagesGrid
import com.mobixournal.desktop.settings.DesktopTheme
import com.mobixournal.desktop.shell.DesktopShellState
import com.mobixournal.desktop.tools.DesktopButton
import com.mobixournal.desktop.tools.DesktopButtonVariant
import com.mobixournal.desktop.tools.DesktopCheckboxRow
import com.mobixournal.desktop.tools.DesktopDialogFrame
import com.mobixournal.desktop.tools.DesktopRadioRow
import com.mobixournal.desktop.tools.DesktopTextField
import com.mobixournal.desktop.tools.DesktopVerticalScrollbar
import com.mobixournal.desktop.tools.DialogWidth
import com.mobixournal.desktop.tools.GlassPresence
import com.mobixournal.desktop.tools.rememberClosingValue

import com.mobixournal.render.ImportPageSelection
import com.mobixournal.render.ImportPdfMode
import com.mobixournal.render.PageRangePlan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val TWO_COLUMN_MIN_WIDTH = 560.dp
private val LEFT_COLUMN_WIDTH = 232.dp
private val STUDIO_GRID_HEIGHT = 328.dp
private val STUDIO_HEADER_HEIGHT = 35.dp
private val STUDIO_BROWSER_HEIGHT = STUDIO_GRID_HEIGHT + STUDIO_HEADER_HEIGHT

/**
 * **Where the pages of an imported PDF go** — compact two-column desktop dialog ([DialogWidth.StudioWide]).
 *
 * Left rail groups **Destination**, **Page range** (with quick `All`, `Odd`, `Even` chips), and **Options**
 * (`Embed PDF`, `Create bookmark`). Right pane holds the full-height thumbnail browser with a compact size
 * slider and clean paper previews. Narrow windows below [TWO_COLUMN_MIN_WIDTH] fall back to one column.
 */
@Composable
internal fun ImportPdfDialog(
    request: ImportPdfRequest,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
    onConfirm: (ImportPdfMode) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val picked = request.mode
    val effectiveMode = if (request.chooseMode) picked else ImportPdfMode.REPLACE
    val scroll = rememberScrollState()
    DesktopDialogFrame(
        title = "Import PDF",
        width = DialogWidth.StudioWide,
        onDismiss = onCancel,
        modifier = modifier,
        footer = {
            DesktopButton(label = "Cancel", variant = DesktopButtonVariant.Secondary, onClick = onCancel)
            DesktopButton(
                label = confirmLabel(effectiveMode, request.chosen?.size),
                variant = DesktopButtonVariant.Primary,
                enabled = request.chosen != null,
                onClick = { onConfirm(effectiveMode) },
            )
        },
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            CardHeading(request)
            Spacer(Modifier.height(10.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (maxWidth >= TWO_COLUMN_MIN_WIDTH) {
                    val browserHeight = minOf(STUDIO_BROWSER_HEIGHT, maxHeight).coerceAtLeast(155.dp)
                    val gridHeight = (browserHeight - STUDIO_HEADER_HEIGHT).coerceAtLeast(120.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().height(browserHeight),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(Modifier.width(LEFT_COLUMN_WIDTH).fillMaxHeight()) {
                            Column(Modifier.fillMaxWidth().padding(end = 6.dp).verticalScroll(scroll)) {
                                ImportControlsColumn(request, picked, onEdit)
                            }
                            DesktopVerticalScrollbar(
                                scroll = scroll,
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            )
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(DesktopTheme.bandAlt, DesktopTheme.surfaceShape)
                                .border(1.dp, DesktopTheme.borderSubtle, DesktopTheme.surfaceShape),
                        ) {
                            ImportPdfPagesGrid(
                                request = request,
                                onEdit = onEdit,
                                gridHeight = gridHeight,
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                        ImportControlsColumn(request, picked, onEdit)
                        Spacer(Modifier.height(12.dp))
                        ImportPdfPagesGrid(request = request, onEdit = onEdit)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportControlsColumn(
    request: ImportPdfRequest,
    picked: ImportPdfMode,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
) {
    val range = request.range
    if (request.chooseMode) {
        SectionLabel("Destination")
        ModeChoices(
            picked = picked,
            onPick = { mode -> onEdit { it.copy(mode = mode) } },
        )
        Spacer(Modifier.height(16.dp))
    }
    SectionLabel("Page range")
    PagesSection(
        request = request,
        invalidMessage = (range as? PageRangePlan.Invalid)?.message,
        onEdit = onEdit,
    )
    Spacer(Modifier.height(16.dp))
    SectionLabel("Options")
    DesktopCheckboxRow(
        label = "Embed PDF",
        note = fileSizeLabel(request.file.length()),
        checked = request.embedPdf,
        onChange = { on -> onEdit { it.copy(embedPdf = on) } },
    )
    Spacer(Modifier.height(6.dp))
    BookmarkSection(request = request, onEdit = onEdit)
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = DesktopTheme.inkSecondary, style = DesktopTheme.label)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun BookmarkSection(
    request: ImportPdfRequest,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        DesktopCheckboxRow(
            label = "Create bookmark",
            checked = request.bookmark,
            onChange = { on -> onEdit { it.copy(bookmark = on) } },
        )
        if (request.bookmark) {
            Spacer(Modifier.height(6.dp))
            DesktopTextField(
                value = request.bookmarkTitle,
                onValueChange = { title -> onEdit { it.copy(bookmarkTitle = title.take(80)) } },
                placeholder = "Bookmark title",
                modifier = Modifier.fillMaxWidth(),
                height = 30.dp,
            )
        }
    }
}

/** Compact file summary: file name, page count, and size on one quiet line. */
@Composable
private fun CardHeading(request: ImportPdfRequest) {
    val meta = "${pages(request.pageCount)} · ${fileSizeLabel(request.file.length())}"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            request.file.name,
            color = DesktopTheme.ink,
            style = DesktopTheme.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text("·  $meta", color = DesktopTheme.inkMuted, style = DesktopTheme.label, maxLines = 1)
    }
}

@Composable
private fun PagesSection(
    request: ImportPdfRequest,
    invalidMessage: String?,
    onEdit: ((ImportPdfRequest) -> ImportPdfRequest) -> Unit,
) {
    val allIndices = (0 until request.pageCount).toList()
    val oddIndices = allIndices.filter { it % 2 == 0 }
    val evenIndices = allIndices.filter { it % 2 == 1 }
    val chosen = request.chosen.orEmpty()

    Box(
        Modifier.fillMaxWidth().semantics {
            contentDescription = "Pages to import"
            if (invalidMessage != null) this.error(invalidMessage)
        },
    ) {
        DesktopTextField(
            value = request.pages,
            onValueChange = { typed ->
                onEdit { it.copy(pages = typed.filter { c -> c.isDigit() || c == ',' || c == '-' || c == ' ' }.take(60)) }
            },
            placeholder = "e.g. 1-5, 8",
            modifier = Modifier.fillMaxWidth(),
            error = invalidMessage != null,
            height = 30.dp,
        )
    }
    if (invalidMessage != null) {
        Spacer(Modifier.height(4.dp))
        Text(invalidMessage, color = DesktopTheme.danger, style = DesktopTheme.label)
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        RangePresetChip(
            label = "All",
            active = request.pageCount > 0 && chosen.size == request.pageCount,
            onClick = { onEdit { it.copy(pages = ImportPageSelection.text(ImportPageSelection.all(request.pageCount))) } },
        )
        RangePresetChip(
            label = "Odd",
            active = oddIndices.isNotEmpty() && chosen == oddIndices,
            onClick = { onEdit { it.copy(pages = ImportPageSelection.text(oddIndices)) } },
        )
        RangePresetChip(
            label = "Even",
            active = evenIndices.isNotEmpty() && chosen == evenIndices,
            onClick = { onEdit { it.copy(pages = ImportPageSelection.text(evenIndices)) } },
        )
    }
}

@Composable
private fun RangePresetChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (active) DesktopTheme.activeSlot else DesktopTheme.control
    val border = if (active) DesktopTheme.accent else DesktopTheme.borderSubtle
    val ink = if (active) DesktopTheme.accent else DesktopTheme.inkSecondary
    Box(
        modifier = Modifier
            .height(22.dp)
            .clip(DesktopTheme.controlShape)
            .background(bg, DesktopTheme.controlShape)
            .border(1.dp, border, DesktopTheme.controlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, style = DesktopTheme.label, maxLines = 1)
    }
}

@Composable
private fun ModeChoices(picked: ImportPdfMode, onPick: (ImportPdfMode) -> Unit) {
    Column(
        Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DesktopRadioRow(
            label = "Add to this document",
            picked = picked == ImportPdfMode.APPEND,
            onPick = { onPick(ImportPdfMode.APPEND) },
        )
        DesktopRadioRow(
            label = "Open in a new tab",
            picked = picked == ImportPdfMode.REPLACE,
            onPick = { onPick(ImportPdfMode.REPLACE) },
        )
    }
}

private fun fileSizeLabel(bytes: Long): String {
    val sizeMb = bytes / (1024.0 * 1024.0)
    return if (sizeMb >= 1.0) "%.1f MB".format(sizeMb) else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}

private fun pages(count: Int): String = if (count == 1) "1 page" else "$count pages"

private fun confirmLabel(mode: ImportPdfMode, count: Int?): String {
    if (count == null || count <= 0) {
        return when (mode) {
            ImportPdfMode.APPEND -> "Add pages"
            ImportPdfMode.REPLACE -> "Open in a new tab"
        }
    }
    val noun = if (count == 1) "page" else "pages"
    return when (mode) {
        ImportPdfMode.APPEND -> "Add $count $noun"
        ImportPdfMode.REPLACE -> "Open $count $noun"
    }
}

@Composable
internal fun BoxScope.ImportPdfHost(state: DesktopShellState) {
    val request = rememberClosingValue(state.importRequest)
    GlassPresence(visible = state.importRequest != null) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            if (request != null) {
                ImportPdfDialog(
                    request = request,
                    onEdit = state::editImportPdf,
                    onConfirm = { mode -> state.confirmImportPdf(mode) },
                    onCancel = { state.cancelImportPdf() },
                )
            }
        }
    }
}
